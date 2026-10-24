package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Frozen 902a201 Java engines are the oracle; production Kotlin must preserve samples and state. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class PlaybackCoreEquivalenceTest {
  @Test public void loudnessMatchesJavaBitForBitAcrossSettingsAndTrackTransitions(){
    OndaLoudness actual=new OndaLoudness();OndaLoudnessOriginal expected=new OndaLoudnessOriginal();Random random=new Random(902201);
    for(int i=0;i<12000;i++){
      if(i%83==0){boolean on=random.nextBoolean();actual.setEnabled(on);expected.setEnabled(on);}
      if(i%137==0){float boost=(random.nextFloat()*5)-1;actual.setBoost(boost);expected.setBoost(boost);}
      if(i%251==0){Double gain=random.nextBoolean()?null:random.nextDouble()*60-30;actual.setFixedGain(gain);expected.setFixedGain(gain);}
      if(i%503==0){actual.reset();expected.reset();}
      double energy=i%17==0?0:Math.pow(10,-random.nextDouble()*10),seconds=(1+random.nextInt(2048))/48000.0;
      assertEquals(Float.floatToIntBits(expected.update(energy,seconds)),Float.floatToIntBits(actual.update(energy,seconds)));
      assertEquals(Double.doubleToLongBits(expected.gainDb()),Double.doubleToLongBits(actual.gainDb()));
    }
    for(float value:new float[]{Float.NaN,Float.NEGATIVE_INFINITY,-1,0,1,1.005f,2.999f,3,Float.POSITIVE_INFINITY}){
      assertEquals(Float.floatToIntBits(OndaLoudnessOriginal.clampBoost(value)),Float.floatToIntBits(OndaLoudness.clampBoost(value)));
      assertEquals(Float.floatToIntBits(OndaLoudnessOriginal.softLimit(value)),Float.floatToIntBits(OndaLoudness.softLimit(value)));
    }
    for(String text:new String[]{null,"", "-6.52 dB","+1,2 dB","-3","alto","-99 dB","30 dB","30.01 dB"})
      assertEquals(OndaLoudnessOriginal.parseReplayGain(text),OndaLoudness.parseReplayGain(text));
  }

  @Test public void pcmAndBackendMatchJavaDuringLabProAndNormalizationTransitions()throws Exception{
    for(int channels:new int[]{1,2,6})for(int rate:new int[]{8000,44100,96000}){
      OndaLoudness loud=new OndaLoudness();OndaLoudnessOriginal oldLoud=new OndaLoudnessOriginal();
      AudioLabBackend lab=new AudioLabBackend(DspConfig.preset("flat",false),()->{});
      AudioLabBackendOriginal oldLab=new AudioLabBackendOriginal(DspConfig.preset("flat",false),()->{});
      OndaDspAudioProcessor dsp=new OndaDspAudioProcessor(loud,lab);
      OndaDspAudioProcessorOriginal oldDsp=new OndaDspAudioProcessorOriginal(oldLoud,oldLab);
      AudioProcessor.AudioFormat format=new AudioProcessor.AudioFormat(rate,channels,C.ENCODING_PCM_16BIT);
      dsp.configure(format);oldDsp.configure(format);dsp.flush();oldDsp.flush();Random random=new Random(rate+channels);
      for(int block=0;block<60;block++){
        if(block%10==0){
          boolean enabled=block%30!=0,pro=block%20!=0;
          double[] gains={3,-4,2,0,5,-2,1,0,0,-3};
          DspConfig config=pro?DspConfig.graphic(enabled,16,gains,2,-3,false).withEffects(.1,.2):new DspConfig(enabled,gains,2,"custom");
          lab.configure(config);oldLab.configure(config);
          loud.setEnabled(block%20==0);oldLoud.setEnabled(block%20==0);
          loud.setBoost(block%20==0?1.5f:1f);oldLoud.setBoost(block%20==0?1.5f:1f);
        }
        int count=channels*257;ByteBuffer a=ByteBuffer.allocateDirect(count*2).order(ByteOrder.nativeOrder());
        for(int i=0;i<count;i++)a.putShort((short)(random.nextInt(60001)-30000));a.flip();
        ByteBuffer b=ByteBuffer.allocateDirect(a.remaining()).order(ByteOrder.nativeOrder());b.put(a.duplicate()).flip();
        dsp.queueInput(a);oldDsp.queueInput(b);assertEquals(a.position(),b.position());
        ByteBuffer x=dsp.getOutput(),y=oldDsp.getOutput();assertEquals(y.remaining(),x.remaining());
        while(x.hasRemaining())assertEquals("rate="+rate+" channels="+channels+" block="+block,y.get(),x.get());
        assertEquals(oldLab.status,lab.status);assertEquals(oldLab.appliedRevision,lab.appliedRevision);
        assertEquals(oldLab.processing,lab.processing);assertEquals(oldLab.processedFrames,lab.processedFrames);
        assertEquals(oldLab.appliedBands,lab.appliedBands);assertEquals(oldLab.appliedFilters,lab.appliedFilters);
        assertEquals(oldLab.headroomDb,lab.headroomDb,0);
        if(block==29){dsp.flush();oldDsp.flush();}
      }
      dsp.queueEndOfStream();oldDsp.queueEndOfStream();dsp.getOutput();oldDsp.getOutput();assertEquals(oldDsp.isEnded(),dsp.isEnded());
      dsp.reset();oldDsp.reset();assertEquals(oldLab.status,lab.status);
    }
  }
}
