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

/** Direct Kotlin port of 169e53b RoomEffects' room kernel. No limiter or PCM conversion. */
internal class HistoricalRoomKernel(private val rate: Int, channels: Int) {
    private class Comb(val data: DoubleArray) {
        var index=0;var low=0.0;var feedback=0.0;var target=0.0;var guard=0.0
        fun process(input: Double, damping: Double, smooth: Double): Double {
            feedback+=(target-feedback)*smooth
            guard=max(guard,feedback)
            val value=data[index]
            low=(1.0-damping)*value+damping*low
            data[index]=input+feedback*low
            index=(index+1)%data.size
            return value
        }
        fun reset() { data.fill(0.0);index=0;low=0.0;feedback=target;guard=target }
    }
    private class AllPass(val data: DoubleArray) {
        var index=0
        fun process(input: Double): Double {
            val value=data[index]-0.5*input
            data[index]=input+0.5*value
            index=(index+1)%data.size
            return value
        }
        fun reset() {data.fill(0.0);index=0}
    }
    private val smooth=1.0-exp(-1.0/(0.020*rate))
    private val combs=Array(channels) { ch -> doubleArrayOf(29.7,37.1,41.1,43.7).map {
        Comb(DoubleArray((rate*(it+ch*1.3)/1000).roundToInt().coerceAtLeast(1)))
    } }
    private val diffusers=Array(channels) { ch -> arrayOf(
        AllPass(DoubleArray((rate*(0.005+ch*0.0003)).toInt().coerceAtLeast(1))),
        AllPass(DoubleArray((rate*(0.0017+ch*0.0002)).toInt().coerceAtLeast(1)))) }
    private var damping=0.35
    private var targetDamping=0.35
    init { configure(0.8,0.35,true) }
    fun configure(decay: Double, damping: Double, immediate: Boolean) {
        targetDamping=damping
        combs.forEach { row -> row.forEach {
            it.target=10.0.pow(-3.0*it.data.size/(rate*decay))
            if(immediate) {it.feedback=it.target;it.guard=it.target}
        } }
        if(immediate) this.damping=targetDamping
    }
    fun advance() { damping+=(targetDamping-damping)*smooth }
    fun sample(input: Double, channel: Int): Double {
        var value=0.0
        for(comb in combs[channel]) value+=comb.process(input,damping,smooth)*0.25
        for(diffuser in diffusers[channel]) value=diffuser.process(value)
        return value
    }
    /** Comb L1 <= 1/(1-feedback); each all-pass at g=.5 has L1=2. */
    fun peakBound(): Double {
        var bound=1.0
        for(row in combs) {
            var channel=0.0
            for(comb in row) channel+=1.0/(1.0-comb.guard)
            bound=max(bound,channel) // four parallel .25 weights times two diffusers' bound 4
        }
        return bound
    }
    fun reset() {combs.forEach{it.forEach{c->c.reset()}};diffusers.forEach{it.forEach{a->a.reset()}};damping=targetDamping}
}

/** Historical room mixed with dry PCM, with explicit analytical headroom outside its kernel. */
internal class ReverbDsp(private val rate: Int, private val channels: Int) {
    private val kernel=HistoricalRoomKernel(rate,channels)
    private val smooth=1.0-exp(-1.0/(0.020*rate))
    private var cfg=ReverbSettings()
    private var wet=0.0
    private val delay=Array(channels){FloatArray(ceil(rate*0.08).toInt()+2)}
    private var position=0
    private var frames=0f
    private var targetFrames=0f
    private val room=DoubleArray(channels)
    private val target get()=if(cfg.enabled) cfg.mix.toDouble() else 0.0
    val active get()=target>0.0 || wet>0.0
    internal var lastHeadroom=1.0
        private set
    fun configure(settings: ReverbSettings) {
        cfg=settings.normalized()
        kernel.configure(cfg.decaySeconds.toDouble(),cfg.damping.toDouble(),wet==0.0)
        targetFrames=rate*cfg.preDelayMs/1000f
        if(wet==0.0) frames=targetFrames
    }
    fun process(frame: FloatArray) {
        if(!active) return
        wet+=(target-wet)*smooth
        if(target==0.0 && wet<0.00000001) {reset();return}
        frames+=((targetFrames-frames)*smooth).toFloat()
        kernel.advance()
        for(ch in 0 until channels) {
            val input=delayed(delay[ch],position,frames,frame[ch])
            delay[ch][position]=frame[ch]
            room[ch]=kernel.sample(input.toDouble(),ch)
        }
        // No limiter: preserve the historical wet/dry ratio and reserve the
        // gain required by its unnormalized combs before conversion to PCM.
        lastHeadroom=1.0/(1.0-wet+wet*kernel.peakBound())
        for(ch in 0 until channels) frame[ch]=((frame[ch]*(1.0-wet)+room[ch]*wet)*lastHeadroom).toFloat()
        position=(position+1)%delay[0].size
    }
    fun reset() {kernel.reset();delay.forEach{it.fill(0f)};position=0;wet=0.0;frames=targetFrames;lastHeadroom=1.0}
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
