package com.interbus.ondaplayer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class AudioLabStage4CoreTest {
  static void check(boolean condition,String why){if(!condition)throw new AssertionError(why);}
  static DspConfig config(double reverb,double cross){return DspConfig.graphic(true,16,null,0,0,false).withEffects(reverb,cross);}
  static void warm(RoomEffects fx,int rate){for(int i=0;i<rate;i++)fx.process(0,0,true);}
  public static void main(String[] args){
    for(int rate:new int[]{8000,44100,48000,96000,192000}){
      RoomEffects fx=new RoomEffects(rate);fx.target(config(0,0));
      fx.process(.123,-.456,true);check(fx.left==.123&&fx.right==-.456,"dry identity");
      fx.target(config(.5,0));warm(fx,rate);double early=0,late=0,difference=0;
      for(int i=0;i<rate*3;i++){fx.process(i==0?.5:0,0,true);check(Double.isFinite(fx.left)&&Double.isFinite(fx.right),"finite room");
        if(i>rate*.05&&i<rate*.3)early+=fx.left*fx.left;
        if(i>rate*2)late+=fx.left*fx.left;difference+=Math.abs(fx.left-fx.right);
      }
      check(early>1e-6,"audible impulse tail");check(late<early*.001,"decaying feedback");check(difference>0,"room channels independent");
      fx.reset();fx.process(0,0,true);check(fx.left==0&&fx.right==0,"seek clears tail");
      fx=new RoomEffects(rate);fx.target(config(0,.6));warm(fx,rate);for(int i=0;i<rate;i++)fx.process(.5,.5,true);
      check(Math.abs(fx.left-.5)<1e-9&&Math.abs(fx.right-.5)<1e-9,"mono DC unchanged");
      double left=0,right=0;for(int i=0;i<rate;i++){double x=.1*Math.sin(2*Math.PI*100*i/rate);fx.process(x,0,true);if(i>rate/2){left+=fx.left*fx.left;right+=fx.right*fx.right;}}
      check(right>left*.1&&right<left,"opposite low channel is actually fed");
      fx.reset();fx.target(config(0,.6));for(int i=0;i<rate;i++){fx.process(.25,.25,false);check(fx.left==.25&&fx.right==.25,"mono bypass crossfeed");}
      fx.target(config(.5,.6).withEnabled(false));warm(fx,rate);fx.process(.123,-.456,true);check(fx.left==.123&&fx.right==-.456,"disabled exact dry");
    }
    DspConfig value=config(.3,.4);check(value.withEnabled(false).reverb==.3,"A/B enabled copy preserves FX");check(config(9,-9).reverb==.5&&config(9,-9).crossfeed==0,"bounded FX");
    SpectrumTap tap=new SpectrumTap();tap.reset(48000);
    ByteBuffer pcm=ByteBuffer.allocate(20000).order(ByteOrder.nativeOrder());for(int i=0;i<5000;i++){pcm.putShort((short)i);pcm.putShort((short)-i);}pcm.flip();
    tap.capture(pcm,2);check(tap.latest()==null,"disabled tap does no work");tap.lease(true);tap.capture(pcm,2);
    SpectrumTap.Window window=tap.latest();check(window!=null&&window.rate==48000&&window.frame==5000,"capture metadata");
    check(pcm.position()==0,"tap leaves PCM cursor");for(int i=0;i<SpectrumTap.SIZE;i++){check(window.samples[2*i]==5000-SpectrumTap.SIZE+i,"wrapped latest L");check(window.samples[2*i+1]==-window.samples[2*i],"anti phase kept");}
    tap.lease(false);check(tap.latest()==null,"lease cancelled");tap.reset(8000);tap.lease(true);check(tap.latest()==null,"seek cannot show stale FFT");
    System.out.println("Stage4 passed: room/crossfeed at five rates; tail, reset, dry, mono, PCM ring");
  }
}
