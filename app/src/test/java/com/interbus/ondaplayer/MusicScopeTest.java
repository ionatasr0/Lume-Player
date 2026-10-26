package com.interbus.ondaplayer;

public final class MusicScopeTest {
  static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
  @org.junit.Test public void originalChecks(){
    check(MusicScanPolicy.devicePath("Música/Rock/faixa.flac"),"any music folder");
    check(MusicScanPolicy.devicePath("faixa.mp3"),"root of the storage");
    check(MusicScanPolicy.devicePath("Music/Album/01.flac")&&MusicScanPolicy.devicePath("Download/x.mp3"),"Music and Download still allowed");
    check(!MusicScanPolicy.devicePath("Android/media/com.whatsapp/WhatsApp/Media/a.opus"),"app data excluded");
    check(!MusicScanPolicy.devicePath("Ringtones/toque.mp3")&&!MusicScanPolicy.devicePath("Notifications/n.ogg")&&!MusicScanPolicy.devicePath("Alarms/a.mp3"),"system sounds excluded");
    check(!MusicScanPolicy.devicePath("Recordings/gravacao 1.m4a")&&!MusicScanPolicy.devicePath("Musicas/WhatsApp Audio/x.opus"),"recordings and messages excluded");
    check(!MusicScanPolicy.devicePath(".hidden/a.mp3")&&!MusicScanPolicy.devicePath("Music/a.mp3.part"),"hidden and partial excluded");
    check(!MusicScanPolicy.allowed("Musicas/a.flac",false)&&MusicScanPolicy.allowed("Musicas/a.flac",true),"scope switch");
    System.out.println("Whole-device scope checks passed");
  }
}
