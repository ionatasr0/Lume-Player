package com.interbus.ondaplayer;

import java.util.Arrays;

/** One configuration bank, designed before publication. State belongs exclusively to the audio thread. */
final class BiquadCascade {
  final DspConfig config;
  final long revision;
  final int bands,activeFilters,rate;
  final double headroomDb;
  private final double[][] coefficients;
  private final double[][] z1,z2;
  private final double scale;
  BiquadCascade(DspConfig config,long revision,int rate,int channels){
    this.config=config;this.revision=revision;this.rate=rate;
    double[][] designed=new double[DspConfig.BAND_COUNT+1][];int available=0,active=0;double cut=0;
    if(config.enabled&&channels>=1&&channels<=2&&rate>=8000){
      for(int i=0;i<DspConfig.BAND_COUNT;i++){
        if(DspConfig.frequency(i)>.45*rate)continue;
        available++;double gain=config.gain(i);cut+=Math.max(0,gain);
        if(gain!=0)designed[active++]=BiquadDesigner.peak(rate,DspConfig.frequency(i),gain,1.4);
      }
      if(config.bassDb>0){designed[active++]=BiquadDesigner.lowShelf(rate,Math.min(100,.2*rate),config.bassDb);cut+=config.bassDb;}
    }
    coefficients=Arrays.copyOf(designed,active);
    // Headroom follows the combined curve, not the sum of boosts: overlapping sections rarely add up
    // in full, and a sum cut Graves suaves by 12 dB for a 4.6 dB peak (and all-+12 by 126 dB).
    double peak=cut>0?peakGainDb(coefficients,rate):0;
    double margin=peak>0?peak+HEADROOM_MARGIN_DB:0;
    bands=available;activeFilters=active;headroomDb=-margin;scale=Math.pow(10,-margin/20);
    z1=new double[Math.max(1,Math.min(2,channels))][active];z2=new double[z1.length][active];
  }
  static final double HEADROOM_MARGIN_DB=.5;
  private static final int GRID=384;
  /** Highest magnitude of the whole cascade on a log grid from 20 Hz to the band limit. Configuration time only. */
  static double peakGainDb(double[][] sections,int rate){
    if(sections.length==0)return 0;
    double top=Math.min(20000,.45*rate),max=1;
    for(int k=0;k<GRID;k++){
      double w=2*Math.PI*20*Math.pow(top/20,k/(GRID-1.0))/rate;
      double c1=Math.cos(w),s1=-Math.sin(w),c2=Math.cos(2*w),s2=-Math.sin(2*w),mag=1;
      for(double[] b:sections){
        double nr=b[0]+b[1]*c1+b[2]*c2,ni=b[1]*s1+b[2]*s2,dr=1+b[3]*c1+b[4]*c2,di=b[3]*s1+b[4]*s2;
        mag*=Math.sqrt((nr*nr+ni*ni)/(dr*dr+di*di));
      }
      if(mag>max)max=mag;
    }
    return Math.max(0,20*Math.log10(max));
  }
  double process(double input,int channel){
    double v=input*scale;
    for(int i=0;i<coefficients.length;i++){
      double[] b=coefficients[i];double y=b[0]*v+z1[channel][i];
      z1[channel][i]=b[1]*v-b[3]*y+z2[channel][i];z2[channel][i]=b[2]*v-b[4]*y;v=y;
    }
    if(!Double.isFinite(v)){reset();return 0;}
    return v;
  }
  void reset(){for(double[] v:z1)Arrays.fill(v,0);for(double[] v:z2)Arrays.fill(v,0);}
}
