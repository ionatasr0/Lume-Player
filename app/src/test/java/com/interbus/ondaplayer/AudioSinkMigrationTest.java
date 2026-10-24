package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.exoplayer.audio.AudioSink;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Calls the production sink and frozen 902a201 Java sink with recording Media3 delegates. No DAC claim. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class AudioSinkMigrationTest {
  static final class Delegate {
    final List<String> calls;final String name;boolean pending,ended;
    final AudioSink sink;
    Delegate(String name,List<String> calls){
      this.name=name;this.calls=calls;
      sink=(AudioSink)Proxy.newProxyInstance(AudioSink.class.getClassLoader(),new Class<?>[]{AudioSink.class},(p,m,args)->{
        String method=m.getName();
        if(m.getDeclaringClass()==Object.class){if(method.equals("hashCode"))return System.identityHashCode(p);if(method.equals("equals"))return p==args[0];return name;}
        if(method.equals("configure")){
          AudioSink.AudioSinkConfig c=(AudioSink.AudioSinkConfig)args[0];calls.add(name+":configure:"+c.format.pcmEncoding+":"+c.format.sampleRate);return null;
        }
        if(method.equals("handleBuffer")){
          ByteBuffer b=(ByteBuffer)args[0];calls.add(name+":write:"+b.remaining()+":"+args[1]);b.position(b.limit());pending=true;return true;
        }
        calls.add(name+":"+method);
        if(method.equals("hasPendingData"))return pending;
        if(method.equals("isEnded"))return ended;
        if(method.equals("flush")||method.equals("reset")){pending=false;return null;}
        if(method.equals("supportsFormat"))return true;
        if(method.equals("getFormatSupport"))return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY;
        if(m.getReturnType()==boolean.class)return false;
        if(m.getReturnType()==int.class)return 0;
        if(m.getReturnType()==long.class)return 100L;
        return null;
      });
    }
  }
  static AudioSink.AudioSinkConfig config(int encoding){return new AudioSink.AudioSinkConfig.Builder(
    new Format.Builder().setSampleMimeType("audio/raw").setPcmEncoding(encoding).setSampleRate(48000).setChannelCount(2).build()).build();}
  static ByteBuffer input(boolean invalid){
    ByteBuffer b=ByteBuffer.allocateDirect(8192).order(ByteOrder.nativeOrder());
    while(b.hasRemaining())if(invalid)b.putInt(0x7fff8000);else b.putFloat(.25f);return (ByteBuffer)b.flip();
  }
  /** Objetivo 3: o decodificador que mentiu é lembrado (callback) e o caminho fiel continua valendo. */
  @Test public void invalidFloatIsReconfiguredBeforeTheBufferIsWrittenAndTheDecoderIsRemembered()throws Exception{
    List<String> now=new ArrayList<>(),before=new ArrayList<>();Delegate p=new Delegate("p",now),f=new Delegate("f",now),op=new Delegate("p",before),of=new Delegate("f",before);
    OndaAudioSink sink=new OndaAudioSink(p.sink,f.sink,()->true);
    OndaAudioSinkOriginal old=new OndaAudioSinkOriginal(op.sink,of.sink,()->true);
    sink.decoderName="test.decoder";old.decoderName="test.decoder";
    List<String> remembered=new ArrayList<>();sink.setOnFloatRejected(name->{remembered.add(name);return kotlin.Unit.INSTANCE;});
    sink.configure(config(C.ENCODING_PCM_FLOAT));old.configure(config(C.ENCODING_PCM_FLOAT));sink.play();old.play();
    assertTrue(sink.handleBuffer(input(true),42,1));assertTrue(old.handleBuffer(input(true),42,1));
    assertEquals(before,now);assertTrue(sink.floatRejected);assertEquals(old.floatRejected,sink.floatRejected);
    assertEquals("test.decoder",sink.rejectedDecoder);assertEquals(C.ENCODING_PCM_16BIT,sink.inputEncoding);
    assertEquals(java.util.Collections.singletonList("test.decoder"),remembered);
    assertTrue(sink.faithfulActive());assertFalse(sink.needsReconfigure());
    int fixed=now.indexOf("f:configure:2:48000"),write=now.indexOf("f:write:8192:42");assertTrue(fixed>=0&&write>fixed);
    sink.reset();old.reset();assertTrue(sink.floatRejected);assertEquals(before,now);
  }
  @Test public void validFloatAndSettingsDelegateExactlyLikeTheCorrectedJavaBase()throws Exception{
    List<String> now=new ArrayList<>(),before=new ArrayList<>();Delegate p=new Delegate("p",now),f=new Delegate("f",now),op=new Delegate("p",before),of=new Delegate("f",before);
    OndaAudioSink sink=new OndaAudioSink(p.sink,f.sink,()->true);OndaAudioSinkOriginal old=new OndaAudioSinkOriginal(op.sink,of.sink,()->true);
    sink.configure(config(C.ENCODING_PCM_FLOAT));old.configure(config(C.ENCODING_PCM_FLOAT));
    sink.handleBuffer(input(false),100,1);old.handleBuffer(input(false),100,1);
    assertFalse(sink.floatRejected);assertTrue(sink.faithfulActive());assertFalse(sink.needsReconfigure());
    for(AudioSink s:new AudioSink[]{sink,old}){
      s.setPlayerId(null);s.setPreferredDevice(null);s.setAudioSessionId(21);s.setVolume(.75f);s.setSkipSilenceEnabled(false);
      s.play();s.handleDiscontinuity();s.pause();s.flush();s.reset();s.release();
    }
    assertEquals(before,now);
  }
  @Test public void oldPathDrainsWithoutLosingThePendingBuffer()throws Exception{
    List<String> now=new ArrayList<>(),before=new ArrayList<>();Delegate p=new Delegate("p",now),f=new Delegate("f",now),op=new Delegate("p",before),of=new Delegate("f",before);
    boolean[] faithful={false};OndaAudioSink sink=new OndaAudioSink(p.sink,f.sink,()->faithful[0]);OndaAudioSinkOriginal old=new OndaAudioSinkOriginal(op.sink,of.sink,()->faithful[0]);
    sink.configure(config(C.ENCODING_PCM_16BIT));old.configure(config(C.ENCODING_PCM_16BIT));sink.play();old.play();
    p.pending=true;op.pending=true;faithful[0]=true;
    sink.configure(config(C.ENCODING_PCM_FLOAT));old.configure(config(C.ENCODING_PCM_FLOAT));
    ByteBuffer a=input(false),b=input(false);assertFalse(sink.handleBuffer(a,100,1));assertFalse(old.handleBuffer(b,100,1));
    assertEquals(0,a.position());assertEquals(0,b.position());assertTrue(sink.hasPendingData());assertTrue(old.hasPendingData());
    p.ended=true;op.ended=true;
    assertTrue(sink.handleBuffer(a,100,1));assertTrue(old.handleBuffer(b,100,1));assertEquals(before,now);assertEquals(a.limit(),a.position());
  }
}
