package com.interbus.ondaplayer;

/**
 * 0.200 (Onda Labs) — Fade in e fade out: a música entra subindo o volume e sai descendo antes de acabar.
 * Regras puras (testadas no JVM). Curva de potência igual (seno), que soa natural nas transições.
 */
final class FadePolicy {
  static final int MIN_MS=500,MAX_MS=12_000,DEFAULT_MS=3_000;
  private FadePolicy(){}
  static int clamp(long ms){return (int)Math.max(MIN_MS,Math.min(MAX_MS,ms));}
  /** 0..1 linear → 0..1 em curva suave. */
  static float curve(float x){float v=Math.max(0f,Math.min(1f,x));return (float)Math.sin(v*Math.PI/2);}
  /**
   * Ganho do fade agora.
   * @param sinceStart ms desde que a música começou a tocar (ou voltou da pausa)
   * @param position posição na faixa (ms); duration duração (ms, 0 = desconhecida)
   */
  static float gain(long sinceStart,long position,long duration,int fadeMs){
    int ms=clamp(fadeMs);
    float in=sinceStart<0?1f:curve(sinceStart/(float)ms);
    float out=1f;
    // Fade out só quando a música é bem maior que o fade (vinhetas curtas não somem).
    if(duration>ms*2L&&position>=0){long left=duration-position;if(left<ms)out=curve(Math.max(0,left)/(float)ms);}
    return Math.max(0f,Math.min(1f,in*out));
  }
}
