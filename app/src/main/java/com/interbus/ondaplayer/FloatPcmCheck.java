package com.interbus.ondaplayer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Operação FLAC nativo, correção do aparelho — confere se um buffer anunciado como PCM float é mesmo float.
 *
 * <p>No aparelho, com a saída em alta resolução, o som virou ruído alto e a música andou 2×: é o efeito
 * de amostras de 16 bits lidas como float (dois inteiros viram um float: metade dos quadros e valores
 * absurdos). Float de verdade vindo de um decodificador fica em [-1, 1] com folga, sem NaN e sem valores
 * minúsculos não nulos; 16 bits lidos como float dão NaN/infinito (amostras negativas), valores enormes
 * ou subnormais (amostras pequenas). Regra pura, sem Android; não move a posição do buffer.
 */
final class FloatPcmCheck {
  private FloatPcmCheck(){}
  static final int UNKNOWN=0,VALID=1,INVALID=2;
  /** Amostras não nulas necessárias para decidir, e o máximo lido por chamada. */
  static final int MIN_DECIDE=256,ENOUGH=2048,MAX_READ=8192;

  /** Acumulado entre buffers até decidir (silêncio no começo da faixa não decide nada). */
  static final class State {
    int nonZero,suspicious;
    int verdict=UNKNOWN;
  }

  static boolean suspicious(float x){
    if(Float.isNaN(x)||Float.isInfinite(x))return true;
    float a=Math.abs(x);
    return a>4f||(a!=0f&&a<1e-20f);
  }

  /** Lê até MAX_READ floats (ordem nativa) a partir da posição atual, sem alterá-la, e atualiza o estado. */
  static int inspect(ByteBuffer buffer,State state){
    if(state.verdict!=UNKNOWN)return state.verdict;
    ByteBuffer view=buffer.duplicate().order(ByteOrder.nativeOrder());
    int count=Math.min(view.remaining()/4,MAX_READ),at=view.position();
    for(int i=0;i<count;i++){
      float x=view.getFloat(at+i*4);
      if(x==0f)continue;
      state.nonZero++;if(suspicious(x))state.suspicious++;
    }
    if(state.nonZero>=MIN_DECIDE&&state.suspicious*10>state.nonZero)state.verdict=INVALID;
    else if(state.nonZero>=ENOUGH)state.verdict=state.suspicious*100<=state.nonZero?VALID:INVALID;
    return state.verdict;
  }
}
