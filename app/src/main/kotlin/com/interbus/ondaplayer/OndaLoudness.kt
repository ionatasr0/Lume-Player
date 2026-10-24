package com.interbus.ondaplayer

/** Volume normalization, ReplayGain, independent boost and soft limiting. Math and locking match Java. */
internal class OndaLoudness {
    private var enabled = true
    private var ema = -1.0
    private var voiced = 0.0
    private var gainDb = 0.0
    private var fixedDb: Double? = null
    private var boost = 1f

    @Synchronized fun setBoost(value: Float) { boost = clampBoost(value) }
    @Synchronized fun boost(): Float = boost
    @Synchronized fun setEnabled(value: Boolean) { enabled = value }
    @Synchronized fun enabled(): Boolean = enabled
    @Synchronized fun reset() { ema = -1.0; voiced = 0.0; fixedDb = null }
    @Synchronized fun setFixedGain(db: Double?) { fixedDb = db?.let { clamp(it, MAX_CUT_DB, MAX_BOOST_DB) } }
    @Synchronized fun gainDb(): Double = gainDb
    /** RMS is unused while normalization is off or ReplayGain supplies a fixed target. */
    @Synchronized fun measurementRequired(): Boolean = enabled && fixedDb == null

    @Synchronized fun update(meanSquare: Double, seconds: Double): Float {
        val desired: Double
        val fixed = fixedDb
        if (!enabled) desired = 0.0
        else if (fixed != null) desired = fixed
        else {
            val levelDb = 10 * Math.log10(Math.max(meanSquare, 1e-12))
            if (levelDb > GATE_DB) {
                val tau = if (voiced < 2) .6 else 4.0
                val alpha = 1 - Math.exp(-seconds / tau)
                ema = if (ema < 0) meanSquare else ema + (meanSquare - ema) * alpha
                voiced += seconds
            }
            desired = if (ema < 0) gainDb else clamp(
                TARGET_DB - 10 * Math.log10(Math.max(ema, 1e-12)), MAX_CUT_DB, MAX_BOOST_DB
            )
        }
        val step = (if (desired > gainDb) RISE_DB_PER_S else FALL_DB_PER_S) * seconds
        gainDb = if (desired > gainDb) Math.min(desired, gainDb + step) else Math.max(desired, gainDb - step)
        return Math.pow(10.0, gainDb / 20).toFloat() * boost
    }

    companion object {
        const val TARGET_DB = -16.0
        const val MAX_BOOST_DB = 8.0
        const val MAX_CUT_DB = -12.0
        const val GATE_DB = -50.0
        const val RISE_DB_PER_S = 2.5
        const val FALL_DB_PER_S = 8.0
        const val MAX_BOOST = 3f

        @JvmStatic fun clampBoost(value: Float): Float = if (value.isNaN()) 1f else
            Math.max(1f, Math.min(MAX_BOOST, Math.round(value * 100) / 100f))

        @JvmStatic fun softLimit(x: Float): Float {
            val a = Math.abs(x)
            if (a <= .89f) return x
            val y = .89f + .11f * Math.tanh(((a - .89f) / .11f).toDouble()).toFloat()
            return Math.copySign(Math.min(y, 1f), x)
        }

        @JvmStatic fun parseReplayGain(value: String?): Double? {
            if (value == null) return null
            val m = java.util.regex.Pattern.compile(
                "^\\s*([+-]?\\d+(?:[.,]\\d+)?)\\s*(?:dB)?\\s*$", java.util.regex.Pattern.CASE_INSENSITIVE
            ).matcher(value)
            if (!m.matches()) return null
            val db = java.lang.Double.parseDouble(m.group(1)!!.replace(',', '.'))
            return if (db.isFinite() && Math.abs(db) <= 30) db else null
        }
        private fun clamp(v: Double, lo: Double, hi: Double): Double = Math.max(lo, Math.min(hi, v))
    }
}
