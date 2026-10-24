package com.interbus.ondaplayer;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One PCM conversion for normalization, boost and Lab EQ. No second player, AudioTrack or capture loop. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class OndaDspAudioProcessorOriginal extends BaseAudioProcessor {
  private final OndaLoudnessOriginal loudness;
  private final AudioLabBackendOriginal backend;
  private BiquadCascade current,next;
  private int transition,transitionFrames;
  private boolean supported;
  private RoomEffects effects;
  private float lastGain=1;
  private final SamplePeakLimiter limiter=new SamplePeakLimiter();
  OndaDspAudioProcessorOriginal(OndaLoudnessOriginal loudness,AudioLabBackendOriginal backend){this.loudness=loudness;this.backend=backend;}
  @Override protected AudioFormat onConfigure(AudioFormat format)throws UnhandledAudioFormatException{
    if(format.encoding!=C.ENCODING_PCM_16BIT||format.channelCount<1||format.sampleRate<1)throw new UnhandledAudioFormatException(format);
    return format;
  }
  @Override protected void onFlush(){
    current=null;next=null;transition=0;
    supported=inputAudioFormat.channelCount<=2&&inputAudioFormat.sampleRate>=8000;
    limiter.prepare(inputAudioFormat.sampleRate);
    effects=new RoomEffects(Math.max(8000,inputAudioFormat.sampleRate));
    backend.spectrum.reset(inputAudioFormat.sampleRate);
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
    if(effects!=null&&current!=null)effects.target(next!=null&&next.config.enabled&&next.config.pro?next.config:current.config);
    double energy=0;
    for(int i=0;i<bytes;i+=2){double value=input.getShort(start+i)/32768.0;energy+=value*value;}
    float from=lastGain,target=loudness.update(energy/(frames*channels),frames/(double)inputAudioFormat.sampleRate);lastGain=target;
    ByteBuffer output=replaceOutputBuffer(bytes).order(ByteOrder.nativeOrder());
    boolean unityGain=from==1&&target==1;
    for(int frame=0;frame<frames;frame++){
      double gain=from+(target-from)*((frame+1.0)/frames);
      double mix=next!=null?Math.min(1,(transition+1.0)/transitionFrames):0;
      boolean lab=supported&&((current!=null&&current.config.enabled)||(next!=null&&next.config.enabled));
      boolean pro=lab&&((current!=null&&current.config.enabled&&current.config.pro)||(next!=null&&next.config.enabled&&next.config.pro));
      if(pro){
        double x=input.getShort()/32768.0*gain,y=channels==2?input.getShort()/32768.0*gain:x;
        double l,r;
        if(next!=null&&(!next.config.enabled||!next.config.pro)){
          // Fade the protected old branch into the legacy/bypass branch, not a stale limiter gain.
          double a=current.process(x,0),b=channels==2?current.process(y,1):a;
          effects.process(a,b,channels==2);a=effects.left;b=effects.right;
          double safety=limiter.gainFor(Math.max(Math.abs(a),Math.abs(b)));
          double u=next.process(x,0),v=channels==2?next.process(y,1):u;
          if(next.config.enabled||!unityGain){u=OndaLoudnessOriginal.softLimit((float)u);v=OndaLoudnessOriginal.softLimit((float)v);}
          l=a*safety*(1-mix)+u*mix;r=b*safety*(1-mix)+v*mix;
        }else{
          l=filtered(x,0,mix);r=channels==2?filtered(y,1,mix):l;
          effects.process(l,r,channels==2);l=effects.left;r=effects.right;
          double safety=limiter.gainFor(Math.max(Math.abs(l),Math.abs(r)));l*=safety;r*=safety;
        }
        output.putShort(pcm(l));if(channels==2)output.putShort(pcm(r));
      }else for(int channel=0;channel<channels;channel++){
        short raw=input.getShort();double value=raw/32768.0*gain;
        if(lab)value=filtered(value,channel,mix);
        if(!lab&&unityGain)output.putShort(raw);
        else output.putShort(pcm(Double.isFinite(value)?OndaLoudnessOriginal.softLimit((float)value):0));
      }
      if(next!=null&&++transition>=transitionFrames){current=next;next=null;transition=0;if(!current.config.enabled||!current.config.pro)effects.reset();backend.applied(current,supported);}
    }
    backend.processedFrames+=frames;output.flip();
    if(supported)backend.spectrum.capture(output,channels);
  }
  private double filtered(double value,int channel,double mix){
    double a=current!=null?current.process(value,channel):value;
    double b=next!=null?next.process(value,channel):a;return a+(b-a)*mix;
  }
  private static short pcm(double value){return (short)Math.max(-32768,Math.min(32767,Math.round(Double.isFinite(value)?value*32767:0)));}
  @Override protected void onReset(){current=null;next=null;lastGain=1;if(effects!=null)effects.reset();backend.spectrum.reset(0);backend.flushed();}
}
