package com.interbus.ondaplayer;

import java.text.Normalizer;
import java.util.Locale;

/** Scope and exclusions are shared by queries, review and playback references. */
final class MusicScanPolicyOriginal {
  static boolean allowedPath(String relative){
    if(relative==null)return false;
    String path=relative.replace('\\','/');
    if(!(path.regionMatches(true,0,"Music/",0,6)||path.regionMatches(true,0,"Download/",0,9)))return false;
    String normal=Normalizer.normalize(path,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
    for(String part:normal.split("/")){
      if(part.startsWith(".")||part.matches("whatsapp(?:[ -].*)?|telegram(?:[ -].*)?|voice[ _-]?(?:notes|messages)?|recordings?|recorder|gravacoes|gravador|temp|tmp|cache"))return false;
    }
    return !normal.matches(".*(?:\\.(?:tmp|part|temp|download|crdownload)$|/(?:ptt[-_]|aud[-_]\\d{8}[-_].*wa|(?:voice|recording|gravacao)[-_ ]\\d).*)");
  }
  /**
   * 0.14 — "Todo o aparelho": qualquer pasta do armazenamento, com as mesmas exclusões
   * (mensagens, gravações, temporários, ocultos) e sem as pastas de sistema de toques e alarmes.
   */
  static boolean devicePath(String relative){
    if(relative==null||relative.isEmpty())return false;
    String path=relative.replace('\\','/');
    if(path.startsWith("/"))return false;
    String normal=Normalizer.normalize(path,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
    String first=normal.contains("/")?normal.substring(0,normal.indexOf('/')):"";
    if(first.matches("android|ringtones|notifications|alarms|recordings|call ?recordings?|dcim|pictures|movies"))return false;
    for(String part:normal.split("/")){
      if(part.startsWith(".")||part.matches("whatsapp(?:[ -].*)?|telegram(?:[ -].*)?|voice[ _-]?(?:notes|messages)?|recordings?|recorder|gravacoes|gravador|temp|tmp|cache"))return false;
    }
    return !normal.matches(".*(?:\\.(?:tmp|part|temp|download|crdownload)$|/(?:ptt[-_]|aud[-_]\\d{8}[-_].*wa|(?:voice|recording|gravacao)[-_ ]\\d).*)");
  }
  static boolean allowed(String relative,boolean wholeDevice){return wholeDevice?devicePath(relative):allowedPath(relative);}
  static String documentPath(String id){
    if(id==null)return null;int colon=id.indexOf(':');
    if(colon<1||!id.substring(0,colon).matches("[A-Za-z0-9_-]+"))return null;
    String relative=id.substring(colon+1);
    if(relative.startsWith("/")||relative.contains("\\"))return null;
    boolean root=relative.equalsIgnoreCase("Music")||relative.equalsIgnoreCase("Download");
    return allowedPath(root?relative+"/":relative)?relative:null;
  }
  static boolean withinTree(String treeId,String documentId){
    return documentPath(treeId)!=null&&documentPath(documentId)!=null&&(documentId.equals(treeId)||documentId.startsWith(treeId+"/"));
  }
  static String relativePath(String absolute,Iterable<String> roots){return relativePath(absolute,roots,false);}
  static String relativePath(String absolute,Iterable<String> roots,boolean wholeDevice){
    if(absolute==null)return null;
    for(String root:roots){String prefix=root.endsWith("/")?root:root+"/";if(absolute.startsWith(prefix)){String relative=absolute.substring(prefix.length());if(allowed(relative,wholeDevice))return relative;}}
    return null;
  }
  static boolean audio(String name,String mime,boolean flacOnly){
    String n=name==null?"":name.toLowerCase(Locale.ROOT),m=mime==null?"":mime.toLowerCase(Locale.ROOT);
    if(n.endsWith(".flac")||m.equals("audio/flac")||m.equals("audio/x-flac"))return true;
    if(flacOnly)return false;
    return n.matches(".*\\.(?:mp3|m4a|aac|wav|ogg|oga|opus|aif|aiff)$")||m.startsWith("audio/");
  }
}
