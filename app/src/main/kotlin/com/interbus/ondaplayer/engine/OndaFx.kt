package com.interbus.ondaplayer.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Efeitos do Labs que o sistema não tem: reverb e surround 8D.
 * Os valores são lidos na thread de áudio, por isso são voláteis.
 */
object OndaFx {
    /** Reverb, de 0 (desligado) a 1. */
    @Volatile var reverb: Float = 0f

    /** Surround 8D: o som gira devagar em volta da cabeça. */
    @Volatile var surround: Boolean = false

    /** Modo Pro: equalizador de 32 bandas do próprio Onda. */
    @Volatile var proEq: Boolean = false

    /** Ganho de cada banda, em dB (troca o array inteiro para o áudio perceber). */
    @Volatile var proGains: FloatArray = FloatArray(PRO_BANDS)

    const val PRO_BANDS = 32

    /** Centros das 32 bandas: de 20 Hz a 20 kHz, em passos iguais na escala logarítmica. */
    val proFreqs: DoubleArray = DoubleArray(PRO_BANDS) { i -> 20.0 * Math.pow(1000.0, i / (PRO_BANDS - 1.0)) }

    /** Modo diversão: 0 nenhum, 1 nightcore (só velocidade), 2 festa ao lado, 3 imersivo. */
    @Volatile var funMode: Int = 0

    /**
     * Slowed ligado: áudio de alta resolução (24 bits/float) passa a sair em 16 bits, porque é
     * só nesse caminho que o Media3 aplica velocidade e tom.
     */
    @Volatile var forceInt16: Boolean = false

    /** O sink atual (um por player). */
    @Volatile internal var sink: OndaFxSink? = null

    val active: Boolean get() = reverb > 0.001f || surround || funMode == FUN_WATER || funMode == FUN_ATMOS || proEq

    const val FUN_NONE = 0
    const val FUN_NIGHTCORE = 1
    const val FUN_WATER = 2
    const val FUN_ATMOS = 3

    /**
     * true quando a música atual precisa ser reaberta para o slowed valer (ou para voltar ao float):
     * ela é de alta resolução e o caminho dela não bate com o pedido.
     */
    fun needsReconfigure(): Boolean {
        val s = sink ?: return false
        return s.highResInput && s.converting != forceInt16
    }
}

/**
 * Fica entre o renderer e o DefaultAudioSink: pega cada pedaço de PCM, aplica os efeitos e
 * entrega adiante. Sem efeito ligado, o áudio passa direto, sem cópia.
 */
@OptIn(UnstableApi::class)
class OndaFxSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var inEnc = C.ENCODING_INVALID
    private var outEnc = C.ENCODING_INVALID
    private var channels = 0
    private var supported = false

    /** A entrada é 24 bits, 32 bits ou float. */
    @Volatile var highResInput = false
        private set

    /** Alta resolução sendo convertida para 16 bits (slowed). */
    @Volatile var converting = false
        private set

    private val dsp = FxDsp()

    // Um pedaço processado que o sink de baixo ainda não aceitou inteiro.
    private var pending: ByteBuffer? = null
    private var pendingPts = 0L
    // Um pedaço que foi direto e ainda não terminou: continua direto, mesmo se um efeito ligar.
    private var passthrough: ByteBuffer? = null
    private var out: ByteBuffer = ByteBuffer.allocateDirect(16 * 1024).order(ByteOrder.LITTLE_ENDIAN)

    init {
        OndaFx.sink = this
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        clearPending()
        val f = audioSinkConfig.format
        val pcm = MimeTypes.AUDIO_RAW == f.sampleMimeType
        inEnc = if (pcm) f.pcmEncoding else C.ENCODING_INVALID
        channels = f.channelCount
        supported = pcm && channels in 1..2 && inEnc in SUPPORTED
        highResInput = supported && inEnc != C.ENCODING_PCM_16BIT
        converting = highResInput && OndaFx.forceInt16
        if (supported) dsp.configure(if (f.sampleRate > 0) f.sampleRate else 44100, channels)
        if (converting) {
            val nf = f.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build()
            @Suppress("DEPRECATION")
            val b = AudioSink.AudioSinkConfig.Builder(nf)
                .setPreferredBufferSizeOverride(audioSinkConfig.preferredBufferSizeOverride)
                .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                .setTimeline(audioSinkConfig.timeline)
                .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
            super.configure(b.build())
            outEnc = C.ENCODING_PCM_16BIT
        } else {
            super.configure(audioSinkConfig)
            outEnc = inEnc
        }
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // Continuação de um pedaço que já estava indo direto.
        passthrough?.let { p ->
            if (p === buffer) {
                val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                if (done) passthrough = null
                return done
            }
            passthrough = null
        }
        if (pending == null) {
            val needs = supported && (converting || OndaFx.active || dsp.busy)
            if (!needs) {
                val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                if (!done) passthrough = buffer
                return done
            }
            pending = process(buffer)
            pendingPts = presentationTimeUs
        }
        val done = super.handleBuffer(pending!!, pendingPts, encodedAccessUnitCount)
        if (done) pending = null
        return done
    }

    override fun flush() {
        clearPending()
        dsp.reset()
        super.flush()
    }

    override fun reset() {
        clearPending()
        dsp.reset()
        super.reset()
    }

    private fun clearPending() {
        pending = null
        passthrough = null
    }

    private fun process(buffer: ByteBuffer): ByteBuffer {
        val inBytes = bytesPer(inEnc)
        val outBytes = bytesPer(outEnc)
        val src = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frames = src.remaining() / (inBytes * channels)
        val need = frames * channels * outBytes
        if (out.capacity() < need) out = ByteBuffer.allocateDirect(need + need / 2).order(ByteOrder.LITTLE_ENDIAN)
        out.clear()
        var pos = src.position()
        dsp.beginBlock()
        for (i in 0 until frames) {
            val l = read(src, pos, inEnc); pos += inBytes
            val r = if (channels == 2) read(src, pos, inEnc).also { pos += inBytes } else l
            dsp.process(l, r)
            write(out, dsp.outL, outEnc)
            if (channels == 2) write(out, dsp.outR, outEnc)
        }
        buffer.position(buffer.limit())
        out.flip()
        return out
    }

    private companion object {
        val SUPPORTED = setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)

        fun bytesPer(enc: Int): Int = when (enc) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }

        fun read(b: ByteBuffer, i: Int, enc: Int): Float = when (enc) {
            C.ENCODING_PCM_16BIT -> b.getShort(i) / 32768f
            C.ENCODING_PCM_24BIT -> {
                val v = (b.get(i).toInt() and 0xFF) or ((b.get(i + 1).toInt() and 0xFF) shl 8) or (b.get(i + 2).toInt() shl 16)
                v / 8388608f
            }
            C.ENCODING_PCM_32BIT -> b.getInt(i) / 2147483648f
            else -> b.getFloat(i)
        }

        fun write(b: ByteBuffer, x: Float, enc: Int) {
            val v = if (x > 1f) 1f else if (x < -1f) -1f else x
            when (enc) {
                C.ENCODING_PCM_16BIT -> b.putShort((v * 32767f).toInt().toShort())
                C.ENCODING_PCM_24BIT -> {
                    val s = (v * 8388607f).toInt()
                    b.put(s.toByte()); b.put((s shr 8).toByte()); b.put((s shr 16).toByte())
                }
                C.ENCODING_PCM_32BIT -> b.putInt((v * 2147483647.0).toInt())
                else -> b.putFloat(v)
            }
        }
    }
}

/**
 * O processamento em si. Surround 8D primeiro (o som gira), depois o reverb (uma sala grande,
 * no estilo "slowed + reverb"). Ligar e desligar é suave: os níveis deslizam em vez de pular.
 */
internal class FxDsp {
    var outL = 0f
    var outR = 0f

    private var rate = 44100
    private var reverbMix = 0f
    private var surroundMix = 0f
    private var reverbTarget = 0f
    private var surroundTarget = 0f
    private var waterMix = 0f
    private var waterTarget = 0f
    private var atmosMix = 0f
    private var atmosTarget = 0f

    val busy: Boolean get() = reverbMix > 1e-4f || surroundMix > 1e-4f || waterMix > 1e-4f || atmosMix > 1e-4f || eqMix > 1e-4f

    // Modo Pro: 32 filtros de pico por canal.
    private val eqL = Array(OndaFx.PRO_BANDS) { Biquad() }
    private val eqR = Array(OndaFx.PRO_BANDS) { Biquad() }
    private val eqUsed = BooleanArray(OndaFx.PRO_BANDS)
    private var eqGains: FloatArray? = null
    private var eqPre = 1f
    private var eqMix = 0f
    private var eqTarget = 0f

    // Festa ao lado: passa-baixa de 24 dB/oitava, com a frequência ondulando devagar.
    private val wL1 = Biquad(); private val wL2 = Biquad()
    private val wR1 = Biquad(); private val wR2 = Biquad()
    private var waterPhase = 0.0
    private var blockFrames = 0

    // Imersivo: grave encorpado, palco aberto e reflexões curtas espalhadas pelos lados.
    private val shelf = Biquad()
    private val early = FloatArray(4096)
    private var earlyPos = 0
    private var taps = IntArray(0)

    // Surround
    private var phase = 0.0
    private var phaseStep = 0.0
    private val itd = FloatArray(64)
    private var itdPos = 0
    private var lp = 0f
    private var lpK = 0.3f

    // Reverb (Freeverb: 8 filtros pente e 4 passa-tudo por canal)
    private val combsL = arrayOfNulls<Comb>(8)
    private val combsR = arrayOfNulls<Comb>(8)
    private val apsL = arrayOfNulls<AllPass>(4)
    private val apsR = arrayOfNulls<AllPass>(4)

    fun configure(sampleRate: Int, channels: Int) {
        rate = sampleRate
        val k = sampleRate / 44100f
        for (i in 0 until 8) {
            combsL[i] = Comb((COMB[i] * k).toInt())
            combsR[i] = Comb(((COMB[i] + SPREAD) * k).toInt())
        }
        for (i in 0 until 4) {
            apsL[i] = AllPass((ALLPASS[i] * k).toInt())
            apsR[i] = AllPass(((ALLPASS[i] + SPREAD) * k).toInt())
        }
        phaseStep = 2.0 * PI * 0.07 / sampleRate // uma volta a cada ~14 s
        lpK = (1.0 - kotlin.math.exp(-2.0 * PI * 3500.0 / sampleRate)).toFloat()
        shelf.lowShelf(sampleRate, 90.0, 8.0)
        taps = intArrayOf(7, 11, 17, 23, 31, 41).map { (it * sampleRate / 1000).coerceAtMost(early.size - 1) }.toIntArray()
        setWater(420.0)
        eqGains = null
        reset()
    }

    fun reset() {
        combsL.forEach { it?.clear() }; combsR.forEach { it?.clear() }
        apsL.forEach { it?.clear() }; apsR.forEach { it?.clear() }
        itd.fill(0f)
        lp = 0f
        wL1.clear(); wL2.clear(); wR1.clear(); wR2.clear(); shelf.clear()
        eqL.forEach { it.clear() }; eqR.forEach { it.clear() }
        early.fill(0f)
    }

    fun beginBlock() {
        reverbTarget = OndaFx.reverb.coerceIn(0f, 1f)
        surroundTarget = if (OndaFx.surround) 1f else 0f
        waterTarget = if (OndaFx.funMode == OndaFx.FUN_WATER) 1f else 0f
        atmosTarget = if (OndaFx.funMode == OndaFx.FUN_ATMOS) 1f else 0f
        eqTarget = if (OndaFx.proEq) 1f else 0f
        val g = OndaFx.proGains
        if (g !== eqGains) {
            eqGains = g
            var top = 0f
            for (i in 0 until OndaFx.PRO_BANDS) {
                val db = g.getOrElse(i) { 0f }.toDouble()
                val hz = OndaFx.proFreqs[i]
                // Banda zerada ou acima do limite do arquivo: não gasta processamento.
                eqUsed[i] = kotlin.math.abs(db) > 0.05 && hz < rate * 0.45
                if (eqUsed[i]) { eqL[i].peak(rate, hz, 4.3, db); eqR[i].peak(rate, hz, 4.3, db) }
                if (db > top) top = db.toFloat()
            }
            // Folga para os reforços não estourarem.
            eqPre = Math.pow(10.0, -top * 0.75 / 20.0).toFloat()
        }
        if (waterMix > 1e-4f || waterTarget > 0f) {
            // A "água" ondula: o corte sobe e desce entre ~330 e ~510 Hz, uma vez a cada ~4 s.
            waterPhase += 2 * PI * 0.25 * blockFrames / rate
            if (waterPhase > 2 * PI) waterPhase -= 2 * PI
            setWater(420.0 + 90.0 * sin(waterPhase))
        }
        blockFrames = 0
    }

    private fun setWater(hz: Double) {
        wL1.lowPass(rate, hz, 0.54); wL2.lowPass(rate, hz, 1.31)
        wR1.lowPass(rate, hz, 0.54); wR2.lowPass(rate, hz, 1.31)
    }

    fun process(inL: Float, inR: Float) {
        reverbMix += (reverbTarget - reverbMix) * 0.0005f
        surroundMix += (surroundTarget - surroundMix) * 0.0005f
        waterMix += (waterTarget - waterMix) * 0.0004f
        atmosMix += (atmosTarget - atmosMix) * 0.0004f
        eqMix += (eqTarget - eqMix) * 0.0005f
        blockFrames++
        var l = inL
        var r = inR

        if (surroundMix > 1e-4f) {
            phase += phaseStep
            if (phase > 2 * PI) phase -= 2 * PI
            val p = sin(phase).toFloat()          // -1 esquerda … +1 direita
            val back = (-cos(phase)).toFloat().coerceAtLeast(0f) // atrás da cabeça
            val mid = (l + r) * 0.5f
            val side = (l - r) * 0.5f
            // Atrás, o som fica um pouco mais abafado.
            lp += lpK * (mid - lp)
            val m = mid * (1f - 0.5f * back) + lp * (0.5f * back)
            // O ouvido mais longe ouve um instante depois (até ~0,6 ms).
            itd[itdPos] = m
            val delay = (abs(p) * 0.00065f * rate).toInt().coerceIn(0, itd.size - 1)
            val late = itd[(itdPos - delay + itd.size) % itd.size]
            itdPos = (itdPos + 1) % itd.size
            val gL = sqrt(0.5f * (1f - p)) * 1.25f
            val gR = sqrt(0.5f * (1f + p)) * 1.25f
            val sl = (if (p > 0f) late else m) * gL + side * 0.3f
            val sr = (if (p < 0f) late else m) * gR - side * 0.3f
            val level = 1f - 0.12f * back
            l += (sl * level - l) * surroundMix
            r += (sr * level - r) * surroundMix
        }

        if (eqMix > 1e-4f) {
            var el = l * eqPre
            var er = r * eqPre
            for (i in 0 until OndaFx.PRO_BANDS) {
                if (!eqUsed[i]) continue
                el = eqL[i].run(el)
                er = eqR[i].run(er)
            }
            l += (el - l) * eqMix
            r += (er - r) * eqMix
        }

        if (waterMix > 1e-4f) {
            val fl = wL2.run(wL1.run(l)) * 1.7f
            val fr = wR2.run(wR1.run(r)) * 1.7f
            l += (fl - l) * waterMix
            r += (fr - r) * waterMix
        }

        if (atmosMix > 1e-4f) {
            val mid = (l + r) * 0.5f
            val side = (l - r) * 0.5f
            val deep = shelf.run(mid) * 0.8f
            early[earlyPos] = mid
            var eL = 0f
            var eR = 0f
            for (t in taps.indices) {
                val v = early[(earlyPos - taps[t] + early.size) % early.size] * (0.2f - 0.025f * t)
                if (t % 2 == 0) { eL += v; eR -= v * 0.35f } else { eR += v; eL -= v * 0.35f }
            }
            earlyPos = (earlyPos + 1) % early.size
            val al = deep + side * 1.7f + eL
            val ar = deep - side * 1.7f + eR
            l += (al - l) * atmosMix
            r += (ar - r) * atmosMix
        }

        if (reverbMix > 1e-4f) {
            val input = (l + r) * 0.015f
            var wl = 0f
            var wr = 0f
            for (i in 0 until 8) {
                wl += combsL[i]!!.process(input)
                wr += combsR[i]!!.process(input)
            }
            for (i in 0 until 4) {
                wl = apsL[i]!!.process(wl)
                wr = apsR[i]!!.process(wr)
            }
            val wet = reverbMix * 1.1f
            val dry = 1f - 0.3f * reverbMix
            val nl = l * dry + (wl * 0.9f + wr * 0.1f) * wet
            val nr = r * dry + (wr * 0.9f + wl * 0.1f) * wet
            l = nl
            r = nr
        }

        // Limitador suave, para os picos do reverb não estourarem.
        outL = soft(l)
        outR = soft(r)
    }

    private fun soft(x: Float): Float {
        val a = abs(x)
        if (a <= 0.9f) return x
        val y = 0.9f + 0.1f * kotlin.math.tanh(((a - 0.9f) / 0.1f).toDouble()).toFloat()
        return if (x < 0) -y else y
    }

    /** Filtro biquad (receitas do RBJ). */
    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0
        fun run(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y.toFloat()
        }
        fun clear() { z1 = 0.0; z2 = 0.0 }
        fun lowPass(rate: Int, hz: Double, q: Double) {
            val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * q); val c = cos(w); val a0 = 1 + alpha
            b0 = (1 - c) / 2 / a0; b1 = (1 - c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - alpha) / a0
        }
        fun peak(rate: Int, hz: Double, q: Double, db: Double) {
            val a = Math.pow(10.0, db / 40); val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * q); val c = cos(w)
            val a0 = 1 + alpha / a
            b0 = (1 + alpha * a) / a0; b1 = -2 * c / a0; b2 = (1 - alpha * a) / a0
            a1 = -2 * c / a0; a2 = (1 - alpha / a) / a0
        }
        fun lowShelf(rate: Int, hz: Double, db: Double) {
            val a = Math.pow(10.0, db / 40); val w = 2 * PI * hz / rate; val c = cos(w); val s = sin(w)
            val alpha = s / 2 * sqrt(2.0); val sa = 2 * sqrt(a) * alpha
            val a0 = (a + 1) + (a - 1) * c + sa
            b0 = a * ((a + 1) - (a - 1) * c + sa) / a0
            b1 = 2 * a * ((a - 1) - (a + 1) * c) / a0
            b2 = a * ((a + 1) - (a - 1) * c - sa) / a0
            a1 = -2 * ((a - 1) + (a + 1) * c) / a0
            a2 = ((a + 1) + (a - 1) * c - sa) / a0
        }
    }

    private class Comb(size: Int) {
        private val buf = FloatArray(size.coerceAtLeast(1))
        private var i = 0
        private var store = 0f
        fun process(x: Float): Float {
            val y = buf[i]
            store = y * (1f - DAMP) + store * DAMP
            buf[i] = x + store * ROOM
            if (++i >= buf.size) i = 0
            return y
        }
        fun clear() { buf.fill(0f); store = 0f }
    }

    private class AllPass(size: Int) {
        private val buf = FloatArray(size.coerceAtLeast(1))
        private var i = 0
        fun process(x: Float): Float {
            val b = buf[i]
            buf[i] = x + b * 0.5f
            if (++i >= buf.size) i = 0
            return b - x
        }
        fun clear() = buf.fill(0f)
    }

    private companion object {
        val COMB = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val ALLPASS = intArrayOf(556, 441, 341, 225)
        const val SPREAD = 23
        /** Sala grande e macia, no estilo slowed + reverb. */
        const val ROOM = 0.86f
        const val DAMP = 0.35f
    }
}
