package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Real JVM -> JNI -> pinned libFLAC tests, never MediaCodec or a simulated decoder. */
class OndaFlacNativeTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(20)
    private val fixtures = File(System.getProperty("onda.jni.fixtures"))
    private fun file(name: String) = File(fixtures, name)
    private fun decode(bytes: ByteArray, consumer: (OndaFlacDecoder.PcmBlock) -> Boolean = { true }) =
        OndaFlacDecoder.decode({ ByteArrayInputStream(bytes) }, onPcm = consumer)
    private fun failed(result: OndaFlacDecoder.Result, code: String? = null) {
        assertTrue("Expected failure, got $result", result is OndaFlacDecoder.Result.Failed)
        if (code != null) assertEquals(code, (result as OndaFlacDecoder.Result.Failed).code)
    }

    @Test fun loadsRealPinnedDecoder() {
        assertTrue(OndaFlacDecoder.isAvailable)
        assertEquals("1.5.0", OndaFlacDecoder.version)
        assertTrue(OndaFlacEngine.DECODER_AVAILABLE)
        assertEquals(OndaFlacDecoder.isAvailable, OndaFlacEngine.AUDIO_OUTPUT_AVAILABLE)
    }

    @Test fun matchesEveryPcmByteIncluding24BitLowBytesAndChannelOrder() {
        val cases = listOf(
            Triple("flac-16-44100", 16, 2), Triple("flac-24-48000", 24, 2),
            Triple("flac-24-96000", 24, 2), Triple("edge16mono", 16, 1),
            Triple("edge16stereo", 16, 2), Triple("edge24stereo", 24, 2),
            Triple("edge24six", 24, 6), Triple("edge24eight", 24, 8)
        )
        for ((name, bits, channels) in cases) {
            val output = ByteArrayOutputStream()
            var blocks = 0
            var frames = 0L
            var peakBlock = 0
            val result = OndaFlacDecoder.decode({ file("$name.flac").inputStream() }) { block ->
                assertEquals(bits, block.format.bitsPerSample)
                assertEquals(channels, block.format.channels)
                assertEquals(frames, block.firstSample)
                assertEquals(block.frameCount * channels * (bits / 8), block.data.size)
                assertTrue(block.frameCount <= 65535)
                frames += block.frameCount
                blocks++
                peakBlock = maxOf(peakBlock, block.data.size)
                output.write(block.data)
                true
            } as OndaFlacDecoder.Result.Completed
            assertEquals(frames, result.framesDecoded)
            assertTrue(result.md5Verified)
            assertArrayEquals("PCM differs for $name", file("$name.pcm").readBytes(), output.toByteArray())
            assertTrue(blocks > 0)
            assertTrue(peakBlock <= 65535 * 8 * 3)
            println("$name: ${result.framesDecoded} frames, $blocks blocks, PCM bytes identical, MD5 verified")
        }
    }

    @Test fun supportsShortReadsAndStreamsWithoutSeeking() {
        val bytes = file("edge24stereo.flac").readBytes()
        val output = ByteArrayOutputStream()
        val result = OndaFlacDecoder.decode({
            object : ByteArrayInputStream(bytes) {
                var calls = 0
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    calls++
                    return if (calls % 7 == 0) 0 else super.read(b, off, minOf(len, 13))
                }
                override fun markSupported() = false
                override fun reset() { throw IOException("No seek") }
            }
        }) { output.write(it.data); true }
        assertTrue(result is OndaFlacDecoder.Result.Completed)
        assertArrayEquals(file("edge24stereo.pcm").readBytes(), output.toByteArray())
    }

    @Test fun detectsBadMd5AtCompletion() {
        val bytes = file("edge24stereo.flac").readBytes()
        bytes[26] = (bytes[26].toInt() xor 1).toByte()
        var blocks = 0
        failed(decode(bytes) { blocks++; true }, "MD5_MISMATCH")
        assertTrue(blocks > 0) // PCM is provisional until the final result.
    }

    @Test fun distinguishesMissingMd5FromVerifiedMd5() {
        val bytes = file("edge24stereo.flac").readBytes()
        bytes.fill(0, 26, 42)
        val result = decode(bytes) as OndaFlacDecoder.Result.Completed
        assertFalse(result.md5Verified)
    }

    @Test fun acceptsUnknownSampleCountButStillChecksMd5() {
        val bytes = file("edge24stereo.flac").readBytes()
        bytes[21] = (bytes[21].toInt() and 0xf0).toByte()
        bytes.fill(0, 22, 26)
        val result = decode(bytes) as OndaFlacDecoder.Result.Completed
        assertEquals(10007L, result.framesDecoded)
        assertTrue(result.md5Verified)
    }

    @Test fun rejectsWrongAdvertisedSampleCount() {
        val bytes = file("edge24stereo.flac").readBytes()
        bytes[25] = (bytes[25].toInt() xor 1).toByte()
        failed(decode(bytes), "SAMPLE_COUNT_MISMATCH")
    }

    @Test fun rejectsCorruptionAndTruncationAfterValidMetadata() {
        val source = file("edge24stereo.flac").readBytes()
        val info = OndaFlacStreamInfo.read(ByteArrayInputStream(source))
        for (length in listOf(info.firstFrameOffset.toInt() + 2, source.size - 1, source.size - 150))
            failed(decode(source.copyOf(length)))
        val corrupt = source.clone()
        corrupt[info.firstFrameOffset.toInt() + 20] = (corrupt[info.firstFrameOffset.toInt() + 20].toInt() xor 0x40).toByte()
        failed(decode(corrupt))
    }

    @Test fun consumerCanCancelAfterFirstBlockAndBothStreamsClose() {
        val bytes = file("edge24stereo.flac").readBytes()
        var closed = 0
        var calls = 0
        val result = OndaFlacDecoder.decode({
            object : ByteArrayInputStream(bytes) { override fun close() { closed++ } }
        }) { calls++; false }
        assertTrue(result is OndaFlacDecoder.Result.Cancelled)
        assertEquals(1, calls)
        assertEquals(2, closed)
    }

    @Test fun atomicCancellationAndInterruptionStopDecoding() {
        val token = OndaFlacDecoder.Cancellation()
        var blocks = 0
        val result = OndaFlacDecoder.decode({ file("edge24stereo.flac").inputStream() }, token) {
            blocks++; token.cancel(); true
        }
        assertTrue(result is OndaFlacDecoder.Result.Cancelled)
        assertEquals(1, blocks)
        Thread.currentThread().interrupt()
        try {
            assertTrue(decode(file("edge24stereo.flac").readBytes()) is OndaFlacDecoder.Result.Cancelled)
        } finally { Thread.interrupted() }
    }

    @Test fun cancelledBeforeOpeningDoesNotTouchTheSource() {
        val token = OndaFlacDecoder.Cancellation().apply { cancel() }
        val result = OndaFlacDecoder.decode({ throw AssertionError("Must not open") }, token) { true }
        assertEquals(OndaFlacDecoder.Result.Cancelled(0), result)
    }

    @Test fun sourceIoExceptionsCrossJniAndCloseTheSource() {
        var opens = 0
        var closed = 0
        val result = OndaFlacDecoder.decode({
            opens++
            if (opens == 1) file("edge24stereo.flac").inputStream()
            else object : InputStream() {
                override fun read(): Int = throw IOException("Provider failed")
                override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("Provider failed")
                override fun close() { closed++ }
            }
        }) { fail("No PCM expected"); true }
        failed(result, "SOURCE_IO_ERROR")
        assertEquals(1, closed)
    }

    @Test fun consumerExceptionsPropagateUnchangedAfterCleanup() {
        for (failure in listOf(IllegalStateException("Consumer failed"), IOException("Consumer IO failed"))) {
            var closed = 0
            try {
                OndaFlacDecoder.decode({
                    object : ByteArrayInputStream(file("edge24stereo.flac").readBytes()) {
                        override fun close() { closed++ }
                    }
                }) { throw failure }
                fail("Expected consumer exception")
            } catch (actual: Exception) { assertSame(failure, actual) }
            assertEquals(2, closed)
        }
    }

    @Test fun sourceChangesBetweenPreflightAndDecodeAreRejected() {
        var opens = 0
        val result = OndaFlacDecoder.decode({
            file(if (++opens == 1) "edge24stereo.flac" else "edge16mono.flac").inputStream()
        }) { fail("Changed source must not emit PCM"); true }
        failed(result, "SOURCE_CHANGED")
    }

    @Test fun rechecksMetadataEnvelopesOnTheActualDecodeStream() {
        val original = file("edge24stereo.flac").readBytes()
        val info = original.copyOfRange(0, 42).apply { this[4] = 0 }
        val malformed = listOf(
            info + byteArrayOf(0xff.toByte(), 0, 0, 0),
            info + info.copyOfRange(4, 42),
            info + ByteArray(4 * 4096) { if (it % 4 == 0) 1 else 0 }
        )
        for (bytes in malformed) {
            var opens = 0
            val result = OndaFlacDecoder.decode({
                ByteArrayInputStream(if (++opens == 1) original else bytes)
            }) { fail("Bad metadata cannot emit PCM"); true }
            failed(result, "INVALID_FLAC")
        }
    }

    @Test fun independentConcurrentDecodersAndRepeatedCleanup() {
        val executor = Executors.newFixedThreadPool(3)
        try {
            val jobs = (1..12).map {
                executor.submit(Callable {
                    val output = ByteArrayOutputStream()
                    val result = decode(file("edge24stereo.flac").readBytes()) { output.write(it.data); true }
                    assertTrue(result is OndaFlacDecoder.Result.Completed)
                    assertArrayEquals(file("edge24stereo.pcm").readBytes(), output.toByteArray())
                })
            }
            jobs.forEach { it.get(5, java.util.concurrent.TimeUnit.SECONDS) }
        } finally { executor.shutdownNow() }
    }
}
