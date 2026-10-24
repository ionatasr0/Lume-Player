package com.interbus.ondaplayer

/** The same ten frequency centres and gain limits as the interface. Migrado de Java (Objetivo 2). */
internal object EqualizerCurve {
    @JvmField val FREQUENCIES = intArrayOf(31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    @JvmStatic fun clean(value: Double): Float =
        if (value.isNaN() || value.isInfinite()) 0f else Math.max(-12.0, Math.min(12.0, value)).toFloat()

    @JvmStatic fun headroom(gains: FloatArray): Float {
        var peak = 0f
        for (gain in gains) peak = Math.max(peak, clean(gain.toDouble()))
        return -peak
    }

    @JvmStatic fun cutoff(band: Int): Float =
        if (band == 9) 24000f else Math.sqrt(FREQUENCIES[band].toDouble() * FREQUENCIES[band + 1]).toFloat()

    @JvmStatic fun at(gains: FloatArray, frequency: Float): Float {
        if (frequency <= FREQUENCIES[0]) return gains[0]
        for (i in 1 until FREQUENCIES.size) if (frequency <= FREQUENCIES[i]) {
            val ratio = Math.log((frequency / FREQUENCIES[i - 1]).toDouble()) / Math.log(FREQUENCIES[i].toDouble() / FREQUENCIES[i - 1])
            return (gains[i - 1] + (gains[i] - gains[i - 1]) * ratio).toFloat()
        }
        return gains[9]
    }

    @JvmStatic fun linear(db: Float): Float = Math.pow(10.0, db / 20.0).toFloat()
}
