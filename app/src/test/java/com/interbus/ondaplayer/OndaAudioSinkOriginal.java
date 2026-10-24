package com.interbus.ondaplayer;

import android.media.AudioDeviceInfo;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.AuxEffectInfo;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.util.Clock;
import android.os.Build;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.audio.AudioOffloadSupport;
import androidx.media3.exoplayer.audio.AudioOutputProvider;
import androidx.media3.exoplayer.audio.AudioSink;
import java.nio.ByteBuffer;

/**
 * Operação FLAC nativo — um AudioSink com dois caminhos do próprio Media3 (o motor não muda):
 *
 * <ul>
 *   <li><b>processado</b>: DefaultAudioSink em PCM 16 bits com o OndaDspAudioProcessorOriginal (normalização,
 *       Forçar volume, Audio Lab) e o Sonic do Media3 (velocidade). É o caminho de sempre.</li>
 *   <li><b>fiel</b>: DefaultAudioSink com saída float. O decodificador entrega float (24 bits cabem
 *       sem perda em float 32) e nada do Onda altera as amostras. Fontes de 16 bits seguem em 16 bits.</li>
 * </ul>
 *
 * <p>O Media3 não aplica processadores próprios na saída float, por isso o caminho fiel só é usado
 * quando {@link HiResPolicy} diz que nada do processamento está em uso. A troca acontece em
 * {@link #configure}: na troca de faixa, ou quando o PlaybackService prepara a faixa de novo depois de
 * uma mudança de ajuste ({@link #needsReconfigure()}). Se o caminho antigo ainda tem áudio na fila, ele
 * termina de tocar antes do novo começar.
 */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class OndaAudioSinkOriginal implements AudioSink {
  interface Policy {boolean faithful();}

  private final AudioSink processed,faithful;
  private final Policy policy;
  private volatile AudioSink active;
  /** Caminho anterior terminando a fila depois de uma troca (null quando não há troca em curso). */
  @Nullable private AudioSink draining;
  private boolean playing;
  /** Segurança: um caminho antigo que não termina em 3 s tocando é solto (nunca prende a reprodução). */
  private long drainStartedNs;
  private static final long DRAIN_LIMIT_NS=3_000_000_000L;
  /** Último formato PCM entregue ao caminho ativo (para o diagnóstico). */
  volatile int inputEncoding=C.ENCODING_INVALID;
  volatile int inputSampleRate;

  OndaAudioSinkOriginal(AudioSink processed,AudioSink faithful,Policy policy){this.processed=processed;this.faithful=faithful;this.policy=policy;active=processed;}

  boolean faithfulActive(){return active==faithful;}
  /**
   * Correção do aparelho: um decodificador anunciou float e entregou 16 bits (ruído alto e música 2×).
   * Depois disso o caminho fiel não é mais oferecido nesta sessão; o diagnóstico mostra o motivo.
   */
  volatile boolean floatRejected;
  @Nullable volatile String rejectedDecoder;
  /** Nome do decodificador atual (vindo do PlaybackDiagnostics), só para registrar quem falhou. */
  volatile String decoderName="";
  @Nullable private AudioSinkConfig lastConfig;
  @Nullable private FloatPcmCheck.State floatCheck;
  /** O caminho em uso não é o que os ajustes pedem agora: a faixa atual precisa ser preparada de novo. */
  boolean needsReconfigure(){return (active==faithful)!=(!floatRejected&&policy.faithful());}
  private AudioSink wanted(){return !floatRejected&&policy.faithful()?faithful:processed;}

  // Os dois caminhos recebem todos os ajustes; só o ativo tem AudioTrack.
  @Override public void setListener(Listener listener){processed.setListener(listener);faithful.setListener(listener);}
  @Override public void setPlayerId(@Nullable PlayerId playerId){processed.setPlayerId(playerId);faithful.setPlayerId(playerId);}
  @Override public void setClock(Clock clock){processed.setClock(clock);faithful.setClock(clock);}
  @Override public boolean supportsFormat(Format format){return wanted().supportsFormat(format);}
  /** O renderer pergunta isto antes de abrir o decodificador: é o que decide se ele entrega float. */
  @Override public int getFormatSupport(Format format){return wanted().getFormatSupport(format);}
  @Override public AudioOffloadSupport getFormatOffloadSupport(Format format){return active.getFormatOffloadSupport(format);}
  @Override public long getCurrentPositionUs(boolean sourceEnded){AudioSink old=draining;return old!=null?old.getCurrentPositionUs(false):active.getCurrentPositionUs(sourceEnded);}

  @Override public void configure(AudioSinkConfig config)throws ConfigurationException{
    AudioSink target=wanted();
    if(target!=active){
      AudioSink previous=active;
      if(previous.hasPendingData()){
        // Troca entre faixas: o caminho antigo toca o fim da fila; o novo espera em handleBuffer.
        try{previous.playToEndOfStream();draining=previous;drainStartedNs=System.nanoTime();}
        catch(WriteException e){previous.flush();}
      }else previous.flush();
      active=target;
    }
    Format format=config.format;
    inputEncoding=format.pcmEncoding;inputSampleRate=format.sampleRate;
    lastConfig=config;
    // Só confere o que o caminho fiel recebe como float (o processado converte tudo para 16 bits pelo Media3).
    floatCheck=active==faithful&&format.pcmEncoding==C.ENCODING_PCM_FLOAT?new FloatPcmCheck.State():null;
    active.configure(config);
  }
  @Override public void play(){playing=true;active.play();AudioSink old=draining;if(old!=null){drainStartedNs=System.nanoTime();old.play();}}
  @Override public void handleDiscontinuity(){active.handleDiscontinuity();}
  @Override public boolean handleBuffer(ByteBuffer buffer,long presentationTimeUs,int encodedAccessUnitCount)throws InitializationException,WriteException{
    AudioSink old=draining;
    if(old!=null){
      boolean expired=playing&&System.nanoTime()-drainStartedNs>DRAIN_LIMIT_NS;
      if(!old.isEnded()&&!expired){old.playToEndOfStream();return false;} // o renderer tenta de novo no próximo ciclo
      old.reset();draining=null;if(playing)active.play();
    }
    FloatPcmCheck.State check=floatCheck;
    if(check!=null&&FloatPcmCheck.inspect(buffer,check)!=FloatPcmCheck.UNKNOWN){
      floatCheck=null;
      if(check.verdict==FloatPcmCheck.INVALID)treatAsPcm16();
    }
    return active.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount);
  }
  /** Os bytes são PCM 16 bits apesar do formato dizer float: reconfigura antes de escrever qualquer amostra. */
  private void treatAsPcm16()throws InitializationException{
    floatRejected=true;rejectedDecoder=decoderName;
    AudioSinkConfig config=lastConfig;if(config==null)return;
    Format pcm16=config.format.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build();
    AudioSinkConfig fixed=new AudioSinkConfig.Builder(pcm16).setOutputChannelMapping(config.outputChannelMapping)
      .setTimeline(config.timeline).setMediaPeriodId(config.mediaPeriodId).build();
    active.flush();
    try{active.configure(fixed);}catch(ConfigurationException e){throw new InitializationException("PCM do decodificador não é float",0,pcm16,false,e);}
    lastConfig=fixed;inputEncoding=C.ENCODING_PCM_16BIT;
    if(playing)active.play();
  }
  @Override public void playToEndOfStream()throws WriteException{AudioSink old=draining;if(old!=null)old.playToEndOfStream();active.playToEndOfStream();}
  @Override public boolean isEnded(){return draining==null&&active.isEnded();}
  @Override public boolean hasPendingData(){return draining!=null||active.hasPendingData();}
  @Override public void setPlaybackParameters(PlaybackParameters parameters){processed.setPlaybackParameters(parameters);faithful.setPlaybackParameters(parameters);}
  @Override public PlaybackParameters getPlaybackParameters(){return processed.getPlaybackParameters();}
  @Override public void setSkipSilenceEnabled(boolean enabled){processed.setSkipSilenceEnabled(enabled);faithful.setSkipSilenceEnabled(enabled);}
  @Override public boolean getSkipSilenceEnabled(){return processed.getSkipSilenceEnabled();}
  @Override public void setAudioAttributes(AudioAttributes attributes){processed.setAudioAttributes(attributes);faithful.setAudioAttributes(attributes);}
  @Override @Nullable public AudioAttributes getAudioAttributes(){return processed.getAudioAttributes();}
  @Override public void setAudioSessionId(int id){processed.setAudioSessionId(id);faithful.setAudioSessionId(id);}
  @Override public void setAuxEffectInfo(AuxEffectInfo info){processed.setAuxEffectInfo(info);faithful.setAuxEffectInfo(info);}
  @Override public void setPreferredDevice(@Nullable AudioDeviceInfo device){processed.setPreferredDevice(device);faithful.setPreferredDevice(device);}
  @Override public void setVirtualDeviceId(int id){processed.setVirtualDeviceId(id);faithful.setVirtualDeviceId(id);}
  @Override public void setOutputStreamOffsetUs(long offsetUs){processed.setOutputStreamOffsetUs(offsetUs);faithful.setOutputStreamOffsetUs(offsetUs);}
  @Override public long getAudioTrackBufferSizeUs(){return active.getAudioTrackBufferSizeUs();}
  @Override public void enableTunnelingV21(){processed.enableTunnelingV21();faithful.enableTunnelingV21();}
  @Override public void disableTunneling(){processed.disableTunneling();faithful.disableTunneling();}
  @Override public void setOffloadMode(int mode){if(Build.VERSION.SDK_INT>=29){processed.setOffloadMode(mode);faithful.setOffloadMode(mode);}}
  @Override public void setOffloadDelayPadding(int delayInFrames,int paddingInFrames){if(Build.VERSION.SDK_INT>=29)active.setOffloadDelayPadding(delayInFrames,paddingInFrames);}
  @Override public void setAudioOutputProvider(AudioOutputProvider provider){processed.setAudioOutputProvider(provider);faithful.setAudioOutputProvider(provider);}
  @Override public void setVolume(float volume){processed.setVolume(volume);faithful.setVolume(volume);}
  @Override public void pause(){playing=false;active.pause();AudioSink old=draining;if(old!=null)old.pause();}
  @Override public void flush(){AudioSink old=draining;draining=null;if(old!=null)old.flush();active.flush();}
  @Override public void reset(){AudioSink old=draining;draining=null;if(old!=null)old.reset();processed.reset();faithful.reset();}
  @Override public void release(){processed.release();faithful.release();}
}
