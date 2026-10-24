package com.interbus.ondaplayer;
public final class LibraryScanPolicyTest {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
 @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
 public static void main(String[] args){
  String a=LibraryScanPolicy.identity("sd.provider","uuid:Music/a");
  ok(a.equals(LibraryScanPolicy.identity("sd.provider","uuid:Music/a")));
  ok(!a.equals(LibraryScanPolicy.identity("other.provider","uuid:Music/a")));
  ok(LibraryScanPolicy.unchanged(400,10,400,10,1));
  ok(!LibraryScanPolicy.unchanged(400,0,400,0,1));ok(!LibraryScanPolicy.unchanged(400,11,400,10,1));ok(!LibraryScanPolicy.unchanged(401,10,400,10,1));
  ok(LibraryScanPolicy.due(true,200,100,true));ok(!LibraryScanPolicy.due(false,900000,0,true));ok(!LibraryScanPolicy.due(true,299999,100,false));ok(LibraryScanPolicy.due(true,300100,100,false));
  for(String extension:new String[]{"flac","mp3","wav","aac","m4a","ogg","opus"})ok(LibraryScanPolicy.audio("music."+extension,"application/octet-stream"));
  ok(!LibraryScanPolicy.audio("a.jpg","image/jpeg"));ok(LibraryScanPolicy.unwanted("WhatsApp"));ok(LibraryScanPolicy.unwanted(".hidden"));ok(LibraryScanPolicy.unwanted("song.flac.part"));
  ok(LibraryScanPolicy.missingAllowed(true,false,0));ok(!LibraryScanPolicy.missingAllowed(true,true,0));ok(!LibraryScanPolicy.missingAllowed(true,false,1));
  System.out.println("Library decisions passed");
 }
}
