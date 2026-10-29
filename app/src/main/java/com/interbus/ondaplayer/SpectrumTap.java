package com.interbus.ondaplayer;

/** Lossy latest-window PCM tap. Single audio writer; reader never blocks the audio thread. */
public final class SpectrumTap {
  static final int SIZE=1024,CAPACITY=4096;
  private final short[] ring=new short[CAPACITY*2];
  private volatile long sequence,frames,stamp,lease;
  private volatile int rate;
  void lease(boolean enabled){lease=enabled?System.nanoTime()+1500000000L:0;}
  boolean wanted(){return lease!=0&&System.nanoTime()<lease;}
  void reset(int rate){sequence++;this.rate=rate;frames=0;stamp=0;sequence++;}
  void capture(java.nio.ByteBuffer pcm,int channels){
    if(!wanted()||channels<1||channels>2)return;
    sequence++;long cursor=frames;
    for(int p=pcm.position();p+channels*2<=pcm.limit();p+=channels*2){
      int slot=(int)(cursor++&(CAPACITY-1))*2;ring[slot]=pcm.getShort(p);ring[slot+1]=channels==2?pcm.getShort(p+2):ring[slot];
    }
    frames=cursor;stamp=System.nanoTime();sequence++;
  }
  /** Float32 PCM (motor FLAC da Labs), convertido para a janela de 16 bits só para o analisador. */
  void captureFloat(java.nio.ByteBuffer pcm,int channels){
    if(!wanted()||channels<1||channels>2)return;
    java.nio.ByteBuffer in=pcm.duplicate().order(java.nio.ByteOrder.nativeOrder());
    sequence++;long cursor=frames;
    for(int p=in.position();p+channels*4<=in.limit();p+=channels*4){
      int slot=(int)(cursor++&(CAPACITY-1))*2;ring[slot]=toShort(in.getFloat(p));ring[slot+1]=channels==2?toShort(in.getFloat(p+4)):ring[slot];
    }
    frames=cursor;stamp=System.nanoTime();sequence++;
  }
  private static short toShort(float v){return (short)Math.max(-32768,Math.min(32767,Math.round((Float.isNaN(v)?0:v)*32767f)));}
  static final class Window {
    final short[] samples;final int rate;final long frame;
    Window(short[] samples,int rate,long frame){this.samples=samples;this.rate=rate;this.frame=frame;}
  }
  Window latest(){
    long before=sequence,end=frames,time=stamp;int hz=rate;
    if((before&1)!=0||end<SIZE||System.nanoTime()-time>250000000L||!wanted())return null;
    short[] out=new short[SIZE*2];
    for(int i=0;i<SIZE;i++){int p=(int)((end-SIZE+i)&(CAPACITY-1))*2;out[i*2]=ring[p];out[i*2+1]=ring[p+1];}
    return sequence==before?new Window(out,hz,end):null;
  }
}
