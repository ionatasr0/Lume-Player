package com.interbus.ondaplayer;

import java.util.Arrays;

/** One configuration bank, designed before publication. State belongs exclusively to the audio thread. */
final class BiquadCascade {
  final DspConfig config;
  final long revision;
  final int bands,activeFilters,rate,channels;
  final double headroomDb;
  private final double[][] coefficients;
  private final double[][] z1,z2;
  private final double scale;
  BiquadCascade(DspConfig config,long revision,int rate,int channels){this(config,revision,rate,channels,null);}
  BiquadCascade(DspConfig config,long revision,int rate,int channels,BiquadCascade previous){
    this.config=config;this.revision=revision;this.rate=rate;this.channels=channels;
    // FX/preamp edits do not change the transfer function. Reuse only immutable design data;
    // mutable filter state remains bank-local and is handed over on the audio thread.
    if(previous!=null&&previous.sameEq(config,rate,channels)){
      coefficients=previous.coefficients;bands=previous.bands;activeFilters=previous.activeFilters;headroomDb=previous.headroomDb;
      scale=Math.pow(10,((config.enabled?config.preampDb:0)+headroomDb)/20);
      z1=new double[previous.z1.length][activeFilters];z2=new double[z1.length][activeFilters];return;
    }
    double[][] designed=new double[config.size()+1][];int available=0,active=0;double cut=0;
    if(config.enabled&&channels>=1&&channels<=2&&rate>=8000){
      for(int i=0;i<config.size();i++){
        DspConfig.Band band=config.band(i);
        if(band.frequency>.45*rate)continue;
        available++;double gain=band.gain;if(!band.enabled)continue;cut+=Math.max(0,gain);
        if(gain!=0)designed[active++]="peak".equals(band.type)?BiquadDesigner.peak(rate,band.frequency,gain,band.q):
          BiquadDesigner.shelf(rate,band.frequency,gain,band.q,"highShelf".equals(band.type));
      }
      if(config.bassDb>0){designed[active++]=BiquadDesigner.lowShelf(rate,Math.min(100,.2*rate),config.bassDb);cut+=config.bassDb;}
    }
    coefficients=Arrays.copyOf(designed,active);
    // Headroom follows the combined curve, not the sum of boosts: overlapping sections rarely add up
    // in full, and a sum cut Graves suaves by 12 dB for a 4.6 dB peak (and all-+12 by 126 dB).
    boolean estimate=cut>0||config.pro&&active>0;
    double peak=estimate?peakGainDb(coefficients,rate):0;
    if(estimate)for(int i=0;i<config.size();i++)if(config.band(i).frequency<rate*.5)
      peak=Math.max(peak,responseDb(coefficients,rate,config.band(i).frequency));
    double margin=peak>1e-5?peak+HEADROOM_MARGIN_DB:0; // Ignore numerical noise around unity.
    bands=available;activeFilters=active;headroomDb=-margin;scale=Math.pow(10,((config.enabled?config.preampDb:0)-margin)/20);
    z1=new double[Math.max(1,Math.min(2,channels))][active];z2=new double[z1.length][active];
  }
  private boolean sameEq(DspConfig other,int rate,int channels){
    if(this.rate!=rate||this.channels!=channels||config.enabled!=other.enabled||config.pro!=other.pro||config.bassDb!=other.bassDb||config.size()!=other.size())return false;
    for(int i=0;i<config.size();i++){DspConfig.Band a=config.band(i),b=other.band(i);
      if(a.enabled!=b.enabled||!a.type.equals(b.type)||a.frequency!=b.frequency||a.gain!=b.gain||a.q!=b.q)return false;
    }return true;
  }
  /** Audio thread only, before this bank receives its first sample. No sharing of mutable state. */
  void inheritState(BiquadCascade previous){
    if(previous==null||coefficients!=previous.coefficients||z1.length!=previous.z1.length)return;
    double ratio=scale/previous.scale;
    for(int c=0;c<z1.length;c++)for(int i=0;i<coefficients.length;i++){z1[c][i]=previous.z1[c][i]*ratio;z2[c][i]=previous.z2[c][i]*ratio;}
  }
  static final double HEADROOM_MARGIN_DB=.5;
  private static final int GRID=1536;
  /** Full-band response estimate, including DC, Nyquist and narrow-filter centres. Not a transient bound. */
  static double peakGainDb(double[][] sections,int rate){
    if(sections.length==0)return 0;
    double top=.499999*rate,max=Math.max(0,Math.max(responseDb(sections,rate,0),responseDb(sections,rate,rate*.5)));
    for(int k=0;k<GRID;k++)max=Math.max(max,responseDb(sections,rate,20*Math.pow(top/20,k/(GRID-1.0))));
    return max;
  }
  static double responseDb(double[][] sections,int rate,double frequency){
    double w=2*Math.PI*frequency/rate,c1=Math.cos(w),s1=-Math.sin(w),c2=Math.cos(2*w),s2=-Math.sin(2*w),db=0;
    for(double[] b:sections){
      double nr=b[0]+b[1]*c1+b[2]*c2,ni=b[1]*s1+b[2]*s2,dr=1+b[3]*c1+b[4]*c2,di=b[3]*s1+b[4]*s2;
      db+=10*Math.log10(Math.max(1e-300,nr*nr+ni*ni)/Math.max(1e-300,dr*dr+di*di));
    }
    return db;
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
