package com.interbus.ondaplayer;
import java.util.*;

public final class MusicScanPolicyTest {
  private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  @org.junit.Test public void originalChecks(){
    for(String path:new String[]{"Music/Forró/01.flac","Download/Belchior/song.mp3","Music/short.flac"})check(MusicScanPolicy.allowedPath(path),path);
    for(String path:new String[]{"MusicOld/a.flac","MyMusic/a.flac","Documents/Music/a.flac","/Music/a.flac","Download/../song.flac","Music/.hidden/song.flac","Download/WhatsApp Audio/song.flac","Music/Telegram/song.mp3","Download/PTT-20261018.flac","Music/AUD-20261018-WA0001.mp3","Download/Recordings/1.wav","Music/Gravações/1.flac","Download/cache/a.flac","Download/Temp/a.flac","Music/song.flac.tmp"})check(!MusicScanPolicy.allowedPath(path),path);
    check(MusicScanPolicy.audio("a.FLAC","application/octet-stream",true),"FLAC extension");
    check(MusicScanPolicy.audio("track","audio/x-flac",true),"FLAC MIME");
    check(!MusicScanPolicy.audio("a.mp3","audio/mpeg",true),"FLAC filter before reading");
    for(String ext:new String[]{"flac","mp3","m4a","wav","ogg","opus","aiff"})check(MusicScanPolicy.audio("a."+ext,"",false),ext);
    check(!MusicScanPolicy.audio("video.mp4","video/mp4",false),"video excluded");
    List<String> roots=Arrays.asList("/storage/emulated/0","/storage/7A2B-1F4C");
    check("Music/Forró/song.flac".equals(MusicScanPolicy.relativePath("/storage/7A2B-1F4C/Music/Forró/song.flac",roots)),"Legacy SD root supported");
    check(MusicScanPolicy.relativePath("/storage/7A2B-1F4C-extra/Music/a.flac",roots)==null,"Sibling mount excluded");
    check(MusicScanPolicy.relativePath("/storage/7A2B-1F4C/Documents/a.flac",roots)==null,"Other SD folders excluded");
    for(String id:new String[]{"7A2B-1F4C:Music","7A2B-1F4C:music/Forró","7A2B-1F4C:Download/Meus álbuns","primary:Music/Album/track.flac"})check(MusicScanPolicy.documentPath(id)!=null,id);
    for(String id:new String[]{"7A2B-1F4C:","7A2B-1F4C:Documents","7A2B-1F4C:MusicOld/a.flac","7A2B-1F4C:Music/../secret.flac","7A2B-1F4C:Music/WhatsApp Audio/ptt.flac","7A2B-1F4C:/Music","primary:Music/a.flac.tmp","remote/volume:Music"})check(MusicScanPolicy.documentPath(id)==null,id);
    check(MusicScanPolicy.withinTree("7A2B-1F4C:Music/Forró","7A2B-1F4C:Music/Forró/Live/a.flac"),"Chosen subtree included");
    check(!MusicScanPolicy.withinTree("7A2B-1F4C:Music/Forró","7A2B-1F4C:Music/Forró 2/a.flac"),"Sibling tree excluded");
    check(!MusicScanPolicy.withinTree("7A2B-1F4C:Music","primary:Music/a.flac"),"A grant cannot cross to another volume");
    System.out.println("Music scan policy passed: strict roots, unwanted paths, audio formats and FLAC filter.");
  }
}
