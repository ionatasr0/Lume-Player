package com.interbus.ondaplayer;

import java.util.*;

/**
 * 0.14.2.1 — regras puras dos controles extras (Aleatório pela notificação e Temporizador).
 * Sem Android: testadas no JVM (tests/java/PlayerModesPolicyTest.java).
 */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class PlayerModesPolicyOriginal {
  private PlayerModesPolicyOriginal(){}

  /** Aleatório ligado: a faixa atual continua tocando e fica primeiro; as outras são embaralhadas. */
  static List<String> shuffle(List<String> ids,String current,Random random){
    List<String> rest=new ArrayList<>();boolean found=false;
    for(String id:ids){if(!found&&id.equals(current)){found=true;continue;}rest.add(id);}
    Collections.shuffle(rest,random);
    if(found)rest.add(0,current);
    return rest;
  }

  /** Aleatório desligado: volta à ordem guardada; faixas que entraram depois ficam no fim, na ordem atual. */
  static List<String> restore(List<String> ids,List<String> order){
    List<String> remaining=new ArrayList<>(ids),result=new ArrayList<>();
    for(String id:order){int at=remaining.indexOf(id);if(at>=0)result.add(remaining.remove(at));}
    result.addAll(remaining);
    return result;
  }

  /** Temporizador: o volume desce suavemente nos últimos 12 s antes de pausar. */
  static final long FADE_MS=12000;
  static final long MAX_MINUTES=720;
  static boolean validMinutes(long minutes){return minutes>=1&&minutes<=MAX_MINUTES;}
  static long deadline(long now,long minutes){return validMinutes(minutes)?now+minutes*60000L:0;}
  static boolean expired(long now,long deadline){return deadline>0&&now>=deadline;}
  /** Multiplicador de volume (1 → 0) conforme o fim se aproxima. */
  static float sleepGain(long now,long deadline){
    if(deadline<=0)return 1f;
    long left=deadline-now;
    if(left>=FADE_MS)return 1f;
    if(left<=0)return 0f;
    return (float)left/FADE_MS;
  }
  /** Segundos restantes para o app mostrar (nunca negativo). */
  static double remainingSeconds(long now,long deadline){return deadline<=0?0:Math.max(0,deadline-now)/1000.0;}
}
