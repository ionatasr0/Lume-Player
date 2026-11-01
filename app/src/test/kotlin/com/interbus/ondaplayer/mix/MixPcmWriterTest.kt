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
    @Test fun headerDescribesActualPcmAndRejectsOversizedFiles() {
        val header=MixPcmWriter.wavHeader(48000,2,1000)
        val b=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44,header.size); assertEquals(4036,b.getInt(4)); assertEquals(48000,b.getInt(24)); assertEquals(4000,b.getInt(40))
        try { MixPcmWriter.wavHeader(48000,2,0xffffffffL); fail("Must reject >4GB") } catch(expected: IllegalArgumentException) {}
    }
}
