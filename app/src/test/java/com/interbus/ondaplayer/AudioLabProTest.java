package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class AudioLabProTest {
  private AudioLabBackend backend;
  private OndaDspAudioProcessor processor;
  private void create(DspConfig config)throws Exception{
    backend=new AudioLabBackend(config,()->{});OndaLoudness loudness=new OndaLoudness();loudness.setEnabled(false);
    processor=new OndaDspAudioProcessor(loudness,backend);processor.configure(new AudioProcessor.AudioFormat(48000,2,C.ENCODING_PCM_16BIT));processor.flush();
  }
  private short[] process(short[] samples){
    ByteBuffer input=ByteBuffer.allocateDirect(samples.length*2).order(ByteOrder.nativeOrder());for(short v:samples)input.putShort(v);input.flip();processor.queueInput(input);
    ByteBuffer output=processor.getOutput();short[] result=new short[output.remaining()/2];for(int i=0;i<result.length;i++)result[i]=output.getShort();return result;
  }
  private short[] sine(){short[] out=new short[96000];for(int i=0;i<48000;i++){out[2*i]=(short)(3000*Math.sin(2*Math.PI*1000*i/48000));out[2*i+1]=(short)(out[2*i]*.5);}return out;}
  private double gain(short[] input,short[] output){double a=0,b=0;for(int i=48000;i<input.length;i+=2){a+=(double)input[i]*input[i];b+=(double)output[i]*output[i];}return 10*Math.log10(b/a);}
  private JSONObject command(DspConfig config)throws Exception{return new JSONObject().put("settings",DspConfigStore.json(config));}
  private DspConfig eq(double db,double preamp){return DspConfig.parametric(true,new DspConfig.Band[]{new DspConfig.Band("peak",1000,db,4,true)},0,preamp,false);}
  @Test public void parametricAndPreampChangeActualMedia3Pcm()throws Exception{
    create(eq(-6,-6));short[] source=sine();assertEquals(-12,gain(source,process(source)),.08);assertEquals(1,backend.appliedFilters);
    backend.configure(eq(-3,0));assertEquals(-3,gain(source,process(source)),.04);
  }
  @Test public void ABRoundTripPersistsAndDoesNotRecreateProcessor()throws Exception{
    Context context=RuntimeEnvironment.getApplication();DspConfigStore.command(context,command(eq(-6,0)));
    DspConfigStore.command(context,new JSONObject().put("operation","copy").put("slot","B"));DspConfigStore.command(context,command(eq(-12,0)));
    create(DspConfigStore.read(context));short[] source=sine();assertEquals(-12,gain(source,process(source)),.08);
    DspConfig b=DspConfigStore.command(context,new JSONObject().put("operation","select").put("slot","B"));backend.configure(b);assertEquals(-6,gain(source,process(source)),.06);
    DspConfig a=DspConfigStore.command(context,new JSONObject().put("operation","select").put("slot","A"));backend.configure(a);assertEquals(-12,gain(source,process(source)),.08);
    assertEquals(-6,DspConfigStore.readSlot(context,"B").gain(0),0);assertEquals("A",new JSONObject(DspConfigStore.snapshot(context,backend)).getString("activeSlot"));
  }
  @Test public void v1MigrationAndBasicReturnPreserveTheOriginalCurve()throws Exception{
    Context context=RuntimeEnvironment.getApplication();context.getSharedPreferences("onda_audio_lab",0).edit().putString("config","{\"version\":1,\"enabled\":true,\"gains\":[4,-3]}").apply();
    DspConfig original=DspConfigStore.read(context);assertFalse(original.pro);assertEquals(10,original.size());assertEquals(4,original.gain(0),0);
    DspConfigStore.command(context,command(eq(-6,0)));DspConfig basic=DspConfigStore.command(context,new JSONObject().put("operation","basic"));
    assertFalse(basic.pro);assertFalse(basic.enabled);assertEquals(4,basic.gain(0),0);assertEquals(-3,basic.gain(1),0);assertTrue(DspConfigStore.readSlot(context,"A").pro);
  }
  @Test public void invalidRequestsCannotReplaceStoredAudioOrABState()throws Exception{
    Context context=RuntimeEnvironment.getApplication();DspConfigStore.command(context,command(eq(-6,0)));String before=DspConfigStore.json(DspConfigStore.read(context)).toString();
    for(JSONObject invalid:new JSONObject[]{new JSONObject().put("operation","select").put("slot","bad"),new JSONObject().put("settings",new JSONObject().put("version",2).put("pro",true).put("bandCount",64)),new JSONObject().put("settings",new JSONObject().put("version",99))}){
      try{DspConfigStore.command(context,invalid);fail("invalid request accepted");}catch(IllegalArgumentException expected){}
      assertEquals(before,DspConfigStore.json(DspConfigStore.read(context)).toString());
    }
  }
  @Test public void sixtyFourAreRealAndRequireExplicitExperimentalOptIn()throws Exception{
    double[] values=new double[64];java.util.Arrays.fill(values,-3);DspConfig config=DspConfig.graphic(true,64,values,0,0,true);
    create(config);process(sine());assertEquals(64,backend.appliedBands);assertEquals(64,backend.appliedFilters);
    Context context=RuntimeEnvironment.getApplication();DspConfigStore.command(context,command(config));assertEquals(64,DspConfigStore.read(context).size());
    assertTrue(new JSONObject().put("action","audioLab").put("settings",DspConfigStore.json(config)).toString().length()<16384);
  }
  @Test public void linkedLimiterProtectsBothChannelsAndPreservesTheirRatio()throws Exception{
    create(DspConfig.graphic(true,16,null,0,12,false));short[] input=new short[4000];for(int i=0;i<input.length;i+=2){input[i]=16000;input[i+1]=8000;}
    short[] output=process(input);for(int i=2000;i<output.length;i+=2){assertTrue(output[i]>30000);assertTrue(output[i]<=30935);assertEquals(output[i]*.5,output[i+1],1);}
  }
  @Test public void proBypassIsByteExactAfterItsTransition()throws Exception{
    create(eq(-6,0));process(sine());backend.configure(eq(-6,0).withEnabled(false));process(sine());short[] input={-32768,32767,-1,1};assertArrayEquals(input,process(input));assertFalse(backend.processing);
  }
  @Test public void disabledAndOutOfNyquistPeqFiltersAreNotReportedAsProcessed()throws Exception{
    DspConfig config=DspConfig.parametric(true,new DspConfig.Band[]{new DspConfig.Band("peak",1000,-6,1,false),new DspConfig.Band("peak",20000,-6,1,true)},0,0,false);
    create(config);processor.configure(new AudioProcessor.AudioFormat(8000,2,C.ENCODING_PCM_16BIT));processor.flush();process(new short[2048]);assertEquals(1,backend.appliedBands);assertEquals(0,backend.appliedFilters);
  }
  @Test public void disablingAfterLimitingFadesIntoBypassWithoutALastFrameJump()throws Exception{
    DspConfig config=DspConfig.graphic(true,16,null,0,12,false);create(config);
    short[] constant=new short[2048];java.util.Arrays.fill(constant,(short)16000);process(constant);
    backend.configure(config.withEnabled(false));short[] output=process(constant);
    for(int i=2;i<output.length;i+=2)assertTrue("continuous disable envelope",Math.abs(output[i]-output[i-2])<200);
    assertEquals(16000,output[output.length-1]);
  }
}
