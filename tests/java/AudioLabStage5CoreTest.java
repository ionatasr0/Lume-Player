package com.interbus.ondaplayer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class AudioLabStage5CoreTest {
  static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  static DspConfig config(double preamp){return DspConfig.parametric(true,new DspConfig.Band[]{new DspConfig.Band("peak",31,-12,10,true)},2,preamp,false);}
  public static void main(String[] args)throws Exception{
    BiquadCascade reference=new BiquadCascade(config(0),0,48000,2),changing=new BiquadCascade(config(0),0,48000,2);
    for(int i=0;i<48000;i++){
      if(i%512==0){BiquadCascade next=new BiquadCascade(config(0).withEffects(.2,.3),i,48000,2,changing);next.inheritState(changing);changing=next;}
      double x=.2*Math.sin(2*Math.PI*31*i/48000);for(int c=0;c<2;c++)check(reference.process(x*(c==0?1:-1),c)==changing.process(x*(c==0?1:-1),c),"same EQ retains exact state");
    }
    BiquadCascade amplified=new BiquadCascade(config(6),1,48000,2,changing);amplified.inheritState(changing);double ratio=Math.pow(10,6/20.0);
    for(int i=0;i<2000;i++){double x=.2*Math.sin(i*.03);for(int c=0;c<2;c++){double a=amplified.process(x,c),b=changing.process(x,c)*ratio;check(Math.abs(a-b)<1e-10,"preamp scales inherited linear state: i="+i+" c="+c+" actual="+a+" expected="+b+" margins="+amplified.headroomDb+"/"+changing.headroomDb);}}
    DspConfig[] changed={DspConfig.graphic(true,31,null,0,0,false),config(0).withEnabled(false),DspConfig.parametric(true,new DspConfig.Band[]{new DspConfig.Band("highShelf",1000,3,.7,true)},0,0,false)};
    for(DspConfig config:changed){BiquadCascade fresh=new BiquadCascade(config,1,48000,2),cached=new BiquadCascade(config,1,48000,2,changing);cached.inheritState(changing);
      for(int i=0;i<5000;i++){double x=Math.sin(i*.17)*.1;for(int c=0;c<2;c++)check(fresh.process(x,c)==cached.process(x,c),"different EQ/range must redesign and not inherit");}
    }
    SamplePeakLimiter limiter=new SamplePeakLimiter();limiter.prepare(48000);check(limiter.gainFor(8)<.2,"limiter engaged");limiter.reset();check(limiter.gainFor(.2)==1,"limiter does not carry gain across a bypass");
    final SpectrumTap tap=new SpectrumTap();tap.reset(48000);tap.lease(true);final java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();
    Thread writer=new Thread(()->{try{ByteBuffer block=ByteBuffer.allocate(2048).order(ByteOrder.nativeOrder());
      for(int k=0;k<3000;k++){block.clear();for(int i=0;i<512;i++){short v=(short)((k*512+i)%30000);block.putShort(v).putShort((short)-v);}block.flip();tap.capture(block,2);}
    }catch(Throwable failure){error.set(failure);}});writer.start();int accepted=0;
    do{SpectrumTap.Window window=tap.latest();if(window!=null){accepted++;for(int i=0;i<window.samples.length;i+=2)check(window.samples[i]+window.samples[i+1]==0,"reader cannot accept a torn stereo window");}}while(writer.isAlive());
    writer.join();if(error.get()!=null)throw new AssertionError(error.get());check(tap.latest()!=null,"writer completed a recent full window");
    System.out.println("Stage5 passed: continuous EQ state, preamp scaling, cache invalidation, limiter reset; concurrent tap accepted="+accepted);
  }
}
