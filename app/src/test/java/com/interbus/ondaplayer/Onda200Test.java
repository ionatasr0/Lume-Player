package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** 0.200.21.10b1: fade in/out (Onda Labs), Forçar volume até 300% e pastas das músicas antigas. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class Onda200Test {
  @Test public void fadeRisesAtTheStartAndFallsBeforeTheEnd(){
    assertEquals(0f,FadePolicy.gain(0,0,200_000,3000),1e-4);
    assertEquals("meio da entrada",Math.sin(Math.PI/4),FadePolicy.gain(1500,1500,200_000,3000),1e-3);
    assertEquals(1f,FadePolicy.gain(5000,60_000,200_000,3000),0);
    assertEquals("meio da saída",Math.sin(Math.PI/4),FadePolicy.gain(99_000,198_500,200_000,3000),1e-3);
    assertEquals(0f,FadePolicy.gain(99_000,200_000,200_000,3000),1e-4);
    assertEquals("duração desconhecida: sem fade out",1f,FadePolicy.gain(9000,500_000,0,3000),0);
    assertEquals("vinheta curta: sem fade out",1f,FadePolicy.gain(9000,4000,5000,3000),0);
    assertEquals(FadePolicy.MIN_MS,FadePolicy.clamp(10));assertEquals(FadePolicy.MAX_MS,FadePolicy.clamp(99_000));
  }
  @Test public void fadeSettingsAreRemembered(){
    Context context=RuntimeEnvironment.getApplication();
    assertFalse("fade começa desligado",PlaybackService.fadeEnabled(context));assertEquals(FadePolicy.DEFAULT_MS,PlaybackService.fadeMs(context));
    PlaybackService.setFade(context,true,6000);assertTrue(PlaybackService.fadeEnabled(context));assertEquals(6000,PlaybackService.fadeMs(context));
    PlaybackService.setFade(context,false,FadePolicy.DEFAULT_MS);
  }
  @Test public void boostGoesUpToThreeTimesAndStillLimitsPeaks(){
    assertEquals(1f,OndaLoudness.clampBoost(.2f),0);assertEquals(3f,OndaLoudness.clampBoost(9f),0);assertEquals(1f,OndaLoudness.clampBoost(Float.NaN),0);
    OndaLoudness l=new OndaLoudness();l.setEnabled(false);
    assertEquals("sem normalização e sem boost: 1×",1f,l.update(.01,.02),1e-6);
    l.setBoost(3f);assertEquals("300% da faixa original",3f,l.update(.01,.02),1e-5);
    assertTrue("o pico nunca passa de 1,0 (distorce, mas não estoura)",Math.abs(OndaLoudness.softLimit(.9f*3f))<=1f);
    Context context=RuntimeEnvironment.getApplication();
    PlaybackService.setBoost(context,2.5f);assertEquals(2.5f,PlaybackService.boost(context),0);PlaybackService.setBoost(context,1f);
  }
  @Test public void oldMediaStoreSongsGetTheirFolder()throws Exception{
    JSONObject internal=NativeFolders.fromAbsolute("/storage/emulated/0/Music/Rock/x.mp3");
    assertEquals("Armazenamento interno",internal.getString("storage"));assertEquals("[\"Music\",\"Rock\"]",internal.getJSONArray("parts").toString());
    JSONObject sd=NativeFolders.fromAbsolute("/storage/1234-ABCD/Forro/y.mp3");assertEquals("Cartão SD",sd.getString("storage"));
    assertNull(NativeFolders.fromAbsolute("/data/x.mp3"));
    JSONObject modern=NativeFolders.fromRelative("Download/WhatsApp Audio/","external_primary");
    assertEquals("[\"Download\",\"WhatsApp Audio\"]",modern.getJSONArray("parts").toString());
    assertEquals("Cartão SD",NativeFolders.fromRelative("Musicas/","1234-abcd").getString("storage"));
  }
}
