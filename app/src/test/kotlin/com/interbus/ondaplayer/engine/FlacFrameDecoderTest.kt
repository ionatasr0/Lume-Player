package com.interbus.ondaplayer.engine

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FlacFrameDecoderTest {
    private val decoder = FlacFrameDecoder(FlacStreamInfo(16, 65535, 0, 44100, 1, 16, 0))

    @Test fun reusesCoefficientsAcrossOrdersWithoutChangingPcm() {
        // LPC: 2*s[n-1] - s[n-2], seguido de s[n-1], ambos com resíduo zero.
        val secondOrder = byteArrayOf(-1, -8, 96, 8, 0, 15, 0, 66, 0, 2, 0, 4, 32, 46, 0, 127, -2, 0, 0)
        val firstOrder = byteArrayOf(-1, -8, 96, 8, 0, 15, 0, 64, 0, 3, 16, 32, 7, -1, -16, 0, 0)
        val out = ByteBuffer.allocate(32)
        for ((frame, expected) in listOf(secondOrder to ShortArray(16) { ((it + 1) * 2).toShort() }, firstOrder to ShortArray(16) { 3 })) {
            out.clear()
            assertEquals(16, decoder.decode(frame, frame.size, out))
            out.flip()
            assertArrayEquals(expected, ShortArray(16) { out.short })
        }
    }

    @Test fun rejectsReserved65536SampleBlock() {
        val frame = byteArrayOf(-1, -8, 0x70, 0x08, 0, -1, -1, 0)
        val error = assertThrows(FlacDecodeException::class.java) {
            decoder.decode(frame, frame.size, ByteBuffer.allocate(decoder.maxOutputBytes))
        }
        assertEquals("Bloco maior que o STREAMINFO", error.message)
    }

    @Test fun rejectsNegativeLpcShiftBeforeReadingResiduals() {
        val frame = byteArrayOf(-1, -8, 0x60, 0x08, 0, 15, 0, 0x40, 0, 0, 0x0f, -128)
        val error = assertThrows(FlacDecodeException::class.java) {
            decoder.decode(frame, frame.size, ByteBuffer.allocate(decoder.maxOutputBytes))
        }
        assertEquals("Deslocamento LPC negativo", error.message)
    }
}
