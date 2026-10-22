package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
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

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class AudioLabStage4Test {
  private AudioLabBackend backend;
  private OndaDspAudioProcessor processor;
  private final Context context=RuntimeEnvironment.getApplication();
  private DspConfig config(double reverb,double cross){return DspConfig.graphic(true,16,null,0,0,false).withEffects(reverb,cross);}
  private void create(DspConfig config,int channels)throws Exception{
    backend=new AudioLabBackend(config,()->{});OndaLoudness loudness=new OndaLoudness();loudness.setEnabled(false);
    processor=new OndaDspAudioProcessor(loudness,backend);processor.configure(new AudioProcessor.AudioFormat(48000,channels,C.ENCODING_PCM_16BIT));processor.flush();
  }
  private short[] process(short[] samples){
    ByteBuffer input=ByteBuffer.allocateDirect(samples.length*2).order(ByteOrder.nativeOrder());for(short s:samples)input.putShort(s);input.flip();processor.queueInput(input);
    ByteBuffer out=processor.getOutput();short[] result=new short[out.remaining()/2];for(int i=0;i<result.length;i++)result[i]=out.getShort();return result;
  }
  private void save(DspConfig config)throws Exception{DspConfigStore.command(context,new JSONObject().put("settings",DspConfigStore.json(config)));}
  @Test public void actualMedia3RoomHasTailAndFlushClearsIt()throws Exception{
    create(config(.5,0),2);process(new short[48000]);short[] impulse=new short[48000];impulse[0]=16000;short[] out=process(impulse);long energy=0;
    for(int i=4800;i<out.length;i+=2)energy+=(long)out[i]*out[i];assertTrue(energy>10000);
    processor.flush();out=process(new short[48000]);for(short s:out)assertEquals(0,s);
    processor.queueEndOfStream();assertTrue(processor.isEnded()); // No fabricated PCM or track-duration extension.
  }
  @Test public void roomAndCrossfeedUseTheExistingLinkedLimiterAndBypass()throws Exception{
    create(DspConfig.graphic(true,16,null,0,12,false).withEffects(.5,.6),2);
    short[] input=new short[48000];java.util.Arrays.fill(input,(short)30000);short[] out=process(input);for(short s:out)assertTrue(Math.abs((int)s)<=30935);
    backend.configure(config(.5,.6).withEnabled(false));process(new short[48000]);short[] exact={-32768,32767,20,-20};assertArrayEquals(exact,process(exact));
  }
  @Test public void realTapReadsPostLimiterPcmWithoutChangingOutput()throws Exception{
    create(config(0,.6),2);backend.spectrum.lease(true);short[] input=new short[4096];for(int i=0;i<input.length;i+=2)input[i]=8000;
    short[] out=process(input);SpectrumTap.Window window=backend.spectrum.latest();assertNotNull(window);assertEquals(48000,window.rate);
    for(int i=0;i<window.samples.length;i++)assertEquals(out[out.length-window.samples.length+i],window.samples[i]);assertTrue(window.samples[1]>0);
    processor.flush();assertNull(backend.spectrum.latest());
  }
  @Test public void monoCrossfeedIsDryAndUnsupportedChannelsDoNotCapture()throws Exception{
    create(config(0,.6),1);short[] input=new short[4096];java.util.Arrays.fill(input,(short)4000);short[] out=process(input);assertEquals(4000,out[out.length-1],1);
    processor.configure(new AudioProcessor.AudioFormat(48000,6,C.ENCODING_PCM_16BIT));processor.flush();backend.spectrum.lease(true);process(new short[6000]);assertNull(backend.spectrum.latest());assertEquals("BYPASSED_UNSUPPORTED",backend.status);
  }
  @Test public void v2MigrationAndABRoundTripPreserveEffects()throws Exception{
    DspConfig old=DspConfigStore.clean(new JSONObject("{\"version\":2,\"pro\":true,\"bandCount\":31,\"enabled\":true}"));assertEquals(0,old.reverb,0);assertEquals(0,old.crossfeed,0);
    save(config(.3,.4));DspConfigStore.command(context,new JSONObject().put("operation","copy").put("slot","B"));save(config(0,0));
    DspConfig selected=DspConfigStore.command(context,new JSONObject().put("operation","select").put("slot","B"));assertEquals(.3,selected.reverb,0);assertEquals(.4,selected.crossfeed,0);
    assertEquals(3,DspConfigStore.json(selected).getInt("version"));assertEquals(.3,DspConfigStore.read(context).reverb,0);
  }
  @Test public void userPresetImportIsAtomicAndNeverEnablesAudio()throws Exception{
    save(config(.3,.4));String live=DspConfigStore.json(DspConfigStore.read(context)).toString();
    JSONObject result=new JSONObject(DspPresetStore.command(context,"save",new JSONObject().put("name","Meu som").put("settings",DspConfigStore.json(config(.2,.5))).toString()));
    assertFalse(result.has("error"));JSONObject stored=result.getJSONArray("presets").getJSONObject(0);assertFalse(stored.getJSONObject("settings").getBoolean("enabled"));
    assertEquals(.5,stored.getJSONObject("settings").getJSONObject("effects").getDouble("crossfeed"),0);assertEquals(live,DspConfigStore.json(DspConfigStore.read(context)).toString());
    JSONObject invalid=new JSONObject().put("name","Inválido").put("settings",new JSONObject().put("pro",true).put("version",99));
    assertTrue(new JSONObject(DspPresetStore.command(context,"save",invalid.toString())).has("error"));
    assertEquals(1,new JSONObject(DspPresetStore.command(context,"list","{}")).getJSONArray("presets").length());
    DspPresetStore.command(context,"delete",new JSONObject().put("id",stored.getString("id")).toString());assertEquals(0,new JSONObject(DspPresetStore.command(context,"list","{}")).getJSONArray("presets").length());
  }
  @Test public void userPresetsAreBoundedAndCannotOverflowTheLiveBridge()throws Exception{
    String payload=new JSONObject().put("name","Teste").put("settings",DspConfigStore.json(config(.1,.2))).toString();
    for(int i=0;i<24;i++)assertFalse(new JSONObject(DspPresetStore.command(context,"save",payload)).has("error"));
    assertTrue(new JSONObject(DspPresetStore.command(context,"save",payload)).has("error"));
    assertEquals(24,new JSONObject(DspPresetStore.command(context,"list","{}")).getJSONArray("presets").length());
    DspConfig full=DspConfig.parametric(true,new DspConfig.Band[0],0,0,true).withEffects(.5,.6);
    DspConfig.Band[] bands=new DspConfig.Band[64];for(int i=0;i<64;i++)bands[i]=new DspConfig.Band("highShelf",1000.123456789,23.123456789,9.123456789,true);
    full=DspConfig.parametric(true,bands,6,12,true).withEffects(.5,.6);
    assertTrue(new JSONObject().put("action","audioLab").put("settings",DspConfigStore.json(full)).toString().length()<16384);
  }
}
