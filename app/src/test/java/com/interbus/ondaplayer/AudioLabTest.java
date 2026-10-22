package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Exercises the actual Media3 processor and Android preferences, not a fake DSP implementation. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class AudioLabTest {
  private AudioLabBackend backend;
  private OndaDspAudioProcessor processor;
  private OndaDspAudioProcessor create(DspConfig config,int rate,int channels)throws Exception{
    backend=new AudioLabBackend(config,()->{});OndaLoudness loudness=new OndaLoudness();loudness.setEnabled(false);
    processor=new OndaDspAudioProcessor(loudness,backend);
    processor.configure(new AudioProcessor.AudioFormat(rate,channels,C.ENCODING_PCM_16BIT));processor.flush();return processor;
  }
  private short[] process(short[] samples){
    ByteBuffer input=ByteBuffer.allocateDirect(samples.length*2).order(ByteOrder.nativeOrder());for(short v:samples)input.putShort(v);input.flip();
    processor.queueInput(input);assertEquals(input.limit(),input.position());ByteBuffer output=processor.getOutput();short[] result=new short[output.remaining()/2];for(int i=0;i<result.length;i++)result[i]=output.getShort();return result;
  }
  private short[] sine(int samples){short[] out=new short[samples];for(int i=0;i<samples;i++)out[i]=(short)(10000*Math.sin(2*Math.PI*1000*i/48000));return out;}
  @Test public void disabledIsByteExactAndDrainsAtEnd()throws Exception{
    create(DspConfig.preset("flat",false),48000,2);short[] input={-32768,-1,0,1,32767,128};assertArrayEquals(input,process(input));
    assertEquals("OFF",backend.status);processor.queueEndOfStream();processor.getOutput();assertTrue(processor.isEnded());
  }
  @Test public void actualPcmIsFilteredAndStereoChannelsStayIndependent()throws Exception{
    double[] gains=new double[10];gains[5]=-6;create(new DspConfig(true,gains,0,"custom"),48000,2);
    short[] mono=sine(96000),stereo=new short[mono.length*2];for(int i=0;i<mono.length;i++)stereo[2*i]=mono[i];short[] out=process(stereo);double source=0,result=0;
    for(int i=48000;i<mono.length;i++){source+=(double)mono[i]*mono[i];result+=(double)out[2*i]*out[2*i];assertEquals(0,out[2*i+1]);}
    assertEquals(-6,10*Math.log10(result/source),.03);assertEquals("ACTIVE",backend.status);assertEquals(10,backend.appliedBands);assertEquals(1,backend.appliedFilters);
  }
  @Test public void updatesAndDisableApplyWithoutRecreatingTheProcessor()throws Exception{
    create(DspConfig.preset("warm",true),48000,1);process(sine(1024));long before=backend.appliedRevision;
    backend.configure(DspConfig.preset("voice",true));assertEquals("PENDING",backend.status);process(sine(1024));assertTrue(backend.appliedRevision>before);
    backend.configure(DspConfig.preset("flat",false));process(sine(1024));assertFalse(backend.processing);assertEquals("OFF",backend.status);
    short[] input=sine(1024);assertArrayEquals(input,process(input));
  }
  @Test public void latestRapidUpdateWinsAfterBoundedTransitions()throws Exception{
    create(DspConfig.preset("flat",false),48000,1);process(sine(128));
    for(int i=0;i<30;i++){backend.configure(DspConfig.preset(i%2==0?"warm":"voice",true));process(sine(128));}
    backend.configure(DspConfig.preset("flat",false));for(int i=0;i<5;i++)process(sine(512));assertEquals("OFF",backend.status);assertFalse(backend.processing);
  }
  @Test public void resetAndRateChangesDoNotLeakOldFilterState()throws Exception{
    create(DspConfig.preset("warm",true),48000,1);process(sine(4096));processor.flush();assertArrayEquals(new short[512],process(new short[512]));
    processor.configure(new AudioProcessor.AudioFormat(8000,1,C.ENCODING_PCM_16BIT));processor.flush();process(new short[512]);assertEquals(7,backend.appliedBands);
  }
  @Test public void unsupportedMultichannelPassesThroughWithoutFalseActiveState()throws Exception{
    create(DspConfig.preset("warm",true),48000,6);short[] input=sine(600);assertArrayEquals(input,process(input));assertEquals("BYPASSED_UNSUPPORTED",backend.status);assertEquals(0,backend.appliedBands);
  }
  @Test public void extremeBoostStaysWithinPcmBounds()throws Exception{
    double[] gains=new double[10];java.util.Arrays.fill(gains,12);create(new DspConfig(true,gains,6,"custom"),48000,1);short[] out=process(sine(10000));assertEquals(10000,out.length);assertTrue("headroom follows the combined curve",backend.headroomDb<-12&&backend.headroomDb>-40);
  }
  @Test public void malformedFramesAreRejectedRatherThanShiftedAcrossChannels()throws Exception{
    create(DspConfig.preset("flat",true),48000,2);
    try{processor.queueInput(ByteBuffer.allocateDirect(3));fail("partial frame accepted");}catch(IllegalArgumentException expected){}
  }
  @Test public void localSettingsSurviveAColdBackend()throws Exception{
    android.content.Context context=RuntimeEnvironment.getApplication();DspConfig config=new DspConfig(true,new double[]{4,-3},5,"custom");DspConfigStore.save(context,config);
    DspConfig restored=DspConfigStore.read(context);assertTrue(restored.enabled);assertEquals(4,restored.gain(0),0);assertEquals(5,restored.bassDb,0);
    JSONObject pending=new JSONObject(DspConfigStore.snapshot(context,null));assertEquals("PENDING",pending.getString("status"));assertFalse(pending.getBoolean("processing"));assertEquals(0,pending.getInt("bands"));
  }
  @Test public void normalizationBoostIsProtectedAfterTheLabAndDoesNotWrap()throws Exception{
    backend=new AudioLabBackend(DspConfig.preset("flat",true),()->{});
    OndaLoudness loudness=new OndaLoudness();loudness.setEnabled(false);loudness.setBoost(3);
    processor=new OndaDspAudioProcessor(loudness,backend);
    processor.configure(new AudioProcessor.AudioFormat(48000,1,C.ENCODING_PCM_16BIT));processor.flush();
    short[] input=new short[48000];java.util.Arrays.fill(input,(short)16000);
    short[] out=process(input);assertTrue(out[out.length-1]>30000);assertTrue(out[out.length-1]<=32767);
  }
  @Test public void nativeEqStaysSuspendedAcrossSessionAndConfigurationChanges()throws Exception{
    android.content.Context context=RuntimeEnvironment.getApplication();NativeEqualizer eq=new NativeEqualizer(context);
    eq.suspend(true);eq.attach(345);eq.configure(new JSONObject("{\"enabled\":true,\"gains\":[6]}"));
    JSONObject state=new JSONObject(NativeEqualizer.snapshot(context));
    // With no PlaybackService, static snapshot is cold prefs; inspect the actual published native state instead.
    java.lang.reflect.Field f=NativeEqualizer.class.getDeclaredField("live");f.setAccessible(true);state=new JSONObject((String)f.get(null));
    assertEquals("audiolab",state.getString("status"));assertEquals(0,state.getInt("bands"));assertEquals(1,eq.volumeScale(),0);eq.detach();
  }
}
