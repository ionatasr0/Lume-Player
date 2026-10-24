package com.interbus.ondaplayer

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Objetivo 3: medidor BS.1770 (conferido contra o ebur128 do ffmpeg) e regra do ganho no volume. */
class NormalizationTest {
    private fun sine(meter: LoudnessMeter, rate: Int, channels: Int, amplitude: Double, seconds: Double) {
        val frames = (rate * seconds).toInt()
        val block = ShortArray(1024 * channels)
        var n = 0
        while (n < frames) {
            val count = minOf(1024, frames - n)
            for (i in 0 until count) {
                val v = (amplitude * sin(2 * PI * 997.0 * (n + i) / rate) * 32767).toInt().toShort()
                for (c in 0 until channels) block[i * channels + c] = v
            }
            meter.addPcm16(block, 0, count * channels)
            n += count
        }
    }

    @Test fun sineMatchesTheReferenceLevel() {
        for (rate in intArrayOf(44100, 48000, 96000)) {
            val stereo = LoudnessMeter(rate, 2); sine(stereo, rate, 2, 0.1, 6.0)
            assertEquals("estéreo a −20 dBFS em $rate Hz", -20.0, stereo.integrated()!!, 0.15)
            val mono = LoudnessMeter(rate, 1); sine(mono, rate, 1, 0.1, 6.0)
            assertEquals("mono conta um canal só", -23.0, mono.integrated()!!, 0.15)
        }
    }

    @Test fun silenceIsGatedAndAllSilenceHasNoLoudness() {
        val meter = LoudnessMeter(48000, 2)
        sine(meter, 48000, 2, 0.1, 5.0)
        meter.addPcm16(ShortArray(48000 * 2 * 10))
        assertEquals("silêncio não puxa a média para baixo", -20.0, meter.integrated()!!, 0.2)
        val quiet = LoudnessMeter(48000, 2); quiet.addPcm16(ShortArray(48000 * 2 * 3))
        assertNull(quiet.integrated())
        val floats = LoudnessMeter(48000, 2); floats.addFloat(FloatArray(48000 * 2) { Float.NaN })
        assertNull("NaN conta como silêncio", floats.integrated())
    }

    @Test fun surroundWeights() {
        assertEquals(1.0, LoudnessMeter.weight(0, 2), 0.0)
        assertEquals(0.0, LoudnessMeter.weight(3, 6), 0.0)
        assertEquals(1.41, LoudnessMeter.weight(4, 6), 0.0)
    }

    @Test fun gainOnlyCutsTowardsTheTarget() {
        assertEquals(-6.0, NormalizationPolicy.gainDb(-10.0), 1e-9)
        assertEquals(0.0, NormalizationPolicy.gainDb(-23.0), 0.0)
        assertEquals(NormalizationPolicy.MAX_CUT_DB, NormalizationPolicy.gainDb(5.0), 0.0)
        assertEquals(0.0, NormalizationPolicy.gainDb(null), 0.0)
        assertEquals(0.0, NormalizationPolicy.gainDb(Double.NaN), 0.0)
        assertEquals(-12.0, NormalizationPolicy.loudnessFromReplayGain(-6.0), 1e-9)
        assertEquals(1f, NormalizationPolicy.linear(0.0), 0f)
        assertEquals(0.5f, NormalizationPolicy.linear(-6.0206), 1e-4f)
        assertEquals(1f, NormalizationPolicy.linear(Double.NaN), 0f)
        assertTrue("nunca acima de 1 (não há reforço)", NormalizationPolicy.linear(12.0) <= 1f)
    }

    @Test fun interimIsTheMedianOfKnownGains() {
        assertEquals(0.0, NormalizationPolicy.interimDb(emptyList()), 0.0)
        assertEquals(-4.0, NormalizationPolicy.interimDb(listOf(-2.0, -4.0, -9.0)), 0.0)
        assertEquals(-3.0, NormalizationPolicy.interimDb(listOf(-2.0, -4.0, Double.NaN)), 0.0)
        assertEquals(-20.0, NormalizationPolicy.interimDb(listOf(-50.0)), 0.0)
    }

    @Test fun rampSteps() {
        assertEquals(-0.25, NormalizationPolicy.step(0.0, -6.0, 0.25), 0.0)
        assertEquals(-6.0, NormalizationPolicy.step(-5.9, -6.0, 0.25), 0.0)
        assertEquals(-5.75, NormalizationPolicy.step(-6.0, 0.0, 0.25), 0.0)
    }

    @Test fun cachedMeasurementsAreTiedToTheFile() {
        assertEquals(-9.5, LoudnessScanner.parse("100|200|-9.50", "100|200")!!.lufs!!, 0.0)
        assertNull("arquivo mudou", LoudnessScanner.parse("100|200|-9.50", "101|200"))
        assertNull("silêncio guardado", LoudnessScanner.parse("100|200|NaN", "100|200")!!.lufs)
        assertNull(LoudnessScanner.parse("lixo", "100|200"))
        assertNull(LoudnessScanner.parse("100|200|-500", "100|200"))
        assertNull(LoudnessScanner.parse(null, "100|200"))
    }
}
