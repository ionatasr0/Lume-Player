package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

/** These tests also run without a host native library in the regular Android Gradle JVM suite. */
class OndaFlacDecoderTest {
    @Test fun rejectsLossyContentBeforeLoadingTheDecoder() {
        val result = OndaFlacDecoder.decode({ ByteArrayInputStream("OggS".toByteArray()) }) {
            fail("Invalid source cannot emit PCM"); true
        } as OndaFlacDecoder.Result.Failed
        assertEquals("NOT_NATIVE_FLAC", result.code)
    }
    @Test fun rejectsUnsupportedBitDepthWithoutConvertingIt() {
        val result = OndaFlacDecoder.decode({
            ByteArrayInputStream(FlacFixture.flac(bits = 32) + byteArrayOf(0xff.toByte(), 0xf8.toByte()))
        }) { fail("32-bit source must not be silently converted"); true } as OndaFlacDecoder.Result.Failed
        assertEquals("UNSUPPORTED_BIT_DEPTH", result.code)
    }
    @Test fun cancellationDuringPreflightClosesTheStream() {
        val token = OndaFlacDecoder.Cancellation()
        var closed = false
        val result = OndaFlacDecoder.decode({
            object : ByteArrayInputStream(FlacFixture.flac()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    token.cancel()
                    return super.read(b, off, minOf(len, 1))
                }
                override fun close() { closed = true }
            }
        }, token) { fail("Cancelled preflight cannot emit PCM"); true }
        assertEquals(OndaFlacDecoder.Result.Cancelled(0), result)
        assertTrue(closed)
    }
    @Test fun reportsPreflightIoAndPermissionFailures() {
        val io = OndaFlacDecoder.decode({ throw IOException() }) { true } as OndaFlacDecoder.Result.Failed
        assertEquals("SOURCE_IO_ERROR", io.code)
        val permission = OndaFlacDecoder.decode({ throw SecurityException() }) { true } as OndaFlacDecoder.Result.Failed
        assertEquals("ACCESS_DENIED", permission.code)
    }
}
