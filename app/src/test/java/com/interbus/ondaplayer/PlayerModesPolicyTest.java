package com.interbus.ondaplayer;

import java.util.*;

public final class PlayerModesPolicyTest {
  private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args){
    List<String> ids=Arrays.asList("a","b","c","d","e","f");
    for(int seed=0;seed<40;seed++){
      List<String> mixed=PlayerModesPolicy.shuffle(ids,"c",new Random(seed));
      check(mixed.get(0).equals("c"),"A faixa atual continua primeiro ao ligar o aleatório");
      check(mixed.size()==ids.size()&&new HashSet<>(mixed).equals(new HashSet<>(ids)),"Embaralhar não perde nem duplica faixas");
      check(PlayerModesPolicy.restore(mixed,ids).equals(ids),"Desligar volta exatamente à ordem guardada");
    }
    check(PlayerModesPolicy.shuffle(ids,"zzz",new Random(1)).size()==6,"Sem faixa atual na fila, todas são embaralhadas");
    check(PlayerModesPolicy.shuffle(Collections.<String>emptyList(),"a",new Random(1)).isEmpty(),"Fila vazia continua vazia");
    check(PlayerModesPolicy.restore(Arrays.asList("x","c","a"),Arrays.asList("a","b","c")).equals(Arrays.asList("a","c","x")),"Faixas novas vão para o fim; removidas não voltam");

    long now=1_000_000;
    check(PlayerModesPolicy.deadline(now,30)==now+1_800_000,"30 minutos");
    check(PlayerModesPolicy.deadline(now,0)==0&&PlayerModesPolicy.deadline(now,721)==0&&PlayerModesPolicy.deadline(now,-5)==0,"Valores inválidos desligam o temporizador");
    long end=now+60_000;
    check(PlayerModesPolicy.sleepGain(now,end)==1f,"Volume intacto antes do fade");
    check(PlayerModesPolicy.sleepGain(end-6000,end)==.5f,"Metade do fade, metade do volume");
    check(PlayerModesPolicy.sleepGain(end,end)==0f&&PlayerModesPolicy.sleepGain(end+5,end)==0f,"Silêncio no fim");
    check(PlayerModesPolicy.sleepGain(now,0)==1f,"Sem temporizador, sem fade");
    check(!PlayerModesPolicy.expired(end-1,end)&&PlayerModesPolicy.expired(end,end)&&!PlayerModesPolicy.expired(now,0),"Expira só no prazo");
    check(PlayerModesPolicy.remainingSeconds(end-1500,end)==1.5&&PlayerModesPolicy.remainingSeconds(end+9,end)==0,"Restante nunca negativo");
    System.out.println("Player modes policy passed: shuffle/restore, sleep deadline, fade and expiry.");
  }
}
