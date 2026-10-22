package com.interbus.ondaplayer;

/** Zero-lookahead, stereo-linked sample-peak limiter. No claim of intersample/true-peak protection. */
final class SamplePeakLimiter {
  static final double CEILING=Math.pow(10,-.5/20);
  private double gain=1,release;
  void prepare(int rate){release=1-Math.exp(-1/(Math.max(1,rate)*.080));reset();}
  void reset(){gain=1;}
  double gainFor(double peak){
    if(!Double.isFinite(peak)){gain=0;return 0;}
    double target=peak>CEILING?CEILING/peak:1;
    gain=Math.min(target,gain+(1-gain)*release);return gain;
  }
}
