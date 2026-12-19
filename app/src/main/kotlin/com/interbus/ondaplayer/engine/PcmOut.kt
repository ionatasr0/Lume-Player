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
        if (n > 0) synchronized(this) { writtenBytes += n }
        return n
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
        writtenBytes = 0
        lastHead = 0
        headWraps = 0
        lastFrames = 0
        flushedAtNs = System.nanoTime()
    }
}
