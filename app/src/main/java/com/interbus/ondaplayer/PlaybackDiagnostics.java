package com.interbus.ondaplayer;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.exoplayer.DecoderReuseEvaluation;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.audio.AudioSink;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Operação FLAC nativo — o que de fato aconteceu com a música que está tocando, lido dos eventos do
 * próprio Media3: formato do arquivo, decodificador escolhido, formato PCM entregue ao AudioTrack,
 * caminho do Onda (processado ou fiel), taxa do mixer do Android e saída de áudio em uso.
 * Só observa; não muda a reprodução.
 */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PlaybackDiagnostics implements AnalyticsListener {
  private final Context context;
  private final OndaAudioController controller;
  private volatile String decoder="";
  @Nullable private volatile Format input;
  @Nullable private volatile AudioSink.AudioTrackConfig track;
  /** Objetivo 3: estado da normalização (ganho no volume), lido na thread principal. */
  private final java.util.function.Supplier<JSONObject> normalization;

  PlaybackDiagnostics(Context context,OndaAudioController controller){this(context,controller,()->null);}
  PlaybackDiagnostics(Context context,OndaAudioController controller,java.util.function.Supplier<JSONObject> normalization){this.context=context.getApplicationContext();this.controller=controller;this.normalization=normalization;}

  @Override public void onAudioDecoderInitialized(EventTime eventTime,String decoderName,long initializedTimestampMs,long initializationDurationMs){decoder=decoderName;OndaAudioSink sink=controller.sink();if(sink!=null)sink.decoderName=decoderName;}
  @Override public void onAudioInputFormatChanged(EventTime eventTime,Format format,@Nullable DecoderReuseEvaluation evaluation){input=format;}
  @Override public void onAudioTrackInitialized(EventTime eventTime,AudioSink.AudioTrackConfig config){track=config;}

  JSONObject snapshot(){
    JSONObject result=new JSONObject();
    try{
      Format format=input;AudioSink.AudioTrackConfig output=track;OndaAudioSink sink=controller.sink();
      OndaAudioController.Fidelity fidelity=controller.fidelity();
      int sourceBits=format!=null?HiResPolicy.effectiveBits(format.pcmEncoding):0;
      int deliveredBits=output!=null?HiResPolicy.effectiveBits(output.encoding):0;
      boolean faithful=sink!=null&&sink.faithfulActive();
      String blocker=fidelity!=null?fidelity.blocker(controller.loudness,controller.audioLab):"";
      // Objetivo 3: só Forçar volume, Audio Lab e velocidade recalculam amostras; a normalização é ganho no volume.
      boolean processed=!faithful&&!blocker.isEmpty();
      result.put("source",format==null?JSONObject.NULL:new JSONObject()
          .put("mime",String.valueOf(format.sampleMimeType)).put("codecs",format.codecs==null?"":format.codecs)
          .put("sampleRate",format.sampleRate).put("channels",format.channelCount).put("bits",sourceBits)
          .put("bitrate",format.bitrate>0?format.bitrate:format.averageBitrate));
      result.put("decoder",decoder);
      // Decodificador que já entregou 16 bits dizendo ser float (em qualquer aparelho): recebe pedido de PCM 16.
      boolean pcm16=format!=null&&FlacDecoderCompatibility.requiresPcm16(format.sampleMimeType,decoder,FlacDecoderCompatibility.knownPcm16(context));
      result.put("decoderCompatibility",pcm16||(sink!=null&&sink.floatRejected)?FlacDecoderCompatibility.DESCRIPTION:"");
      result.put("decoderOutput",sink==null?"—":HiResPolicy.encodingName(sink.inputEncoding));
      result.put("output",output==null?JSONObject.NULL:new JSONObject()
          .put("encoding",HiResPolicy.encodingName(output.encoding)).put("bits",deliveredBits).put("sampleRate",output.sampleRate)
          .put("offload",output.offload).put("bufferBytes",output.bufferSize));
      result.put("path",faithful?"fiel":"processado").put("blocker",blocker).put("floatRejected",sink!=null&&sink.floatRejected);
      JSONObject level=normalization.get();
      result.put("normalization",level==null?JSONObject.NULL:level);
      result.put("processing",new JSONObject().put("normalization",level!=null&&level.optBoolean("enabled")).put("boost",controller.loudness.boost())
          .put("audioLab",controller.audioLab.config().enabled).put("speed",fidelity!=null?fidelity.speed:1));
      result.put("verdict",HiResPolicy.verdict(sourceBits,deliveredBits,processed));
      JSONObject engine=controller.engineDiagnostics();
      if(engine.optBoolean("active")){
        // Operação Labs 29/10: no motor FLAC o Audio Lab/Forçar volume agem no PCM e a velocidade usa o
        // time-stretch do AudioTrack. Qualquer um deles = caminho processado (nunca anunciar como fiel).
        float speed=fidelity!=null?fidelity.speed:1f;
        boolean dsp=engine.optBoolean("dspApplied");
        String engineBlocker=dsp?(controller.audioLab.config().enabled?"Audio Lab ligado":"Forçar volume acima de 100%"):Math.abs(speed-1f)>=.001f?"Velocidade diferente de 1×":"";
        boolean engineProcessed=!engineBlocker.isEmpty();
        result.put("engine",engine).put("path",engineProcessed?"processado":"fiel").put("blocker",engineBlocker).put("floatRejected",false);
        result.put("decoderCompatibility","").put("decoderOutput",HiResPolicy.encodingName(engine.optInt("encoding")));
        result.put("verdict",HiResPolicy.verdict(sourceBits,deliveredBits,engineProcessed));
        result.getJSONObject("processing").put("audioLab",dsp&&controller.audioLab.config().enabled).put("boost",controller.loudness.boost());
      }
      AudioManager audio=context.getSystemService(AudioManager.class);
      String mixer=audio!=null?audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE):null;
      int mixerRate=0;try{mixerRate=mixer==null?0:Integer.parseInt(mixer);}catch(NumberFormatException ignored){}
      result.put("mixerSampleRate",mixerRate);
      // Reamostragem pelo Android: acontece quando a taxa entregue difere da taxa da saída em uso.
      result.put("device",device(audio));
    }catch(JSONException|RuntimeException ignored){}
    return result;
  }

  /** Saída de mídia em uso (Android 13+) ou a lista de saídas; inclui taxas e formatos que ela aceita. */
  private static Object device(@Nullable AudioManager audio)throws JSONException{
    if(audio==null)return JSONObject.NULL;
    AudioDeviceInfo chosen=null;
    if(Build.VERSION.SDK_INT>=33){
      try{
        java.util.List<AudioDeviceInfo> list=audio.getAudioDevicesForAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
        if(!list.isEmpty())chosen=list.get(0);
      }catch(RuntimeException ignored){}
    }
    if(chosen==null)for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){if(isUsb(d.getType())){chosen=d;break;}}
    if(chosen==null)return JSONObject.NULL;
    JSONArray rates=new JSONArray(),encodings=new JSONArray();
    for(int rate:chosen.getSampleRates())rates.put(rate);
    for(int encoding:chosen.getEncodings())encodings.put(HiResPolicy.encodingName(encoding));
    JSONObject result=new JSONObject().put("type",typeName(chosen.getType())).put("usb",isUsb(chosen.getType()))
      .put("name",String.valueOf(chosen.getProductName())).put("sampleRates",rates).put("encodings",encodings);
    if(Build.VERSION.SDK_INT>=34){
      // Android 14+: o aparelho diz se aceita mixer bit-perfect nesta saída (o Onda ainda não pede esse modo).
      boolean bitPerfect=false;
      try{for(android.media.AudioMixerAttributes m:audio.getSupportedMixerAttributes(chosen))if(m.getMixerBehavior()==android.media.AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT)bitPerfect=true;}catch(RuntimeException ignored){}
      result.put("bitPerfectAvailable",bitPerfect);
    }
    return result;
  }
  private static boolean isUsb(int type){return type==AudioDeviceInfo.TYPE_USB_DEVICE||type==AudioDeviceInfo.TYPE_USB_HEADSET||type==AudioDeviceInfo.TYPE_USB_ACCESSORY;}
  private static String typeName(int type){
    switch(type){
      case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:return "Alto-falante do aparelho";
      case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:case AudioDeviceInfo.TYPE_WIRED_HEADSET:return "Fone com fio";
      case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:return "Bluetooth (A2DP)";
      case AudioDeviceInfo.TYPE_USB_DEVICE:case AudioDeviceInfo.TYPE_USB_HEADSET:case AudioDeviceInfo.TYPE_USB_ACCESSORY:return "USB (DAC ou fone USB)";
      default:return "Saída tipo "+type;
    }
  }
}
