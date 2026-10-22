package com.interbus.ondaplayer;

/** Immutable control snapshot. Original Onda DSP; no external engine or native dependency. */
final class DspConfig {
  static final int BAND_COUNT=10;
  private static final int[] HZ={31,63,125,250,500,1000,2000,4000,8000,16000};
  final boolean enabled;
  final double bassDb;
  final String preset;
  private final double[] gains;
  DspConfig(boolean enabled,double[] values,double bassDb,String preset){
    this.enabled=enabled;this.gains=new double[BAND_COUNT];
    for(int i=0;i<BAND_COUNT;i++)gains[i]=clean(values!=null&&i<values.length?values[i]:0,-12,12);
    this.bassDb=clean(bassDb,0,6);this.preset=knownPreset(preset)?preset:"custom";
  }
  static int frequency(int band){return HZ[band];}
  double gain(int band){return gains[band];}
  double[] gains(){return gains.clone();}
  static double clean(double value,double min,double max){return Double.isFinite(value)?Math.max(min,Math.min(max,value)):0;}
  static boolean knownPreset(String name){return "flat".equals(name)||"warm".equals(name)||"voice".equals(name);}
  static DspConfig preset(String name,boolean enabled){
    double[] v="warm".equals(name)?new double[]{4,3,2,1,0,-1,-1,0,1,1}:
      "voice".equals(name)?new double[]{-3,-2,-1,0,2,3,3,1,0,-1}:new double[BAND_COUNT];
    return new DspConfig(enabled,v,0,knownPreset(name)?name:"flat");
  }
}
