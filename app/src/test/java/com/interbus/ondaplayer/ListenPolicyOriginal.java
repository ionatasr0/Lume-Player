package com.interbus.ondaplayer;

/**
 * Regras da Sua Onda, sem tipos do Android (testáveis na JVM).
 *
 * Tempo ouvido: só conta o avanço real da posição enquanto o player estava tocando na amostra
 * anterior. Pausa, parada, falha, app aberto sem música, buffering e saltos (seek) não somam.
 *
 * Reprodução válida (critério escolhido pelo usuário): ouvir pelo menos METADE da música,
 * uma vez por vez que a faixa toca. Apertar play de novo na mesma execução não conta outra vez.
 * Uma nova execução começa ao carregar a faixa, ao repetir (repetir uma) ou ao voltar ao início.
 * Se a duração for desconhecida, vale 4 minutos ouvidos.
 */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class ListenPolicyOriginal {
  private ListenPolicyOriginal(){}
  /** Maior avanço aceito entre duas amostras (o ticker roda a cada 0,5 s). Acima disso é salto. */
  static final long MAX_STEP_MS=3000;
  static final long UNKNOWN_DURATION_THRESHOLD_MS=240_000;
  static final long FLUSH_EVERY_MS=15_000;

  static long heardDelta(boolean wasPlaying,long previousPosition,long position){
    if(!wasPlaying)return 0;
    long delta=position-previousPosition;
    return delta>0&&delta<=MAX_STEP_MS?delta:0;
  }
  static boolean validPlay(long heardMs,long durationMs){
    if(heardMs<=0)return false;
    if(durationMs<=0)return heardMs>=UNKNOWN_DURATION_THRESHOLD_MS;
    return heardMs*2>=durationMs;
  }
  static boolean shouldFlush(long pendingMs){return pendingMs>=FLUSH_EVERY_MS;}
  /** Data local no formato aaaammdd. */
  static int dayKey(int year,int month1to12,int day){return year*10000+month1to12*100+day;}
}
