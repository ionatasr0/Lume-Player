package com.interbus.ondaplayer;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class AudioFileProbeTest {
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
  static byte[] stream(int rate,int bits,int channels,long samples)throws Exception {
    byte[] bytes=new byte[42];bytes[0]='f';bytes[1]='L';bytes[2]='a';bytes[3]='C';bytes[4]=(byte)128;bytes[7]=34;
    long packed=((long)rate<<44)|((long)(channels-1)<<41)|((long)(bits-1)<<36)|samples;
    for(int i=0;i<8;i++)bytes[18+i]=(byte)(packed>>>(56-8*i));return bytes;
  }
  @org.junit.Test public void originalChecks() throws Exception {
    main(new String[]{new java.io.File(System.getProperty("onda.projectDir"), "tests/fixtures/probe-24bit.flac").getAbsolutePath()});
  }
  public static void main(String[] args)throws Exception {
    for(int rate:new int[]{44100,48000,96000,192000})for(int depth:new int[]{16,24,32}){
      byte[] bytes=stream(rate,depth,2,rate*183L);AudioFileProbe.Result r=AudioFileProbe.inspect(new ByteArrayInputStream(bytes));
      check(r!=null&&r.format.equals("FLAC")&&r.mime.equals("audio/flac"),"signature independent of file extension");check(r.sampleRate==rate&&r.bitDepth==depth&&r.channels==2&&r.duration==183.0,"lossless technical fields");
    }
    byte[] flac=stream(44100,24,1,44100);ByteArrayOutputStream tagged=new ByteArrayOutputStream();tagged.write(new byte[]{'I','D','3',4,0,0,0,0,0,3});tagged.write(new byte[]{1,2,3});tagged.write(flac);
    check(AudioFileProbe.inspect(new ByteArrayInputStream(tagged.toByteArray())).format.equals("FLAC"),"ID3 tag must not cause MP3 mislabelling");
    check(AudioFileProbe.inspect(new ByteArrayInputStream(new byte[]{(byte)255,(byte)251,(byte)144,0})).format.equals("MP3"),"actual MPEG Layer III header");
    check(AudioFileProbe.inspect(new ByteArrayInputStream(new byte[]{'I','D','3',4,0,0,127,127,127,127}))==null,"bounded malicious ID3 length");
    check(AudioFileProbe.inspect(new ByteArrayInputStream(Arrays.copyOf(flac,25)))==null,"truncated STREAMINFO");
    flac[7]=33;check(AudioFileProbe.inspect(new ByteArrayInputStream(flac))==null,"invalid block length");
    check(AudioFileProbe.inspect(new ByteArrayInputStream("not really flac".getBytes("UTF-8")))==null,"unknown content must not be called FLAC");
    if(args.length>0)try(InputStream input=Files.newInputStream(Paths.get(args[0]))){AudioFileProbe.Result r=AudioFileProbe.inspect(input);check(r!=null&&r.format.equals("FLAC")&&r.sampleRate==44100&&r.bitDepth==24,"real encoded FLAC fixture");}
    System.out.println("Audio format signature and technical metadata tests passed");
  }
}
