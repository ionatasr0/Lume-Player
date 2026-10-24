package com.interbus.ondaplayer;

/** Decisions shared by both widget sizes, without starting or owning any player. */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class WidgetPlaybackPolicyOriginal {
  static final long UPDATE_INTERVAL_MS=15000;
  static boolean updateDue(boolean force,long now,long last){return force||last<0||now-last>=UPDATE_INTERVAL_MS;}
  static String action(String requested,boolean playing,boolean buffering,boolean available){
    if(!available)return "open";
    if("toggle".equals(requested))return playing||buffering?"pause":"play";
    if("next".equals(requested)||"previous".equals(requested))return requested;
    return "open";
  }
  static int progress(long position,long duration){return duration<=0?0:(int)Math.max(0,Math.min(1000,(double)position/duration*1000));}
  static long resumePosition(long position,long duration){
    if(position<0)return 0;
    if(duration>0&&position>=duration-500)return 0;
    return position;
  }
  static boolean compact(boolean compactProvider,int height){return compactProvider||height>0&&height<120;}
}
