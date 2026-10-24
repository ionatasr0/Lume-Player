package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.media.MediaFormat;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;

/** Codec configuration tests; these do not emulate the M34's physical MediaCodec output. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class FlacDecoderCompatibilityTest {
  private static final MediaCodecAdapter ADAPTER=(MediaCodecAdapter)java.lang.reflect.Proxy.newProxyInstance(
      MediaCodecAdapter.class.getClassLoader(),new Class<?>[]{MediaCodecAdapter.class},(p,m,args)->null);
  @Test public void workaroundIsLimitedToFlacOnTheReportedDeviceFamily(){
    assertTrue(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"samsung","SM-M346B"));
    assertTrue(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"Samsung","SM-M346B/DS"));
    for(String mime:new String[]{MimeTypes.AUDIO_MPEG,MimeTypes.AUDIO_AAC,MimeTypes.AUDIO_RAW,MimeTypes.VIDEO_H264,null})
      assertFalse(FlacDecoderCompatibility.requiresPcm16(mime,"samsung","SM-M346B"));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"samsung","SM-S921B"));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"other","SM-M346B"));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,null,null));
  }
  private MediaCodecAdapter.Configuration config(String mime,int rate,int bits,int requestedEncoding){
    MediaFormat media=MediaFormat.createAudioFormat(mime,rate,2);
    media.setInteger(MediaFormat.KEY_PCM_ENCODING,requestedEncoding);
    media.setByteBuffer("csd-0",java.nio.ByteBuffer.wrap(new byte[]{1,2,3}));
    Format source=new Format.Builder().setSampleMimeType(mime).setSampleRate(rate).setChannelCount(2).setPcmEncoding(bits).build();
    MediaCodecInfo info=MediaCodecInfo.newInstance("test.decoder",mime,mime,null,false,true,false,false,false);
    return MediaCodecAdapter.Configuration.createForAudioDecoding(info,media,source,null,null);
  }
  @Test public void requestsPcm16BeforeCodecCreationWithoutEnablingNormalization()throws Exception{
    ShadowBuild.setManufacturer("samsung");ShadowBuild.setModel("SM-M346B");
    AtomicInteger opened=new AtomicInteger();
    // The delegate receives the exact Media3 configuration object, modified before it opens the codec.
    FlacDecoderCompatibility factory=new FlacDecoderCompatibility(c->{
      assertEquals(C.ENCODING_PCM_16BIT,c.mediaFormat.getInteger(MediaFormat.KEY_PCM_ENCODING));
      assertEquals(c.format.sampleRate,c.mediaFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE));
      assertEquals(2,c.mediaFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
      assertEquals("test.decoder",c.codecInfo.name);assertEquals(3,c.mediaFormat.getByteBuffer("csd-0").remaining());
      opened.incrementAndGet();return ADAPTER;
    });
    for(boolean normalization:new boolean[]{false,true})for(boolean hires:new boolean[]{false,true}){
      OndaLoudness loud=new OndaLoudness();loud.setEnabled(normalization);
      AudioLabBackend lab=new AudioLabBackend(DspConfig.preset("flat",false),()->{});
      OndaAudioController.Fidelity fidelity=new OndaAudioController.Fidelity();fidelity.hiRes=hires;
      for(int[] source:new int[][]{{44100,C.ENCODING_PCM_16BIT},{48000,C.ENCODING_PCM_24BIT},{96000,C.ENCODING_PCM_24BIT}}){
        MediaCodecAdapter.Configuration c=config(MimeTypes.AUDIO_FLAC,source[0],source[1],fidelity.faithful(loud,lab)?C.ENCODING_PCM_FLOAT:C.ENCODING_PCM_16BIT);
        assertSame(ADAPTER,factory.createAdapter(c));assertEquals(source[1],c.format.pcmEncoding);
        assertEquals(normalization,loud.enabled());assertEquals(1f,loud.boost(),0);
      }
    }
    assertEquals(12,opened.get());
  }
  @Test public void unrelatedFormatsAndDevicesKeepTheRequestedEncodingAndFailuresPropagate()throws Exception{
    ShadowBuild.setManufacturer("samsung");ShadowBuild.setModel("SM-M346B");
    FlacDecoderCompatibility factory=new FlacDecoderCompatibility(c->{
      assertEquals(C.ENCODING_PCM_FLOAT,c.mediaFormat.getInteger(MediaFormat.KEY_PCM_ENCODING));return ADAPTER;
    });
    for(String mime:new String[]{MimeTypes.AUDIO_MPEG,MimeTypes.AUDIO_AAC,MimeTypes.VIDEO_H264})
      factory.createAdapter(config(mime,48000,C.ENCODING_PCM_24BIT,C.ENCODING_PCM_FLOAT));
    ShadowBuild.setModel("SM-S921B");factory.createAdapter(config(MimeTypes.AUDIO_FLAC,96000,C.ENCODING_PCM_24BIT,C.ENCODING_PCM_FLOAT));
    IOException error=new IOException("codec unavailable");factory=new FlacDecoderCompatibility(c->{throw error;});
    try{factory.createAdapter(config(MimeTypes.AUDIO_FLAC,48000,C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT));fail();}catch(IOException actual){assertSame(error,actual);}
  }
  @Test public void productionRenderersUseTheCompatibilityFactory()throws Exception{
    OndaAudioController.LoudnessRenderers renderers=new OndaAudioController.LoudnessRenderers(RuntimeEnvironment.getApplication(),new OndaLoudness(),new AudioLabBackend(DspConfig.preset("flat",false),()->{}));
    Method method=renderers.getClass().getDeclaredMethod("getCodecAdapterFactory");method.setAccessible(true);
    assertTrue(method.invoke(renderers) instanceof FlacDecoderCompatibility);
  }
}
