package com.interbus.ondaplayer.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/*
 * Efeitos extras do Labs: tom (graves e agudos), de-esser, exciter, chorus, eco e o reverb de
 * salão de concerto. Escritos do zero a partir das ideias clássicas de cada um (Baxandall,
 * divisão de banda com detector, "aural exciter", ensemble de duas vozes, eco pingue-pongue com
 * filtro na realimentação e rede de atraso com realimentação de 8 linhas, a FDN).
 *
 * Todos trabalham em float, amostra por amostra, sem alocar nada na thread de áudio.
 */

/** Biquad (forma direta transposta), com as receitas do "Audio EQ Cookbook" de R. Bristow-Johnson. */
internal class Bq {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private var z1 = 0.0; private var z2 = 0.0
    fun run(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y.toFloat()
    }
    fun clear() { z1 = 0.0; z2 = 0.0 }
    private fun set(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
    }
    fun lowPass(rate: Int, hz: Double, q: Double = 0.7071) {
        val w = 2 * PI * hz / rate; val c = cos(w); val al = sin(w) / (2 * q)
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + al, -2 * c, 1 - al)
    }
    fun highPass(rate: Int, hz: Double, q: Double = 0.7071) {
        val w = 2 * PI * hz / rate; val c = cos(w); val al = sin(w) / (2 * q)
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
    }
    fun lowShelf(rate: Int, hz: Double, db: Double) {
        val a = 10.0.pow(db / 40); val w = 2 * PI * hz / rate; val c = cos(w); val al = sin(w) / 2 * sqrt(2.0)
        val sa = 2 * sqrt(a) * al
        set(a * ((a + 1) - (a - 1) * c + sa), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - sa),
            (a + 1) + (a - 1) * c + sa, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - sa)
    }
    fun highShelf(rate: Int, hz: Double, db: Double) {
        val a = 10.0.pow(db / 40); val w = 2 * PI * hz / rate; val c = cos(w); val al = sin(w) / 2 * sqrt(2.0)
        val sa = 2 * sqrt(a) * al
        set(a * ((a + 1) + (a - 1) * c + sa), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sa),
            (a + 1) - (a - 1) * c + sa, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sa)
    }
}

/** Linha de atraso circular com leitura fracionária. */
internal class Dl(size: Int) {
    val buf = FloatArray(size.coerceAtLeast(4))
    var pos = 0
    fun write(x: Float) { buf[pos] = x; if (++pos >= buf.size) pos = 0 }
    fun tap(d: Int): Float { var i = pos - d; while (i < 0) i += buf.size; return buf[i] }
    fun tapF(d: Float): Float {
        val di = d.toInt(); val f = d - di
        return tap(di) * (1f - f) + tap(di + 1) * f
    }
    fun clear() { buf.fill(0f); pos = 0 }
}

/** Tom à moda Baxandall: prateleira de grave em 120 Hz e de agudo em 8 kHz, até ±12 dB. */
internal class ToneStack {
    private val lowL = Bq(); private val lowR = Bq(); private val hiL = Bq(); private val hiR = Bq()
    private var rate = 44100
    private var curBass = Float.NaN
    private var curTreble = Float.NaN
    fun configure(sampleRate: Int) { rate = sampleRate; curBass = Float.NaN; curTreble = Float.NaN; clear() }
    fun clear() { lowL.clear(); lowR.clear(); hiL.clear(); hiR.clear() }
    fun process(l: FloatArray, r: FloatArray, n: Int, bassDb: Float, trebleDb: Float) {
        if (bassDb != curBass) { curBass = bassDb; lowL.lowShelf(rate, 120.0, bassDb.toDouble()); lowR.lowShelf(rate, 120.0, bassDb.toDouble()) }
        if (trebleDb != curTreble) { curTreble = trebleDb; hiL.highShelf(rate, 8000.0, trebleDb.toDouble()); hiR.highShelf(rate, 8000.0, trebleDb.toDouble()) }
        // Uma folga pequena para o reforço não estourar; o limitador do fim cuida do resto.
        val pre = 10f.pow(-max(0f, max(bassDb, trebleDb)) * 0.25f / 20f)
        for (j in 0 until n) {
            l[j] = hiL.run(lowL.run(l[j] * pre))
            r[j] = hiR.run(lowR.run(r[j] * pre))
        }
    }
}

/**
 * De-esser: separa o agudo (acima de ~5,5 kHz) do resto, sem perder nada na soma, e abaixa só
 * o agudo quando ele domina o som, que é o que acontece no "S", "X" e "CH" de gravações estridentes.
 */
internal class DeEsser {
    private val lpL = Bq(); private val lpR = Bq()
    private var envHi = 0f; private var envAll = 0f; private var gain = 1f
    private var att = 0f; private var rel = 0f; private var gk = 0f
    fun configure(rate: Int) {
        lpL.lowPass(rate, 5500.0); lpR.lowPass(rate, 5500.0)
        att = (1.0 - exp(-1.0 / (0.0015 * rate))).toFloat()
        rel = (1.0 - exp(-1.0 / (0.060 * rate))).toFloat()
        gk = (1.0 - exp(-1.0 / (0.003 * rate))).toFloat()
        clear()
    }
    fun clear() { lpL.clear(); lpR.clear(); envHi = 0f; envAll = 0f; gain = 1f }
    fun process(l: FloatArray, r: FloatArray, n: Int, strength: Float) {
        // Limite: o agudo pode chegar até tantos dB abaixo do som inteiro antes de ser abaixado.
        val thrDb = -5f - 9f * strength
        val ratio = 0.5f + 0.4f * strength
        for (j in 0 until n) {
            val loL = lpL.run(l[j]); val loR = lpR.run(r[j])
            val hiL = l[j] - loL; val hiR = r[j] - loR
            val h = max(abs(hiL), abs(hiR)); val a = max(abs(l[j]), abs(r[j]))
            envHi += (h - envHi) * (if (h > envHi) att else rel)
            envAll += (a - envAll) * (if (a > envAll) att else rel)
            var target = 1f
            if (envAll > 1e-4f) {
                val over = 20f * log10((envHi + 1e-9f) / envAll) - thrDb
                if (over > 0f) target = 10f.pow(-min(12f, over * ratio) / 20f)
            }
            gain += (target - gain) * gk
            l[j] = loL + hiL * gain
            r[j] = loR + hiR * gain
        }
    }
}

/**
 * Exciter: tira só o agudo, cria harmônicos nele com uma saturação suave e mistura de volta um
 * pouco. Dá brilho e "ar" sem simplesmente aumentar o agudo (que traria o chiado junto).
 */
internal class Exciter {
    private companion object { const val MIX = 3.5f }
    private val hpL = Bq(); private val hpR = Bq(); private val postL = Bq(); private val postR = Bq()
    private val post2L = Bq(); private val post2R = Bq()
    fun configure(rate: Int) {
        hpL.highPass(rate, 3000.0); hpR.highPass(rate, 3000.0)
        postL.highPass(rate, 5000.0); postR.highPass(rate, 5000.0)
        post2L.highPass(rate, 5000.0); post2R.highPass(rate, 5000.0)
        clear()
    }
    fun clear() { hpL.clear(); hpR.clear(); postL.clear(); postR.clear(); post2L.clear(); post2R.clear() }
    /**
     * Receita clássica: retificar o agudo (valor absoluto) cria só harmônicos pares, uma oitava
     * acima, que não se cancelam com a música. O que nasce abaixo de 5 kHz é jogado fora.
     */
    fun process(l: FloatArray, r: FloatArray, n: Int, amount: Float) {
        val mix = MIX * amount
        for (j in 0 until n) {
            val eL = post2L.run(postL.run(abs(hpL.run(l[j]))))
            val eR = post2R.run(postR.run(abs(hpR.run(r[j]))))
            l[j] += eL * mix
            r[j] += eR * mix
        }
    }
}

/** Chorus de duas vozes por lado, balançando devagar e em sentidos opostos: engorda e abre o som. */
internal class Chorus {
    private var dlL = Dl(4); private var dlR = Dl(4)
    private val hpL = Bq(); private val hpR = Bq()
    private var p1 = 0.0; private var p2 = 1.7; private var s1 = 0.0; private var s2 = 0.0
    private var base1 = 0f; private var base2 = 0f; private var depth = 0f
    fun configure(rate: Int) {
        dlL = Dl((0.040 * rate).toInt()); dlR = Dl((0.040 * rate).toInt())
        hpL.highPass(rate, 160.0); hpR.highPass(rate, 160.0)
        s1 = 2 * PI * 0.33 / rate; s2 = 2 * PI * 0.47 / rate
        base1 = 0.013f * rate; base2 = 0.019f * rate; depth = 0.0026f * rate
        clear()
    }
    fun clear() { dlL.clear(); dlR.clear(); hpL.clear(); hpR.clear() }
    fun process(l: FloatArray, r: FloatArray, n: Int, amount: Float) {
        val wet = 0.75f * amount
        val dry = 1f - 0.25f * amount
        for (j in 0 until n) {
            p1 += s1; if (p1 > 2 * PI) p1 -= 2 * PI
            p2 += s2; if (p2 > 2 * PI) p2 -= 2 * PI
            val m1 = sin(p1).toFloat(); val m2 = sin(p2).toFloat()
            // O grave fica fora do chorus para não embolar.
            dlL.write(hpL.run(l[j])); dlR.write(hpR.run(r[j]))
            val cL = dlL.tapF(base1 + depth * m1) + dlL.tapF(base2 - depth * m2)
            val cR = dlR.tapF(base1 - depth * m1) + dlR.tapF(base2 + depth * m2)
            l[j] = l[j] * dry + cL * 0.5f * wet
            r[j] = r[j] * dry + cR * 0.5f * wet
        }
    }
}

/**
 * Eco pingue-pongue: cada repetição troca de lado e fica um pouco mais escura e mais magra,
 * como numa fita. Mudar o tempo desliza devagar, sem estalo.
 */
internal class Echo {
    private var dlL = Dl(4); private var dlR = Dl(4)
    private val lpL = Bq(); private val lpR = Bq(); private val hpL = Bq(); private val hpR = Bq()
    private var rate = 44100
    private var cur = -1f
    private var glide = 0f
    fun configure(sampleRate: Int) {
        rate = sampleRate
        dlL = Dl((0.85 * sampleRate).toInt()); dlR = Dl((0.85 * sampleRate).toInt())
        lpL.lowPass(sampleRate, 4500.0); lpR.lowPass(sampleRate, 4500.0)
        hpL.highPass(sampleRate, 180.0); hpR.highPass(sampleRate, 180.0)
        glide = (1.0 - exp(-1.0 / (0.25 * sampleRate))).toFloat()
        cur = -1f
        clear()
    }
    fun clear() { dlL.clear(); dlR.clear(); lpL.clear(); lpR.clear(); hpL.clear(); hpR.clear() }
    fun process(l: FloatArray, r: FloatArray, n: Int, amount: Float, timeMs: Float, feedback: Float) {
        val target = (timeMs.coerceIn(60f, 800f) * rate / 1000f)
        if (cur < 0f) cur = target
        val fb = feedback.coerceIn(0f, 0.85f)
        val wet = 0.75f * amount
        for (j in 0 until n) {
            cur += (target - cur) * glide
            val eL = dlL.tapF(cur); val eR = dlR.tapF(cur)
            val mono = (l[j] + r[j]) * 0.5f
            // Pingue-pongue: o que sai da esquerda volta pela direita e vice-versa.
            dlL.write(mono + hpR.run(lpR.run(eR)) * fb)
            dlR.write(hpL.run(lpL.run(eL)) * fb)
            l[j] += eL * wet
            r[j] += eR * wet
        }
    }
}

/**
 * Salão de concerto: rede de atraso com realimentação de 8 linhas (FDN). Primeiro quatro
 * estágios de difusão espalham cada batida em centenas de ecos; depois 8 linhas se realimentam
 * por uma matriz de Householder, cada uma com perda de agudo própria. Cauda longa, lisa e escura.
 */
internal class HallReverb {
    private val nCh = 8
    private val diffLines = Array(4) { arrayOfNulls<Dl>(8) }
    private val diffDelay = Array(4) { IntArray(8) }
    private val diffFlip = Array(4) { BooleanArray(8) }
    private val fdn = arrayOfNulls<Dl>(8)
    private val fdnLen = IntArray(8)
    private val damp = FloatArray(8)
    private val v = FloatArray(8)
    private var bwState = 0f
    private var bw = 0.5f
    private var rate = 44100
    private var ready = false
    private var curSize = -1f; private var curDamp = -1f
    private val gains = FloatArray(8)
    private var dampK = 0.3f
    private var anti = 1e-18f
    var outL = 0f; private set
    var outR = 0f; private set

    fun configure(sampleRate: Int) {
        rate = sampleRate
        // Sorteio fixo: o mesmo "salão" em todo aparelho.
        var seed = 0x2545F491
        fun rnd(): Float { seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5); return (seed ushr 8) / 16777216f }
        val stepMs = floatArrayOf(7f, 13f, 24f, 41f)
        for (s in 0 until 4) {
            val maxD = (stepMs[s] * sampleRate / 1000f).toInt()
            for (c in 0 until nCh) {
                val lo = maxD * c / nCh; val hi = maxD * (c + 1) / nCh
                diffDelay[s][c] = (lo + rnd() * (hi - lo)).toInt().coerceAtLeast(1)
                diffLines[s][c] = Dl(diffDelay[s][c] + 2)
                diffFlip[s][c] = rnd() < 0.5f
            }
        }
        for (c in 0 until nCh) {
            // De 95 a 190 ms, espaçadas em escala exponencial.
            val ms = 95.0 * 2.0.pow(c / (nCh - 1.0))
            fdnLen[c] = (ms * sampleRate / 1000).toInt()
            fdn[c] = Dl(fdnLen[c] + 2)
        }
        bw = (1.0 - exp(-2.0 * PI * 7000.0 / sampleRate)).toFloat()
        curSize = -1f; curDamp = -1f
        ready = true
        clear()
    }

    fun clear() {
        if (!ready) return
        diffLines.forEach { st -> st.forEach { it?.clear() } }
        fdn.forEach { it?.clear() }
        damp.fill(0f); bwState = 0f; outL = 0f; outR = 0f
    }

    /** [size] 0..1 vira tempo de reverberação de 1,4 a 4,5 s; [dampAmt] 0..1, o abafamento. */
    fun set(size: Float, dampAmt: Float) {
        if (size == curSize && dampAmt == curDamp) return
        curSize = size; curDamp = dampAmt
        val rt60 = 1.4 + 3.1 * size
        for (c in 0 until nCh) gains[c] = 10.0.pow(-3.0 * fdnLen[c] / (rt60 * rate)).toFloat()
        // Abafamento: corte do passa-baixa de cada linha, de ~9 kHz (brilhante) a ~2,5 kHz (abafado).
        val hz = 9000.0 * (2500.0 / 9000.0).pow(dampAmt.toDouble())
        dampK = (1.0 - exp(-2.0 * PI * hz / rate)).toFloat()
    }

    private fun hadamard(x: FloatArray) {
        var h = 1
        while (h < nCh) {
            var i = 0
            while (i < nCh) {
                for (j in i until i + h) { val a = x[j]; val b = x[j + h]; x[j] = a + b; x[j + h] = a - b }
                i += h * 2
            }
            h *= 2
        }
        val s = (1.0 / sqrt(nCh.toDouble())).toFloat()
        for (j in 0 until nCh) x[j] *= s
    }

    fun process(x: Float) {
        if (!ready) { outL = 0f; outR = 0f; return }
        bwState += bw * (x - bwState)
        for (c in 0 until nCh) v[c] = bwState
        // Difusão: atrasa cada canal, embaralha sinais e mistura todos com todos.
        for (s in 0 until 4) {
            val lines = diffLines[s]; val dly = diffDelay[s]; val flip = diffFlip[s]
            for (c in 0 until nCh) { val d = lines[c]!!; d.write(v[c]); val y = d.tap(dly[c] + 1); v[c] = if (flip[c]) -y else y }
            // Gira os canais em uma posição: cada estágio mistura vizinhos diferentes.
            val first = v[0]; for (c in 0 until nCh - 1) v[c] = v[c + 1]; v[nCh - 1] = first
            hadamard(v)
        }
        anti = -anti
        // FDN com matriz de Householder: y = x - (2/N)·soma(x).
        var sum = 0f
        val fb = tmp
        for (c in 0 until nCh) {
            val y = fdn[c]!!.tap(fdnLen[c])
            damp[c] += dampK * (y - damp[c])
            fb[c] = damp[c] * gains[c]
            sum += fb[c]
        }
        val hh = sum * (2f / nCh)
        var l = 0f; var r = 0f
        for (c in 0 until nCh) {
            val o = fb[c]
            if (c % 2 == 0) l += o else r += o
            fdn[c]!!.write(fb[c] - hh + v[c] * 0.5f + anti)
        }
        outL = l * 0.5f
        outR = r * 0.5f
    }
    private val tmp = FloatArray(8)
}
