package com.interbus.ondaplayer;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class LyricsMetadataTest {
  static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  public static void main(String[] args)throws Exception{
    File folder=new File(args[0]);
    for(String name:new String[]{"mp3-sylt.mp3","flac-synced.flac","vorbis-synced.ogg"}){
      try(InputStream in=new FileInputStream(new File(folder,name))){LyricsMetadata.Result r=LyricsMetadata.read(in);check(r.synced.contains("[00:00.100]")&&r.synced.contains("só nosso"),name+": synced lyrics / accents");}
    }
    for(String name:new String[]{"mp3-uslt.mp3","mp3-uslt-utf16.mp3","flac-plain.flac","opus-plain.opus"}){
      try(InputStream in=new FileInputStream(new File(folder,name))){LyricsMetadata.Result r=LyricsMetadata.read(in);check(r.plain.equals("Coração tranquilo\nA música continua")&&r.synced.isEmpty(),name+": plain lyrics / encoding");}
    }
    check(LyricsMetadata.utf8OrLatin1(new byte[]{(byte)0xe7}).equals("ç"),"Latin-1 fallback");
    byte[] oversized={'I','D','3',3,0,0,127,127,127,127};
    check(LyricsMetadata.read(new ByteArrayInputStream(oversized)).synced.isEmpty(),"oversized header refused without allocating it");
    for(byte[] bytes:new byte[][]{new byte[0],"RIFF invalid audio".getBytes(StandardCharsets.UTF_8),new byte[]{'f','L','a','C',4,0,0,12,1,2}}){
      try{LyricsMetadata.Result r=LyricsMetadata.read(new ByteArrayInputStream(bytes));check(r.synced.isEmpty()&&r.plain.isEmpty(),"malformed input must not invent lyrics");}catch(EOFException expected){}
    }
    byte[] huge=new byte[LyricsMetadata.MAX_TEXT+1];Arrays.fill(huge,(byte)'a');
    try{LyricsMetadata.limitedText(new ByteArrayInputStream(huge));throw new AssertionError("text limit");}catch(IOException expected){}
    // Random/truncated headers cannot cause unchecked exceptions or large reads.
    java.util.Random random=new java.util.Random(13);
    for(int i=0;i<200;i++){
      byte[] bytes=new byte[random.nextInt(300)];random.nextBytes(bytes);
      if(bytes.length>10){System.arraycopy(new byte[]{'I','D','3',4,0,0,0,0,0,20},0,bytes,0,10);}
      try{LyricsMetadata.read(new ByteArrayInputStream(bytes));}catch(IOException expected){}
    }
    System.out.println("Lyrics metadata checks passed: seven real audio fixtures, encodings and bounded malformed headers");
  }
}
