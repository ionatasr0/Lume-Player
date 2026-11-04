package com.interbus.ondaplayer.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class FlacValidationTest {
    private fun crc(bytes: ByteArray, width: Int, polynomial: Int): Int {
        var value = 0
        for (byte in bytes) {
            value = value xor ((byte.toInt() and 255) shl (width - 8))
            repeat(8) { value = if (value and (1 shl (width - 1)) != 0) (value shl 1) xor polynomial else value shl 1 }
            value = value and ((1 shl width) - 1)
        }
        return value
    }

    private class Bits {
        val bytes = ByteArrayOutputStream()
        var value = 0; var count = 0
        fun put(v: Int, n: Int) {
            for (i in n - 1 downTo 0) {
                value = (value shl 1) or ((v ushr i) and 1)
                if (++count == 8) { bytes.write(value); value=0; count=0 }
            }
        }
        fun finish(): ByteArray { if (count > 0) put(0, 8-count); return bytes.toByteArray() }
    }

    internal fun frame(lpc: Boolean = false, warmup: Int = 1): ByteArray {
        val h = byteArrayOf(0xff.toByte(), 0xf8.toByte(), 0x60, 0x08, 0, 15)
        val header = h + crc(h, 8, 7).toByte()
        val b = Bits()
        if (lpc) {
            b.put(0,1); b.put(32,6); b.put(0,1) // LPC, order 1.
            b.put(warmup,16); b.put(0,4); b.put(-1,5); b.put(-1,1)
            b.put(0,2); b.put(0,4); b.put(0,4) // Rice 0, one partition.
            repeat(15) { b.put(1,1) } // Zero residuals: s[n] = -2*s[n-1].
        } else { b.put(0,8); b.put(warmup,16) }
        val data = header + b.finish()
        val checksum = crc(data,16,0x8005)
        return data + byteArrayOf((checksum shr 8).toByte(), checksum.toByte())
    }

    private fun decoder(bits: Int = 16) = FlacFrameDecoder(FlacStreamInfo(16,16,0,44100,1,bits,16))

    private fun rejected(bytes: ByteArray, bits: Int = 16) {
        val output = ByteBuffer.allocate(128)
        try { decoder(bits).decode(bytes, bytes.size, output); fail("Invalid FLAC must fail before emitting PCM") }
        catch (expected: FlacDecodeException) { assertEquals(0, output.position()) }
    }

    @Test fun truncatedOrCorruptedFramesFailBeforeEmittingSamples() {
        val good=frame()
        rejected(good.copyOf(good.size-1))
        rejected(good.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 1).toByte() })
        rejected(good.copyOf().apply { this[7] = 1 })
        rejected(good.copyOf().apply { this[6] = (this[6].toInt() xor 1).toByte() })
    }

    @Test fun headerDepthCannotChangePcmScaleRelativeToStreamInfo() { rejected(frame(),24) }

    @Test fun predictorOverflowIsRejectedInsteadOfWrappingToPcm16() { rejected(frame(lpc=true,warmup=32767)) }

    @Test fun negativeLpcShiftUsesLeftShiftAndRetainsSignedSamples() {
        val bytes=frame(lpc=true)
        val output=ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16,decoder().decode(bytes,bytes.size,output)); output.flip()
        var expected=1
        repeat(16) { assertEquals(expected,output.short.toInt()); expected *= -2 }
        assertFalse(output.hasRemaining())
    }

    @Test fun integrityAndScaleFailuresCannotBeRetriedThroughTheSystemDecoder() {
        assertFalse(allowsSystemDecoderFallback(RuntimeException(OndaFlacException("Frame inválido",FlacDecodeException("CRC/escala")))))
        assertTrue(allowsSystemDecoderFallback(RuntimeException(OndaFlacException("Falha operacional",IllegalStateException("decoder")))))
        assertFalse(allowsSystemDecoderFallback(IllegalStateException("AudioTrack indisponível")))
    }
}
