package com.interbus.ondaplayer.engine

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Saída de áudio própria do Onda: o único lugar do app que cria e escreve num AudioTrack.
 *
 * Só PCM (16 bits ou float, mono ou estéreo), que é tudo o que o Lume entrega. Não há
 * passthrough, offload, túnel nem decodificador do sistema. O DefaultAudioSink do Media3
 * continua cuidando de efeitos de velocidade e fila de buffers até a etapa 3, mas quem fala
 * com o AudioTrack é esta classe.
 */
@OptIn(UnstableApi::class)
class LumeAudioOutputProvider(context: Context) : AudioOutputProvider {
    private val app = context.applicationContext

    override fun getFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport {
        val f = formatConfig.format
        val pcm = f.sampleMimeType == MimeTypes.AUDIO_RAW
        val enc = f.pcmEncoding
        val ok = pcm && (enc == C.ENCODING_PCM_16BIT || enc == C.ENCODING_PCM_FLOAT) && f.channelCount in 1..2 && f.sampleRate > 0
        return if (!ok) AudioOutputProvider.FormatSupport.UNSUPPORTED
        else AudioOutputProvider.FormatSupport.Builder()
            .setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY)
            .build()
    }

    override fun getOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig {
        val f = formatConfig.format
        if (f.sampleMimeType != MimeTypes.AUDIO_RAW) throw AudioOutputProvider.ConfigurationException("O Onda só toca PCM do Lume: ${f.sampleMimeType}")
        val enc = f.pcmEncoding
        if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) throw AudioOutputProvider.ConfigurationException("Codificação PCM não suportada: $enc")
        val channels = f.channelCount
        if (channels !in 1..2) throw AudioOutputProvider.ConfigurationException("Canais não suportados: $channels")
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val frame = channels * if (enc == C.ENCODING_PCM_FLOAT) 4 else 2
        val min = AudioTrack.getMinBufferSize(f.sampleRate, mask, enc)
        if (min <= 0) throw AudioOutputProvider.ConfigurationException("Taxa não suportada pela saída: ${f.sampleRate} Hz")
        // ~400 ms de folga: aparelho fraco não pode picotar quando o processador engasga.
        val wanted = (f.sampleRate.toLong() * frame * 4 / 10).toInt()
        val size = if (formatConfig.preferredBufferSize != C.LENGTH_UNSET) formatConfig.preferredBufferSize
        else (maxOf(min * 2, wanted) / frame) * frame
        return AudioOutputProvider.OutputConfig.Builder()
            .setEncoding(enc)
            .setSampleRate(f.sampleRate)
            .setChannelMask(mask)
            .setBufferSize(size)
            .setAudioSessionId(formatConfig.audioSessionId)
            .setAudioAttributes(formatConfig.audioAttributes)
            .setVirtualDeviceId(formatConfig.virtualDeviceId)
            .setIsOffload(false)
            .setIsTunneling(false)
            .setUsePlaybackParameters(formatConfig.enablePlaybackParameters)
            .setUseOffloadGapless(false)
            .build()
    }

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val track: AudioTrack
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(config.audioAttributes.platformAudioAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(config.sampleRate)
                        .setChannelMask(config.channelMask)
                        .setEncoding(config.encoding)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(config.bufferSize)
                .setSessionId(config.audioSessionId)
                .build()
        } catch (e: UnsupportedOperationException) {
            throw AudioOutputProvider.InitializationException(e)
        } catch (e: IllegalArgumentException) {
            throw AudioOutputProvider.InitializationException(e)
        }
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            throw AudioOutputProvider.InitializationException()
        }
        return LumeAudioOutput(track, config)
    }

    // O formato aceito não muda com a rota de saída: nada a avisar.
    override fun addListener(listener: AudioOutputProvider.Listener) = Unit
    override fun removeListener(listener: AudioOutputProvider.Listener) = Unit

    override fun hasPendingReleases(): Boolean = LumeAudioOutput.pendingReleases.get() > 0

    override fun release() = Unit
}

@OptIn(UnstableApi::class)
internal class LumeAudioOutput(
    private val track: AudioTrack,
    private val config: AudioOutputProvider.OutputConfig,
) : AudioOutput {
    private val listeners = ArrayList<AudioOutput.Listener>()
    private val frameSize = Integer.bitCount(config.channelMask) * if (config.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
    private val rate = config.sampleRate
    private val stamp = AudioTimestamp()

    private var playing = false
    private var stopped = false
    private var writtenBytes = 0L
    private var speed = 1f

    // Posição: unwrap do playbackHeadPosition (32 bits sem sinal) e piso monótono.
    private var lastHead = 0L
    private var headWraps = 0L
    private var lastFrames = 0L
    private var lastUnderruns = 0
    private var playStartedAtMs = 0L
    private var advanceFromFrames = -1L

    // Depois do stop() o fim da faixa não depende do hardware: a posição é simulada no relógio.
    private var stopFrames = 0L
    private var drainedMs = 0.0
    private var lastTickMs = 0L

    override fun addListener(listener: AudioOutput.Listener) { listeners.add(listener) }
    override fun removeListener(listener: AudioOutput.Listener) { listeners.remove(listener) }

    override fun play() {
        playing = true
        playStartedAtMs = SystemClock.elapsedRealtime()
        advanceFromFrames = playedFrames()
        if (!stopped) track.play()
    }

    override fun pause() {
        playing = false
        advanceFromFrames = -1L
        if (!stopped) track.pause()
    }

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        val under = track.underrunCount
        if (under > lastUnderruns) {
            lastUnderruns = under
            listeners.toList().forEach { it.onUnderrun() }
        }
        val remaining = buffer.remaining()
        val result = track.write(buffer, remaining, AudioTrack.WRITE_NON_BLOCKING)
        if (result < 0) {
            val dead = result == AudioTrack.ERROR_DEAD_OBJECT || result == NATIVE_DEAD_OBJECT
            throw AudioOutput.WriteException(result, dead)
        }
        writtenBytes += result
        return result == remaining
    }

    override fun flush() {
        writtenBytes = 0
        stopped = false
        lastHead = 0
        headWraps = 0
        lastFrames = 0
        advanceFromFrames = if (playing) 0L else -1L
        track.flush()
    }

    override fun stop() {
        if (stopped) return
        stopFrames = playedFrames()
        drainedMs = 0.0
        lastTickMs = SystemClock.elapsedRealtime()
        stopped = true
        track.stop()
    }

    override fun release() {
        if (playing) runCatching { track.pause() }
        val looper = Looper.myLooper()
        val handler = looper?.let { Handler(it) }
        val snapshot = listeners.toList()
        synchronized(lock) {
            val ex = executor ?: Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "Onda:AudioTrackRelease") }.also { executor = it }
            pendingReleases.incrementAndGet()
            // 20 ms de rampa de volume antes de soltar, para não estalar.
            ex.schedule({
                try {
                    runCatching { track.flush() }
                    runCatching { track.release() }
                } finally {
                    handler?.post { snapshot.forEach { it.onReleased() } }
                    synchronized(lock) {
                        if (pendingReleases.decrementAndGet() == 0) {
                            executor?.shutdown()
                            executor = null
                        }
                    }
                }
            }, 20, TimeUnit.MILLISECONDS)
        }
    }

    override fun setVolume(volume: Float) { track.setVolume(volume) }
    override fun isOffloadedPlayback(): Boolean = false
    override fun getAudioSessionId(): Int = track.audioSessionId
    override fun getSampleRate(): Int = track.sampleRate
    override fun getBufferSizeInFrames(): Long = track.bufferSizeInFrames.toLong()

    override fun getPositionUs(): Long {
        val frames = playedFrames()
        if (advanceFromFrames >= 0 && frames > advanceFromFrames) {
            val elapsed = frames - advanceFromFrames
            val playoutMs = (elapsed * 1000L / rate / speed.coerceAtLeast(0.1f)).toLong()
            advanceFromFrames = -1L
            val startMs = System.currentTimeMillis() - playoutMs
            listeners.toList().forEach { it.onPositionAdvancing(startMs) }
        }
        return frames * 1_000_000L / rate
    }

    override fun getPlaybackParameters(): PlaybackParameters {
        val p = track.playbackParams
        return PlaybackParameters(p.speed, p.pitch)
    }

    /** Parado de verdade só quando a saída deveria andar, já escrevemos áudio e nem um quadro saiu em 3 s. */
    override fun isStalled(): Boolean =
        playing && !stopped && writtenBytes > 0 && lastFrames == 0L &&
            SystemClock.elapsedRealtime() - playStartedAtMs > STALL_MS

    override fun setPlaybackParameters(playbackParams: PlaybackParameters) {
        val p = PlaybackParams()
            .allowDefaults()
            .setSpeed(playbackParams.speed.coerceIn(MIN_SPEED, MAX_SPEED))
            .setPitch(playbackParams.pitch.coerceIn(MIN_SPEED, MAX_SPEED))
            .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL)
        try {
            track.playbackParams = p
        } catch (_: IllegalArgumentException) {
            // O aparelho recusou essa velocidade: fica na anterior.
        }
        speed = track.playbackParams.speed
    }

    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit
    override fun setOffloadEndOfStream() = Unit
    override fun attachAuxEffect(effectId: Int) { track.attachAuxEffect(effectId) }
    override fun setAuxEffectSendLevel(level: Float) { track.setAuxEffectSendLevel(level) }
    override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) { track.setPreferredDevice(preferredDevice) }

    private fun writtenFrames(): Long = writtenBytes / frameSize

    /**
     * Quadros que já saíram pelo alto-falante. Usa o carimbo de tempo do AudioTrack (suave) e,
     * quando o aparelho não dá um, a cabeça de reprodução. Nunca anda para trás, nunca passa do
     * que foi escrito.
     */
    private fun playedFrames(): Long {
        val written = writtenFrames()
        if (stopped) {
            // Alguns aparelhos congelam ou zeram a cabeça de reprodução após o stop(), e a faixa
            // nunca "terminava" (a próxima não entrava). Como o Media3 faz, conta o tempo que a
            // saída ficou tocando desde o stop, só enquanto não está pausada.
            val now = SystemClock.elapsedRealtime()
            if (playing) drainedMs += (now - lastTickMs).coerceAtLeast(0L) * speed
            lastTickMs = now
            val simulated = stopFrames + (drainedMs * rate / 1000.0).toLong()
            val frames = minOf(written, maxOf(lastFrames, simulated))
            lastFrames = frames
            return frames
        }
        var frames: Long
        if (track.getTimestamp(stamp)) {
            frames = stamp.framePosition
            if (playing && stamp.nanoTime > 0) {
                val sinceNs = System.nanoTime() - stamp.nanoTime
                if (sinceNs > 0) frames += (sinceNs * rate / 1_000_000_000L * speed).toLong()
            }
        } else {
            val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (head < lastHead) headWraps++
            lastHead = head
            frames = headWraps * (1L shl 32) + head
        }
        frames = frames.coerceIn(lastFrames, maxOf(lastFrames, written))
        lastFrames = frames
        return frames
    }

    companion object {
        private const val NATIVE_DEAD_OBJECT = -32
        private const val STALL_MS = 3000L
        private const val MIN_SPEED = 0.1f
        private const val MAX_SPEED = 8f
        private val lock = Any()
        private var executor: ScheduledExecutorService? = null
        val pendingReleases = AtomicInteger(0)
    }
}
