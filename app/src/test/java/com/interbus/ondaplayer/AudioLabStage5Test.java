package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class AudioLabStage5Test {
  private static final class Pipeline {
    final AudioLabBackend backend;
    final OndaDspAudioProcessor processor;
    Pipeline(DspConfig config,int rate,int channels)throws Exception{
      backend=new AudioLabBackend(config,()->{});OndaLoudness loudness=new OndaLoudness();loudness.setEnabled(false);
      processor=new OndaDspAudioProcessor(loudness,backend);format(rate,channels);
    }
    void format(int rate,int channels)throws Exception{processor.configure(new AudioProcessor.AudioFormat(rate,channels,C.ENCODING_PCM_16BIT));processor.flush();}
    short[] push(short[] samples){
      ByteBuffer input=ByteBuffer.allocateDirect(samples.length*2).order(ByteOrder.nativeOrder());for(short s:samples)input.putShort(s);input.flip();processor.queueInput(input);
      ByteBuffer out=processor.getOutput();short[] result=new short[out.remaining()/2];for(int i=0;i<result.length;i++)result[i]=out.getShort();return result;
    }
  }
  private static DspConfig flat(){return DspConfig.graphic(true,16,null,0,0,false);}
  @Test public void reEnablingAfterLimitingDoesNotReuseAnOldAttenuationOrJump()throws Exception{
    Pipeline p=new Pipeline(DspConfig.graphic(true,16,null,0,12,false),48000,2);short[] dc=new short[4096];Arrays.fill(dc,(short)16000);
    short[] limited=p.push(dc);assertTrue(limited[limited.length-1]>30000);
    p.backend.configure(flat().withEnabled(false));assertEquals(16000,p.push(dc)[dc.length-1]);
    p.backend.configure(flat());short[] enabled=p.push(dc);
    for(short s:enabled)assertEquals("unity Pro must not inherit the previous limiter envelope",16000,s,1);
  }
  @Test public void samplePeakStateAlsoClearsWhenReturningToTheBasicLab()throws Exception{
    Pipeline p=new Pipeline(DspConfig.graphic(true,16,null,0,12,false),44100,1);short[] dc=new short[4096];Arrays.fill(dc,(short)16000);p.push(dc);
    p.backend.configure(DspConfig.preset("flat",true));p.push(dc);p.backend.configure(flat());for(short s:p.push(dc))assertEquals(16000,s,1);
  }
  @Test public void arbitraryPcmBufferBoundariesDoNotChangeTheDspResult()throws Exception{
    for(int count:new int[]{10,16,31,64}){
      double[] gains=new double[count];for(int i=0;i<count;i++)gains[i]=i%2==0?-3:2;
      DspConfig config=DspConfig.graphic(true,count,gains,2,6,count==64).withEffects(.3,.4);
      Pipeline whole=new Pipeline(config,48000,2),split=new Pipeline(config,48000,2);
      short[] signal=new short[48000];for(int i=0;i<signal.length;i++)signal[i]=(short)(Math.sin(i*.173)*22000+Math.cos(i*.023)*7000);
      short[] expected=whole.push(signal),actual=new short[signal.length];int cursor=0,index=0;
      int[] chunks={1,7,128,960,31,2048,257};
      while(cursor<signal.length){int length=Math.min(chunks[index++%chunks.length]*2,signal.length-cursor);short[] out=split.push(Arrays.copyOfRange(signal,cursor,cursor+length));System.arraycopy(out,0,actual,cursor,out.length);cursor+=length;}
      assertArrayEquals("PCM partition invariance for "+count+" real bands + FX + limiter",expected,actual);
    }
  }
  @Test public void changingRateChannelsAndSeekingCannotLeakOldReverbOrSpectrum()throws Exception{
    Pipeline p=new Pipeline(flat().withEffects(.5,.6),8000,1);short[] signal=new short[8000];signal[0]=20000;p.backend.spectrum.lease(true);p.push(signal);assertNotNull(p.backend.spectrum.latest());
    for(int rate:new int[]{44100,48000,96000,192000}){
      p.format(rate,2);assertNull(p.backend.spectrum.latest());short[] silence=p.push(new short[4096]);for(short s:silence)assertEquals(0,s);
      assertEquals(rate,p.backend.sampleRate);assertEquals("ACTIVE",p.backend.status);
    }
    p.processor.reset();assertNull(p.backend.spectrum.latest());assertFalse(p.backend.processing);
  }
  @Test public void reapplyingAnUnchangedLowFrequencyEqDoesNotRestartFilterRinging()throws Exception{
    DspConfig config=DspConfig.parametric(true,new DspConfig.Band[]{new DspConfig.Band("peak",31,-12,10,true)},0,0,false);
    Pipeline reference=new Pipeline(config,48000,2),edited=new Pipeline(config,48000,2);
    for(int block=0;block<100;block++){
      short[] samples=new short[1024];for(int i=0;i<512;i++){samples[2*i]=(short)(12000*Math.sin(2*Math.PI*31*(block*512+i)/48000));samples[2*i+1]=(short)-samples[2*i];}
      if(block>5)edited.backend.configure(config.withEffects(0,0));
      assertArrayEquals("control-only edits must not reset a high-Q bass filter",reference.push(samples),edited.push(samples));
    }
  }
  @Test public void staleAcksCannotAnnounceAnObsoleteRequestedConfiguration()throws Exception{
    AudioLabBackend backend=new AudioLabBackend(flat(),()->{});backend.prepare(48000,2);BiquadCascade old=backend.requested();backend.configure(flat().withEffects(.3,.4));backend.applied(old,true);
    assertEquals("PENDING",backend.status);backend.applied(backend.requested(),true);assertEquals("ACTIVE",backend.status);
  }
}
