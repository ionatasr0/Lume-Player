package com.interbus.ondaplayer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tan

/**
 * Objetivo 3 — loudness integrada de uma música (ITU-R BS.1770-4 / EBU R128), em LUFS.
 *
 * Filtro K (pré-filtro de alta + passa-altas RLB), blocos de 400 ms com 75% de sobreposição,
 * porta absoluta de −70 LUFS e porta relativa de −10 LU. É o mesmo número que o ReplayGain 2,
 * o Spotify e o ffmpeg (`ebur128`) medem; serve para a normalização escolher um ganho fixo
 * por música, aplicado no volume, sem tocar nas amostras. Regra pura, sem Android.
 */
class LoudnessMeter(private val sampleRate: Int, private val channels: Int) {
    private val stages = Array(channels) { KWeighting(sampleRate) }
    private val weights = DoubleArray(channels) { weight(it, channels) }
    private val subBlockFrames = max(1, sampleRate / 10)
    private var subEnergy = 0.0
    private var subFrames = 0
    private val recent = DoubleArray(4)
    private var recentCount = 0
    private var blocks = DoubleArray(1024)
    private var blockCount = 0
    /** Maior amostra absoluta vista (0..1+), antes do filtro. */
    var samplePeak = 0.0
        private set
    var frames = 0L
        private set

    init {
        require(sampleRate in 8000..768000) { "Taxa fora do intervalo" }
        require(channels in 1..8) { "Canais fora do intervalo" }
    }

    /** PCM 16 bits intercalado. */
    fun addPcm16(samples: ShortArray, offset: Int = 0, length: Int = samples.size - offset) {
        var i = offset
        val end = offset + length - length % channels
        while (i < end) {
            var frameEnergy = 0.0
            for (c in 0 until channels) {
                val x = samples[i + c] / 32768.0
                val a = abs(x); if (a > samplePeak) samplePeak = a
                val y = stages[c].process(x)
                frameEnergy += weights[c] * y * y
            }
            push(frameEnergy)
            i += channels
        }
    }

    /** PCM float intercalado (−1..1). Valores não finitos contam como silêncio. */
    fun addFloat(samples: FloatArray, offset: Int = 0, length: Int = samples.size - offset) {
        var i = offset
        val end = offset + length - length % channels
        while (i < end) {
            var frameEnergy = 0.0
            for (c in 0 until channels) {
                val raw = samples[i + c].toDouble()
                val x = if (raw.isFinite()) raw else 0.0
                val a = abs(x); if (a > samplePeak) samplePeak = a
                val y = stages[c].process(x)
                frameEnergy += weights[c] * y * y
            }
            push(frameEnergy)
            i += channels
        }
    }

    private fun push(frameEnergy: Double) {
        subEnergy += frameEnergy
        frames++
        if (++subFrames < subBlockFrames) return
        recent[recentCount % 4] = subEnergy / subFrames
        recentCount++
        subEnergy = 0.0; subFrames = 0
        if (recentCount >= 4) {
            if (blockCount == blocks.size) blocks = blocks.copyOf(blocks.size * 2)
            blocks[blockCount++] = (recent[0] + recent[1] + recent[2] + recent[3]) / 4
        }
    }

    /** Segundos de áudio já medidos. */
    fun seconds(): Double = frames.toDouble() / sampleRate

    /** Loudness integrada em LUFS, ou null se a música é silêncio (nenhum bloco passa da porta absoluta). */
    fun integrated(): Double? {
        var sum = 0.0
        var count = 0
        for (i in 0 until blockCount) if (blocks[i] > ABSOLUTE_GATE_ENERGY) { sum += blocks[i]; count++ }
        if (count == 0) return null
        val relativeGate = energy(lufs(sum / count) - 10.0)
        sum = 0.0; count = 0
        for (i in 0 until blockCount) if (blocks[i] > ABSOLUTE_GATE_ENERGY && blocks[i] > relativeGate) { sum += blocks[i]; count++ }
        return if (count == 0) null else lufs(sum / count)
    }

    /** Dois biquads em série (pré-filtro de alta, depois RLB), coeficientes do BS.1770 para qualquer taxa. */
    private class KWeighting(rate: Int) {
        private val b0: Double; private val b1: Double; private val b2: Double
        private val a1: Double; private val a2: Double
        private val c1: Double; private val c2: Double
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        private var u1 = 0.0; private var u2 = 0.0; private var v1 = 0.0; private var v2 = 0.0

        init {
            var f0 = 1681.974450955533
            val g = 3.999843853973347
            var q = 0.7071752369554196
            var k = tan(PI * f0 / rate)
            val vh = 10.0.pow(g / 20)
            val vb = vh.pow(0.4996667741545416)
            var a0 = 1 + k / q + k * k
            b0 = (vh + vb * k / q + k * k) / a0
            b1 = 2 * (k * k - vh) / a0
            b2 = (vh - vb * k / q + k * k) / a0
            a1 = 2 * (k * k - 1) / a0
            a2 = (1 - k / q + k * k) / a0
            f0 = 38.13547087602444
            q = 0.5003270373238773
            k = tan(PI * f0 / rate)
            a0 = 1 + k / q + k * k
            c1 = 2 * (k * k - 1) / a0
            c2 = (1 - k / q + k * k) / a0
        }

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            val v = y - 2 * u1 + u2 - c1 * v1 - c2 * v2
            u2 = u1; u1 = y; v2 = v1; v1 = v
            return v
        }
    }

    companion object {
        const val ABSOLUTE_GATE_LUFS = -70.0
        private val ABSOLUTE_GATE_ENERGY = energy(ABSOLUTE_GATE_LUFS)
        private fun lufs(energy: Double): Double = -0.691 + 10 * log10(energy)
        private fun energy(lufs: Double): Double = 10.0.pow((lufs + 0.691) / 10)

        /** Ordem WAVE (L R C LFE Ls Rs …): LFE fica fora, surrounds pesam 1,41. */
        @JvmStatic fun weight(channel: Int, channels: Int): Double = when {
            channels < 5 -> 1.0
            channel == 3 -> 0.0
            channel >= 4 -> 1.41
            else -> 1.0
        }
    }
}

/**
 * Objetivo 3 — normalização de volume como ganho fixo por música, aplicado no volume do player.
 *
 * Só reduz: o ganho fica entre −20 dB e 0 dB. Um corte de volume é feito pelo Android, em ponto
 * flutuante, como o botão de volume: nenhuma amostra é recalculada pelo Onda, a profundidade de
 * bits do arquivo continua chegando ao Android e a normalização não impede a alta resolução.
 * Músicas mais baixas que o alvo ficam como estão (aumentar exigiria processar o áudio).
 */
object NormalizationPolicy {
    /** Alvo de −16 LUFS (o mesmo nível de referência do Sound Check da Apple). */
    const val TARGET_LUFS = -16.0
    /** Referência do ReplayGain 2: REPLAYGAIN_TRACK_GAIN = −18 − loudness. */
    const val REPLAYGAIN_REFERENCE_LUFS = -18.0
    const val MAX_CUT_DB = -20.0

    @JvmStatic fun loudnessFromReplayGain(gainDb: Double): Double = REPLAYGAIN_REFERENCE_LUFS - gainDb

    /** Ganho em dB para uma loudness medida; null/silêncio/NaN → 0 dB. */
    @JvmStatic fun gainDb(lufs: Double?): Double {
        if (lufs == null || !lufs.isFinite()) return 0.0
        return (TARGET_LUFS - lufs).coerceIn(MAX_CUT_DB, 0.0)
    }

    @JvmStatic fun linear(db: Double): Float = if (db.isFinite()) 10.0.pow(db / 20).toFloat().coerceIn(0f, 1f) else 1f

    /**
     * Ganho provisório enquanto uma música nova ainda está sendo medida: a mediana dos ganhos já
     * conhecidos da biblioteca. Assim a primeira audição não começa alta demais para cair depois.
     */
    @JvmStatic fun interimDb(known: Collection<Double>): Double {
        val values = known.filter { it.isFinite() }.map { it.coerceIn(MAX_CUT_DB, 0.0) }.sorted()
        if (values.isEmpty()) return 0.0
        val mid = values.size / 2
        return if (values.size % 2 == 1) values[mid] else (values[mid - 1] + values[mid]) / 2
    }

    /** Passo de uma rampa de volume (dB por chamada) para mudar de ganho sem degrau audível. */
    @JvmStatic fun step(currentDb: Double, targetDb: Double, maxStepDb: Double): Double =
        if (abs(targetDb - currentDb) <= maxStepDb) targetDb
        else currentDb + if (targetDb > currentDb) maxStepDb else -maxStepDb
}
