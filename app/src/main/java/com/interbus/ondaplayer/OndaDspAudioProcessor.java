package com.interbus.ondaplayer;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One PCM conversion for normalization, boost and Lab EQ. No second player, AudioTrack or capture loop. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class OndaDspAudioProcessor extends BaseAudioProcessor {
  private final OndaLoudness loudness;
  private final AudioLabBackend backend;
  private BiquadCascade current,next;
  private int transition,transitionFrames;
  private boolean supported;
  private float lastGain=1;
  OndaDspAudioProcessor(OndaLoudness loudness,AudioLabBackend backend){this.loudness=loudness;this.backend=backend;}
  @Override protected AudioFormat onConfigure(AudioFormat format)throws UnhandledAudioFormatException{
    if(format.encoding!=C.ENCODING_PCM_16BIT||format.channelCount<1||format.sampleRate<1)throw new UnhandledAudioFormatException(format);
    return format;
  }
  @Override protected void onFlush(){
    current=null;next=null;transition=0;lastGain=1;
    supported=inputAudioFormat.channelCount<=2&&inputAudioFormat.sampleRate>=8000;
    transitionFrames=Math.max(1,inputAudioFormat.sampleRate/200); // 5 ms, including channel-linked gain.
    if(inputAudioFormat.sampleRate>0)backend.prepare(inputAudioFormat.sampleRate,inputAudioFormat.channelCount);
    backend.flushed();
  }
  @Override public void queueInput(ByteBuffer input){
    int bytes=input.remaining();if(bytes==0)return;
    int channels=inputAudioFormat.channelCount,frameBytes=channels*2;
    if(bytes%frameBytes!=0)throw new IllegalArgumentException("PCM buffer does not contain complete frames");
    int frames=bytes/frameBytes,start=input.position();input.order(ByteOrder.nativeOrder());
    BiquadCascade requested=backend.requested();
    if(current==null){current=requested;if(current!=null)backend.applied(current,supported);}
    else if(next==null&&requested!=current){next=requested;transition=0;}
    double energy=0;
    for(int i=0;i<bytes;i+=2){double value=input.getShort(start+i)/32768.0;energy+=value*value;}
    float from=lastGain,target=loudness.update(energy/(frames*channels),frames/(double)inputAudioFormat.sampleRate);lastGain=target;
    ByteBuffer output=replaceOutputBuffer(bytes).order(ByteOrder.nativeOrder());
    boolean unityGain=from==1&&target==1;
    for(int frame=0;frame<frames;frame++){
      double gain=from+(target-from)*((frame+1.0)/frames);
      double mix=next!=null?Math.min(1,(transition+1.0)/transitionFrames):0;
      boolean lab=supported&&((current!=null&&current.config.enabled)||(next!=null&&next.config.enabled));
      for(int channel=0;channel<channels;channel++){
        short raw=input.getShort();double value=raw/32768.0*gain;
        if(lab){
          double a=current!=null?current.process(value,channel):value;
          double b=next!=null?next.process(value,channel):a;
          value=a+(b-a)*mix;
        }
        if(!lab&&unityGain)output.putShort(raw); // Exact bypass, preserving even -32768.
        else{
          float safe=Double.isFinite(value)?OndaLoudness.softLimit((float)value):0;
          output.putShort((short)Math.max(-32768,Math.min(32767,Math.round(safe*32767f))));
        }
      }
      if(next!=null&&++transition>=transitionFrames){current=next;next=null;transition=0;backend.applied(current,supported);}
    }
    backend.processedFrames+=frames;output.flip();
  }
  @Override protected void onReset(){current=null;next=null;lastGain=1;backend.flushed();}
}
