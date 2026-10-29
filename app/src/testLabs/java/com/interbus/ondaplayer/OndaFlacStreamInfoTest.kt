package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class OndaFlacStreamInfoTest {
    private fun flac(bits: Int, rate: Int, channels: Int, samples: Long): ByteArray {
        val bytes = ByteArray(42)
        byteArrayOf(0x66, 0x4c, 0x61, 0x43).copyInto(bytes)
        bytes[4] = 0x80.toByte()
        bytes[7] = 34
        bytes[8] = 0x10
        bytes[9] = 0x00
        bytes[10] = 0x10
        bytes[11] = 0x00
        val packed = (rate.toLong() shl 44) or ((channels - 1).toLong() shl 41) or
            ((bits - 1).toLong() shl 36) or samples
        for (i in 0..7) bytes[18 + i] = (packed ushr (56 - 8 * i)).toByte()
        return bytes
    }

    @Test fun parses24Bit96kStereo() {
        val info = OndaFlacStreamInfo.read(ByteArrayInputStream(flac(24, 96000, 2, 960000)))
        assertEquals(24, info.bitsPerSample)
        assertEquals(96000, info.sampleRate)
        assertEquals(2, info.channels)
        assertEquals(10000L, info.durationMs)
    }

    @Test fun parses16Bit44k() {
        val info = OndaFlacStreamInfo.read(ByteArrayInputStream(flac(16, 44100, 2, 44100)))
        assertEquals(16, info.bitsPerSample)
        assertEquals(1000L, info.durationMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTruncatedMetadata() {
        OndaFlacStreamInfo.read(ByteArrayInputStream(byteArrayOf(0x66, 0x4c, 0x61, 0x43, 0x80.toByte(), 0, 0, 34)))
    }
}
