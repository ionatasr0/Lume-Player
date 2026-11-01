package com.interbus.ondaplayer.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs on the Media3 playback thread, before the float/16-bit sink paths diverge. */
@OptIn(UnstableApi::class)
class EffectsAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var format: Format? = null
    private var applied: LabsConfig? = null
    private var dsp: EqualizerDsp? = null
    private var pending: ByteBuffer? = null
    private var ramp = 0
    private var output: ByteBuffer? = null
    private var scratch = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

    override fun supportsFormat(format: Format): Boolean = format.sampleMimeType == MimeTypes.AUDIO_RAW && super.supportsFormat(format)
    override fun getFormatSupport(format: Format): Int =
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        format = audioSinkConfig.format
        clearEffects()
        super.configure(audioSinkConfig)
    }
    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // A partial AudioTrack write retries the same buffer. Never filter it twice.
        if (pending !== buffer) {
            pending = buffer
            val cfg = OndaSettings.labs.value
            val f = format
            if (cfg.gains != applied?.gains || cfg.eqEnabled != applied?.eqEnabled || cfg.bitPerfect != applied?.bitPerfect || cfg.bass != applied?.bass) {
                dsp = if (cfg.bitPerfect || !cfg.eqEnabled || f == null || (cfg.bass == 0 && cfg.gains.all { it == 0f })) null else
                    EqualizerDsp(f.sampleRate, f.channelCount, cfg.frequencies, cfg.gains, cfg.bass)
                applied = cfg
                ramp = 0
            }
            output = null
            val processor = dsp
            if (processor != null && f != null) {
                if (scratch.capacity() < buffer.remaining()) scratch = ByteBuffer.allocateDirect(buffer.remaining()).order(ByteOrder.nativeOrder())
                scratch.clear(); scratch.put(buffer.duplicate()); scratch.flip()
                output = scratch
                val pcm = scratch
                val bytes = when(f.pcmEncoding) { C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4; C.ENCODING_PCM_24BIT -> 3; C.ENCODING_PCM_16BIT -> 2; else -> 1 }
                var channel = 0
                var p = pcm.position()
                while (p + bytes <= pcm.limit()) {
                    val x = when (f.pcmEncoding) {
                        C.ENCODING_PCM_FLOAT -> pcm.getFloat(p)
                        C.ENCODING_PCM_32BIT -> pcm.getInt(p) / 2147483648f
                        C.ENCODING_PCM_24BIT -> ((pcm.get(p).toInt() and 255) or ((pcm.get(p+1).toInt() and 255) shl 8) or (pcm.get(p+2).toInt() shl 16)) / 8388608f
                        C.ENCODING_PCM_16BIT -> pcm.getShort(p) / 32768f
                        else -> ((pcm.get(p).toInt() and 255) - 128) / 128f
                    }
                    val dry = if(x.isFinite()) x else 0f
                    val wet = processor.sample(dry, channel)
                    val y = (dry + (wet - dry) * (ramp / 512f).coerceAtMost(1f)).coerceIn(-1f,1f)
                    when(f.pcmEncoding) {
                        C.ENCODING_PCM_FLOAT -> pcm.putFloat(p, y)
                        C.ENCODING_PCM_32BIT -> pcm.putInt(p, (y.toDouble() * 2147483647).toInt())
                        C.ENCODING_PCM_24BIT -> { val v = (y * 8388607).toInt(); pcm.put(p,v.toByte()); pcm.put(p+1,(v shr 8).toByte()); pcm.put(p+2,(v shr 16).toByte()) }
                        C.ENCODING_PCM_16BIT -> pcm.putShort(p, (y * 32767).toInt().toShort())
                        else -> pcm.put(p, (y * 127 + 128).toInt().toByte())
                    }
                    channel++
                    if (channel == f.channelCount) { channel = 0; if (ramp < 512) ramp++ }
                    p += bytes
                }
            }
        }
        val target = output ?: buffer
        val before = target.position()
        val consumed = super.handleBuffer(target, presentationTimeUs, encodedAccessUnitCount)
        if (target !== buffer) buffer.position(buffer.position() + target.position() - before)
        if (consumed) pending = null
        return consumed
    }
    private fun clearEffects() { pending = null; output = null; applied = null; dsp = null; ramp = 0 }
    override fun flush() { clearEffects(); super.flush() }
    override fun reset() { clearEffects(); super.reset() }
}
