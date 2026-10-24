package com.interbus.ondaplayer;
import java.nio.file.*;
import java.io.*;
public final class ShareImagePolicyTest {
  static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  /** Objetivo 2: o teste que o npm compilava com javac agora roda no Gradle (a regra virou Kotlin). */
  @org.junit.Test public void originalChecks() throws Exception { main(new String[0]); }
  public static void main(String[] args)throws Exception{
    File root=Files.createTempDirectory("onda-share").toFile();String name="12345678-1234-1234-1234-123456789abc.png";
    check(ShareImagePolicy.resolve(root,name).getParentFile().equals(root.getCanonicalFile()),"generated PNG in private directory");
    for(String bad:new String[]{"../music.mp3","/etc/passwd","song.flac","..%2fsecret.png",name+"/other",name+".tmp"}){
      try{ShareImagePolicy.resolve(root,bad);throw new AssertionError("accepted "+bad);}catch(IOException expected){}
    }
    File outside=Files.createTempFile("onda-outside",".png").toFile();Files.createSymbolicLink(new File(root,name).toPath(),outside.toPath());
    try{ShareImagePolicy.resolve(root,name);throw new AssertionError("symlink escaped");}catch(IOException expected){}
    Files.delete(new File(root,name).toPath());Files.delete(outside.toPath());Files.delete(root.toPath());
    System.out.println("Share file boundaries passed");
  }
}
