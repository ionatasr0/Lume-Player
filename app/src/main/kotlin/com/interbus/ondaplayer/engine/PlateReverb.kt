package com.interbus.ondaplayer.engine

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Reverb de placa no estilo do artigo de Jon Dattorro, "Effect Design, Part 1: Reverberator and
 * Other Filters" (J. Audio Eng. Soc., 1997), escrito do zero a partir do diagrama do artigo.
 *
 * Por que trocou o Freeverb: os 8 pentes do Freeverb deixam a cauda granulada (eco pouco denso) e
 * nada segurava o agudo na entrada, então o "S" da voz e o chimbal viravam uma areia constante.
 * Aqui o som passa por um filtro de agudo na entrada, quatro difusores e um tanque em "oito" com
 * dois braços que se alimentam, abafamento nas paredes e um balanço lento no atraso, o que deixa a
 * cauda lisa e densa.
 *
 * Os atrasos do artigo são para 29 761 Hz e aqui são convertidos para a taxa real.
 */
internal class PlateReverb {
    private class Line(size: Int) {
        val buf = FloatArray(size.coerceAtLeast(2))
        var pos = 0
        fun write(x: Float) { buf[pos] = x; if (++pos >= buf.size) pos = 0 }
        /** Amostra escrita [d] amostras atrás (1 = a última). */
        fun tap(d: Int): Float { var i = pos - d; if (i < 0) i += buf.size; return buf[i] }
        /** Mesmo que [tap], com atraso fracionário (interpolação linear). */
        fun tapF(d: Float): Float {
            val di = d.toInt(); val f = d - di
            return tap(di) * (1f - f) + tap(di + 1) * f
        }
        fun clear() { buf.fill(0f); pos = 0 }
    }

    /** Passa-tudo em treliça com atraso fixo [len] e ganho [g]. */
    private class AllPass(val len: Int, val g: Float) {
        val line = Line(len + 1)
        fun process(x: Float): Float {
            val d = line.tap(len)
            val v = x - g * d
            line.write(v)
            return d + g * v
        }
    }

    /** Passa-tudo do tanque com atraso balançando em torno de [len] (até ±[exc] amostras). */
    private class ModAllPass(val len: Float, val exc: Float, val g: Float) {
        val line = Line((len + exc).toInt() + 3)
        fun process(x: Float, lfo: Float): Float {
            val d = line.tapF(len + exc * lfo)
            val v = x - g * d
            line.write(v)
            return d + g * v
        }
    }

    private var rate = 44100
    /** O player pode limpar o efeito antes de configurá-lo (ao abrir a música): até lá, nada a fazer. */
    private var ready = false
    private var sc = 1f
    private fun n(samples29k: Int) = (samples29k * sc).toInt().coerceAtLeast(1)

    private lateinit var in1: AllPass
    private lateinit var in2: AllPass
    private lateinit var in3: AllPass
    private lateinit var in4: AllPass
    private lateinit var apL1: ModAllPass
    private lateinit var apR1: ModAllPass
    private lateinit var dlL1: Line
    private lateinit var dlR1: Line
    private lateinit var apL2: AllPass
    private lateinit var apR2: AllPass
    private lateinit var dlL2: Line
    private lateinit var dlR2: Line
    private var lenL1 = 0; private var lenR1 = 0; private var lenL2 = 0; private var lenR2 = 0

    // Pontos de saída do artigo (lidos de dentro do tanque).
    private var tL = IntArray(7)
    private var tR = IntArray(7)

    private var bwState = 0f
    private var bw = 0.7f
    private var dampL = 0f
    private var dampR = 0f
    private var lastL = 0f
    private var lastR = 0f
    private var lfoPhase = 0.0
    private var lfoStep = 0.0
    private var anti = 1e-18f

    /** Decaimento do tanque (0,3 a 0,9) e abafamento das paredes (0 brilhante a ~0,7 abafado). */
    var decay = 0.6f
    var damping = 0.35f

    var outL = 0f; private set
    var outR = 0f; private set

    fun configure(sampleRate: Int) {
        rate = sampleRate
        sc = sampleRate / 29761f
        in1 = AllPass(n(142), 0.75f); in2 = AllPass(n(107), 0.75f)
        in3 = AllPass(n(379), 0.625f); in4 = AllPass(n(277), 0.625f)
        val exc = 16f * sc
        apL1 = ModAllPass(672f * sc, exc, -0.7f); apR1 = ModAllPass(908f * sc, exc, -0.7f)
        lenL1 = n(4453); lenR1 = n(4217); lenL2 = n(3720); lenR2 = n(3163)
        dlL1 = Line(lenL1 + 1); dlR1 = Line(lenR1 + 1)
        apL2 = AllPass(n(1800), 0.5f); apR2 = AllPass(n(2656), 0.5f)
        dlL2 = Line(lenL2 + 1); dlR2 = Line(lenR2 + 1)
        tL = intArrayOf(n(266), n(2974), n(1913), n(1996), n(1990), n(187), n(1066))
        tR = intArrayOf(n(353), n(3627), n(1228), n(2673), n(2111), n(335), n(121))
        // Corte de agudo na entrada em ~7,5 kHz: o chiado do "S" não entra na sala.
        bw = (1.0 - exp(-2.0 * PI * 7500.0 / sampleRate)).toFloat()
        lfoStep = 2.0 * PI * 0.9 / sampleRate
        ready = true
        clear()
    }

    fun clear() {
        if (!ready) return
        for (a in listOf(in1, in2, in3, in4, apL2, apR2)) a.line.clear()
        apL1.line.clear(); apR1.line.clear()
        dlL1.clear(); dlR1.clear(); dlL2.clear(); dlR2.clear()
        bwState = 0f; dampL = 0f; dampR = 0f; lastL = 0f; lastR = 0f; outL = 0f; outR = 0f
    }

    /** Uma amostra mono de entrada; o eco estéreo fica em [outL] e [outR]. */
    fun process(x: Float) {
        if (!ready) { outL = 0f; outR = 0f; return }
        bwState += bw * (x - bwState)
        var d = in1.process(bwState)
        d = in2.process(d)
        d = in3.process(d)
        d = in4.process(d)

        lfoPhase += lfoStep
        if (lfoPhase > 2 * PI) lfoPhase -= 2 * PI
        val lfo = sin(lfoPhase).toFloat()
        // Um valor ínfimo que troca de sinal: evita números "denormais", que pesam a CPU no fim da cauda.
        anti = -anti

        // Braço esquerdo, alimentado pelo fim do braço direito.
        val aL = apL1.process(d + decay * lastR + anti, lfo)
        dlL1.write(aL)
        dampL += (1f - damping) * (dlL1.tap(lenL1) - dampL)
        val bL = apL2.process(dampL * decay)
        dlL2.write(bL)
        // Braço direito, com o balanço em quadratura, alimentado pelo fim do esquerdo.
        val aR = apR1.process(d + decay * lastL + anti, -lfo)
        dlR1.write(aR)
        dampR += (1f - damping) * (dlR1.tap(lenR1) - dampR)
        val bR = apR2.process(dampR * decay)
        dlR2.write(bR)
        lastL = dlL2.tap(lenL2)
        lastR = dlR2.tap(lenR2)

        outL = 0.6f * (dlR1.tap(tL[0]) + dlR1.tap(tL[1]) - apR2.line.tap(tL[2]) + dlR2.tap(tL[3]) -
            dlL1.tap(tL[4]) - apL2.line.tap(tL[5]) - dlL2.tap(tL[6]))
        outR = 0.6f * (dlL1.tap(tR[0]) + dlL1.tap(tR[1]) - apL2.line.tap(tR[2]) + dlL2.tap(tR[3]) -
            dlR1.tap(tR[4]) - apR2.line.tap(tR[5]) - dlR2.tap(tR[6]))
    }
}
