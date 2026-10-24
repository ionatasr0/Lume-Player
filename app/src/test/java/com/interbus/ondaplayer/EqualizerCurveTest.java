package com.interbus.ondaplayer;

public final class EqualizerCurveTest {
  static void near(double actual,double expected){if(Math.abs(actual-expected)>.001)throw new AssertionError(actual+" != "+expected);}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args){
    if(EqualizerCurve.FREQUENCIES.length!=10)throw new AssertionError();
    near(EqualizerCurve.clean(Double.NaN),0);near(EqualizerCurve.clean(Double.POSITIVE_INFINITY),0);
    near(EqualizerCurve.clean(20),12);near(EqualizerCurve.clean(-99),-12);near(EqualizerCurve.clean(2.5),2.5);
    float[] values={-3,-2,-1,0,2,6,3,1,0,-1};near(EqualizerCurve.headroom(values),-6);
    near(EqualizerCurve.linear(-6),Math.pow(10,-6/20.0));near(EqualizerCurve.linear(0),1);
    for(int i=0;i<9;i++){
      double f=Math.sqrt((double)EqualizerCurve.FREQUENCIES[i]*EqualizerCurve.FREQUENCIES[i+1]);
      near(EqualizerCurve.cutoff(i),f);near(EqualizerCurve.at(values,(float)f),(values[i]+values[i+1])/2.0);
      near(EqualizerCurve.at(values,EqualizerCurve.FREQUENCIES[i]),values[i]);
    }
    near(EqualizerCurve.at(values,10),-3);near(EqualizerCurve.at(values,24000),-1);
    near(EqualizerCurve.cutoff(9),24000);near(EqualizerCurve.headroom(new float[10]),0);
    System.out.println("Native equalizer curve checks passed");
  }
}
