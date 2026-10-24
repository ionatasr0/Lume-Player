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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Objetivo 3: compatibilidade por decodificador (qualquer marca), sem lista de modelos. Não emula o MediaCodec físico. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class FlacDecoderCompatibilityTest {
  private static final MediaCodecAdapter ADAPTER=(MediaCodecAdapter)java.lang.reflect.Proxy.newProxyInstance(
      MediaCodecAdapter.class.getClassLoader(),new Class<?>[]{MediaCodecAdapter.class},(p,m,args)->null);
  private static final Set<String> KNOWN=Collections.singleton("c2.sec.flac.decoder");
  @Test public void onlyAudioFromADecoderAlreadyCaughtGetsPcm16(){
    assertTrue(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"c2.sec.flac.decoder",KNOWN));
    assertTrue(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_MPEG,"c2.sec.flac.decoder",KNOWN));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"c2.android.flac.decoder",KNOWN));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.VIDEO_H264,"c2.sec.flac.decoder",KNOWN));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(null,"c2.sec.flac.decoder",KNOWN));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,null,KNOWN));
    assertFalse(FlacDecoderCompatibility.requiresPcm16(MimeTypes.AUDIO_FLAC,"c2.sec.flac.decoder",Collections.emptySet()));
  }
  @Test public void flacPrefersTheAndroidDecodersAndKeepsVendorOnesAsFallback(){
    List<String> listed=Arrays.asList("c2.sec.flac.decoder","OMX.vendor.flac","c2.android.flac.decoder","OMX.google.flac.decoder");
    assertEquals(Arrays.asList("c2.android.flac.decoder","OMX.google.flac.decoder","c2.sec.flac.decoder","OMX.vendor.flac"),
        FlacDecoderCompatibility.preferPlatform(MimeTypes.AUDIO_FLAC,listed,name->name));
    assertEquals(listed,FlacDecoderCompatibility.preferPlatform(MimeTypes.AUDIO_MPEG,listed,name->name));
    assertEquals(Collections.emptyList(),FlacDecoderCompatibility.preferPlatform(MimeTypes.AUDIO_FLAC,Collections.<String>emptyList(),name->name));
  }
  @Test public void rememberedDecodersPersist(){
    android.content.Context context=RuntimeEnvironment.getApplication();
    assertTrue(FlacDecoderCompatibility.knownPcm16(context).isEmpty());
    FlacDecoderCompatibility.rememberPcm16(context,"c2.sec.flac.decoder");FlacDecoderCompatibility.rememberPcm16(context,"");FlacDecoderCompatibility.rememberPcm16(context,null);
    assertEquals(KNOWN,FlacDecoderCompatibility.knownPcm16(context));
  }
  private MediaCodecAdapter.Configuration config(String decoder,String mime,int rate,int bits,int requestedEncoding){
    MediaFormat media=MediaFormat.createAudioFormat(mime,rate,2);
    media.setInteger(MediaFormat.KEY_PCM_ENCODING,requestedEncoding);
    media.setByteBuffer("csd-0",java.nio.ByteBuffer.wrap(new byte[]{1,2,3}));
    Format source=new Format.Builder().setSampleMimeType(mime).setSampleRate(rate).setChannelCount(2).setPcmEncoding(bits).build();
    MediaCodecInfo info=MediaCodecInfo.newInstance(decoder,mime,mime,null,false,true,false,false,false);
    return MediaCodecAdapter.Configuration.createForAudioDecoding(info,media,source,null,null);
  }
  @Test public void requestsPcm16BeforeOpeningOnlyForARememberedDecoder()throws Exception{
    AtomicInteger opened=new AtomicInteger();
    FlacDecoderCompatibility factory=new FlacDecoderCompatibility(c->{
      int expected="c2.sec.flac.decoder".equals(c.codecInfo.name)?C.ENCODING_PCM_16BIT:C.ENCODING_PCM_FLOAT;
      assertEquals(expected,c.mediaFormat.getInteger(MediaFormat.KEY_PCM_ENCODING));
      assertEquals(c.format.sampleRate,c.mediaFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE));
      assertEquals(3,c.mediaFormat.getByteBuffer("csd-0").remaining());
      opened.incrementAndGet();return ADAPTER;
    },()->KNOWN);
    for(String decoder:new String[]{"c2.sec.flac.decoder","c2.android.flac.decoder"})
      for(int[] source:new int[][]{{44100,C.ENCODING_PCM_16BIT},{48000,C.ENCODING_PCM_24BIT},{96000,C.ENCODING_PCM_24BIT}}){
        MediaCodecAdapter.Configuration c=config(decoder,MimeTypes.AUDIO_FLAC,source[0],source[1],C.ENCODING_PCM_FLOAT);
        assertSame(ADAPTER,factory.createAdapter(c));assertEquals(source[1],c.format.pcmEncoding);
      }
    assertEquals(6,opened.get());
    // Pedido de PCM16 (caminho processado) fica como está; erros do delegado sobem.
    factory=new FlacDecoderCompatibility(c->{assertEquals(C.ENCODING_PCM_16BIT,c.mediaFormat.getInteger(MediaFormat.KEY_PCM_ENCODING));return ADAPTER;},()->KNOWN);
    factory.createAdapter(config("c2.android.flac.decoder",MimeTypes.AUDIO_FLAC,48000,C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT));
    IOException error=new IOException("codec unavailable");factory=new FlacDecoderCompatibility(c->{throw error;},()->KNOWN);
    try{factory.createAdapter(config("c2.sec.flac.decoder",MimeTypes.AUDIO_FLAC,48000,C.ENCODING_PCM_16BIT,C.ENCODING_PCM_FLOAT));fail();}catch(IOException actual){assertSame(error,actual);}
  }
  @Test public void normalizationNoLongerBlocksTheFaithfulPath(){
    for(boolean normalization:new boolean[]{false,true}){
      OndaLoudness loud=new OndaLoudness();loud.setEnabled(normalization);
      AudioLabBackend lab=new AudioLabBackend(DspConfig.preset("flat",false),()->{});
      assertTrue(new OndaAudioController.Fidelity().faithful(loud,lab));
    }
  }
  @Test public void productionRenderersUseTheCompatibilityFactory()throws Exception{
    OndaAudioController.LoudnessRenderers renderers=new OndaAudioController.LoudnessRenderers(RuntimeEnvironment.getApplication(),new OndaLoudness(),new AudioLabBackend(DspConfig.preset("flat",false),()->{}));
    Method method=renderers.getClass().getDeclaredMethod("getCodecAdapterFactory");method.setAccessible(true);
    assertTrue(method.invoke(renderers) instanceof FlacDecoderCompatibility);
  }
}
