package com.interbus.ondaplayer.audio.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OndaFlacBufferPolicyTest {
    @Test fun sixteenBitStereoAt48kHz() {
        assertEquals(30_720, OndaFlacBufferPolicy.size(4096, 4, 48_000, 1.0))
    }
    @Test fun twentyFourBitAsFloatStereoAt48kHz() {
        assertEquals(61_440, OndaFlacBufferPolicy.size(4096, 8, 48_000, 1.0))
    }
    @Test fun rejectsInvalidBuffer() {
        assertThrows(IllegalArgumentException::class.java) {
            OndaFlacBufferPolicy.size(0, 8, 48_000, 1.0)
        }
    }
}
