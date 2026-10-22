package com.interbus.ondaplayer;

/** Independent signal expectations and a reproducible host benchmark; not Android homologation. */
public final class AudioLabProCoreTest {
  static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  static void near(double a,double b,double tolerance,String m){check(Math.abs(a-b)<tolerance,m+": "+a+" / "+b);}
  static double measure(BiquadCascade bank,double hz,int rate){
    double sum=0;for(int i=0;i<rate*2;i++){double y=bank.process(.1*Math.sin(2*Math.PI*hz*i/rate),0);if(i>=rate)sum+=y*y;}
    return 20*Math.log10(Math.sqrt(sum/rate)/(.1/Math.sqrt(2)));
  }
  public static void main(String[] args){
    int measured=0;
    for(int rate:new int[]{44100,48000,96000,192000})for(int count:new int[]{16,31,64}){
      int available=0;
      for(int i=0;i<count;i++){
        double hz=DspConfig.graphicFrequency(count,i);if(hz>rate*.45)continue;available++;
        double[] gains=new double[count];gains[i]=-6;
        BiquadCascade bank=new BiquadCascade(DspConfig.graphic(true,count,gains,0,0,count==64),1,rate,2);
        check(bank.activeFilters==1,"one real nonzero section");
        near(-6,measure(bank,hz,rate),.14,"actual band "+i+" / "+count+" / "+rate);measured++;
      }
      BiquadCascade neutral=new BiquadCascade(DspConfig.graphic(true,count,null,0,0,count==64),1,rate,2);
      check(neutral.bands==available,"honest valid section count");
    }
    for(double q:new double[]{.2,1,10}){
      DspConfig.Band band=new DspConfig.Band("peak",1000,-6,q,true);
      BiquadCascade bank=new BiquadCascade(DspConfig.parametric(true,new DspConfig.Band[]{band},0,0,false),1,48000,1);
      near(-6,measure(bank,1000,48000),.03,"parametric centre gain and Q");
    }
    double[] broad=BiquadDesigner.peak(48000,1000,-6,.2),narrow=BiquadDesigner.peak(48000,1000,-6,10);
    check(BiquadCascade.responseDb(new double[][]{broad},48000,2000)<BiquadCascade.responseDb(new double[][]{narrow},48000,2000)-2,"Q changes filter width");
    for(boolean high:new boolean[]{false,true}){
      double[] shelf=BiquadDesigner.shelf(48000,1000,6,.7,high);
      near(6,BiquadCascade.responseDb(new double[][]{shelf},48000,high?24000:0),.0001,"shelf gain at endpoint");
    }
    for(double preamp:new double[]{-12,6}){
      BiquadCascade bank=new BiquadCascade(DspConfig.graphic(true,16,null,0,preamp,false),1,48000,1);
      near(preamp,measure(bank,1000,48000),.005,"preamp gain");
    }
    try{DspConfig.graphic(true,64,null,0,0,false);throw new AssertionError("64 accepted without opt-in");}catch(IllegalArgumentException expected){}
    DspConfig.Band[] list=new DspConfig.Band[64];for(int i=0;i<64;i++)list[i]=new DspConfig.Band("peak",20+i*300,12,10,true);
    DspConfig config=DspConfig.parametric(true,list,6,12,true);list[0]=null;check(config.band(0)!=null,"immutable filter list");
    BiquadCascade stress=new BiquadCascade(config,1,192000,2);for(int i=0;i<100000;i++){double x=i%10000==0?1:0;check(Double.isFinite(stress.process(x,0)),"finite stress");check(Double.isFinite(stress.process(-x,1)),"finite stress right");}
    SamplePeakLimiter limiter=new SamplePeakLimiter();limiter.prepare(48000);
    for(int i=0;i<100000;i++){double peak=i%701==0?8:i%77==0?1.5:.1,gain=limiter.gainFor(peak);check(peak*gain<=SamplePeakLimiter.CEILING+1e-12,"sample peak ceiling including attack/release");}
    System.out.println("Audio Lab Pro passed: "+measured+" independently measured graphic responses, PEQ/Q/shelves/preamp, 64-filter stress and limiter.");
    if(args.length>0&&"benchmark".equals(args[0]))benchmark();
  }
  static void benchmark(){
    int rate=48000,frames=1024;
    for(int count:new int[]{10,16,31,64}){
      double[] gains=new double[count];java.util.Arrays.fill(gains,-3);
      BiquadCascade bank=new BiquadCascade(DspConfig.graphic(true,count,gains,0,0,count==64),1,rate,2);
      long[] times=new long[300];double sink=0;
      for(int block=0;block<600;block++){
        long start=System.nanoTime();for(int i=0;i<frames;i++){double x=Math.sin((block*frames+i)*.17)*.2;sink+=bank.process(x,0)+bank.process(-x*.5,1);}
        if(block>=300)times[block-300]=System.nanoTime()-start;
      }
      java.util.Arrays.sort(times);
      System.out.println("HOST_BENCHMARK bands="+count+" stereo="+rate+" block="+frames+" p50_us="+times[150]/1000+" p99_us="+times[296]/1000+" audio_us="+frames*1000000L/rate+" checksum="+sink);
    }
  }
}
