package com.interbus.ondaplayer.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.PlaybackParams

/**
 * A saída de áudio do Onda: o único lugar que cria e escreve num AudioTrack.
 *
 * Recebe o PCM do Lume (estéreo, 16 bits ou float) e só o entrega ao sistema. Não decide fila,
 * transição nem fim de faixa: quem decide é o OndaPlayer, olhando quantos quadros já saíram
 * ([playedFrames]).
 */
internal class PcmOut(private val sessionId: Int) {
    private var track: AudioTrack? = null
    private var wrapped: java.nio.ByteBuffer? = null
    private var wrappedFor: ByteArray? = null
    private var rate = 0
    private var wide = false
    private var frameSize = 4
    private var writtenBytes = 0L
    private var playing = false
    private var volume = 1f
    private var speed = 1f

    // Posição: carimbo de tempo do AudioTrack (suave) ou a cabeça de reprodução como reserva.
    private val stamp = AudioTimestamp()
    private var lastHead = 0L
    private var headWraps = 0L
    private var lastFrames = 0L
    private var flushedAtNs = 0L

    /** Garante um AudioTrack com este formato. Devolve falso se o aparelho não abriu a saída. */
    @Synchronized
    fun ensure(rate: Int, wide: Boolean): Boolean {
        if (track != null && this.rate == rate && this.wide == wide) return true
        release()
        val encoding = if (wide) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT
        val mask = AudioFormat.CHANNEL_OUT_STEREO
        val frame = if (wide) 8 else 4
        val min = AudioTrack.getMinBufferSize(rate, mask, encoding)
        if (min <= 0) return false
        // ~400 ms de folga: aparelho fraco não pode picotar quando o processador engasga.
        val size = (maxOf(min * 2, (rate.toLong() * frame * 4 / 10).toInt()) / frame) * frame
        val built = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(mask).setEncoding(encoding).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(size)
                .setSessionId(sessionId)
                .build()
        } catch (_: UnsupportedOperationException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (built.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { built.release() }
            return false
        }
        track = built
        this.rate = rate
        this.wide = wide
        frameSize = frame
        resetCounters()
        built.setVolume(volume)
        applySpeed(built)
        playing = false
        return true
    }

    @Synchronized
    fun play() {
        val t = track ?: return
        if (playing) return
        playing = true
        runCatching { t.play() }
    }

    @Synchronized
    fun pause() {
        val t = track ?: return
        if (!playing) return
        playing = false
        runCatching { t.pause() }
    }

    /** Descarta o que ainda não saiu e zera os contadores (seek, troca de faixa). */
    @Synchronized
    fun flush() {
        val t = track ?: return
        playing = false
        runCatching { t.pause() }
        runCatching { t.flush() }
        resetCounters()
    }

    /** Escreve sem travar: devolve quantos bytes entraram (0 se cheio ou pausado) ou um erro negativo. */
    fun write(data: ByteArray, offset: Int, length: Int): Int {
        val t = synchronized(this) { track } ?: return -1
        // Por ByteBuffer: a escrita por byte[] é recusada pelo AudioTrack quando a saída é float.
        if (wrappedFor !== data) { wrapped = java.nio.ByteBuffer.wrap(data); wrappedFor = data }
        val buf = wrapped!!
        buf.limit(offset + length).position(offset)
        val n = t.write(buf, length, AudioTrack.WRITE_NON_BLOCKING)
        if (n > 0) synchronized(this) {
            val startFrame = writtenBytes / frameSize
            writtenBytes += n
            meterAdd(data, offset, n, startFrame)
        }
        return n
    }

    // ── Medidor de volume ──
    // O AudioTrack guarda ~400 ms à frente do alto-falante. Por isso o volume de cada trechinho (~23 ms)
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

    @Synchronized
    fun setVolume(v: Float) {
        volume = v
        track?.let { runCatching { it.setVolume(v) } }
    }

    @Synchronized
    fun setSpeed(s: Float) {
        speed = s
        track?.let { applySpeed(it) }
    }

    val currentSpeed: Float @Synchronized get() = speed

    @Synchronized
    fun release() {
        val t = track ?: return
        track = null
        playing = false
        runCatching { t.pause() }
        runCatching { t.flush() }
        runCatching { t.release() }
        resetCounters()
    }

    /**
     * Quadros que já saíram pelo alto-falante. Nunca anda para trás nem passa do que foi escrito.
     * Um carimbo de antes do último flush, ou velho demais, é ignorado.
     */
    @Synchronized
    fun playedFrames(): Long {
        val t = track ?: return 0L
        val written = writtenBytes / frameSize
        var frames: Long
        val ok = runCatching { t.getTimestamp(stamp) }.getOrDefault(false) &&
            stamp.nanoTime > flushedAtNs && stamp.framePosition <= written + rate / 10 &&
            System.nanoTime() - stamp.nanoTime < 1_000_000_000L
        if (ok) {
            frames = stamp.framePosition
            if (playing) {
                val since = System.nanoTime() - stamp.nanoTime
                if (since > 0) frames += (since * rate / 1_000_000_000L * speed).toLong()
            }
        } else {
            val head = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (head < lastHead) headWraps++
            lastHead = head
            frames = headWraps * (1L shl 32) + head
        }
        frames = frames.coerceIn(lastFrames, maxOf(lastFrames, written))
        lastFrames = frames
        return frames
    }

    private fun applySpeed(t: AudioTrack) {
        val p = PlaybackParams()
            .allowDefaults()
            .setSpeed(speed.coerceIn(0.1f, 8f))
            .setPitch(speed.coerceIn(0.1f, 8f))
            .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL)
        try {
            t.playbackParams = p
        } catch (_: IllegalArgumentException) {
            // O aparelho recusou essa velocidade: fica na anterior.
        }
    }

    private fun resetCounters() {
        meterNext = 0
        meterCount = 0
        writtenBytes = 0
        lastHead = 0
        headWraps = 0
        lastFrames = 0
        flushedAtNs = System.nanoTime()
    }

    private companion object {
        /** Quadros por janela do medidor (~23 ms a 44,1 kHz). */
        const val METER_FRAMES = 1024
        /** Janelas guardadas: ~6 s, bem mais que a folga de 400 ms do AudioTrack. */
        const val METER_CAP = 256
    }
}
