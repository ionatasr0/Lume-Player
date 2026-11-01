package com.interbus.ondaplayer.mix
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
class MixPcmWriterTest {
    @Test fun speedChangesDurationAcrossArbitraryChunks() {
        for(speed in listOf(0.5f,0.75f,1f,1.25f,2f)) {
            val out=ByteArrayOutputStream(); val writer=MixPcmWriter(out,2,speed,null)
            repeat(1000) { writer.frame(floatArrayOf(0.25f,-0.5f)) }; writer.finish()
            assertEquals(kotlin.math.ceil(1000.0/speed).toLong(),writer.frames)
            assertEquals(writer.frames*4,out.size().toLong())
        }
    }
    @Test fun spatialEffectsAreBakedIntoExportWithoutChangingFrameCount() {
        fun render(effects:Boolean):ByteArray {
            val out=ByteArrayOutputStream()
            val dsp=if(effects) com.interbus.ondaplayer.engine.SpatialEffectsDsp(48000,2).apply {
                configure(com.interbus.ondaplayer.data.ReverbSettings(enabled=true),com.interbus.ondaplayer.data.CrossfeedSettings(enabled=true))
            } else null
            val writer=MixPcmWriter(out,2,1f,null,dsp)
            repeat(8000){i->writer.frame(floatArrayOf(if(i==0) 0.5f else 0f,0f))};writer.finish()
            assertEquals(8000,writer.frames)
            return out.toByteArray()
        }
        val dry=render(false);val wet=render(true)
        assertEquals(dry.size,wet.size);assertFalse(dry.contentEquals(wet));assertTrue(wet.drop(800).any{it!=0.toByte()})
    }
    @Test fun headerDescribesActualPcmAndRejectsOversizedFiles() {
        val header=MixPcmWriter.wavHeader(48000,2,1000)
        val b=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44,header.size); assertEquals(4036,b.getInt(4)); assertEquals(48000,b.getInt(24)); assertEquals(4000,b.getInt(40))
        try { MixPcmWriter.wavHeader(48000,2,0xffffffffL); fail("Must reject >4GB") } catch(expected: IllegalArgumentException) {}
    }
}
