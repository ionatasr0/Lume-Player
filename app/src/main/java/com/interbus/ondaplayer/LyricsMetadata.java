package com.interbus.ondaplayer;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.Pattern;

/** Bounded, dependency-free readers for lyric headers. Never reads the audio body. */
final class LyricsMetadata {
  static final int MAX_TEXT=512*1024, MAX_HEADER=4*1024*1024;
  private static final Pattern TIMED=Pattern.compile("(?m)^\\s*\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\]");
  static final class Result {
    String synced="", plain="";
    void add(String value){
      String text=clean(value);
      if(text.isEmpty())return;
      if(TIMED.matcher(text).find()){if(synced.isEmpty())synced=text;}
      else if(plain.isEmpty())plain=text;
    }
  }
  static String clean(String text){
    if(text==null)return "";
    String s=text.replace("\uFEFF", "").replace("\u0000", "").replace("\r\n","\n").replace('\r','\n').trim();
    return s.length()<=MAX_TEXT?s:"";
  }
  static String utf8OrLatin1(byte[] bytes){
    try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
    catch(CharacterCodingException e){return new String(bytes,StandardCharsets.ISO_8859_1);}
  }
  static byte[] limitedText(InputStream in)throws IOException{
    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
    while((n=in.read(buffer,0,Math.min(buffer.length,MAX_TEXT+1-out.size())))!=-1){out.write(buffer,0,n);if(out.size()>MAX_TEXT)throw new IOException("A letra deve ter até 512 KB.");}
    return out.toByteArray();
  }
  static Result read(InputStream raw)throws IOException{
    Result result=new Result();BufferedInputStream in=new BufferedInputStream(raw,8192);
    in.mark(16);byte[] head=take(in,10);in.reset();
    if(head.length>=10&&head[0]=='I'&&head[1]=='D'&&head[2]=='3')id3(in,result);
    else if(head.length>=4&&head[0]=='f'&&head[1]=='L'&&head[2]=='a'&&head[3]=='C')flac(in,result);
    else if(head.length>=4&&head[0]=='O'&&head[1]=='g'&&head[2]=='g'&&head[3]=='S')ogg(in,result);
    return result;
  }
  private static byte[] take(InputStream in,int size)throws IOException{
    byte[] bytes=new byte[size];int done=0,n;
    while(done<size&&(n=in.read(bytes,done,size-done))!=-1)done+=n;
    return done==size?bytes:Arrays.copyOf(bytes,done);
  }
  private static void skip(InputStream in,long n)throws IOException{
    while(n>0){long moved=in.skip(n);if(moved>0)n-=moved;else if(in.read()<0)throw new EOFException();else n--;}
  }
  private static int be(byte[] b,int p){return (b[p]&255)<<24|(b[p+1]&255)<<16|(b[p+2]&255)<<8|b[p+3]&255;}
  private static int le(byte[] b,int p){return (b[p]&255)|(b[p+1]&255)<<8|(b[p+2]&255)<<16|(b[p+3]&255)<<24;}
  private static int sync(byte[] b,int p){for(int i=p;i<p+4;i++)if((b[i]&128)!=0)return -1;return (b[p]&127)<<21|(b[p+1]&127)<<14|(b[p+2]&127)<<7|b[p+3]&127;}
  private static byte[] unsync(byte[] b){ByteArrayOutputStream out=new ByteArrayOutputStream(b.length);for(int i=0;i<b.length;i++){out.write(b[i]);if((b[i]&255)==255&&i+1<b.length&&b[i+1]==0)i++;}return out.toByteArray();}
  private static void id3(InputStream in,Result out)throws IOException{
    byte[] h=take(in,10);int v=h[3]&255,size=sync(h,6);
    if((v!=3&&v!=4)||size<0||size>MAX_HEADER)return;
    byte[] tag=take(in,size);if(tag.length!=size)return;
    // v2.3 unsynchronisation is applied to the entire tag before frame parsing.
    if(v==3&&(h[5]&128)!=0)tag=unsync(tag);
    int pos=0;
    if((h[5]&64)!=0){if(tag.length<4)return;int extended=v==4?sync(tag,0):be(tag,0)+4;if(extended<4||extended>tag.length)return;pos=extended;}
    for(int count=0;count<4096&&pos+10<=tag.length;count++){
      String name=new String(tag,pos,4,StandardCharsets.ISO_8859_1);if(!name.matches("[A-Z0-9]{4}"))break;
      int n=v==4?sync(tag,pos+4):be(tag,pos+4),flags=tag[pos+9]&255;pos+=10;
      if(n<0||n>tag.length-pos)break;
      boolean unsupported=v==3?(flags&224)!=0:(flags&77)!=0;
      if(!unsupported&&n<=MAX_TEXT&&(name.equals("USLT")||name.equals("SYLT"))){
        byte[] frame=Arrays.copyOfRange(tag,pos,pos+n);
        if(v==4&&((h[5]&128)!=0||(flags&2)!=0))frame=unsync(frame);
        if(name.equals("USLT"))uslt(frame,out);else sylt(frame,out);
      }
      pos+=n;
    }
  }
  private static int terminator(byte[] b,int p,int enc){
    if(enc==1||enc==2){for(int i=p;i+1<b.length;i+=2)if(b[i]==0&&b[i+1]==0)return i;}
    else for(int i=p;i<b.length;i++)if(b[i]==0)return i;
    return b.length;
  }
  private static int zeroWidth(int enc){return enc==1||enc==2?2:1;}
  private static String decode(byte[] b,int from,int end,int enc){
    if(from<0||end<from||end>b.length)return "";
    Charset charset=enc==0?StandardCharsets.ISO_8859_1:enc==1?StandardCharsets.UTF_16:enc==2?StandardCharsets.UTF_16BE:StandardCharsets.UTF_8;
    return new String(b,from,end-from,charset);
  }
  private static void uslt(byte[] b,Result out){
    if(b.length<5||(b[0]&255)>3)return;int enc=b[0],p=terminator(b,4,enc)+zeroWidth(enc);out.add(decode(b,p,b.length,enc));
  }
  private static void sylt(byte[] b,Result out){
    // Timestamp format 2 = milliseconds. MPEG-frame timestamps require stream decoding.
    if(b.length<7||(b[0]&255)>3||b[4]!=2||!out.synced.isEmpty())return;
    int enc=b[0],p=terminator(b,6,enc)+zeroWidth(enc);StringBuilder lrc=new StringBuilder();
    for(int lines=0;lines<5000&&p<b.length;lines++){
      int end=terminator(b,p,enc),stamp=end+zeroWidth(enc);if(stamp+4>b.length)break;
      long ms=be(b,stamp)&0xffffffffL;if(ms>5999999)return;
      String text=decode(b,p,end,enc).replace('\r',' ').replace('\n',' ').trim();
      lrc.append(String.format(Locale.ROOT,"[%02d:%02d.%03d]%s\n",ms/60000,(ms/1000)%60,ms%1000,text));
      if(lrc.length()>MAX_TEXT)return;p=stamp+4;
    }
    out.add(lrc.toString());
  }
  private static void flac(InputStream in,Result out)throws IOException{
    skip(in,4);int total=4;
    for(int count=0;count<1024;count++){
      byte[] h=take(in,4);if(h.length!=4)return;
      int n=(h[1]&255)<<16|(h[2]&255)<<8|h[3]&255;total+=n+4;if(total>2*MAX_HEADER)return;
      if((h[0]&127)==4&&n<=MAX_HEADER){byte[] block=take(in,n);if(block.length!=n)return;comments(block,0,out);}
      else skip(in,n);
      if((h[0]&128)!=0)return;
    }
  }
  private static void comments(byte[] b,int p,Result out){
    if(p+4>b.length)return;int vendor=le(b,p);p+=4;
    if(vendor<0||vendor>b.length-p-4)return;p+=vendor;int count=le(b,p);p+=4;
    if(count<0||count>100000)return;
    for(int i=0;i<count;i++){
      if(p+4>b.length)return;int n=le(b,p);p+=4;if(n<0||n>b.length-p)return;
      if(n<=MAX_TEXT){int end=p;while(end<p+n&&end<p+32&&b[end]!='=')end++;
        if(end<p+n&&b[end]=='='){
          String key=new String(b,p,end-p,StandardCharsets.US_ASCII).toUpperCase(Locale.ROOT);
          if(key.equals("LYRICS")||key.equals("UNSYNCEDLYRICS"))out.add(utf8OrLatin1(Arrays.copyOfRange(b,end+1,p+n)));
        }
      }p+=n;
    }
  }
  private static void ogg(InputStream in,Result out)throws IOException{
    ByteArrayOutputStream packet=new ByteArrayOutputStream();int total=0,serial=0;boolean chosen=false,identified=false;
    for(int page=0;page<128;page++){
      byte[] h=take(in,27);if(h.length!=27||h[0]!='O'||h[1]!='g'||h[2]!='g'||h[3]!='S'||h[4]!=0)return;
      if(!chosen){serial=le(h,14);chosen=true;}if(serial!=le(h,14))return;
      byte[] sizes=take(in,h[26]&255);if(sizes.length!=(h[26]&255))return;
      for(byte size:sizes){int n=size&255;total+=n;if(total>MAX_HEADER||packet.size()+n>MAX_HEADER)return;
        byte[] part=take(in,n);if(part.length!=n)return;packet.write(part);
        if(n<255){byte[] b=packet.toByteArray();packet.reset();
          if(b.length>=8&&new String(b,0,8,StandardCharsets.US_ASCII).equals("OpusHead"))identified=true;
          else if(b.length>=7&&b[0]==1&&new String(b,1,6,StandardCharsets.US_ASCII).equals("vorbis"))identified=true;
          else if(identified&&b.length>=8&&new String(b,0,8,StandardCharsets.US_ASCII).equals("OpusTags")){comments(b,8,out);return;}
          else if(identified&&b.length>=7&&b[0]==3&&new String(b,1,6,StandardCharsets.US_ASCII).equals("vorbis")){comments(b,7,out);return;}
          else return;
        }
      }
    }
  }
}
