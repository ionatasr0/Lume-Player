package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class DspBypassTest {
  @Test public void rmsIsOnlyNeededForAutomaticNormalization(){
    OndaLoudness loud=new OndaLoudness();assertTrue(loud.measurementRequired());
    loud.setFixedGain(-6.0);assertFalse(loud.measurementRequired());
    loud.setFixedGain(null);assertTrue(loud.measurementRequired());
    loud.setEnabled(false);loud.setBoost(2f);assertFalse(loud.measurementRequired());
    loud.reset();assertFalse(loud.measurementRequired());
  }
  @Test public void idleCopyPreservesEverySampleBufferOwnershipCountersAndSpectrum()throws Exception{
    for(int channels:new int[]{1,2,6})for(int rate:new int[]{8000,44100,96000})for(boolean direct:new boolean[]{false,true}){
      OndaLoudness loud=new OndaLoudness();loud.setEnabled(false);
      AudioLabBackend lab=new AudioLabBackend(DspConfig.preset("flat",false),()->{});
      OndaDspAudioProcessor dsp=new OndaDspAudioProcessor(loud,lab);
      dsp.configure(new AudioProcessor.AudioFormat(rate,channels,C.ENCODING_PCM_16BIT));dsp.flush();lab.spectrum.lease(true);
      int bytes=2048*channels*2;ByteBuffer input=(direct?ByteBuffer.allocateDirect(bytes+8):ByteBuffer.allocate(bytes+8)).order(ByteOrder.nativeOrder());
      input.position(4);for(int i=0;i<bytes/2;i++)input.putShort((short)(i*127));input.limit(bytes+4);input.position(4);
      byte[] expected=new byte[bytes];input.duplicate().get(expected);
      dsp.queueInput(input);assertEquals(input.limit(),input.position());ByteBuffer output=dsp.getOutput();byte[] actual=new byte[output.remaining()];output.duplicate().get(actual);
      assertArrayEquals(expected,actual);input.put(4,(byte)99);assertEquals(expected[0],output.get(0));
      assertEquals(2048,lab.processedFrames);assertEquals("OFF",lab.status);assertFalse(lab.processing);
      if(channels<=2)assertNotNull(lab.spectrum.latest());else assertNull(lab.spectrum.latest());
      output.position(output.limit());dsp.queueEndOfStream();dsp.getOutput();assertTrue(dsp.isEnded());dsp.reset();
    }
  }
}
