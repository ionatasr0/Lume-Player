package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InterruptedIOException

internal object FlacFixture {
    fun block(type: Int, payload: ByteArray, last: Boolean = true): ByteArray =
        byteArrayOf((type or if (last) 128 else 0).toByte(), (payload.size ushr 16).toByte(),
            (payload.size ushr 8).toByte(), payload.size.toByte()) + payload

    fun flac(bits: Int = 24, rate: Int = 96000, channels: Int = 2, samples: Long = 960000,
        last: Boolean = true): ByteArray {
        val bytes = ByteArray(34)
        bytes[0] = 0x10
        bytes[2] = 0x10
        val packed = (rate.toLong() shl 44) or ((channels - 1).toLong() shl 41) or
            ((bits - 1).toLong() shl 36) or samples
        for (i in 0..7) bytes[10 + i] = (packed ushr (56 - 8 * i)).toByte()
        return byteArrayOf(0x66, 0x4c, 0x61, 0x43) + block(0, bytes, last)
    }
}

class OndaFlacStreamInfoTest {
    private fun parse(bytes: ByteArray) = OndaFlacStreamInfo.read(ByteArrayInputStream(bytes))
    private fun rejected(reason: OndaFlacStreamInfo.Failure, bytes: ByteArray) {
        try { parse(bytes); fail("Expected $reason") }
        catch (e: OndaFlacStreamInfo.InvalidFlac) { assertEquals(reason, e.reason) }
    }

    @Test fun parses24Bit96kStereo() {
        val info = parse(FlacFixture.flac())
        assertEquals(24, info.bitsPerSample)
        assertEquals(96000, info.sampleRate)
        assertEquals(2, info.channels)
        assertEquals(10000L, info.durationMs)
        assertEquals(42L, info.firstFrameOffset)
        assertEquals(1, info.metadataBlockCount)
    }
    @Test fun parses16Bit44k() {
        val info = parse(FlacFixture.flac(16, 44100, samples = 44100))
        assertEquals(16, info.bitsPerSample)
        assertEquals(1000L, info.durationMs)
    }
    @Test fun preservesFractionalMilliseconds() {
        assertEquals(1001L, parse(FlacFixture.flac(samples = 96096)).durationMs)
    }
    @Test fun preservesUnknownDuration() {
        assertFalse(parse(FlacFixture.flac(samples = 0)).hasKnownDuration)
    }
    @Test fun acceptsFormatBoundsWithoutPromisingDecoderSupport() {
        val info = parse(FlacFixture.flac(bits = 32, rate = 1048575, channels = 8, samples = 0xfffffffff))
        assertEquals(8, info.channels)
        assertEquals(32, info.bitsPerSample)
        assertEquals(0xfffffffff, info.totalSamples)
        assertEquals(4, parse(FlacFixture.flac(bits = 4, channels = 1)).bitsPerSample)
    }
    @Test fun everyTruncationOfStreaminfoIsRejected() {
        val bytes = FlacFixture.flac()
        for (length in bytes.indices) rejected(OndaFlacStreamInfo.Failure.TRUNCATED_METADATA, bytes.copyOf(length))
    }
    @Test fun rejectsFalseExtensionAndOgg() {
        for (magic in listOf("ID3!", "OggS", "RIFF", "xxxx"))
            rejected(OndaFlacStreamInfo.Failure.NOT_NATIVE_FLAC, magic.toByteArray())
    }
    @Test fun requiresFirstStreaminfo() {
        rejected(OndaFlacStreamInfo.Failure.STREAMINFO_REQUIRED, "fLaC".toByteArray() + FlacFixture.block(1, ByteArray(0)))
    }
    @Test fun rejectsWrongStreaminfoLength() {
        rejected(OndaFlacStreamInfo.Failure.INVALID_STREAMINFO,
            "fLaC".toByteArray() + FlacFixture.block(0, ByteArray(33)))
    }
    @Test fun rejectsDuplicateStreaminfo() {
        rejected(OndaFlacStreamInfo.Failure.DUPLICATE_STREAMINFO,
            FlacFixture.flac(last = false) + FlacFixture.flac().copyOfRange(4, 42))
    }
    @Test fun rejectsForbiddenBlockType() {
        rejected(OndaFlacStreamInfo.Failure.FORBIDDEN_METADATA_TYPE,
            FlacFixture.flac(last = false) + FlacFixture.block(127, ByteArray(0)))
    }
    @Test fun rejectsInvalidAudioParameters() {
        for (bits in 1..3) rejected(OndaFlacStreamInfo.Failure.INVALID_STREAMINFO, FlacFixture.flac(bits = bits))
        rejected(OndaFlacStreamInfo.Failure.INVALID_STREAMINFO, FlacFixture.flac(rate = 0))
        for (offset in listOf(8, 10)) {
            val bytes = FlacFixture.flac()
            bytes[offset] = 0; bytes[offset + 1] = 15
            rejected(OndaFlacStreamInfo.Failure.INVALID_STREAMINFO, bytes)
        }
        val bytes = FlacFixture.flac()
        bytes[8] = 0x20
        rejected(OndaFlacStreamInfo.Failure.INVALID_STREAMINFO, bytes)
    }
    @Test fun rejectsReversedKnownFrameSizes() {
        val bytes = FlacFixture.flac()
        bytes[14] = 10; bytes[17] = 9
        rejected(OndaFlacStreamInfo.Failure.INVALID_STREAMINFO, bytes)
        bytes[17] = 0 // unknown maximum is allowed
        assertEquals(10, parse(bytes).minimumFrameSize)
    }
    @Test fun readsMd5AsMetadataWithoutClaimingVerification() {
        val bytes = FlacFixture.flac()
        for (i in 0..15) bytes[26 + i] = i.toByte()
        assertEquals("000102030405060708090a0b0c0d0e0f", parse(bytes).md5Hex)
    }
    @Test fun checksFollowingPayloadAndLastBlockBeforeReturning() {
        val prefix = FlacFixture.flac(last = false)
        rejected(OndaFlacStreamInfo.Failure.TRUNCATED_METADATA, prefix)
        rejected(OndaFlacStreamInfo.Failure.TRUNCATED_METADATA,
            prefix + byteArrayOf(0x81.toByte(), 0, 0, 2, 0))
        val stream = ByteArrayInputStream(prefix + FlacFixture.block(6, ByteArray(65537)) + byteArrayOf(42))
        val info = OndaFlacStreamInfo.read(stream)
        assertEquals(65583L, info.firstFrameOffset)
        assertEquals(2, info.metadataBlockCount)
        assertEquals(42, stream.read())
    }
    @Test fun skipsReservedTypesAndHandlesShortOrZeroReads() {
        val raw = ByteArrayInputStream(FlacFixture.flac(last = false) + FlacFixture.block(126, byteArrayOf(1, 2)))
        val stream = object : InputStream() {
            var zero = true
            override fun read(): Int = raw.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                zero = !zero
                return if (!zero) 0 else raw.read(b, off, minOf(len, 1))
            }
        }
        assertEquals(48L, OndaFlacStreamInfo.read(stream).firstFrameOffset)
    }
    @Test fun metadataBombWithEmptyBlocksIsBounded() {
        val bytes = FlacFixture.flac(last = false) +
            ByteArray(4 * OndaFlacStreamInfo.MAX_METADATA_BLOCKS) { if (it % 4 == 0) 1 else 0 }
        rejected(OndaFlacStreamInfo.Failure.METADATA_LIMIT_EXCEEDED, bytes)
    }
    @Test fun totalMetadataBytesAreBoundedWithoutLargeAllocations() {
        // Supply three complete 16 MiB blocks lazily, then a fourth header exceeding the budget.
        val headers = FlacFixture.flac(last = false)
        val largeHeader = byteArrayOf(1, 0xff.toByte(), 0xff.toByte(), 0xff.toByte())
        var position = 0L
        val stride = 4L + 0xffffff
        val stream = object : InputStream() {
            override fun read(): Int {
                val at = position++
                if (at < headers.size) return headers[at.toInt()].toInt() and 0xff
                val index = (at - headers.size) % stride
                return if (index < 4) largeHeader[index.toInt()].toInt() and 0xff else 0
            }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (position < headers.size || (position - headers.size) % stride < 4) {
                    b[off] = read().toByte(); return 1
                }
                val n = minOf(len.toLong(), stride - (position - headers.size) % stride).toInt()
                b.fill(0, off, off + n); position += n; return n
            }
        }
        try { OndaFlacStreamInfo.read(stream); fail("Expected metadata limit") }
        catch (e: OndaFlacStreamInfo.InvalidFlac) { assertEquals(OndaFlacStreamInfo.Failure.METADATA_LIMIT_EXCEEDED, e.reason) }
    }
    @Test fun interruptionIsPreserved() {
        Thread.currentThread().interrupt()
        try {
            try { parse(FlacFixture.flac()); fail("Expected cancellation") }
            catch (_: InterruptedIOException) { assertTrue(Thread.currentThread().isInterrupted) }
        } finally { Thread.interrupted() }
    }
}
