package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;

/** Normalização de volume: nível parecido entre músicas altas e baixas, sem estourar e sem degraus. */
public class LoudnessTest {
  private static double rmsDb(double amplitude){return 20*Math.log10(amplitude/Math.sqrt(2));}
  private static double feed(OndaLoudness l,double amplitude,double seconds){
    double ms=amplitude*amplitude/2;float g=1;for(int i=0;i<seconds*50;i++)g=l.update(ms,.02);return 20*Math.log10(g);
  }
  @Test public void quietAndLoudSongsMeetNearTheSameLevel(){
    OndaLoudness quiet=new OndaLoudness(),loud=new OndaLoudness();
    double qa=Math.pow(10,-24/20.0)*Math.sqrt(2),la=Math.pow(10,-9/20.0)*Math.sqrt(2);
    double qg=feed(quiet,qa,12),lg=feed(loud,la,12);
    assertEquals(OndaLoudness.TARGET_DB,rmsDb(qa)+qg,.6);assertEquals(OndaLoudness.TARGET_DB,rmsDb(la)+lg,.6);
    assertTrue("música alta desce rápido",feed(new OndaLoudness(),la,1.5)<-5);
    assertTrue("música baixa sobe devagar (sem susto)",feed(new OndaLoudness(),qa,1)<=OndaLoudness.RISE_DB_PER_S*1+.01);
  }
  @Test public void boostAndCutAreBoundedAndSilenceDoesNotPump(){
    OndaLoudness l=new OndaLoudness();
    assertEquals(OndaLoudness.MAX_BOOST_DB,feed(l,Math.pow(10,-40/20.0),30),.01);
    double before=l.gainDb();feed(l,1e-5,10);assertEquals("silêncio não mexe no ganho",before,l.gainDb(),.01);
    assertEquals(OndaLoudness.MAX_CUT_DB,feed(new OndaLoudness(),1.0,30),.01);
  }
  @Test public void replayGainWinsAndDisablingReturnsToUnity(){
    OndaLoudness l=new OndaLoudness();l.setFixedGain(-6.5);assertEquals(-6.5,feed(l,.5,5),.01);
    l.setEnabled(false);assertEquals(0,feed(l,.5,10),.01);
    assertEquals(-6.52,OndaLoudness.parseReplayGain("-6.52 dB"),1e-9);assertEquals(1.2,OndaLoudness.parseReplayGain("+1,2 dB"),1e-9);
    assertNull(OndaLoudness.parseReplayGain("alto"));assertNull(OndaLoudness.parseReplayGain("-99 dB"));
  }
  @Test public void limiterIsTransparentBelowCeilingAndNeverClips(){
    assertEquals(.5f,OndaLoudness.softLimit(.5f),0);assertEquals(-.8f,OndaLoudness.softLimit(-.8f),0);
    for(float x=0;x<8;x+=.01f){float y=OndaLoudness.softLimit(x);assertTrue(y<=1f);assertTrue(y>=Math.min(x,.89f)-1e-6);}
  }
  @Test public void processorLowersALoudSignalWithoutClipping()throws Exception{
    OndaLoudness l=new OndaLoudness();LoudnessAudioProcessor p=new LoudnessAudioProcessor(l);
    p.configure(new AudioProcessor.AudioFormat(44100,2,C.ENCODING_PCM_16BIT));p.flush();
    int frames=882;double phase=0;double inRms=0,outRms=0;int peak=0;
    for(int block=0;block<300;block++){ // 6 s
      ByteBuffer in=ByteBuffer.allocateDirect(frames*4).order(ByteOrder.nativeOrder());
      for(int f=0;f<frames;f++){short s=(short)(Math.sin(phase)*30000);phase+=2*Math.PI*440/44100;in.putShort(s).putShort(s);}
      in.flip();p.queueInput(in);ByteBuffer out=p.getOutput();
      if(block>=250){for(int i=0;i<frames*2;i++){short o=out.getShort(i*2);peak=Math.max(peak,Math.abs(o));outRms+=(o/32768.0)*(o/32768.0);}inRms+=frames*2*(30000/32768.0)*(30000/32768.0)/2;}
    }
    double reduction=10*Math.log10(outRms/inRms);
    assertTrue("sinal alto foi reduzido: "+reduction,reduction<-5);assertTrue("sem clip: "+peak,peak<32767);
  }
}
