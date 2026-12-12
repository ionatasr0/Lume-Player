package com.interbus.ondaplayer.engine

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FlacFrameDecoderTest {
    private val decoder = FlacFrameDecoder(FlacStreamInfo(16, 65535, 0, 44100, 1, 16, 0))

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
