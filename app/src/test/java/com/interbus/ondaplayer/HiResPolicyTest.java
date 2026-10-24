package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import org.junit.Test;

/** Operação FLAC nativo: regra do caminho fiel (também verificada em tests/flac-native com arquivos reais). */
public class HiResPolicyTest {
  @Test public void faithfulOnlyWhenNothingProcesses(){
    assertTrue(HiResPolicy.faithful(true,false,false,1f,1f));
    assertEquals("Saída em alta resolução desligada",HiResPolicy.blocker(false,false,false,1f,1f));
    assertEquals("Normalização de volume ligada",HiResPolicy.blocker(true,true,false,1f,1f));
    assertEquals("Audio Lab ligado",HiResPolicy.blocker(true,false,true,1f,1f));
    assertEquals("Forçar volume acima de 100%",HiResPolicy.blocker(true,false,false,1.01f,1f));
    assertEquals("Velocidade diferente de 1×",HiResPolicy.blocker(true,false,false,1f,0.75f));
    assertFalse(HiResPolicy.faithful(true,false,false,Float.NaN,1f));
  }
  @Test public void encodingsAndVerdict(){
    assertEquals(24,HiResPolicy.effectiveBits(androidx.media3.common.C.ENCODING_PCM_FLOAT));
    assertEquals(24,HiResPolicy.effectiveBits(androidx.media3.common.C.ENCODING_PCM_24BIT));
    assertEquals(16,HiResPolicy.effectiveBits(androidx.media3.common.C.ENCODING_PCM_16BIT));
    assertEquals("PCM float 32 bits",HiResPolicy.encodingName(android.media.AudioFormat.ENCODING_PCM_FLOAT));
    assertEquals("Reduzido de 24 para 16 bits antes do Android",HiResPolicy.verdict(24,16,false));
    assertEquals("Entregue ao Android sem reduzir bits",HiResPolicy.verdict(24,24,false));
    assertEquals("Entregue ao Android sem reduzir bits",HiResPolicy.verdict(16,16,false));
  }
}
