package com.interbus.ondaplayer;

/** Independent numerical tests, runnable with the JDK alone. No Android substitutes. */
public final class AudioLabCoreTest {
  static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  static void near(double expected,double actual,double tolerance,String message){check(Math.abs(expected-actual)<tolerance,message+": "+actual+" expected "+expected);}
  static double rms(BiquadCascade bank,int frequency,int rate){
    double energy=0;int n=rate*2;
    for(int i=0;i<n;i++){double x=.1*Math.sin(2*Math.PI*frequency*i/rate),y=bank.process(x,0);if(i>=rate)energy+=y*y;}
    return Math.sqrt(energy/rate);
  }
  public static void main(String[] args){
    double[] dirty={Double.NaN,Double.POSITIVE_INFINITY,100,-100};
    DspConfig clean=new DspConfig(true,dirty,100,"bad");dirty[2]=0;
    near(12,clean.gain(2),1e-10,"immutable bounded gains");near(6,clean.bassDb,1e-10,"bounded bass");
    double[] copy=clean.gains();copy[2]=0;near(12,clean.gain(2),1e-10,"defensive copy");
    for(int rate:new int[]{44100,48000,96000,192000}){
      BiquadCascade flat=new BiquadCascade(DspConfig.preset("flat",true),0,rate,2);
      check(flat.bands==10,"ten real configurable bands");
      for(int i=0;i<10;i++){
        double[] gains=new double[10];gains[i]=-6;
        BiquadCascade bank=new BiquadCascade(new DspConfig(true,gains,0,"custom"),i,rate,2);
        double measured=20*Math.log10(rms(bank,DspConfig.frequency(i),rate)/(.1/Math.sqrt(2)));
        near(-6,measured,.12,"independent band "+i+" at "+rate);
        check(bank.activeFilters==1,"exactly one real filter");
        bank.reset();for(int n=0;n<2000;n++){bank.process(n==0?.5:0,0);near(0,bank.process(0,1),1e-15,"no cross-channel leakage");}
      }
      double[] gains=new double[10];java.util.Arrays.fill(gains,12);
      BiquadCascade extreme=new BiquadCascade(new DspConfig(true,gains,6,"custom"),1,rate,2);
      check(extreme.headroomDb<-12&&extreme.headroomDb>-40,"headroom follows the combined curve, not a 126 dB sum");
      for(double hz:new double[]{31,63,100,1000,16000}){
        if(hz>.45*rate)continue;extreme.reset();double max=0;int settle=rate/2,total=rate;
        for(int n=0;n<total;n++){double y=extreme.process(Math.sin(2*Math.PI*hz*n/rate),0);if(n>settle)max=Math.max(max,Math.abs(y));}
        check(max<=1.005,"steady sine stays under full scale after headroom at "+hz+" Hz ("+max+")");
      }
      BiquadCascade warm=new BiquadCascade(DspConfig.preset("warm",true),1,rate,2);
      check(warm.headroomDb<-4.5&&warm.headroomDb>-6,"Graves suaves keeps about 5 dB of margin, not 12 ("+warm.headroomDb+")");
      for(int n=0;n<10000;n++)check(Double.isFinite(extreme.process(n==0?1:0,0)),"finite impulse");
    }
    BiquadCascade lowRate=new BiquadCascade(DspConfig.preset("flat",true),1,8000,1);
    check(lowRate.bands==7,"Nyquist exclusions are honest");
    BiquadCascade surround=new BiquadCascade(DspConfig.preset("warm",true),1,48000,6);
    check(surround.bands==0,"unsupported layout bypass");
    BiquadCascade bass=new BiquadCascade(new DspConfig(true,null,6,"custom"),1,48000,1);
    check(bass.activeFilters==1,"bass is an additional shelf");
    double low=rms(bass,30,48000);bass.reset();double high=rms(bass,4000,48000);
    check(20*Math.log10(low/high)>5,"shelf changes bass more than treble");
    BiquadCascade a=new BiquadCascade(DspConfig.preset("voice",true),1,48000,1),b=new BiquadCascade(DspConfig.preset("voice",true),1,48000,1);
    for(int i=0;i<10000;i++){double x=Math.sin(i*.17)*.2;near(a.process(x,0),b.process(x,0),1e-15,"deterministic continuous state");}
    System.out.println("Audio Lab core passed: 40 real-band response measurements, four rates, isolation, shelf, stability and bounds.");
  }
}
