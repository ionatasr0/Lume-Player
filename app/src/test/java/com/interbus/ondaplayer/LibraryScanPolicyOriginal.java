package com.interbus.ondaplayer;

import java.util.Locale;

/** Decisions independent of Android so incremental and overlap rules can be tested. */
/** Oráculo congelado: a versão Java original, antes da migração para Kotlin (Objetivo 2). Só para testes. */
final class LibraryScanPolicyOriginal {
  static final long RESUME_INTERVAL=5*60*1000L;
  static String identity(String authority,String documentId){
    if(authority==null||authority.isEmpty()||documentId==null||documentId.isEmpty())throw new IllegalArgumentException();
    return authority.length()+":"+authority+documentId;
  }
  static boolean unchanged(long size,long modified,long oldSize,long oldModified,int version){
    // Unknown dates are not evidence that a provider's document stayed unchanged.
    return version==1&&size>0&&modified>0&&size==oldSize&&modified==oldModified;
  }
  static boolean due(boolean automatic,long now,long lastAttempt,boolean launch){
    return automatic&&(launch||lastAttempt==0||now-lastAttempt>=RESUME_INTERVAL||now<lastAttempt);
  }
  static boolean audio(String name,String mime){
    String n=name==null?"":name.toLowerCase(Locale.ROOT),m=mime==null?"":mime.toLowerCase(Locale.ROOT);
    return n.matches(".*\\.(flac|mp3|wav|aac|m4a|ogg|oga|opus)$")||m.startsWith("audio/");
  }
  static boolean unwanted(String name){
    String n=(name==null?"":name).toLowerCase(Locale.ROOT);
    return n.startsWith(".")||n.matches(".*\\.(tmp|part|partial|download)$")||n.matches("(whatsapp|telegram|voice|voice notes|recordings|recording|gravacoes|gravações|cache|temp|tmp)");
  }
  static boolean missingAllowed(boolean completed,boolean cancelled,int errors){return completed&&!cancelled&&errors==0;}
}
