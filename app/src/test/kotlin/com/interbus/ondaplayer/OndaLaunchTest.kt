package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test

class OndaLaunchTest {
    @Test fun coldStartupRequiresWebAndHomeLayoutInEitherOrder() {
        val gate = StartupGate()
        assertFalse(gate.canReveal())
        gate.contentReady(true)
        assertFalse(gate.canReveal())
        gate.homeReady()
        assertTrue(gate.canReveal())
        val reverse = StartupGate()
        reverse.homeReady()
        assertFalse(reverse.canReveal())
        reverse.contentReady(true)
        assertTrue(reverse.canReveal())
    }
    @Test fun externalPlayerNeedsOnlyItsWebFrame() {
        val gate = StartupGate()
        gate.contentReady(false)
        assertTrue(gate.canReveal())
    }
    @Test fun resumeNeverResetsReadiness() {
        val gate = StartupGate()
        gate.homeReady(); gate.contentReady(true)
        repeat(3) { gate.contentReady(true); assertTrue(gate.canReveal()) }
    }
}
