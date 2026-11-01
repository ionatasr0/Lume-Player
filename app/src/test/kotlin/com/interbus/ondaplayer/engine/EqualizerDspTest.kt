package com.interbus.ondaplayer.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class EqualizerDspTest {
    private fun frequencies(n: Int) = List(n) { (20.0 * 1000.0.pow(it.toDouble()/(n-1))).toFloat() }
    @Test fun flatCurvePreservesSamplesAndChannels() {
        for(n in listOf(10,15,31)) {
            val eq = EqualizerDsp(48000, 2, frequencies(n), List(n) { 0f })
            repeat(4096) { i -> val x = sin(i * 0.15).toFloat(); assertEquals(x, eq.sample(x, i%2), 0.000001f) }
        }
    }
    @Test fun extremeGainsRemainFiniteAndBoundedAtMultipleRates() {
        for(rate in listOf(8000,44100,48000,96000,192000)) for(n in listOf(10,15,31)) {
            val eq = EqualizerDsp(rate, 2, frequencies(n), List(n) { if(it%2 == 0) 12f else -12f }, 1000)
            repeat(10000) { i -> val y=eq.sample(sin(i * 0.1).toFloat(),i%2); assertTrue(y.isFinite() && abs(y)<=1f) }
        }
    }
    @Test fun channelsAreIndependent() {
        val eq=EqualizerDsp(48000,2,listOf(1000f),listOf(12f))
        repeat(1000) { i -> eq.sample(if(i==0) 1f else 0f,0); assertEquals(0f,eq.sample(0f,1),0f) }
    }
    @Test fun cutAttenuatesItsCenterFrequency() {
        val eq=EqualizerDsp(48000,1,listOf(1000f),listOf(-12f))
        var energy=0.0
        repeat(48000) { i -> val y=eq.sample(sin(2*PI*1000*i/48000).toFloat(),0); if(i>24000) energy += y*y }
        assertTrue(sqrt(energy/23999)<0.2)
    }
}
