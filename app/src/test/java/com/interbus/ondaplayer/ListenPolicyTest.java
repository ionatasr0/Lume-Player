package com.interbus.ondaplayer;

public final class ListenPolicyTest {
  static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args){
    check(ListenPolicy.heardDelta(true,10_000,10_500)==500,"normal tick counts");
    check(ListenPolicy.heardDelta(false,10_000,10_500)==0,"paused or stopped does not count");
    check(ListenPolicy.heardDelta(true,10_000,60_000)==0,"seek forward is not listening");
    check(ListenPolicy.heardDelta(true,60_000,10_000)==0,"seek backward is not listening");
    check(ListenPolicy.heardDelta(true,10_000,10_000)==0,"buffering does not count");
    // Simulated 4-minute song with 500 ms ticks: exactly the heard time, no duplicates.
    long heard=0,pos=0;boolean playing=true;
    for(int i=0;i<480;i++){long next=pos+500;heard+=ListenPolicy.heardDelta(playing,pos,next);pos=next;}
    check(heard==240_000,"long songs accumulate consistently: "+heard);
    check(!ListenPolicy.validPlay(119_999,240_000),"less than half is not a play");
    check(ListenPolicy.validPlay(120_000,240_000),"half of the song is a play");
    check(ListenPolicy.validPlay(240_000,0)&&!ListenPolicy.validPlay(239_999,0),"unknown duration uses 4 minutes");
    check(!ListenPolicy.validPlay(0,1000),"nothing heard is never a play");
    check(ListenPolicy.shouldFlush(15_000)&&!ListenPolicy.shouldFlush(14_999),"periodic save");
    check(ListenPolicy.dayKey(2026,10,19)==20261019,"day key");
    System.out.println("Sua Onda listening policy checks passed");
  }
}
