package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException

class OndaFlacEngineTest {
    @Test fun identifiesRealFlacFixturesAndRejectsLossyFormats() {
        val root = File(System.getProperty("onda.projectDir", ".."), "tests/fixtures/flac")
        for ((name, bits, rate) in listOf(
            Triple("flac-16-44100.flac", 16, 44100),
            Triple("flac-24-48000.flac", 24, 48000),
            Triple("flac-24-96000.flac", 24, 96000)
        )) {
            val source = File(root, name)
            val result = OndaFlacEngine.inspect { source.inputStream() } as OndaFlacEngine.Result.Identified
            assertEquals(bits, result.info.bitsPerSample)
            assertEquals(rate, result.info.sampleRate)
            assertEquals(2, result.info.channels)
            assertEquals(3000L, result.info.durationMs)
            assertTrue(result.info.firstFrameOffset < source.length())
        }
        for (name in listOf("mp3-44100.mp3", "aac-44100.m4a")) {
            val result = OndaFlacEngine.inspect { File(root, name).inputStream() } as OndaFlacEngine.Result.Rejected
            assertEquals("NOT_NATIVE_FLAC", result.code)
        }
    }

    @Test fun identifiesBothFrameStrategiesAndClosesSource() {
        for (marker in listOf(0xf8, 0xf9)) {
            var closed = false
            val stream = object : ByteArrayInputStream(FlacFixture.flac() + byteArrayOf(0xff.toByte(), marker.toByte())) {
                override fun close() { closed = true; super.close() }
            }
            val result = OndaFlacEngine.inspect { stream } as OndaFlacEngine.Result.Identified
            assertEquals(24, result.info.bitsPerSample)
            assertTrue(result.targetsPlannedBitDepth)
            assertTrue(closed)
            assertEquals(OndaFlacDecoder.isAvailable, OndaFlacEngine.DECODER_AVAILABLE)
            assertEquals(OndaFlacDecoder.isAvailable, OndaFlacEngine.AUDIO_OUTPUT_AVAILABLE)
        }
    }
    @Test fun distinguishesFutureBitDepthSupportFromFileIdentification() {
        val result = OndaFlacEngine.inspect {
            ByteArrayInputStream(FlacFixture.flac(bits = 32) + byteArrayOf(0xff.toByte(), 0xf8.toByte()))
        } as OndaFlacEngine.Result.Identified
        assertFalse(result.targetsPlannedBitDepth)
    }
    @Test fun rejectsMissingAndInvalidFrameMarkers() {
        for (tail in listOf(ByteArray(0), byteArrayOf(0xff.toByte()), byteArrayOf(1, 2), byteArrayOf(0xff.toByte(), 0xfa.toByte()))) {
            val result = OndaFlacEngine.inspect { ByteArrayInputStream(FlacFixture.flac() + tail) }
            assertEquals(if (tail.size < 2) "MISSING_AUDIO_FRAME" else "INVALID_FRAME_MARKER",
                (result as OndaFlacEngine.Result.Rejected).code)
        }
    }
    @Test fun returnsStructuredValidationFailureAndClosesSource() {
        var closed = false
        val stream = object : ByteArrayInputStream("OggS".toByteArray()) {
            override fun close() { closed = true }
        }
        val result = OndaFlacEngine.inspect { stream } as OndaFlacEngine.Result.Rejected
        assertEquals("NOT_NATIVE_FLAC", result.code)
        assertTrue(closed)
    }
    @Test fun handlesPermissionAndIoFailures() {
        assertEquals("ACCESS_DENIED", (OndaFlacEngine.inspect { throw SecurityException() } as OndaFlacEngine.Result.Rejected).code)
        assertEquals("SOURCE_IO_ERROR", (OndaFlacEngine.inspect { throw IOException() } as OndaFlacEngine.Result.Rejected).code)
    }
    @Test fun propagatesCancellationAndClosesSource() {
        var closed = false
        val stream = object : ByteArrayInputStream(FlacFixture.flac()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw InterruptedIOException()
            override fun close() { closed = true }
        }
        try { OndaFlacEngine.inspect { stream }; fail("Expected cancellation") }
        catch (_: InterruptedIOException) { assertTrue(closed) }
    }
}

