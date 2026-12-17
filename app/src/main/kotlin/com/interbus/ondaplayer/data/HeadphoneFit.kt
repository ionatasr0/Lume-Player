package com.interbus.ondaplayer.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * As contas dos perfis de fone, sem nada de Android (dá para testar fora do app).
 *
 * Cada fone do banco traz a correção do AutoEq até a curva Harman, em 48 pontos de 20 Hz a 20 kHz.
 * O neutro do Lume Player é a curva JM-1: [JM1_FROM_HARMAN] leva da Harman até ela. Daí:
 * - "Meu fone" sozinho: aplica a correção dele mais a diferença Harman → JM-1 (o fone fica neutro).
 * - "Soar como B": aplica correção(meu) − correção(B). O meu fone perde o jeito dele e ganha o do B.
 *   Isso vale até entre tipos diferentes (in-ear e over-ear), porque cada correção já é relativa ao
 *   neutro do próprio tipo.
 * - Fone sem medição: usa o "fone típico" do tipo (a mediana de todos os medidos), e o app avisa.
 */
object HeadphoneFit {
    const val POINTS = 48
    /** Os 48 pontos do banco: de 20 Hz a 20 kHz em passos iguais na escala logarítmica. */
    val pointHz = DoubleArray(POINTS) { 20.0 * 1000.0.pow(it / (POINTS - 1.0)) }

    /** As 32 bandas do EQ Pro (as mesmas de OndaFx.proFreqs). */
    val bandHz = DoubleArray(32) { 20.0 * 1000.0.pow(it / 31.0) }
    private const val Q = 4.3
    private const val RATE = 48000.0

    /**
     * JM-1 menos Harman, em dB nos 48 pontos, centrado em 0 dB entre 300 Hz e 3 kHz.
     *
     * Feito com os alvos do AutoEq como o próprio AutoEq usa: "JM-1 with Harman treble filter" com
     * reforço de grave de 6,5 dB (prateleira em 105 Hz, Q 0,7) e "Harman in-ear 2019 without bass"
     * com 9,5 dB na mesma prateleira. Na prática: uns 5 dB a menos de grave profundo, médios quase
     * iguais, um pouco menos entre 4 e 6 kHz e mais agudo de 8 kHz para cima (limitado a +6 dB, onde
     * as medições já são pouco confiáveis).
     *
     * A JM-1 foi feita para in-ear; nos over-ears e earbuds vale a mesma diferença em relação à
     * Harman de cada tipo.
     */
    val JM1_FROM_HARMAN = floatArrayOf(
        -5.0f, -5.0f, -5.1f, -5.1f, -5.0f, -4.8f, -4.4f, -3.9f, -3.5f, -3.1f, -2.8f, -2.5f,
        -2.3f, -2.0f, -1.7f, -1.3f, -0.8f, -0.5f, -0.3f, -0.1f, 0.0f, 0.1f, 0.3f, 0.5f,
        0.6f, 0.6f, 0.4f, 0.4f, 0.3f, 0.0f, -0.2f, -0.6f, -0.7f, -0.8f, -0.8f, -0.9f,
        -1.6f, -2.3f, -2.5f, -2.2f, -0.8f, 0.9f, 1.9f, 2.7f, 3.8f, 5.2f, 6.0f, 6.0f,
    )

    /**
     * Curva a aplicar, em dB nos 48 pontos, já com a intensidade (0 a 1) e centrada em 0 dB nos médios.
     * Sem [target] o alvo é o neutro (JM-1). Com [target] ("soar como"), a diferença entre os dois
     * fones é a mesma em qualquer alvo, então o neutro nem entra na conta.
     */
    fun curve(mine: FloatArray, target: FloatArray?, amount: Float): FloatArray {
        val c = FloatArray(POINTS) { mine[it] - (target?.get(it) ?: -JM1_FROM_HARMAN[it]) }
        // Só a forma importa: zera a média entre 300 Hz e 3 kHz, para o volume não pular.
        var sum = 0f; var n = 0
        for (i in 0 until POINTS) if (pointHz[i] in 300.0..3000.0) { sum += c[i]; n++ }
        val mid = if (n > 0) sum / n else 0f
        for (i in 0 until POINTS) c[i] = (c[i] - mid) * amount
        return c
    }

    /** Valor da curva numa frequência qualquer (interpolação em escala log). */
    fun at(curve: FloatArray, hz: Double): Float {
        if (hz <= pointHz.first()) return curve.first()
        if (hz >= pointHz.last()) return curve.last()
        val x = log10(hz / 20.0) / 3.0 * (POINTS - 1)
        val i = x.toInt(); val f = (x - i).toFloat()
        return curve[i] * (1f - f) + curve[i + 1] * f
    }

    /** Resposta em dB de uma banda do EQ (pico com Q 4,3) numa frequência. */
    private fun peakDb(centerHz: Double, gainDb: Double, hz: Double): Double {
        if (abs(gainDb) < 1e-6) return 0.0
        val a = 10.0.pow(gainDb / 40); val w0 = 2 * PI * centerHz / RATE; val al = sin(w0) / (2 * Q); val c = cos(w0)
        val b0 = 1 + al * a; val b1 = -2 * c; val b2 = 1 - al * a
        val a0 = 1 + al / a; val a1 = -2 * c; val a2 = 1 - al / a
        val w = 2 * PI * hz / RATE
        val cw = cos(w); val c2w = cos(2 * w); val sw = sin(w); val s2w = sin(2 * w)
        val nr = b0 + b1 * cw + b2 * c2w; val ni = -(b1 * sw + b2 * s2w)
        val dr = a0 + a1 * cw + a2 * c2w; val di = -(a1 * sw + a2 * s2w)
        return 10 * log10((nr * nr + ni * ni) / (dr * dr + di * di))
    }

    /** Resposta somada das 32 bandas numa frequência. */
    fun response(gains: FloatArray, hz: Double): Double {
        var s = 0.0
        for (i in 0 until 32) s += peakDb(bandHz[i], gains[i].toDouble(), hz)
        return s
    }

    /**
     * Ganhos das 32 bandas que reproduzem a [curve]. Bandas vizinhas se somam, então não basta
     * copiar o valor de cada centro: o ajuste corrige aos poucos até a resposta real bater.
     */
    fun fit(curve: FloatArray, limitDb: Float = 12f): FloatArray {
        val want = DoubleArray(32) { at(curve, bandHz[it]).toDouble() }
        val g = FloatArray(32) { want[it].toFloat().coerceIn(-limitDb, limitDb) }
        repeat(40) {
            for (i in 0 until 32) {
                val err = want[i] - response(g, bandHz[i])
                g[i] = (g[i] + 0.6f * err.toFloat()).coerceIn(-limitDb, limitDb)
            }
        }
        // Acima de ~18 kHz não se ouve quase nada e é onde as medições são menos confiáveis.
        g[31] = g[31].coerceIn(-6f, 6f)
        return g
    }

    /** Erro médio (RMS, em dB) entre a resposta das bandas e a curva, de 30 Hz a 16 kHz. */
    fun rmsError(gains: FloatArray, curve: FloatArray): Double {
        var s = 0.0; var n = 0
        var hz = 30.0
        while (hz <= 16000.0) {
            val d = response(gains, hz) - at(curve, hz); s += d * d; n++
            hz *= 1.03
        }
        return sqrt(s / n)
    }
}
