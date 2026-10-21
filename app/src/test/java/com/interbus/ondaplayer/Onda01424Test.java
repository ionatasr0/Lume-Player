package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** 0.14.2.4: regras de cortar áudio, velocidade guardada e nomes dos arquivos criados pelo Onda. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,35})
public class Onda01424Test {
  @Test public void trimRangeIsBetweenOneSecondAndThirtyMinutesInsideTheSong(){
    assertTrue(NativeTrimmer.validRange(0,30_000,200_000));
    assertTrue("toque típico",NativeTrimmer.validRange(60_000,90_000,200_000));
    assertTrue("duração desconhecida",NativeTrimmer.validRange(10_000,20_000,0));
    assertTrue("arredondamento no fim",NativeTrimmer.validRange(190_000,200_300,200_000));
    assertFalse("menos de 1 s",NativeTrimmer.validRange(10_000,10_500,200_000));
    assertFalse("fim antes do início",NativeTrimmer.validRange(50_000,40_000,200_000));
    assertFalse("início negativo",NativeTrimmer.validRange(-1,5_000,200_000));
    assertFalse("depois do fim da música",NativeTrimmer.validRange(190_000,210_000,200_000));
    assertFalse("mais de 30 min",NativeTrimmer.validRange(0,30*60_000L+1,0));
  }
  @Test public void speedIsClampedAndRemembered(){
    assertEquals(1f,PlaybackService.clampSpeed(Float.NaN),0);
    assertEquals(.5f,PlaybackService.clampSpeed(.1f),0);
    assertEquals(2f,PlaybackService.clampSpeed(4f),0);
    assertEquals(1.25f,PlaybackService.clampSpeed(1.25f),0);
    Context context=RuntimeEnvironment.getApplication();
    assertEquals("padrão é 1×",1f,PlaybackService.speed(context),0);
    PlaybackService.setSpeed(context,1.5f);assertEquals(1.5f,PlaybackService.speed(context),0);
    PlaybackService.setSpeed(context,9f);assertEquals(2f,PlaybackService.speed(context),0);
    PlaybackService.setSpeed(context,1f);
  }
  @Test public void savedFilesGetSafeNames(){
    assertEquals("AC DC - Back in Black",MediaSaver.safeName("AC/DC - Back in Black",""));
    assertEquals("Trecho do Onda",MediaSaver.safeName("  /\\:*  ","Trecho do Onda"));
    assertEquals("Trecho do Onda",MediaSaver.safeName(null,"Trecho do Onda"));
    assertEquals(80,MediaSaver.safeName("a".repeat(200),"x").length());
    assertFalse(MediaSaver.safeName("linha\nnova","x").contains("\n"));
  }
  @Test public void storyCardsShareAsJpegWithPrivateNames(){
    String id="0123abcd-0123-4567-89ab-0123456789ab";
    assertTrue(ShareImagePolicy.validName(id+".jpg"));assertTrue(ShareImagePolicy.validName(id+".png"));
    assertFalse(ShareImagePolicy.validName("../"+id+".jpg"));assertFalse(ShareImagePolicy.validName(id+".jpeg"));
    assertEquals("image/jpeg",ShareImagePolicy.mime(id+".jpg"));assertEquals("image/png",ShareImagePolicy.mime(id+".png"));
    assertEquals(1080,ShareImagePolicy.STORY_WIDTH);assertEquals(1920,ShareImagePolicy.STORY_HEIGHT);
  }
}
