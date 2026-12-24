package com.interbus.ondaplayer.engine

import android.os.Build

/** Um fluxo de saída aberto: recebe PCM estéreo (16 bits ou float) e diz quanto dele já soou. */
internal interface PcmSink {
    /** Abre (ou reaproveita) a saída neste formato. Falso se o aparelho não abriu. */
    fun ensure(rate: Int, wide: Boolean): Boolean

    /** [force]: começa mesmo com pouco no buffer (fim da fila). Falso se a saída caiu e não volta. */
    fun play(force: Boolean): Boolean
    fun pause()

    /** Descarta o que ainda não saiu e zera a contagem de quadros. */
    fun flush()

    /** Não trava: devolve quantos bytes entraram (0 se cheio) ou um erro negativo. */
    fun write(data: ByteArray, offset: Int, length: Int): Int

    /** Quadros da música que já soaram, desde o último [flush] ou formato novo. */
    fun playedFrames(): Long
    /** Vezes em que faltou som na saída (picote), desde que ela foi aberta. */
    fun underruns(): Int

    /** Quem está tocando: "AAudio" ou "AudioTrack"; nulo sem saída aberta. */
    val api: String?
    fun setVolume(v: Float)
    fun setSpeed(s: Float)
    fun setBitPerfect(on: Boolean)
}

/**
 * A saída de áudio do Lume, vista pelo OndaPlayer. Quem toca é o AAudio, em C++ ([AAudioSink]).
 * Só o Android 8.0 e o 8.1 ficam no AudioTrack ([TrackSink]): lá o AAudio não aceita a sessão de
 * áudio, e sem ela o equalizador e o grave do sistema não pegariam na música.
 *
 * Não decide fila, transição nem fim de faixa: quem decide é o OndaPlayer, olhando quantos
 * quadros já saíram ([playedFrames]).
 */
internal class PcmOut(sessionId: Int) {
    private val sink: PcmSink = if (Build.VERSION.SDK_INT >= 28) AAudioSink(sessionId) else TrackSink(sessionId)
    private var rate = 0
    private var wide = false
    private var frameSize = 4
    private var writtenBytes = 0L
    private var speed = 1f

    /** A saída caiu e não abriu de novo: o próximo [write] devolve erro. */
    @Volatile var broken = false
        private set

    /** Garante uma saída com este formato. Devolve falso se o aparelho não abriu. */
    fun ensure(rate: Int, wide: Boolean): Boolean {
        val same = this.rate == rate && this.wide == wide
        if (!sink.ensure(rate, wide)) {
            this.rate = 0
            return false
        }
        if (!same) synchronized(this) {
            this.rate = rate
            this.wide = wide
            frameSize = if (wide) 8 else 4
            resetCounters()
        }
        broken = false
        return true
    }

    fun play() { broken = !sink.play(force = false) }

    /** Nada mais vai ser escrito por agora: toca o que há, mesmo que seja pouco. */
    fun drain() { broken = !sink.play(force = true) }

    fun pause() = sink.pause()

    /** Descarta o que ainda não saiu e zera os contadores (seek, troca de faixa). */
    fun flush() {
        sink.flush()
        broken = false
        synchronized(this) { resetCounters() }
    }

    /** Escreve sem travar: devolve quantos bytes entraram (0 se cheio) ou um erro negativo. */
    fun write(data: ByteArray, offset: Int, length: Int): Int {
        if (broken) return -1
        val n = sink.write(data, offset, length)
        if (n > 0) synchronized(this) {
            val startFrame = writtenBytes / frameSize
            writtenBytes += n
            meterAdd(data, offset, n, startFrame)
        }
        return n
    }

    // ── Medidor de volume ──
    // A saída guarda ~400 ms à frente do alto-falante. Por isso o volume de cada trechinho (~23 ms)
    // é guardado com o número do quadro em que ele toca, e quem pergunta usa o quadro que está saindo agora
    // ([levelDbAt]). Serve para as letras animadas brilharem mais nos trechos mais fortes da música.
    private val meterStart = LongArray(METER_CAP)
    private val meterPower = FloatArray(METER_CAP)
    private var meterNext = 0
    private var meterCount = 0

    private fun meterAdd(data: ByteArray, offset: Int, n: Int, startFrame: Long) {
        val fs = frameSize
        if (fs <= 0) return
        val window = METER_FRAMES * fs
        var p = offset
        val end = offset + n
        var frame = startFrame
        while (p < end) {
            val q = minOf(p + window, end)
            var acc = 0.0
            var count = 0
            var i = p
            // Lê um quadro a cada 4 (os dois canais): o suficiente para saber a força, e quase de graça.
            while (i + fs <= q) {
                if (wide) {
                    val a = java.lang.Float.intBitsToFloat(le32(data, i))
                    val b = java.lang.Float.intBitsToFloat(le32(data, i + 4))
                    acc += (a * a + b * b).toDouble()
                } else {
                    val a = le16(data, i) / 32768f
                    val b = le16(data, i + 2) / 32768f
                    acc += (a * a + b * b).toDouble()
                }
                count += 2
                i += fs * 4
            }
            if (count > 0) {
                meterStart[meterNext] = frame
                meterPower[meterNext] = (acc / count).toFloat()
                meterNext = (meterNext + 1) % METER_CAP
                if (meterCount < METER_CAP) meterCount++
            }
            frame += (q - p) / fs
            p = q
        }
    }

    private fun le16(d: ByteArray, i: Int): Int = ((d[i + 1].toInt() shl 8) or (d[i].toInt() and 0xFF)).toShort().toInt()
    private fun le32(d: ByteArray, i: Int): Int =
        (d[i].toInt() and 0xFF) or ((d[i + 1].toInt() and 0xFF) shl 8) or ((d[i + 2].toInt() and 0xFF) shl 16) or (d[i + 3].toInt() shl 24)

    /** Volume (dBFS, média de ~70 ms) do trecho que toca no [frame]; `NaN` se ainda não há dado dele. */
    @Synchronized
    fun levelDbAt(frame: Long): Float {
        if (meterCount == 0) return Float.NaN
        var k = (meterNext - 1 + METER_CAP) % METER_CAP
        var seen = 0
        while (seen < meterCount && meterStart[k] > frame) {
            k = (k - 1 + METER_CAP) % METER_CAP
            seen++
        }
        if (seen >= meterCount) return Float.NaN
        var sum = 0f
        var used = 0
        var j = k
        var left = meterCount - seen
        while (used < 3 && left > 0) {
            sum += meterPower[j]
            used++
            left--
            j = (j - 1 + METER_CAP) % METER_CAP
        }
        return 10f * kotlin.math.log10(sum / used + 1e-10f)
    }

    @Synchronized
    fun writtenFrames(): Long = writtenBytes / frameSize

    fun underruns(): Int = sink.underruns()
    val api: String? get() = sink.api

    fun setVolume(v: Float) = sink.setVolume(v)

    fun setSpeed(s: Float) {
        speed = s
        sink.setSpeed(s)
    }

    val currentSpeed: Float get() = speed

    /** O Android aceitou (ou soltou) o bit perfect: a saída precisa abrir de novo para entrar nele. */
    fun setBitPerfect(on: Boolean) = sink.setBitPerfect(on)

    /** Quadros que já saíram pelo alto-falante. Nunca anda para trás nem passa do que foi escrito. */
    fun playedFrames(): Long = sink.playedFrames().coerceIn(0L, writtenFrames())

    private fun resetCounters() {
        meterNext = 0
        meterCount = 0
        writtenBytes = 0
    }

    private companion object {
        /** Quadros por janela do medidor (~23 ms a 44,1 kHz). */
        const val METER_FRAMES = 1024
        /** Janelas guardadas: ~6 s, bem mais que a folga de 400 ms da saída. */
        const val METER_CAP = 256
    }
}
