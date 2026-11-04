package com.interbus.ondaplayer.engine
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
class FlacPreservationTest {
    internal fun decode(bits: Int): ByteBuffer {
        val info=FlacStreamInfo(16,16,0,48000,2,bits,16)
        val bytes=ByteArrayOutputStream()
        val header=byteArrayOf(0xff.toByte(),0xf8.toByte(),0x60,(0x10 or ((if(bits==16)4 else 6) shl 1)).toByte(),0,15)
        bytes.write(header);bytes.write(crc(header,8,0x07))
        for(value in listOf(1 shl(bits-2),-(1 shl(bits-2)))) {
            bytes.write(0) // Constant subframe.
            for(i in bits/8-1 downTo 0) bytes.write((value shr(i*8)) and 255)
        }
        val footer=crc(bytes.toByteArray(),16,0x8005)
        bytes.write(footer shr 8);bytes.write(footer and 255)
        val frame=bytes.toByteArray();val decoder=FlacFrameDecoder(info)
        val output=ByteBuffer.allocate(decoder.maxOutputBytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16,decoder.decode(frame,frame.size,output));output.flip();return output
    }
    private fun crc(bytes:ByteArray,width:Int,polynomial:Int):Int {
        var crc=0
        for(byte in bytes) {
            crc=crc xor ((byte.toInt() and 255) shl (width-8))
            repeat(8) {crc=if(crc and (1 shl(width-1))!=0) (crc shl 1) xor polynomial else crc shl 1}
            crc=crc and ((1 shl width)-1)
        }
        return crc
    }
    @Test fun existing16BitFlacPathKeepsStereoSamples() {
        val output=decode(16);repeat(16) { assertEquals(16384,output.short.toInt());assertEquals(-16384,output.short.toInt()) }
        assertFalse(output.hasRemaining())
    }
    @Test fun existing24BitFlacPathKeepsFloatOutput() {
        val output=decode(24);repeat(16) { assertEquals(0.5f,output.float,0f);assertEquals(-0.5f,output.float,0f) }
        assertFalse(output.hasRemaining())
    }
}
