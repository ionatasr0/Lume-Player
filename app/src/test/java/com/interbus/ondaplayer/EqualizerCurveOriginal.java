package com.interbus.ondaplayer;

/** The same ten frequency centres and gain limits as the interface. */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class EqualizerCurveOriginal {
  static final int[] FREQUENCIES={31,63,125,250,500,1000,2000,4000,8000,16000};
  static float clean(double value){return Double.isNaN(value)||Double.isInfinite(value)?0:(float)Math.max(-12,Math.min(12,value));}
  static float headroom(float[] gains){float peak=0;for(float gain:gains)peak=Math.max(peak,clean(gain));return -peak;}
  static float cutoff(int band){return band==9?24000f:(float)Math.sqrt((double)FREQUENCIES[band]*FREQUENCIES[band+1]);}
  static float at(float[] gains,float frequency){
    if(frequency<=FREQUENCIES[0])return gains[0];
    for(int i=1;i<FREQUENCIES.length;i++)if(frequency<=FREQUENCIES[i]){
      double ratio=Math.log(frequency/FREQUENCIES[i-1])/Math.log((double)FREQUENCIES[i]/FREQUENCIES[i-1]);
      return (float)(gains[i-1]+(gains[i]-gains[i-1])*ratio);
    }
    return gains[9];
  }
  static float linear(float db){return (float)Math.pow(10,db/20.0);}
}
