package com.interbus.ondaplayer

import android.media.AudioDeviceInfo
import android.os.Build
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig
import androidx.media3.exoplayer.audio.AudioSink.ConfigurationException
import androidx.media3.exoplayer.audio.AudioSink.InitializationException
import androidx.media3.exoplayer.audio.AudioSink.WriteException
import java.nio.ByteBuffer

/** Media3 processed PCM16 / faithful float paths. Preserve 902a201 drain and decoder-noise protection. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class OndaAudioSink(
    private val processed: AudioSink, private val faithful: AudioSink, private val policy: Policy
) : AudioSink {
    fun interface Policy { fun faithful(): Boolean }
    @Volatile private var active: AudioSink = processed
    private var draining: AudioSink? = null
    private var playing = false
    private var drainStartedNs = 0L
    @Volatile @JvmField var inputEncoding = C.ENCODING_INVALID
    @Volatile @JvmField var inputSampleRate = 0
    @Volatile @JvmField var floatRejected = false
    @Volatile @JvmField var rejectedDecoder: String? = null
    @Volatile @JvmField var decoderName = ""
    /** Chamado (na thread de reprodução) quando um decodificador entrega 16 bits dizendo ser float. */
    @Volatile var onFloatRejected: ((String) -> Unit)? = null
    private var lastConfig: AudioSinkConfig? = null
    private var floatCheck: FloatPcmCheck.State? = null

    fun faithfulActive(): Boolean = active === faithful
    // Objetivo 3: um decodificador que mentiu fica lembrado e passa a receber pedido de PCM16
    // (FlacDecoderCompatibility); o caminho fiel continua valendo para as próximas músicas.
    fun needsReconfigure(): Boolean = (active === faithful) != policy.faithful()
    private fun wanted(): AudioSink = if (policy.faithful()) faithful else processed

    override fun setListener(listener: AudioSink.Listener) { processed.setListener(listener); faithful.setListener(listener) }
    override fun setPlayerId(playerId: PlayerId?) { processed.setPlayerId(playerId); faithful.setPlayerId(playerId) }
    override fun setClock(clock: Clock) { processed.setClock(clock); faithful.setClock(clock) }
    override fun supportsFormat(format: Format): Boolean = wanted().supportsFormat(format)
    override fun getFormatSupport(format: Format): Int = wanted().getFormatSupport(format)
    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport = active.getFormatOffloadSupport(format)
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        draining?.getCurrentPositionUs(false) ?: active.getCurrentPositionUs(sourceEnded)

    @Throws(ConfigurationException::class)
    override fun configure(config: AudioSinkConfig) {
        val target = wanted()
        if (target !== active) {
            val previous = active
            if (previous.hasPendingData()) {
                try {
                    previous.playToEndOfStream(); draining = previous; drainStartedNs = System.nanoTime()
                } catch (e: WriteException) { previous.flush() }
            } else previous.flush()
            active = target
        }
        val format = config.format
        inputEncoding = format.pcmEncoding; inputSampleRate = format.sampleRate
        lastConfig = config
        floatCheck = if (active === faithful && format.pcmEncoding == C.ENCODING_PCM_FLOAT) FloatPcmCheck.State() else null
        active.configure(config)
    }
    override fun play() {
        playing = true; active.play()
        draining?.let { drainStartedNs = System.nanoTime(); it.play() }
    }
    override fun handleDiscontinuity() { active.handleDiscontinuity() }

    @Throws(InitializationException::class, WriteException::class)
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val old = draining
        if (old != null) {
            val expired = playing && System.nanoTime() - drainStartedNs > DRAIN_LIMIT_NS
            if (!old.isEnded && !expired) { old.playToEndOfStream(); return false }
            old.reset(); draining = null
            if (playing) active.play()
        }
        val check = floatCheck
        if (check != null && FloatPcmCheck.inspect(buffer, check) != FloatPcmCheck.UNKNOWN) {
            floatCheck = null
            if (check.verdict == FloatPcmCheck.INVALID) treatAsPcm16()
        }
        return active.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    /** Reconfigure before writing the buffer when a decoder labels PCM16 as float. */
    @Throws(InitializationException::class)
    private fun treatAsPcm16() {
        floatRejected = true; rejectedDecoder = decoderName
        try { onFloatRejected?.invoke(decoderName) } catch (_: RuntimeException) {}
        val config = lastConfig ?: return
        val pcm16 = config.format.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build()
        val fixed = AudioSinkConfig.Builder(pcm16).setOutputChannelMapping(config.outputChannelMapping)
            .setTimeline(config.timeline).setMediaPeriodId(config.mediaPeriodId).build()
        active.flush()
        try { active.configure(fixed) }
        catch (e: ConfigurationException) {
            throw InitializationException("PCM do decodificador não é float", 0, pcm16, false, e)
        }
        lastConfig = fixed; inputEncoding = C.ENCODING_PCM_16BIT
        if (playing) active.play()
    }
    @Throws(WriteException::class)
    override fun playToEndOfStream() { draining?.playToEndOfStream(); active.playToEndOfStream() }
    override fun isEnded(): Boolean = draining == null && active.isEnded
    override fun hasPendingData(): Boolean = draining != null || active.hasPendingData()
    override fun setPlaybackParameters(parameters: PlaybackParameters) { processed.setPlaybackParameters(parameters); faithful.setPlaybackParameters(parameters) }
    override fun getPlaybackParameters(): PlaybackParameters = processed.playbackParameters
    override fun setSkipSilenceEnabled(enabled: Boolean) { processed.setSkipSilenceEnabled(enabled); faithful.setSkipSilenceEnabled(enabled) }
    override fun getSkipSilenceEnabled(): Boolean = processed.skipSilenceEnabled
    override fun setAudioAttributes(attributes: AudioAttributes) { processed.setAudioAttributes(attributes); faithful.setAudioAttributes(attributes) }
    override fun getAudioAttributes(): AudioAttributes? = processed.audioAttributes
    override fun setAudioSessionId(id: Int) { processed.setAudioSessionId(id); faithful.setAudioSessionId(id) }
    override fun setAuxEffectInfo(info: AuxEffectInfo) { processed.setAuxEffectInfo(info); faithful.setAuxEffectInfo(info) }
    override fun setPreferredDevice(device: AudioDeviceInfo?) { processed.setPreferredDevice(device); faithful.setPreferredDevice(device) }
    override fun setVirtualDeviceId(id: Int) { processed.setVirtualDeviceId(id); faithful.setVirtualDeviceId(id) }
    override fun setOutputStreamOffsetUs(offsetUs: Long) { processed.setOutputStreamOffsetUs(offsetUs); faithful.setOutputStreamOffsetUs(offsetUs) }
    override fun getAudioTrackBufferSizeUs(): Long = active.audioTrackBufferSizeUs
    override fun enableTunnelingV21() { processed.enableTunnelingV21(); faithful.enableTunnelingV21() }
    override fun disableTunneling() { processed.disableTunneling(); faithful.disableTunneling() }
    override fun setOffloadMode(mode: Int) { if (Build.VERSION.SDK_INT >= 29) { processed.setOffloadMode(mode); faithful.setOffloadMode(mode) } }
    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) {
        if (Build.VERSION.SDK_INT >= 29) active.setOffloadDelayPadding(delayInFrames, paddingInFrames)
    }
    override fun setAudioOutputProvider(provider: AudioOutputProvider) { processed.setAudioOutputProvider(provider); faithful.setAudioOutputProvider(provider) }
    override fun setVolume(volume: Float) { processed.setVolume(volume); faithful.setVolume(volume) }
    override fun pause() { playing = false; active.pause(); draining?.pause() }
    override fun flush() { val old = draining; draining = null; old?.flush(); active.flush() }
    override fun reset() { val old = draining; draining = null; old?.reset(); processed.reset(); faithful.reset() }
    override fun release() { processed.release(); faithful.release() }

    companion object { private const val DRAIN_LIMIT_NS = 3_000_000_000L }
}
