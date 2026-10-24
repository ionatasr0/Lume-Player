package com.interbus.ondaplayer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One PCM conversion for normalization, boost and Lab EQ. Preserve arithmetic and buffer ownership. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class OndaDspAudioProcessor(
    private val loudness: OndaLoudness, private val backend: AudioLabBackend
) : BaseAudioProcessor() {
    private var current: BiquadCascade? = null
    private var next: BiquadCascade? = null
    private var transition = 0
    private var transitionFrames = 0
    private var supported = false
    private var effects: RoomEffects? = null
    private var lastGain = 1f
    private val limiter = SamplePeakLimiter()

    @Throws(UnhandledAudioFormatException::class)
    override fun onConfigure(format: AudioFormat): AudioFormat {
        if (format.encoding != C.ENCODING_PCM_16BIT || format.channelCount < 1 || format.sampleRate < 1)
            throw UnhandledAudioFormatException(format)
        return format
    }
    override fun onFlush() {
        current = null; next = null; transition = 0
        supported = inputAudioFormat.channelCount <= 2 && inputAudioFormat.sampleRate >= 8000
        limiter.prepare(inputAudioFormat.sampleRate)
        effects = RoomEffects(Math.max(8000, inputAudioFormat.sampleRate))
        backend.spectrum.reset(inputAudioFormat.sampleRate)
        transitionFrames = Math.max(1, inputAudioFormat.sampleRate / 200)
        if (inputAudioFormat.sampleRate > 0) backend.prepare(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        backend.flushed()
    }
    override fun queueInput(input: ByteBuffer) {
        val bytes = input.remaining()
        if (bytes == 0) return
        val channels = inputAudioFormat.channelCount
        val frameBytes = channels * 2
        require(bytes % frameBytes == 0) { "PCM buffer does not contain complete frames" }
        val frames = bytes / frameBytes
        val start = input.position()
        input.order(ByteOrder.nativeOrder())
        val requested = backend.requested()
        if (current == null) {
            current = requested
            if (requested != null) backend.applied(requested, supported)
        } else if (next == null && requested !== current) { next = requested; transition = 0 }
        val room = effects
        val bank = current
        val pending = next
        if (room != null && bank != null) room.target(
            if (pending != null && pending.config.enabled && pending.config.pro) pending.config else bank.config
        )
        var energy = 0.0
        val measure = loudness.measurementRequired()
        var i = 0
        while (measure && i < bytes) {
            val value = input.getShort(start + i) / 32768.0
            energy += value * value
            i += 2
        }
        val from = lastGain
        val target = loudness.update(energy / (frames * channels), frames / inputAudioFormat.sampleRate.toDouble())
        lastGain = target
        val output = replaceOutputBuffer(bytes).order(ByteOrder.nativeOrder())
        val unityGain = from == 1f && target == 1f
        // Preserve transitions and gain ramps, but copy idle PCM in bulk without a sample loop.
        if (unityGain && next == null && (!supported || current?.config?.enabled != true)) {
            output.put(input)
            backend.processedFrames += frames
            output.flip()
            if (supported) backend.spectrum.capture(output, channels)
            return
        }
        for (frame in 0 until frames) {
            val gain = from + (target - from) * ((frame + 1.0) / frames)
            val mix = if (next != null) Math.min(1.0, (transition + 1.0) / transitionFrames) else 0.0
            val aBank = current
            val bBank = next
            val lab = supported && ((aBank != null && aBank.config.enabled) || (bBank != null && bBank.config.enabled))
            val pro = lab && ((aBank != null && aBank.config.enabled && aBank.config.pro) || (bBank != null && bBank.config.enabled && bBank.config.pro))
            if (pro) {
                val x = input.short / 32768.0 * gain
                val y = if (channels == 2) input.short / 32768.0 * gain else x
                var l: Double
                var r: Double
                if (bBank != null && (!bBank.config.enabled || !bBank.config.pro)) {
                    var a = aBank!!.process(x, 0)
                    var b = if (channels == 2) aBank.process(y, 1) else a
                    room!!.process(a, b, channels == 2); a = room.left; b = room.right
                    val safety = limiter.gainFor(Math.max(Math.abs(a), Math.abs(b)))
                    var u = bBank.process(x, 0)
                    var v = if (channels == 2) bBank.process(y, 1) else u
                    if (bBank.config.enabled || !unityGain) {
                        u = OndaLoudness.softLimit(u.toFloat()).toDouble()
                        v = OndaLoudness.softLimit(v.toFloat()).toDouble()
                    }
                    l = a * safety * (1 - mix) + u * mix
                    r = b * safety * (1 - mix) + v * mix
                } else {
                    l = filtered(x, 0, mix); r = if (channels == 2) filtered(y, 1, mix) else l
                    room!!.process(l, r, channels == 2); l = room.left; r = room.right
                    val safety = limiter.gainFor(Math.max(Math.abs(l), Math.abs(r)))
                    l *= safety; r *= safety
                }
                output.putShort(pcm(l))
                if (channels == 2) output.putShort(pcm(r))
            } else for (channel in 0 until channels) {
                val raw = input.short
                var value = raw / 32768.0 * gain
                if (lab) value = filtered(value, channel, mix)
                if (!lab && unityGain) output.putShort(raw)
                else output.putShort(pcm(if (value.isFinite()) OndaLoudness.softLimit(value.toFloat()).toDouble() else 0.0))
            }
            val transitionTo = next
            if (transitionTo != null && ++transition >= transitionFrames) {
                current = transitionTo; next = null; transition = 0
                if (!transitionTo.config.enabled || !transitionTo.config.pro) room!!.reset()
                backend.applied(transitionTo, supported)
            }
        }
        backend.processedFrames += frames
        output.flip()
        if (supported) backend.spectrum.capture(output, channels)
    }
    private fun filtered(value: Double, channel: Int, mix: Double): Double {
        val a = current?.process(value, channel) ?: value
        val b = next?.process(value, channel) ?: a
        return a + (b - a) * mix
    }
    override fun onReset() {
        current = null; next = null; lastGain = 1f
        effects?.reset(); backend.spectrum.reset(0); backend.flushed()
    }
    companion object {
        private fun pcm(value: Double): Short = Math.max(-32768L, Math.min(32767L,
            Math.round(if (value.isFinite()) value * 32767 else 0.0))).toShort()
    }
}
