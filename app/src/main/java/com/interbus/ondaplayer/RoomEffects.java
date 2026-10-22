package com.interbus.ondaplayer;

/** Original bounded Schroeder room + stereo crossfeed. No native effects, allocation or locks per frame. */
final class RoomEffects {
  private final Comb[][] comb=new Comb[2][4];
  private final Allpass[][] diffuse=new Allpass[2][2];
  private final double smoothing,crossPole;
  private double wet,cross,targetWet,targetCross,lowL,lowR;
  double left,right;
  RoomEffects(int rate){
    smoothing=1-Math.exp(-1/(.020*rate));crossPole=1-Math.exp(-2*Math.PI*700/rate);
    double[] ms={29.7,37.1,41.1,43.7};
    for(int c=0;c<2;c++){
      for(int k=0;k<4;k++){
        int n=Math.max(1,(int)Math.round((ms[k]+c*1.3)*rate/1000));
        comb[c][k]=new Comb(n,Math.pow(.001,n/(rate*.8))); // Nominal 0.8 s RT60 before damping.
      }
      diffuse[c][0]=new Allpass(Math.max(1,(int)(rate*(.005+c*.0003))));
      diffuse[c][1]=new Allpass(Math.max(1,(int)(rate*(.0017+c*.0002))));
    }
  }
  void target(DspConfig config){targetWet=config.enabled&&config.pro?config.reverb:0;targetCross=config.enabled&&config.pro?config.crossfeed:0;}
  void process(double l,double r,boolean stereo){
    wet+=(targetWet-wet)*smoothing;cross+=(targetCross-cross)*smoothing;
    // Feed both rooms continuously while wet fades out, then clear once. Dry path stays exact at zero.
    if(wet>1e-8||targetWet>0){
      double wl=room(l,0),wr=room(stereo?r:l,1);
      l=l*(1-wet)+wl*wet;r=r*(1-wet)+wr*wet;
    }else if(wet!=0){wet=0;clearRoom();}
    if(stereo&&(cross>1e-8||targetCross>0)){
      lowL+=(l-lowL)*crossPole;lowR+=(r-lowR)*crossPole;
      // Normalized low-pass opposite-channel feed: mono DC unity; never marketed as HRTF.
      left=(l+cross*lowR)/(1+cross);right=(r+cross*lowL)/(1+cross);
    }else{left=l;right=stereo?r:l;lowL=lowR=0;cross=targetCross==0?0:cross;}
  }
  private double room(double input,int channel){
    double out=0;for(Comb c:comb[channel])out+=c.process(input)*.25;
    for(Allpass a:diffuse[channel])out=a.process(out);return out;
  }
  private void clearRoom(){for(Comb[] row:comb)for(Comb c:row)c.reset();for(Allpass[] row:diffuse)for(Allpass a:row)a.reset();}
  void reset(){clearRoom();wet=cross=lowL=lowR=left=right=0;}
  private static final class Comb {
    final double[] buffer;final double feedback;int index;double low;
    Comb(int n,double feedback){buffer=new double[n];this.feedback=feedback;}
    double process(double x){double y=buffer[index];low=.65*y+.35*low;buffer[index]=x+feedback*low;if(++index==buffer.length)index=0;return y;}
    void reset(){java.util.Arrays.fill(buffer,0);index=0;low=0;}
  }
  private static final class Allpass {
    final double[] buffer;int index;
    Allpass(int n){buffer=new double[n];}
    double process(double x){double delayed=buffer[index],y=delayed-.5*x;buffer[index]=x+.5*y;if(++index==buffer.length)index=0;return y;}
    void reset(){java.util.Arrays.fill(buffer,0);index=0;}
  }
}
