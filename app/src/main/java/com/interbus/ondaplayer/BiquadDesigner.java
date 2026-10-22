package com.interbus.ondaplayer;

/** RBJ equations, independently implemented from W3C Audio EQ Cookbook (2021).
 * Returns normalized {b0,b1,b2,a1,a2}; calculation occurs on configuration, never per sample. */
final class BiquadDesigner {
  private BiquadDesigner(){}
  static double[] peak(int rate,double frequency,double gainDb,double q){
    double w=2*Math.PI*frequency/rate,a=Math.pow(10,gainDb/40),c=Math.cos(w),alpha=Math.sin(w)/(2*q);
    return normalized(1+alpha*a,-2*c,1-alpha*a,1+alpha/a,-2*c,1-alpha/a);
  }
  static double[] lowShelf(int rate,double frequency,double gainDb){
    double a=Math.pow(10,gainDb/40),w=2*Math.PI*frequency/rate,c=Math.cos(w);
    double alpha=Math.sin(w)/2*Math.sqrt((a+1/a)*(1/.7-1)+2),r=2*Math.sqrt(a)*alpha;
    return normalized(a*((a+1)-(a-1)*c+r),2*a*((a-1)-(a+1)*c),a*((a+1)-(a-1)*c-r),
      (a+1)+(a-1)*c+r,-2*((a-1)+(a+1)*c),(a+1)+(a-1)*c-r);
  }
  static double[] shelf(int rate,double frequency,double gain,double q,boolean high){
    double a=Math.pow(10,gain/40),w=2*Math.PI*frequency/rate,c=Math.cos(w),r=Math.sqrt(a)*Math.sin(w)/q;
    if(high)return normalized(a*((a+1)+(a-1)*c+r),-2*a*((a-1)+(a+1)*c),a*((a+1)+(a-1)*c-r),
      (a+1)-(a-1)*c+r,2*((a-1)-(a+1)*c),(a+1)-(a-1)*c-r);
    return normalized(a*((a+1)-(a-1)*c+r),2*a*((a-1)-(a+1)*c),a*((a+1)-(a-1)*c-r),
      (a+1)+(a-1)*c+r,-2*((a-1)+(a+1)*c),(a+1)+(a-1)*c-r);
  }
  private static double[] normalized(double b0,double b1,double b2,double a0,double a1,double a2){
    double[] result={b0/a0,b1/a0,b2/a0,a1/a0,a2/a0};
    for(double v:result)if(!Double.isFinite(v))throw new IllegalArgumentException("Invalid filter coefficients");
    // Jury stability conditions for z^2+a1*z+a2, allowing rounding margin only inside the unit circle.
    if(Math.abs(result[4])>=1||1+result[3]+result[4]<=0||1-result[3]+result[4]<=0)
      throw new IllegalArgumentException("Unstable filter");
    return result;
  }
}
