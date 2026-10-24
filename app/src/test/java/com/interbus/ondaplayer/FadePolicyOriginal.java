package com.interbus.ondaplayer;

/**
 * Onda Labs — Fade de saída (0.200 b2: só na saída, a pedido). Nos últimos segundos da música o volume desce
 * até zero; a próxima começa no volume normal. Regras puras (testadas no JVM), curva de potência igual (seno).
 */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class FadePolicyOriginal {
  static final int MIN_MS=500,MAX_MS=12_000,DEFAULT_MS=3_000;
  private FadePolicyOriginal(){}
  static int clamp(long ms){return (int)Math.max(MIN_MS,Math.min(MAX_MS,ms));}
  /** 0..1 linear → 0..1 em curva suave. */
  static float curve(float x){float v=Math.max(0f,Math.min(1f,x));return (float)Math.sin(v*Math.PI/2);}
  /**
   * Ganho agora: 1 durante a música, descendo nos últimos `fadeMs`.
   * Sem fade em músicas curtas (menos de 2× o fade) ou de duração desconhecida, e nunca no começo da faixa.
   */
  static float gain(long position,long duration,int fadeMs){
    int ms=clamp(fadeMs);
    if(duration<=ms*2L||position<0)return 1f;
    long left=duration-position;
    return left>=ms?1f:curve(Math.max(0,left)/(float)ms);
  }
}
