package com.interbus.ondaplayer.engine

import kotlin.math.*

/** RBJ peaking filters, one state per band/channel. No Android or device EQ dependency. */
class EqualizerDsp(sampleRate: Int, channels: Int, frequencies: List<Float>, gains: List<Float>, bass: Int = 0) {
    private class Filter(hz: Double, db: Double, q: Double, rate: Int, channels: Int) {
        private val a = 10.0.pow(db / 40)
        private val w = 2 * PI * hz / rate
        private val alpha = sin(w) / (2 * q)
        private val a0 = 1 + alpha / a
        private val b0 = (1 + alpha * a) / a0
        private val b1 = -2 * cos(w) / a0
        private val b2 = (1 - alpha * a) / a0
        private val a1 = b1
        private val a2 = (1 - alpha / a) / a0
        private val z1 = DoubleArray(channels)
        private val z2 = DoubleArray(channels)
        fun sample(x: Double, ch: Int): Double {
            val y = b0 * x + z1[ch]
            z1[ch] = b1 * x - a1 * y + z2[ch]
            z2[ch] = b2 * x - a2 * y
            return y
        }
        fun magnitude(hz: Double, rate: Int): Double {
            val w = 2 * PI * hz / rate
            fun norm(x: Double, y: Double, z: Double) = hypot(x + y * cos(w) + z * cos(2*w), -y * sin(w) - z * sin(2*w))
            return norm(b0,b1,b2) / norm(1.0,a1,a2)
        }
    }
    private val filters: List<Filter>
    private val preamp: Double
    init {
        require(sampleRate > 0 && channels > 0 && frequencies.size == gains.size)
        val q = when (gains.size) { 31 -> 4.318; 15 -> 2.145; else -> 1.414 }
        filters = frequencies.zip(gains).filter { (hz, db) -> hz < sampleRate * 0.48 && abs(db) > 0.001 }
            .map { (hz, db) -> Filter(hz.toDouble(), db.toDouble().coerceIn(-12.0,12.0), q, sampleRate, channels) } +
            if (bass > 0) listOf(Filter(min(80.0, sampleRate * 0.2), bass.coerceIn(0,1000) * 0.006, 0.7, sampleRate, channels)) else emptyList()
        // Headroom from the combined response, including overlapping bands.
        var peak = 1.0
        repeat(512) { i ->
            val hz = 10.0 * (sampleRate * 0.049).pow(i / 511.0)
            peak = max(peak, filters.fold(1.0) { acc, f -> acc * f.magnitude(hz, sampleRate) })
        }
        preamp = 1.0 / peak
    }
    fun sample(value: Float, channel: Int): Float {
        val input = if (value.isFinite()) value.toDouble() else 0.0
        return filters.fold(input * preamp) { v, f -> f.sample(v, channel) }.coerceIn(-1.0, 1.0).toFloat()
    }
}
