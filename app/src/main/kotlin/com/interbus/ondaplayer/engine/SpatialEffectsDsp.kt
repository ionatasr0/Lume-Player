package com.interbus.ondaplayer.engine

import com.interbus.ondaplayer.data.CrossfeedSettings
import com.interbus.ondaplayer.data.ReverbSettings
import kotlin.math.*

private const val SETTLED = 0.000001f
private fun smoothing(rate: Int) = (1 - exp(-1.0 / (0.020 * rate))).toFloat()

/** Fractional delay: convex interpolation, including the zero-delay dry sample. */
private fun delayed(data: FloatArray, position: Int, frames: Float, input: Float): Float {
    if (frames < 1f) return input * (1f - frames) + data[(position - 1 + data.size) % data.size] * frames
    val read = (position - frames + data.size) % data.size
    val first = floor(read).toInt()
    val fraction = read - first
    return data[first] * (1f - fraction) + data[(first + 1) % data.size] * fraction
}

/** Normalized stereo crossfeed; gain, cutoff and delay follow 20 ms targets. */
internal class CrossfeedDsp(private val rate: Int, private val channels: Int) {
    private var cfg = CrossfeedSettings()
    private val smooth = smoothing(rate)
    private var coefficient = 0f
    private var targetCoefficient = 0f
    private var delayFrames = 1f
    private var targetDelayFrames = 1f
    private var leftLow = 0f
    private var rightLow = 0f
    private val leftDelay = FloatArray(ceil(rate * 0.0008).toInt() + 2)
    private val rightDelay = FloatArray(leftDelay.size)
    private var position = 0
    private var amount = 0.0
    private val target get() = if (cfg.enabled && channels == 2) cfg.amount else 0f
    val active get() = channels == 2 && (target > 0f || amount > 0.0)

    fun configure(settings: CrossfeedSettings) {
        cfg = settings.normalized()
        targetCoefficient = (1 - exp(-2 * PI * cfg.cutoffHz.coerceAtMost(rate * 0.4f) / rate)).toFloat()
        targetDelayFrames = (rate * cfg.delayMs / 1000f).coerceAtLeast(1f)
        if (amount == 0.0) { coefficient = targetCoefficient; delayFrames = targetDelayFrames }
    }

    fun process(frame: FloatArray) {
        if (!active) return
        amount += (target - amount) * smooth
        if (target == 0f && amount < SETTLED) { reset(); return }
        coefficient += (targetCoefficient - coefficient) * smooth
        delayFrames += (targetDelayFrames - delayFrames) * smooth
        val l = frame[0]; val r = frame[1]
        leftLow += coefficient * (l - leftLow); rightLow += coefficient * (r - rightLow)
        val delayedL = delayed(leftDelay, position, delayFrames, leftLow)
        val delayedR = delayed(rightDelay, position, delayFrames, rightLow)
        leftDelay[position] = leftLow; rightDelay[position] = rightLow
        position = (position + 1) % leftDelay.size
        val scale = 1.0 / (1.0 + amount)
        frame[0] = ((l + amount * delayedR) * scale).toFloat()
        frame[1] = ((r + amount * delayedL) * scale).toFloat()
    }

    fun reset() {
        leftLow = 0f; rightLow = 0f; amount = 0.0; position = 0
        leftDelay.fill(0f); rightDelay.fill(0f)
        coefficient = targetCoefficient; delayFrames = targetDelayFrames
    }
}

/** Four normalized combs and two all-pass diffusers per channel, as in the Kotlin reference. */
internal class ReverbDsp(private val rate: Int, private val channels: Int) {
    private class Comb(val data: FloatArray) {
        var position = 0
        var low = 0f
        var feedback = 0f
        var targetFeedback = 0f
        fun process(input: Float, damping: Float, smooth: Float): Float {
            feedback += (targetFeedback - feedback) * smooth
            val value = data[position]
            low = value * (1f - damping) + low * damping
            // Convex injection/feedback: a bounded input keeps every comb bounded.
            data[position] = input * (1f - feedback) + low * feedback
            position = (position + 1) % data.size
            return value
        }
        fun reset() { data.fill(0f); position = 0; low = 0f; feedback = targetFeedback }
    }
    private class AllPass(val data: FloatArray) {
        var position = 0
        fun process(input: Float): Float {
            val output = data[position] - input * 0.5f
            data[position] = input + output * 0.5f
            position = (position + 1) % data.size
            return output
        }
        fun reset() { data.fill(0f); position = 0 }
    }
    private val smooth = smoothing(rate)
    private val combs = Array(channels) { ch ->
        doubleArrayOf(29.7, 37.1, 41.1, 43.7).map { ms ->
            Comb(FloatArray((rate * (ms + ch * 0.37) / 1000).roundToInt().coerceAtLeast(1)))
        }.toTypedArray()
    }
    private val diffusers = Array(channels) { ch ->
        doubleArrayOf(5.0, 1.7).map { ms ->
            AllPass(FloatArray((rate * (ms + ch * 0.13) / 1000).roundToInt().coerceAtLeast(1)))
        }.toTypedArray()
    }
    private var cfg = ReverbSettings()
    private val delay = Array(channels) { FloatArray(ceil(rate * 0.08).toInt() + 2) }
    private var delayPosition = 0
    private var delayFrames = 0f
    private var targetDelayFrames = 0f
    private var damping = cfg.damping
    private var wet = 0f
    private val target get() = if (cfg.enabled) cfg.mix else 0f
    val active get() = target > 0f || wet > 0f

    fun configure(settings: ReverbSettings) {
        cfg = settings.normalized()
        targetDelayFrames = rate * cfg.preDelayMs / 1000f
        combs.forEach { row -> row.forEach {
            it.targetFeedback = 10.0.pow(-3.0 * it.data.size / (rate * cfg.decaySeconds)).toFloat().coerceAtMost(0.995f)
            if (wet == 0f) it.feedback = it.targetFeedback
        } }
        if (wet == 0f) { delayFrames = targetDelayFrames; damping = cfg.damping }
    }

    fun process(frame: FloatArray) {
        if (!active) return
        wet += (target - wet) * smooth
        if (target == 0f && wet < SETTLED) { reset(); return }
        damping += (cfg.damping - damping) * smooth
        delayFrames += (targetDelayFrames - delayFrames) * smooth
        // Each all-pass (g=.5) has impulse L1 norm 2. The cascade has bound 4.
        // Headroom preserves the wet/dry ratio and bounds output without a limiter.
        val headroom = 1f / (1f + 3f * wet)
        for (ch in 0 until channels) {
            val dry = frame[ch]
            val input = delayed(delay[ch], delayPosition, delayFrames, dry)
            delay[ch][delayPosition] = dry
            var room = 0f
            for (comb in combs[ch]) room += comb.process(input, damping, smooth) * 0.25f
            for (diffuser in diffusers[ch]) room = diffuser.process(room)
            frame[ch] = (dry * (1f - wet) + room * wet) * headroom
        }
        delayPosition = (delayPosition + 1) % delay[0].size
    }

    fun reset() {
        combs.forEach { it.forEach { c -> c.reset() } }
        diffusers.forEach { it.forEach { d -> d.reset() } }
        delay.forEach { it.fill(0f) }; delayPosition = 0; wet = 0f
        delayFrames = targetDelayFrames; damping = cfg.damping
    }
}

/** One instance on the playback thread. Disabled stages drain their fades before exact bypass. */
class SpatialEffectsDsp(rate: Int, channels: Int) {
    private val crossfeed = CrossfeedDsp(rate, channels)
    private val reverb = ReverbDsp(rate, channels)
    val active get() = crossfeed.active || reverb.active
    fun configure(r: ReverbSettings, c: CrossfeedSettings) { crossfeed.configure(c); reverb.configure(r) }
    fun process(frame: FloatArray) {
        for (ch in frame.indices) if (!frame[ch].isFinite()) frame[ch] = 0f
        crossfeed.process(frame); reverb.process(frame)
    }
    fun reset() { crossfeed.reset(); reverb.reset() }
}
