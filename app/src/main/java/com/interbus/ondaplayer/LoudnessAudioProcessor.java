package com.interbus.ondaplayer;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Aplica o ganho da normalização no PCM, antes do AudioTrack (o EQ da sessão vem depois).
 * Cada bloco: mede a energia, pede o ganho a OndaLoudness e faz uma rampa do ganho anterior ao novo
 * (sem "degraus" audíveis), com limitador suave. 16 bits e float.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class LoudnessAudioProcessor extends BaseAudioProcessor {
  private final OndaLoudness loudness;
  private float lastGain=1f;
  LoudnessAudioProcessor(OndaLoudness loudness){this.loudness=loudness;}

  @Override protected AudioFormat onConfigure(AudioFormat input)throws UnhandledAudioFormatException{
    if(input.encoding!=C.ENCODING_PCM_16BIT&&input.encoding!=C.ENCODING_PCM_FLOAT)throw new UnhandledAudioFormatException(input);
    return input;
  }
  @Override public void queueInput(ByteBuffer input){
    int remaining=input.remaining();if(remaining==0)return;
    boolean floats=inputAudioFormat.encoding==C.ENCODING_PCM_FLOAT;int bytes=floats?4:2,channels=Math.max(1,inputAudioFormat.channelCount);
    int samples=remaining/bytes,frames=samples/channels;
    ByteBuffer in=input.order(ByteOrder.nativeOrder());int start=in.position();
    double sum=0;
    for(int i=0;i<samples;i++){float v=floats?in.getFloat(start+i*4):in.getShort(start+i*2)/32768f;sum+=v*v;}
    double seconds=frames/(double)Math.max(1,inputAudioFormat.sampleRate);
    float target=loudness.update(samples>0?sum/samples:0,seconds),from=lastGain;lastGain=target;
    ByteBuffer out=replaceOutputBuffer(remaining);
    boolean passthrough=from==1f&&target==1f;
    for(int f=0;f<frames;f++){
      float gain=from+(target-from)*((f+1f)/frames);
      for(int c=0;c<channels;c++){
        int i=f*channels+c;
        if(floats){float v=in.getFloat(start+i*4);out.putFloat(passthrough?v:OndaLoudness.softLimit(v*gain));}
        else{short s=in.getShort(start+i*2);if(passthrough)out.putShort(s);else{float v=OndaLoudness.softLimit(s/32768f*gain);out.putShort((short)Math.max(-32768,Math.min(32767,Math.round(v*32767f))));}}
      }
    }
    // Sobra de bytes que não forma um quadro inteiro (não deveria ocorrer): copia sem mexer.
    for(int i=frames*channels*bytes;i<remaining;i++)out.put(in.get(start+i));
    in.position(start+remaining);out.flip();
  }
  @Override protected void onReset(){lastGain=1f;}
}
