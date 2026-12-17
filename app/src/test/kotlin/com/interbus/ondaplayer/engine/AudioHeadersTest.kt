package com.interbus.ondaplayer.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class AudioHeadersTest {
    private fun read(data: ByteBuffer) = AudioHeaders.read(data.capacity().toLong()) { pos,n ->
        data.array().copyOfRange(pos.toInt(),pos.toInt()+n)
    }

    @Test fun asfDurationAndLossless() {
        val b=ByteBuffer.allocate(214).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0,0x75b22630).putLong(16,214L).putInt(24,2)
        b.putInt(30,0x8cabdca1.toInt()).putLong(46,104)
        b.putLong(94,650000000L).putLong(110,3000)
        b.putInt(134,0xb7dc0791.toInt()).putLong(150,80)
        b.putInt(158,0xf8699e40.toInt()).putShort(212,0x163)
        val info = checkNotNull(read(b))
        assertEquals(62000L, info.durationMs)
        assertTrue(info.lossless)
        b.putShort(212,0x161)
        assertFalse(checkNotNull(read(b)).lossless)
        b.putLong(46,Long.MAX_VALUE)
        assertNull(read(b))
    }

    @Test fun apeDurationAndTruncation() {
        val b=ByteBuffer.allocate(76).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0,0x2043414d).putShort(4,3990).putInt(8,52)
        b.putInt(56,44100).putInt(60,22050).putInt(64,10).putInt(72,44100)
        assertEquals(9500L,checkNotNull(read(b)).durationMs)
        b.putInt(8,10000)
        assertNull(read(b))
    }
}
