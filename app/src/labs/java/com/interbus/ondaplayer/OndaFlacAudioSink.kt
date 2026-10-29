package com.interbus.ondaplayer

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import kotlin.math.ceil
import kotlin.math.max

/** Stable size for compatible tracks: do not recreate AudioTrack merely at a gapless boundary. */
internal object OndaFlacBufferPolicy {
    const val TARGET_MS = 160
    fun size(minBytes: Int, frameBytes: Int, rate: Int, maxSpeed: Double): Int {
        require(minBytes > 0 && frameBytes in 1..32 && rate in 1..1048575 && maxSpeed.isFinite() && maxSpeed > 0 && maxSpeed <= 8)
        val target = (rate.toLong() * frameBytes * TARGET_MS + 999) / 1000
        val hardware = ceil(minBytes * max(1.0, maxSpeed)).toLong()
        val bytes = max(target, hardware)
        val aligned = ((bytes + frameBytes - 1) / frameBytes) * frameBytes
        require(aligned <= Int.MAX_VALUE) { "AudioTrack buffer too large" }
        return aligned.toInt()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class OndaFlacAudioSink(sink: AudioSink, private val stats: OndaFlacRendererStats) : ForwardingAudioSink(sink) {
    override fun setListener(listener: AudioSink.Listener) {
        super.setListener(object : AudioSink.Listener by listener {
            override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                stats.underruns.incrementAndGet()
                listener.onUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)
            }
            override fun onAudioTrackInitialized(config: AudioSink.AudioTrackConfig) {
                stats.initializedTracks.incrementAndGet(); stats.bufferBytes = config.bufferSize
                listener.onAudioTrackInitialized(config)
            }
        })
    }
    override fun configure(config: AudioSink.AudioSinkConfig) {
        require(config.format.pcmEncoding == C.ENCODING_PCM_FLOAT || config.format.pcmEncoding == C.ENCODING_PCM_16BIT)
        require(getFormatSupport(config.format) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY) { "PCM precision would be reduced" }
        super.configure(config)
    }
    override fun pause() { stats.pauses.incrementAndGet(); super.pause() }
    override fun flush() { stats.flushes.incrementAndGet(); super.flush() }
    companion object {
        fun create(context: Context, stats: OndaFlacRendererStats, dsp: OndaFlacDsp? = null): OndaFlacAudioSink {
            val provider = AudioTrackAudioOutputProvider.Builder(context)
                .setMaxPlaybackSpeed(2f)
                .setAudioTrackBufferSizeProvider { min, _, _, frameSize, rate, _, speed ->
                    OndaFlacBufferPolicy.size(min, frameSize, rate, speed)
                }.build()
            val sink = DefaultAudioSink.Builder(context).setEnableFloatOutput(true)
                .setEnableAudioOutputPlaybackParameters(true).setAudioOutputProvider(provider).build()
            // Operação Labs 29/10: Audio Lab e Forçar volume entre o decoder e o AudioTrack (intacto quando desligados).
            return OndaFlacAudioSink(if (dsp != null) OndaFlacDspSink(sink, dsp, stats) else sink, stats)
        }
    }
}
