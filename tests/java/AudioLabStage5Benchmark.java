package com.interbus.ondaplayer;

/** Optional host microbenchmark, never an Android performance guarantee or a timing-based CI test. */
public final class AudioLabStage5Benchmark {
  private static volatile double sink;
  private static long us(long[] values,double percentile){java.util.Arrays.sort(values);return values[(int)Math.ceil((values.length-1)*percentile)]/1000;}
  public static void main(String[] args){
    int rate=48000,frames=1024;double[] source=new double[frames];for(int i=0;i<frames;i++)source[i]=.3*Math.sin(i*.173)+.2*Math.cos(i*.037);
    System.out.println("HOST_ONLY Java="+System.getProperty("java.version")+" rate="+rate+" stereo block="+frames+" budget_us="+frames*1000000L/rate);
    for(int count:new int[]{10,16,31,64}){
      double[] gains=new double[count];for(int i=0;i<count;i++)gains[i]=i%2==0?3:-3;
      DspConfig config=DspConfig.graphic(true,count,gains,3,12,count==64).withEffects(.5,.6);
      long[] designs=new long[100];BiquadCascade bank=null;
      for(int trial=0;trial<120;trial++){long start=System.nanoTime();bank=new BiquadCascade(config,trial,rate,2);if(trial>=20)designs[trial-20]=System.nanoTime()-start;sink+=bank.headroomDb;}
      long[] reused=new long[500];BiquadCascade previous=bank;
      for(int trial=0;trial<800;trial++){DspConfig value=config.withEffects((trial%50)/100.0,.6);long start=System.nanoTime();previous=new BiquadCascade(value,trial,rate,2,previous);if(trial>=300)reused[trial-300]=System.nanoTime()-start;sink+=previous.headroomDb;}
      RoomEffects fx=new RoomEffects(rate);fx.target(config);SamplePeakLimiter limiter=new SamplePeakLimiter();limiter.prepare(rate);
      long[] blocks=new long[500];
      for(int block=0;block<800;block++){
        long start=System.nanoTime();double checksum=0;
        for(int i=0;i<frames;i++){fx.process(bank.process(source[i],0),bank.process(-source[i]*.7,1),true);double gain=limiter.gainFor(Math.max(Math.abs(fx.left),Math.abs(fx.right)));checksum+=fx.left*gain+fx.right*gain;}
        if(block>=300)blocks[block-300]=System.nanoTime()-start;sink=checksum;
      }
      System.out.println("bands="+count+" design_p99_us="+us(designs,.99)+" reused_design_p99_us="+us(reused,.99)+" DSP_EQ_FX_limiter_p50_us="+us(blocks,.5)+" p95_us="+us(blocks,.95)+" p99_us="+us(blocks,.99));
    }
  }
}
