package com.interbus.ondaplayer;

import java.io.*;

/** Small, read-only signature probe. A filename or provider MIME is not a codec. */
final class AudioFileProbe {
  static final class Result {
    final String format,mime;
    final int sampleRate,channels,bitDepth;
    final double duration;
    Result(String f,String m,int rate,int channelCount,int depth,double seconds){format=f;mime=m;sampleRate=rate;channels=channelCount;bitDepth=depth;duration=seconds;}
  }
  private static boolean read(InputStream in,byte[] bytes)throws IOException {
    int at=0;while(at<bytes.length){int n=in.read(bytes,at,bytes.length-at);if(n<0)return false;if(n==0){int b=in.read();if(b<0)return false;bytes[at++]=(byte)b;}else at+=n;}return true;
  }
  private static boolean skip(InputStream in,long remaining)throws IOException {
    while(remaining>0){long n=in.skip(remaining);if(n>0)remaining-=n;else if(in.read()<0)return false;else remaining--;}return true;
  }
  static Result inspect(InputStream in)throws IOException {
    byte[] prefix=new byte[4];if(!read(in,prefix))return null;
    // Some FLAC files have an ID3v2 prefix. Skip that tag, not the audio itself.
    if(prefix[0]=='I'&&prefix[1]=='D'&&prefix[2]=='3'){
      byte[] rest=new byte[6];if(!read(in,rest))return null;
      if((prefix[3]!=2&&prefix[3]!=3&&prefix[3]!=4)||(rest[2]&128)!=0||(rest[3]&128)!=0||(rest[4]&128)!=0||(rest[5]&128)!=0)return null;
      long size=((long)rest[2]<<21)|((long)rest[3]<<14)|((long)rest[4]<<7)|rest[5];
      // Bounded even if a malformed tag advertises hundreds of megabytes.
      if(size>16*1024*1024||!skip(in,size+(prefix[3]==4&&(rest[1]&16)!=0?10:0))||!read(in,prefix))return null;
    }
    if(prefix[0]=='f'&&prefix[1]=='L'&&prefix[2]=='a'&&prefix[3]=='C'){
      byte[] header=new byte[4],info=new byte[34];if(!read(in,header)||(header[0]&127)!=0||(header[1]&255)!=0||(header[2]&255)!=0||(header[3]&255)!=34||!read(in,info))return null;
      int rate=((info[10]&255)<<12)|((info[11]&255)<<4)|((info[12]&240)>>4);
      int channels=((info[12]&14)>>1)+1,depth=(((info[12]&1)<<4)|((info[13]&240)>>4))+1;
      long samples=((long)(info[13]&15)<<32)|((long)(info[14]&255)<<24)|((long)(info[15]&255)<<16)|((long)(info[16]&255)<<8)|(info[17]&255);
      if(rate<=0||depth<4||depth>32)return null;
      return new Result("FLAC","audio/flac",rate,channels,depth,samples/(double)rate);
    }
    int a=prefix[0]&255,b=prefix[1]&255,c=prefix[2]&255;
    if(a==255&&(b&224)==224&&(b&24)!=8&&(b&6)==2&&(c&240)!=0&&(c&240)!=240&&(c&12)!=12)
      return new Result("MP3","audio/mpeg",0,0,0,0);
    if(prefix[0]=='O'&&prefix[1]=='g'&&prefix[2]=='g'&&prefix[3]=='S'){
      // The Ogg container may contain FLAC, Opus or Vorbis: leave its codec to metadata.
      return null;
    }
    return null;
  }
}
