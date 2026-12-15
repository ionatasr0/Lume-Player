package com.interbus.ondaplayer.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Uma foto dos ajustes de efeito. O app troca a foto inteira de uma vez e a thread de áudio
 * lê no começo de cada bloco, então nunca vê metade de um ajuste.
 */
class FxSettings(
    /** Reverb, de 0 (desligado) a 1. */
    val reverb: Float = 0f,
    /** Tamanho da sala, 0 (quarto) a 1 (catedral). */
    val reverbSize: Float = 0.6f,
    /** Abafamento das paredes, 0 (brilhante) a 1 (abafado). */
    val reverbDamp: Float = 0.4f,
    /** Pré-delay: quanto o eco demora para começar, em ms. */
    val reverbPreDelayMs: Float = 20f,
    /** Surround 8D. */
    val surround: Boolean = false,
    /** Velocidade do giro, 0 (bem lento) a 1 (rápido). */
    val surroundSpeed: Float = 0.35f,
    /** Quanto o som se afasta do centro, 0 a 1. */
    val surroundDepth: Float = 1f,
    /** Modo diversão (OndaFx.FUN_*). */
    val funMode: Int = 0,
    /** Equalizador de 32 bandas. */
    val proEq: Boolean = false,
    val proGains: FloatArray = FloatArray(OndaFx.PRO_BANDS),
    /** Crossfeed para fone: 0 desligado, 1 suave, 2 médio, 3 forte. */
    val crossfeed: Int = 0,
    /** Volume noturno: 0 desligado, 1 leve, 2 forte. */
    val night: Int = 0,
    /** Retrô: 0 desligado, 1 vinil, 2 fita, 3 rádio AM. */
    val vintage: Int = 0,
    /** Largura estéreo: 0 mono, 1 normal, 2 bem aberto. */
    val width: Float = 1f,
    /** Karaokê: tira a voz do centro e mantém o grave. */
    val karaoke: Boolean = false,
    /** Tipo do reverb: 0 placa (estúdio), 1 salão de concerto. */
    val reverbType: Int = 0,
    /** Eco: quantidade 0 a 1, tempo em ms e quanto cada repetição volta (0 a 0,85). */
    val echo: Float = 0f,
    val echoTimeMs: Float = 320f,
    val echoFeedback: Float = 0.35f,
    /** Chorus, exciter e de-esser, de 0 a 1. */
    val chorus: Float = 0f,
    val exciter: Float = 0f,
    val deEsser: Float = 0f,
    /** Tom: grave e agudo em dB, de -12 a +12. */
    val toneBass: Float = 0f,
    val toneTreble: Float = 0f,
) {
    val active: Boolean
        get() = reverb > 0.001f || surround || funMode == OndaFx.FUN_WATER || funMode == OndaFx.FUN_ATMOS ||
            proEq || crossfeed != 0 || night != 0 || vintage != 0 || abs(width - 1f) > 0.005f || karaoke ||
            echo > 0.001f || chorus > 0.001f || exciter > 0.001f || deEsser > 0.001f ||
            abs(toneBass) > 0.05f || abs(toneTreble) > 0.05f
}

/** O que o motor sabe sobre o caminho do áudio atual (implementado pelo sink). */
interface FxSinkState {
    val highResInput: Boolean
    val converting: Boolean
}

/** Ajustes compartilhados entre o app e a thread de áudio. */
object OndaFx {
    @Volatile var settings: FxSettings = FxSettings()

    /**
     * Slowed ligado: áudio de alta resolução (24 bits/float) passa a sair em 16 bits, porque é
     * só nesse caminho que o Media3 aplica velocidade e tom.
     */
    @Volatile var forceInt16: Boolean = false

    /** O sink atual (um por player). */
    @Volatile internal var sink: FxSinkState? = null

    val active: Boolean get() = settings.active

    const val PRO_BANDS = 32

    /** Centros das 32 bandas: de 20 Hz a 20 kHz, em passos iguais na escala logarítmica. */
    val proFreqs: DoubleArray = DoubleArray(PRO_BANDS) { i -> 20.0 * Math.pow(1000.0, i / (PRO_BANDS - 1.0)) }

    const val FUN_NONE = 0
    const val FUN_NIGHTCORE = 1
    const val FUN_WATER = 2
    const val FUN_ATMOS = 3

    const val VINTAGE_VINYL = 1
    const val VINTAGE_TAPE = 2
    const val VINTAGE_RADIO = 3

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
 * O processamento em si, em blocos: cada efeito passa pelo bloco inteiro de uma vez e efeitos
 * desligados nem entram no laço. Ligar, desligar e trocar de modo é sempre suave.
 *
 * Ordem: EQ Pro → tom → de-esser → exciter → palco (largura/karaokê) → retrô → diversão →
 * chorus → 8D → crossfeed → eco → reverb → volume noturno → limitador.
 */
internal class FxDsp {
    private var rate = 44100
    private var k = 0.0006f // suavização por amostra (~35 ms)

    val busy: Boolean
        get() = eqMix > 1e-4f || stageMix > 1e-4f || abs(curWidth - 1f) > 1e-3f || vMix > 1e-4f ||
            waterMix > 1e-4f || atmosMix > 1e-4f || surroundMix > 1e-4f || cfMix > 1e-4f ||
            reverbMix > 1e-4f || nightMix > 1e-4f || echoMix > 1e-4f || chorusMix > 1e-4f ||
            exciterMix > 1e-4f || deEssMix > 1e-4f || toneOn

    // ── Extras: tom, de-esser, exciter, chorus, eco e salão ──
    private val tone = ToneStack()
    private val deEss = DeEsser()
    private val exciterFx = Exciter()
    private val chorusFx = Chorus()
    private val echoFx = Echo()
    private val hall = HallReverb()
    private var toneOn = false
    private var curBass = 0f
    private var curTreble = 0f
    private var echoMix = 0f
    private var chorusMix = 0f
    private var exciterMix = 0f
    private var deEssMix = 0f
    private var hallMix = 0f
    /** Suavização por bloco: aproxima o valor do alvo como a suavização por amostra faria em [n] amostras. */
    private fun glide(cur: Float, target: Float, n: Int): Float {
        val a = 1f - (1f - k).pow(n)
        val next = cur + (target - cur) * a
        return if (abs(next - target) < 1e-4f) target else next
    }

    // ── EQ Pro ──
    private val eqL = Array(OndaFx.PRO_BANDS) { Biquad() }
    private val eqR = Array(OndaFx.PRO_BANDS) { Biquad() }
    private val eqCur = FloatArray(OndaFx.PRO_BANDS)
    private val eqActive = IntArray(OndaFx.PRO_BANDS)
    private var eqCount = 0
    private var eqPre = 1f
    private var eqMix = 0f

    // ── Palco: largura e karaokê ──
    private var curWidth = 1f
    private var stageMix = 0f // karaokê
    private val bassKeep = Biquad()

    // ── Retrô ──
    private var vMode = 0
    private var vMix = 0f
    private val modL = FloatArray(4096)
    private val modR = FloatArray(4096)
    private var modPos = 0
    private val wow = Osc()
    private val wow2 = Osc()
    private val flutter = Osc()
    private val vf1L = Biquad(); private val vf1R = Biquad()
    private val vf2L = Biquad(); private val vf2R = Biquad()
    private val vf3L = Biquad(); private val vf3R = Biquad()
    private var crackle = 0f
    private var noiseLp = 0f
    private var hissPrev = 0f
    private var seed = 0x2545F491

    // ── Diversão ──
    private var waterMix = 0f
    private var atmosMix = 0f
    private val wL1 = Biquad(); private val wL2 = Biquad()
    private val wR1 = Biquad(); private val wR2 = Biquad()
    private var waterPhase = 0.0
    private val shelf = Biquad()
    private val early = FloatArray(16384)
    private var earlyPos = 0
    private var taps = IntArray(0)

    // ── Surround 8D ──
    private var surroundMix = 0f
    private val spin = Osc()
    private val itd = FloatArray(256)
    private var itdPos = 0
    private var backLp = 0f
    private var backK = 0.3f

    // ── Crossfeed (no estilo do bs2b) ──
    private var cfMode = 0
    private var cfMix = 0f
    private var cfA0Lo = 0f; private var cfB1Lo = 0f
    private var cfA0Hi = 1f; private var cfA1Hi = 0f; private var cfB1Hi = 0f
    private var cfGain = 1f
    private var cfLoL = 0f; private var cfLoR = 0f
    private var cfHiL = 0f; private var cfHiR = 0f
    private var cfPrevL = 0f; private var cfPrevR = 0f

    // ── Reverb (placa Dattorro com pré-delay e corte de grave na entrada) ──
    private var reverbMix = 0f
    private val plate = PlateReverb()
    private var pre = FloatArray(1)
    private var prePos = 0
    private var preLen = 0
    private var revHp = 0f
    private var revHpPrev = 0f
    private var revHpK = 0.97f

    // ── Volume noturno ──
    private var nightMode = 0
    private var nightMix = 0f
    private var nightEnvDb = -90f
    private var nightGain = 1f
    private var nightTarget = 1f
    private var nightPeak = 0f
    private var nightCount = 0
    private var nightAtt = 0f
    private var nightRel = 0f

    // ── Limitador ──
    private var limGain = 1f
    private var limRel = 0.9999f

    fun configure(sampleRate: Int) {
        rate = sampleRate
        k = (1.0 - exp(-1.0 / (0.035 * sampleRate))).toFloat()
        val s = sampleRate / 44100f
        plate.configure(sampleRate)
        hall.configure(sampleRate)
        tone.configure(sampleRate); deEss.configure(sampleRate); exciterFx.configure(sampleRate)
        chorusFx.configure(sampleRate); echoFx.configure(sampleRate)
        pre = FloatArray((0.15 * sampleRate).toInt() + 2)
        revHpK = exp(-2.0 * PI * 180.0 / sampleRate).toFloat()
        backK = (1.0 - exp(-2.0 * PI * 3500.0 / sampleRate)).toFloat()
        shelf.lowShelf(sampleRate, 90.0, 8.0)
        bassKeep.lowPass(sampleRate, 160.0, 0.707)
        taps = intArrayOf(7, 11, 17, 23, 31, 41).map { (it * sampleRate / 1000).coerceAtMost(early.size - 1) }.toIntArray()
        setWater(420.0)
        nightAtt = (1.0 - exp(-CTRL / (0.010 * sampleRate))).toFloat()
        nightRel = (1.0 - exp(-CTRL / (0.300 * sampleRate))).toFloat()
        limRel = exp(-1.0 / (0.060 * sampleRate)).toFloat()
        for (i in eqCur.indices) eqCur[i] = 0f
        eqCount = 0
        eqPre = 1f
        setVintage(vMode)
        setCrossfeed(cfMode)
        reset()
    }

    fun reset() {
        eqL.forEach { it.clear() }; eqR.forEach { it.clear() }
        bassKeep.clear()
        modL.fill(0f); modR.fill(0f)
        vf1L.clear(); vf1R.clear(); vf2L.clear(); vf2R.clear(); vf3L.clear(); vf3R.clear()
        crackle = 0f; noiseLp = 0f; hissPrev = 0f
        wL1.clear(); wL2.clear(); wR1.clear(); wR2.clear(); shelf.clear()
        early.fill(0f)
        itd.fill(0f); backLp = 0f
        cfLoL = 0f; cfLoR = 0f; cfHiL = 0f; cfHiR = 0f; cfPrevL = 0f; cfPrevR = 0f
        plate.clear(); hall.clear()
        tone.clear(); deEss.clear(); exciterFx.clear(); chorusFx.clear(); echoFx.clear()
        pre.fill(0f); revHp = 0f; revHpPrev = 0f
        nightEnvDb = -90f; nightGain = nightTarget; nightPeak = 0f; nightCount = 0
        limGain = 1f
    }

    /** Processa [n] quadros no lugar. Áudio mono chega com [l] e [r] iguais. */
    fun process(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        if (n <= 0) return
        stageEq(l, r, n, s)
        stageTone(l, r, n, s)
        stageDeEss(l, r, n, s)
        stageExciter(l, r, n, s)
        stageStage(l, r, n, s)
        stageVintage(l, r, n, s)
        stageFun(l, r, n, s)
        stageChorus(l, r, n, s)
        stageSurround(l, r, n, s)
        stageCrossfeed(l, r, n, s)
        stageEcho(l, r, n, s)
        stageReverb(l, r, n, s)
        stageNight(l, r, n, s)
        stageLimiter(l, r, n)
    }

    // ───────────────────────── EQ Pro ─────────────────────────

    private fun stageEq(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val target = if (s.proEq) 1f else 0f
        if (eqMix < 1e-4f && target == 0f) { eqMix = 0f; return }
        // Ganhos deslizam no máximo ~40 dB/s: pintar a curva não estala.
        val step = max(0.25f, 40f * n / rate)
        var top = 0f
        var count = 0
        for (i in 0 until OndaFx.PRO_BANDS) {
            val want = s.proGains.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
            val was = eqCur[i]
            val now = if (abs(want - was) <= step) want else was + if (want > was) step else -step
            val hz = OndaFx.proFreqs[i]
            val use = abs(now) > 0.05f && hz < rate * 0.45
            if (use) {
                val wasUsed = abs(was) > 0.05f
                if (!wasUsed) { eqL[i].clear(); eqR[i].clear() }
                if (now != was || !wasUsed) { eqL[i].peak(rate, hz, 4.3, now.toDouble()); eqR[i].peak(rate, hz, 4.3, now.toDouble()) }
                eqActive[count++] = i
            }
            eqCur[i] = now
            if (now > top) top = now
        }
        eqCount = count
        // Folga: o limitador cuida do resto, então basta tirar parte do maior reforço.
        val preTo = 10f.pow(-top * 0.6f / 20f)
        val preFrom = eqPre
        eqPre = preTo
        var m = eqMix
        val inv = 1f / n
        for (j in 0 until n) {
            m += (target - m) * k
            val g = preFrom + (preTo - preFrom) * (j * inv)
            var el = l[j] * g
            var er = r[j] * g
            for (c in 0 until count) {
                val b = eqActive[c]
                el = eqL[b].run(el)
                er = eqR[b].run(er)
            }
            l[j] += (el - l[j]) * m
            r[j] += (er - r[j]) * m
        }
        eqMix = m
    }

    // ───────────────────── Largura e karaokê ─────────────────────

    private fun stageStage(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val wTarget = s.width.coerceIn(0f, 2f)
        val kTarget = if (s.karaoke) 1f else 0f
        if (abs(curWidth - 1f) < 1e-3f && wTarget == 1f && stageMix < 1e-4f && kTarget == 0f) {
            curWidth = 1f; stageMix = 0f; return
        }
        var w = curWidth
        var m = stageMix
        for (j in 0 until n) {
            w += (wTarget - w) * k
            m += (kTarget - m) * k
            val mid = (l[j] + r[j]) * 0.5f
            val side = (l[j] - r[j]) * 0.5f * w
            var ol = mid + side
            var rr = mid - side
            if (m > 1e-4f) {
                // Sem o centro (onde mora a voz), mas com o grave de volta para não ficar oco.
                val bass = bassKeep.run(mid)
                val kl = side * 1.4f + bass
                val kr = -side * 1.4f + bass
                ol += (kl - ol) * m
                rr += (kr - rr) * m
            }
            l[j] = ol
            r[j] = rr
        }
        curWidth = w
        stageMix = m
    }

    // ───────────────────────── Retrô ─────────────────────────

    private fun setVintage(mode: Int) {
        vMode = mode
        when (mode) {
            OndaFx.VINTAGE_VINYL -> {
                vf1L.highPass(rate, 35.0, 0.707); vf1R.highPass(rate, 35.0, 0.707)
                vf2L.lowPass(rate, 11500.0, 0.707); vf2R.lowPass(rate, 11500.0, 0.707)
                vf3L.lowShelf(rate, 120.0, 1.5); vf3R.lowShelf(rate, 120.0, 1.5)
                wow.set(rate, 0.55); wow2.set(rate, 0.0); flutter.set(rate, 0.0)
            }
            OndaFx.VINTAGE_TAPE -> {
                vf1L.lowShelf(rate, 75.0, 2.5); vf1R.lowShelf(rate, 75.0, 2.5)
                vf2L.lowPass(rate, 13000.0, 0.6); vf2R.lowPass(rate, 13000.0, 0.6)
                vf3L.highPass(rate, 25.0, 0.707); vf3R.highPass(rate, 25.0, 0.707)
                wow.set(rate, 0.8); wow2.set(rate, 0.37); flutter.set(rate, 7.1)
            }
            OndaFx.VINTAGE_RADIO -> {
                vf1L.highPass(rate, 350.0, 0.8); vf1R.highPass(rate, 350.0, 0.8)
                vf2L.lowPass(rate, 3300.0, 0.9); vf2R.lowPass(rate, 3300.0, 0.9)
                vf3L.lowPass(rate, 3600.0, 0.6); vf3R.lowPass(rate, 3600.0, 0.6)
                wow.set(rate, 0.0); wow2.set(rate, 0.0); flutter.set(rate, 0.0)
            }
        }
    }

    private fun stageVintage(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val want = s.vintage.coerceIn(0, 3)
        // Troca de modo: desce o atual até zero e só então entra o novo.
        if (want != vMode && vMix < 1e-3f) {
            vMix = 0f
            modL.fill(0f); modR.fill(0f)
            vf1L.clear(); vf1R.clear(); vf2L.clear(); vf2R.clear(); vf3L.clear(); vf3R.clear()
            setVintage(want)
        }
        if (vMode == 0) { vMix = 0f; return }
        val target = if (want == vMode) 1f else 0f
        val ms = rate / 1000f
        val base = 4f * ms
        val (wowD, wow2D, flutD) = when (vMode) {
            OndaFx.VINTAGE_VINYL -> Triple(0.22f * ms, 0f, 0f)
            OndaFx.VINTAGE_TAPE -> Triple(0.35f * ms, 0.2f * ms, 0.035f * ms)
            else -> Triple(0f, 0f, 0f)
        }
        val mask = modL.size - 1
        var m = vMix
        for (j in 0 until n) {
            m += (target - m) * k
            val inL = l[j]
            val inR = r[j]
            modL[modPos] = inL
            modR[modPos] = inR
            val d = base + wowD * wow.next() + wow2D * wow2.next() + flutD * flutter.next()
            val rp = modPos - d
            val i0 = floor(rp).toInt()
            val f = rp - i0
            val a = i0 and mask
            val b = (i0 + 1) and mask
            var x = modL[a] + (modL[b] - modL[a]) * f
            var y = modR[a] + (modR[b] - modR[a]) * f
            modPos = (modPos + 1) and mask
            when (vMode) {
                OndaFx.VINTAGE_VINYL -> {
                    x = vf3L.run(vf2L.run(vf1L.run(x)))
                    y = vf3R.run(vf2R.run(vf1R.run(y)))
                    // Palco um pouco mais estreito, chiado de superfície e estalos.
                    val mid = (x + y) * 0.5f
                    x = mid + (x - mid) * 0.85f
                    y = mid + (y - mid) * 0.85f
                    val dust = surface() + crackleSample()
                    x += dust; y += dust * 0.92f
                }
                OndaFx.VINTAGE_TAPE -> {
                    x = vf3L.run(vf2L.run(sat(vf1L.run(x), 1.5f)))
                    y = vf3R.run(vf2R.run(sat(vf1R.run(y), 1.5f)))
                    val h = hiss()
                    x += h; y += h * 0.8f
                }
                else -> {
                    var mono = (x + y) * 0.5f
                    mono = vf3L.run(vf2L.run(vf1L.run(mono)))
                    mono = sat(mono * 1.6f, 2.2f) + rnd() * 0.0025f
                    x = mono; y = mono
                }
            }
            l[j] = inL + (x - inL) * m
            r[j] = inR + (y - inR) * m
        }
        wow.normalize(); wow2.normalize(); flutter.normalize()
        vMix = m
        if (m < 1e-4f && target == 0f && want == 0) { vMix = 0f; vMode = 0 }
    }

    private fun rnd(): Float {
        var x = seed
        x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
        seed = x
        return x * 4.656613e-10f
    }

    /** Chiado de superfície do disco: ruído abafado, bem baixinho. */
    private fun surface(): Float {
        noiseLp += 0.18f * (rnd() - noiseLp)
        return noiseLp * 0.004f
    }

    /** Estalos: alguns grandes por segundo e muitos pequenininhos. */
    private fun crackleSample(): Float {
        val p = (rnd() + 1f) * 0.5f
        if (p < 2.5f / rate) crackle = (if (rnd() > 0f) 1f else -1f) * (0.04f + 0.08f * abs(rnd()))
        else if (p < 40f / rate) crackle = rnd() * 0.012f
        val out = crackle
        crackle *= 0.55f
        return out
    }

    /** Chiado de fita: ruído brilhante. */
    private fun hiss(): Float {
        val w = rnd()
        val h = w - hissPrev * 0.6f
        hissPrev = w
        return h * 0.0014f
    }

    private fun sat(x: Float, drive: Float): Float = (tanh((x * drive).toDouble()) / drive).toFloat()

    // ───────────────────────── Diversão ─────────────────────────

    private fun setWater(hz: Double) {
        wL1.lowPass(rate, hz, 0.54); wL2.lowPass(rate, hz, 1.31)
        wR1.lowPass(rate, hz, 0.54); wR2.lowPass(rate, hz, 1.31)
    }

    private fun stageFun(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val wt = if (s.funMode == OndaFx.FUN_WATER) 1f else 0f
        val at = if (s.funMode == OndaFx.FUN_ATMOS) 1f else 0f
        if (waterMix > 1e-4f || wt > 0f) {
            // A "água" ondula: o corte sobe e desce entre ~330 e ~510 Hz, uma vez a cada ~4 s.
            waterPhase += 2 * PI * 0.25 * n / rate
            if (waterPhase > 2 * PI) waterPhase -= 2 * PI
            setWater(420.0 + 90.0 * sin(waterPhase))
            var m = waterMix
            for (j in 0 until n) {
                m += (wt - m) * k
                val fl = wL2.run(wL1.run(l[j])) * 1.7f
                val fr = wR2.run(wR1.run(r[j])) * 1.7f
                l[j] += (fl - l[j]) * m
                r[j] += (fr - r[j]) * m
            }
            waterMix = if (m < 1e-4f && wt == 0f) 0f else m
        }
        if (atmosMix > 1e-4f || at > 0f) {
            var m = atmosMix
            val size = early.size
            for (j in 0 until n) {
                m += (at - m) * k
                val mid = (l[j] + r[j]) * 0.5f
                val side = (l[j] - r[j]) * 0.5f
                val deep = shelf.run(mid) * 0.8f
                early[earlyPos] = mid
                var eL = 0f
                var eR = 0f
                for (t in taps.indices) {
                    var idx = earlyPos - taps[t]
                    if (idx < 0) idx += size
                    val v = early[idx] * (0.2f - 0.025f * t)
                    if (t % 2 == 0) { eL += v; eR -= v * 0.35f } else { eR += v; eL -= v * 0.35f }
                }
                earlyPos++
                if (earlyPos >= size) earlyPos = 0
                val al = deep + side * 1.7f + eL
                val ar = deep - side * 1.7f + eR
                l[j] += (al - l[j]) * m
                r[j] += (ar - r[j]) * m
            }
            atmosMix = if (m < 1e-4f && at == 0f) 0f else m
        }
    }

    // ───────────────────────── Surround 8D ─────────────────────────

    private fun stageSurround(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val target = if (s.surround) 1f else 0f
        if (surroundMix < 1e-4f && target == 0f) { surroundMix = 0f; return }
        // 0 → uma volta a cada ~50 s; 0,35 → ~15 s (o clássico); 1 → ~2,5 s.
        val sp = s.surroundSpeed.coerceIn(0f, 1f)
        spin.retune(rate, 0.02 + 0.38 * sp * sp)
        val depth = s.surroundDepth.coerceIn(0f, 1f)
        val size = itd.size
        val maxDelay = 0.00065f * rate
        var m = surroundMix
        for (j in 0 until n) {
            m += (target - m) * k
            val sn = spin.next()
            val cs = spin.cosv
            val p = sn * depth                         // -1 esquerda … +1 direita
            val back = (-cs).coerceAtLeast(0f) * depth  // atrás da cabeça
            val mid = (l[j] + r[j]) * 0.5f
            val side = (l[j] - r[j]) * 0.5f
            // Atrás, o som fica um pouco mais abafado.
            backLp += backK * (mid - backLp)
            val mm = mid * (1f - 0.5f * back) + backLp * (0.5f * back)
            // O ouvido mais longe ouve um instante depois (até ~0,65 ms), com interpolação.
            itd[itdPos] = mm
            val dl = abs(p) * maxDelay
            val di = dl.toInt()
            val fr = dl - di
            var a = itdPos - di; if (a < 0) a += size
            var b = a - 1; if (b < 0) b += size
            val late = itd[a] + (itd[b] - itd[a]) * fr
            itdPos++; if (itdPos >= size) itdPos = 0
            val gL = sqrt(0.5f * (1f - p)) * 1.25f
            val gR = sqrt(0.5f * (1f + p)) * 1.25f
            val sl = (if (p > 0f) late else mm) * gL + side * 0.3f
            val sr = (if (p < 0f) late else mm) * gR - side * 0.3f
            val level = 1f - 0.12f * back
            l[j] += (sl * level - l[j]) * m
            r[j] += (sr * level - r[j]) * m
        }
        spin.normalize()
        surroundMix = if (m < 1e-4f && target == 0f) 0f else m
    }

    // ───────────────────────── Crossfeed ─────────────────────────

    private fun setCrossfeed(mode: Int) {
        cfMode = mode
        // Corte e quanto do outro lado entra (dB): suave, médio (Chu Moy) e forte (Jan Meier).
        val (fc, feed) = when (mode) {
            1 -> 700.0 to 4.5
            2 -> 700.0 to 6.0
            3 -> 650.0 to 9.5
            else -> return
        }
        val gbLo = feed * -5.0 / 6.0 - 3.0
        val gbHi = feed / 6.0 - 3.0
        val gLo = 10.0.pow(gbLo / 20.0)
        val gHi = 1.0 - 10.0.pow(gbHi / 20.0)
        val fcHi = fc * 2.0.pow((gbLo - 20.0 * log10(gHi)) / 12.0)
        var x = exp(-2.0 * PI * fc / rate)
        cfB1Lo = x.toFloat(); cfA0Lo = (gLo * (1.0 - x)).toFloat()
        x = exp(-2.0 * PI * fcHi / rate)
        cfB1Hi = x.toFloat(); cfA0Hi = (1.0 - gHi * (1.0 - x)).toFloat(); cfA1Hi = (-x).toFloat()
        cfGain = (1.0 / (1.0 - gHi + gLo)).toFloat()
    }

    private fun stageCrossfeed(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val want = s.crossfeed.coerceIn(0, 3)
        if (want != cfMode && cfMix < 1e-3f) {
            cfMix = 0f
            cfLoL = 0f; cfLoR = 0f; cfHiL = 0f; cfHiR = 0f; cfPrevL = 0f; cfPrevR = 0f
            setCrossfeed(want)
            if (want == 0) cfMode = 0
        }
        if (cfMode == 0) { cfMix = 0f; return }
        val target = if (want == cfMode) 1f else 0f
        var m = cfMix
        for (j in 0 until n) {
            m += (target - m) * k
            val il = l[j]
            val ir = r[j]
            cfLoL = cfA0Lo * il + cfB1Lo * cfLoL
            cfLoR = cfA0Lo * ir + cfB1Lo * cfLoR
            cfHiL = cfA0Hi * il + cfA1Hi * cfPrevL + cfB1Hi * cfHiL
            cfHiR = cfA0Hi * ir + cfA1Hi * cfPrevR + cfB1Hi * cfHiR
            cfPrevL = il
            cfPrevR = ir
            val ol = (cfHiL + cfLoR) * cfGain
            val rr = (cfHiR + cfLoL) * cfGain
            l[j] = il + (ol - il) * m
            r[j] = ir + (rr - ir) * m
        }
        cfMix = m
        if (m < 1e-4f && want == 0) { cfMix = 0f; cfMode = 0 }
    }

    // ───────────────────────── Reverb ─────────────────────────

    private fun stageReverb(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val target = s.reverb.coerceIn(0f, 1f)
        if (reverbMix < 1e-4f && target <= 0.001f) { reverbMix = 0f; return }
        // Tamanho: quanto a sala segura o som. Abafamento: quanto as paredes comem o agudo.
        plate.decay = 0.40f + 0.48f * s.reverbSize.coerceIn(0f, 1f)
        plate.damping = 0.15f + 0.55f * s.reverbDamp.coerceIn(0f, 1f)
        hall.set(s.reverbSize.coerceIn(0f, 1f), s.reverbDamp.coerceIn(0f, 1f))
        preLen = (s.reverbPreDelayMs.coerceIn(0f, 120f) * rate / 1000f).toInt().coerceIn(0, pre.size - 1)
        val pl = pre.size
        var m = reverbMix
        for (j in 0 until n) {
            m += (target - m) * k
            // Grave fora da sala: o eco não embola o baixo.
            val x = (l[j] + r[j]) * 0.5f
            revHp = revHpK * (revHp + x - revHpPrev)
            revHpPrev = x
            pre[prePos] = revHp
            var rp = prePos - preLen; if (rp < 0) rp += pl
            val input = pre[rp]
            prePos++; if (prePos >= pl) prePos = 0
            var wl = 0f
            var wr = 0f
            if (hallMix < 0.9999f) { plate.process(input); wl = plate.outL * (1f - hallMix); wr = plate.outR * (1f - hallMix) }
            if (hallMix > 1e-4f) { hall.process(input); wl += hall.outL * hallMix * HALL_WET; wr += hall.outR * hallMix * HALL_WET }
            hallMix += ((if (s.reverbType == 1) 1f else 0f) - hallMix) * k
            if (hallMix < 1e-4f) hallMix = 0f else if (hallMix > 0.9999f) hallMix = 1f
            val wet = m * WET
            val dry = 1f - 0.3f * m
            l[j] = l[j] * dry + wl * wet
            r[j] = r[j] * dry + wr * wet
        }
        reverbMix = if (m < 1e-4f && target <= 0.001f) 0f else m
    }

    // ───────────────────────── Extras ─────────────────────────

    private fun stageTone(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val tb = s.toneBass.coerceIn(-12f, 12f); val tt = s.toneTreble.coerceIn(-12f, 12f)
        curBass = glide(curBass, tb, n); curTreble = glide(curTreble, tt, n)
        toneOn = abs(curBass) > 0.05f || abs(curTreble) > 0.05f
        if (!toneOn) { curBass = 0f; curTreble = 0f; return }
        // Passos de 0,1 dB: o filtro só é recalculado quando o valor muda de verdade.
        tone.process(l, r, n, (curBass * 10).roundToIntF() / 10f, (curTreble * 10).roundToIntF() / 10f)
    }

    private fun stageDeEss(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val t = s.deEsser.coerceIn(0f, 1f)
        if (deEssMix == 0f && t <= 0.001f) return
        if (deEssMix == 0f) deEss.clear()
        deEssMix = glide(deEssMix, t, n)
        deEss.process(l, r, n, deEssMix)
    }

    private fun stageExciter(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val t = s.exciter.coerceIn(0f, 1f)
        if (exciterMix == 0f && t <= 0.001f) return
        if (exciterMix == 0f) exciterFx.clear()
        exciterMix = glide(exciterMix, t, n)
        exciterFx.process(l, r, n, exciterMix)
    }

    private fun stageChorus(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val t = s.chorus.coerceIn(0f, 1f)
        if (chorusMix == 0f && t <= 0.001f) return
        if (chorusMix == 0f) chorusFx.clear()
        chorusMix = glide(chorusMix, t, n)
        chorusFx.process(l, r, n, chorusMix)
    }

    private fun stageEcho(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val t = s.echo.coerceIn(0f, 1f)
        if (echoMix == 0f && t <= 0.001f) return
        if (echoMix == 0f) echoFx.clear()
        echoMix = glide(echoMix, t, n)
        echoFx.process(l, r, n, echoMix, s.echoTimeMs, s.echoFeedback)
    }

    private fun Float.roundToIntF(): Int = if (this >= 0f) (this + 0.5f).toInt() else (this - 0.5f).toInt()

    // ───────────────────────── Volume noturno ─────────────────────────

    private fun stageNight(l: FloatArray, r: FloatArray, n: Int, s: FxSettings) {
        val want = s.night.coerceIn(0, 2)
        if (want != 0) nightMode = want
        val target = if (want != 0) 1f else 0f
        if (nightMix < 1e-4f && target == 0f) { nightMix = 0f; return }
        // Leve: segura os picos e sobe o baixinho. Forte: quase tudo no mesmo volume.
        val thr = if (nightMode == 2) -30f else -20f
        val ratio = if (nightMode == 2) 4f else 2f
        val makeup = if (nightMode == 2) 12f else 6f
        val slope = 1f - 1f / ratio
        var m = nightMix
        var g = nightGain
        for (j in 0 until n) {
            m += (target - m) * k
            val a = max(abs(l[j]), abs(r[j]))
            if (a > nightPeak) nightPeak = a
            if (++nightCount >= CTRL_I) {
                // A cada 32 amostras: nível em dB, envelope e ganho (log só aqui, não em toda amostra).
                val lvl = 20f * log10(nightPeak + 1e-9f)
                nightEnvDb += (lvl - nightEnvDb) * (if (lvl > nightEnvDb) nightAtt else nightRel)
                val over = nightEnvDb - thr
                val knee = 6f
                val gr = when {
                    over <= -knee / 2 -> 0f
                    over >= knee / 2 -> over * slope
                    else -> slope * (over + knee / 2) * (over + knee / 2) / (2 * knee)
                }
                // No silêncio, não sobe o volume (senão o chiado aparece).
                val gate = ((nightEnvDb + 60f) / 15f).coerceIn(0f, 1f)
                nightTarget = 10f.pow((makeup * gate - gr) / 20f)
                nightPeak = 0f
                nightCount = 0
            }
            g += (nightTarget - g) * 0.002f
            val gg = 1f + (g - 1f) * m
            l[j] *= gg
            r[j] *= gg
        }
        nightGain = g
        nightMix = if (m < 1e-4f && target == 0f) 0f else m
    }

    // ───────────────────────── Limitador ─────────────────────────

    /**
     * Limitador de pico: abaixa na hora em que passaria de -0,3 dBFS e volta em ~60 ms.
     * Abaixo do limite o som passa intacto (o antigo corte suave mexia desde 0,9).
     */
    private fun stageLimiter(l: FloatArray, r: FloatArray, n: Int) {
        var g = limGain
        for (j in 0 until n) {
            val a = max(abs(l[j]), abs(r[j]))
            val need = if (a > LIMIT) LIMIT / a else 1f
            g = if (need < g) need else 1f - (1f - g) * limRel
            if (g > 0.99999f) {
                g = 1f
            } else {
                l[j] *= g
                r[j] *= g
            }
        }
        limGain = g
    }

    // ───────────────────────── Peças ─────────────────────────

    /** Oscilador por rotação: seno e cosseno sem chamar sin() a cada amostra. */
    private class Osc {
        private var c = 1.0; private var s = 0.0
        private var dc = 1.0; private var ds = 0.0
        private var hz = -1.0
        val cosv: Float get() = c.toFloat()
        fun set(rate: Int, freq: Double) { hz = freq; val w = 2 * PI * freq / rate; dc = cos(w); ds = sin(w) }
        fun retune(rate: Int, freq: Double) { if (freq != hz) set(rate, freq) }
        fun next(): Float {
            val nc = c * dc - s * ds
            s = s * dc + c * ds
            c = nc
            return s.toFloat()
        }
        fun normalize() { val m = 1.0 / sqrt(c * c + s * s); c *= m; s *= m }
    }

    /** Filtro biquad (receitas do RBJ), forma direta II transposta, em double. */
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
        fun highPass(rate: Int, hz: Double, q: Double) {
            val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * q); val c = cos(w); val a0 = 1 + alpha
            b0 = (1 + c) / 2 / a0; b1 = -(1 + c) / a0; b2 = b0; a1 = -2 * c / a0; a2 = (1 - alpha) / a0
        }
        fun peak(rate: Int, hz: Double, q: Double, db: Double) {
            val a = 10.0.pow(db / 40); val w = 2 * PI * hz / rate; val alpha = sin(w) / (2 * q); val c = cos(w)
            val a0 = 1 + alpha / a
            b0 = (1 + alpha * a) / a0; b1 = -2 * c / a0; b2 = (1 - alpha * a) / a0
            a1 = -2 * c / a0; a2 = (1 - alpha / a) / a0
        }
        fun lowShelf(rate: Int, hz: Double, db: Double) {
            val a = 10.0.pow(db / 40); val w = 2 * PI * hz / rate; val c = cos(w); val s = sin(w)
            val alpha = s / 2 * sqrt(2.0); val sa = 2 * sqrt(a) * alpha
            val a0 = (a + 1) + (a - 1) * c + sa
            b0 = a * ((a + 1) - (a - 1) * c + sa) / a0
            b1 = 2 * a * ((a - 1) - (a + 1) * c) / a0
            b2 = a * ((a + 1) - (a - 1) * c - sa) / a0
            a1 = -2 * ((a - 1) + (a + 1) * c) / a0
            a2 = ((a + 1) + (a - 1) * c - sa) / a0
        }
    }

    private companion object {
        /** Volume do eco, calibrado para soar tão presente quanto o reverb antigo na mesma porcentagem. */
        const val WET = 0.48f
        /** Volume do salão de concerto, calibrado para soar tão presente quanto a placa. */
        const val HALL_WET = 3.2f
        const val CTRL = 32.0
        const val CTRL_I = 32
        /** -0,3 dBFS. */
        const val LIMIT = 0.966f
    }
}
