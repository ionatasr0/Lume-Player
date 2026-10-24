package com.interbus.ondaplayer;

public final class WidgetPlaybackPolicyTest {
  private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args){
    check("pause".equals(WidgetPlaybackPolicy.action("toggle",true,false,true)),"Playing audio must pause rather than create a second player");
    check("pause".equals(WidgetPlaybackPolicy.action("toggle",false,true,true)),"A second tap while preparing must cancel playback");
    check("play".equals(WidgetPlaybackPolicy.action("toggle",false,false,true)),"A paused bookmark can resume on explicit tap");
    for(String action:new String[]{"toggle","next","previous","unknown"})check("open".equals(WidgetPlaybackPolicy.action(action,false,false,false)),"An empty, video or unavailable library must open the app");
    check("open".equals(WidgetPlaybackPolicy.action("unexpected",true,false,true)),"Unknown actions cannot control audio");
    check("next".equals(WidgetPlaybackPolicy.action("next",false,false,true)),"Cold next uses the existing queue");
    check("previous".equals(WidgetPlaybackPolicy.action("previous",true,false,true)),"Previous uses the existing service");
    long saved=41200,duration=120000;
    check(WidgetPlaybackPolicy.resumePosition(saved,duration)==saved,"Cold resume must retain the position");
    check(WidgetPlaybackPolicy.progress(saved,duration)==343,"Progress must use the same bookmark");
    check(WidgetPlaybackPolicy.resumePosition(duration,duration)==0,"Completed audio starts at its beginning on deliberate replay");
    check(WidgetPlaybackPolicy.progress(-1,duration)==0&&WidgetPlaybackPolicy.progress(duration+100,duration)==1000&&WidgetPlaybackPolicy.progress(0,0)==0,"Missing or delayed metadata cannot create invalid progress");
    check(WidgetPlaybackPolicy.updateDue(true,100,100),"Transport changes update immediately");
    check(!WidgetPlaybackPolicy.updateDue(false,14500,0),"Progress updates must be throttled");
    check(WidgetPlaybackPolicy.updateDue(false,15000,0),"Progress can refresh while the existing service is running");
    check(WidgetPlaybackPolicy.compact(false,80)&&!WidgetPlaybackPolicy.compact(false,180)&&WidgetPlaybackPolicy.compact(true,200),"Resize preserves a readable layout and never changes transport");
    System.out.println("Widget transport, cold resume, progress, resize and update policy passed.");
  }
}
