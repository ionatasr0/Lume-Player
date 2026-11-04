package com.interbus.ondaplayer.engine

import com.interbus.ondaplayer.data.CrossfeedSettings
import com.interbus.ondaplayer.data.ReverbSettings
import kotlin.math.*

/** Fractional delay: convex interpolation, including the zero-delay dry sample. */
private fun delayed(data: FloatArray, position: Int, frames: Float, input: Float): Float {
    if (frames < 1f) return input * (1f - frames) + data[(position - 1 + data.size) % data.size] * frames
    val read = (position - frames + data.size) % data.size
    val first = floor(read).toInt()
    val fraction = read - first
    return data[first] * (1f - fraction) + data[(first + 1) % data.size] * fraction
}

/** Kotlin port of build 42 (f4716858) stereo low-pass crossfeed; optional saved delay remains an extension. */
internal class CrossfeedDsp(private val rate: Int, private val channels: Int) {
    private var cfg=CrossfeedSettings()
    private val smooth=1.0-exp(-1.0/(.020*rate))
    private var coefficient=0.0;private var targetCoefficient=0.0
    private var delayFrames=0.0;private var targetDelayFrames=0.0
    private var leftLow=0.0;private var rightLow=0.0
    private val leftDelay=DoubleArray(ceil(rate*.0008).toInt()+2)
    private val rightDelay=DoubleArray(leftDelay.size)
    private var position=0;private var amount=0.0
    private val target get()=if(cfg.enabled && channels==2) cfg.amount.toDouble() else 0.0
    val active get()=channels==2 && (target>0.0 || amount>0.0)
    fun configure(settings: CrossfeedSettings) {
        cfg=settings.normalized()
        targetCoefficient=1.0-exp(-2*PI*cfg.cutoffHz.coerceAtMost(rate*.4f)/rate)
        targetDelayFrames=rate*cfg.delayMs.toDouble()/1000.0
        if(amount==0.0){coefficient=targetCoefficient;delayFrames=targetDelayFrames}
    }
    private fun tap(data:DoubleArray,input:Double):Double {
        if(delayFrames<1.0) return input*(1-delayFrames)+data[(position-1+data.size)%data.size]*delayFrames
        val read=(position-delayFrames+data.size)%data.size
        val first=floor(read).toInt();val fraction=read-first
        return data[first]*(1-fraction)+data[(first+1)%data.size]*fraction
    }
    fun process(frame:FloatArray) {
        if(!active) return
        amount+=(target-amount)*smooth
        if(target==0.0 && amount<0.00000001){reset();return}
        coefficient+=(targetCoefficient-coefficient)*smooth
        delayFrames+=(targetDelayFrames-delayFrames)*smooth
        val left=frame[0].toDouble();val right=frame[1].toDouble()
        leftLow+=coefficient*(left-leftLow);rightLow+=coefficient*(right-rightLow)
        val delayedLeft=tap(leftDelay,leftLow);val delayedRight=tap(rightDelay,rightLow)
        leftDelay[position]=leftLow;rightDelay[position]=rightLow
        position=(position+1)%leftDelay.size
        frame[0]=((left+amount*delayedRight)/(1+amount)).toFloat()
        frame[1]=((right+amount*delayedLeft)/(1+amount)).toFloat()

    }
    fun reset(){leftLow=0.0;rightLow=0.0;amount=0.0;position=0
        leftDelay.fill(0.0);rightDelay.fill(0.0)
        coefficient=targetCoefficient;delayFrames=targetDelayFrames}
}

/** Direct Kotlin port of build 42 (f4716858) RoomEffects' room kernel. No limiter or PCM conversion. */
internal class HistoricalRoomKernel(private val rate: Int, channels: Int) {
    private class Comb(val data: DoubleArray) {
        var index=0;var low=0.0;var feedback=0.0;var target=0.0
        fun process(input: Double, damping: Double, smooth: Double): Double {
            feedback+=(target-feedback)*smooth
            val value=data[index]
            low=(1.0-damping)*value+damping*low
            data[index]=input+feedback*low
            index=(index+1)%data.size
            return value
        }
        fun reset() { data.fill(0.0);index=0;low=0.0;feedback=target }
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
            if(immediate) {it.feedback=it.target}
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
    fun reset() {combs.forEach{it.forEach{c->c.reset()}};diffusers.forEach{it.forEach{a->a.reset()}};damping=targetDamping}
}

/** Build 42 dry/wet mixture. Damping applies only to the room feedback, never dry PCM. */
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
        for(ch in 0 until channels) frame[ch]=(frame[ch]*(1.0-wet)+room[ch]*wet).toFloat()
        position=(position+1)%delay[0].size
    }
    fun reset() {kernel.reset();delay.forEach{it.fill(0f)};position=0;wet=0.0;frames=targetFrames}
}

/** Exact gain law from build 42 SamplePeakLimiter.java: -0.5 dBFS, 80 ms release.
 * It is unity below the ceiling until a real overload occurs; no blanket room attenuation.
 * Sample-peak protection only, not true-peak protection or PCM scale correction.
 */
internal class HistoricalSamplePeakLimiter(rate: Int) {
    private val release=1.0-exp(-1.0/(rate.coerceAtLeast(1)*.080))
    private val bypassRelease=1.0-exp(-1.0/(rate.coerceAtLeast(1)*.020))
    private var gain=1.0
    val recovering get()=gain<1.0
    fun gainFor(peak: Double): Double {
        if(!peak.isFinite()){gain=0.0;return 0.0}
        val target=if(peak>CEILING) CEILING/peak else 1.0
        gain=min(target,gain+(1.0-gain)*release)
        return gain
    }
    // After both effects have finished fading, return to exact dry without
    // suddenly removing the donor's -0.5 dB protection on full-scale PCM.
    fun bypassGain(): Double {
        gain+=(1.0-gain)*bypassRelease
        if(1.0-gain<1e-8)gain=1.0
        return gain
    }
    fun reset(){gain=1.0}
    companion object { val CEILING=10.0.pow(-.5/20.0) }
}

/** One chain per playback stream: existing EQ -> original room -> crossfeed -> donor peak protection. */
class SpatialEffectsDsp(rate: Int, channels: Int) {
    private val crossfeed=CrossfeedDsp(rate,channels)
    private val reverb=ReverbDsp(rate,channels)
    private val protection=HistoricalSamplePeakLimiter(rate)
    val active get()=crossfeed.active || reverb.active || protection.recovering
    internal var lastSafetyGain=1.0
        private set
    fun configure(r: ReverbSettings,c: CrossfeedSettings){crossfeed.configure(c);reverb.configure(r)}
    fun process(frame: FloatArray) {
        for(ch in frame.indices) if(!frame[ch].isFinite()) frame[ch]=0f
        if(!crossfeed.active && !reverb.active){
            lastSafetyGain=protection.bypassGain()
            if(lastSafetyGain!=1.0)for(ch in frame.indices)frame[ch]=(frame[ch]*lastSafetyGain).toFloat()
            return
        }
        reverb.process(frame)
        crossfeed.process(frame)
        var peak=0.0
        for(value in frame) peak=max(peak,abs(value.toDouble()))
        lastSafetyGain=protection.gainFor(peak)
        for(ch in frame.indices) frame[ch]=(frame[ch]*lastSafetyGain).toFloat()
    }
    fun reset(){crossfeed.reset();reverb.reset();protection.reset();lastSafetyGain=1.0}
}
