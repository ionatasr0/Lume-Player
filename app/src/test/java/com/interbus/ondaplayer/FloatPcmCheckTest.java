package com.interbus.ondaplayer;

import static org.junit.Assert.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;

/** Correção do aparelho: 16 bits anunciados como float (ruído alto e música 2×) são recusados antes de tocar. */
public class FloatPcmCheckTest {
  private static int verdict(ByteBuffer b){FloatPcmCheck.State s=new FloatPcmCheck.State();int at=b.position();int v=FloatPcmCheck.inspect(b,s);assertEquals("não move a posição",at,b.position());return v;}
  @Test public void realFloatIsAcceptedAndInt16IsRejected(){
    ByteBuffer f=ByteBuffer.allocateDirect(4*4096).order(ByteOrder.nativeOrder());
    for(int i=0;i<4096;i++)f.putFloat((float)(0.5*Math.sin(i*0.07)));f.flip();
    assertEquals(FloatPcmCheck.VALID,verdict(f));
    ByteBuffer s=ByteBuffer.allocateDirect(2*8192).order(ByteOrder.nativeOrder());
    for(int i=0;i<8192;i++)s.putShort((short)(16000*Math.sin(i*0.07)));s.flip();
    assertEquals(FloatPcmCheck.INVALID,verdict(s));
    assertEquals(FloatPcmCheck.UNKNOWN,verdict(ByteBuffer.allocateDirect(8192).order(ByteOrder.nativeOrder())));
  }
  @Test public void suspiciousValues(){
    assertTrue(FloatPcmCheck.suspicious(Float.NaN));assertTrue(FloatPcmCheck.suspicious(Float.POSITIVE_INFINITY));
    assertTrue(FloatPcmCheck.suspicious(10f));assertTrue(FloatPcmCheck.suspicious(1e-30f));
    assertFalse(FloatPcmCheck.suspicious(0f));assertFalse(FloatPcmCheck.suspicious(-0.99f));assertFalse(FloatPcmCheck.suspicious(1.2f));
  }
}
