package com.interbus.ondaplayer.engine

import com.interbus.ondaplayer.data.CrossfeedSettings
import com.interbus.ondaplayer.data.ReverbSettings
import kotlin.math.*

/** Stereo low-pass crossfeed with interaural delay. No mixing of mono/surround channels. */
internal class CrossfeedDsp(private val rate:Int,private val channels:Int) {
    private var cfg=CrossfeedSettings()
    private var coefficient=0f
    private var leftLow=0f;private var rightLow=0f
    private var leftDelay=FloatArray(1);private var rightDelay=FloatArray(1);private var position=0
    private var amount=0f
    val active get()=cfg.enabled && channels==2 && cfg.amount>0f
    fun configure(settings:CrossfeedSettings) {
        val next=settings.normalized()
        val length=(rate*next.delayMs/1000f).roundToInt().coerceAtLeast(1)
        if(length!=leftDelay.size) {leftDelay=FloatArray(length);rightDelay=FloatArray(length);position=0}
        if(next.enabled!=cfg.enabled || (next.amount==0f)!=(cfg.amount==0f)) reset()
        coefficient=(1-exp(-2*PI*next.cutoffHz.coerceAtMost(rate*0.4f)/rate)).toFloat()
        cfg=next
    }
    fun process(frame:FloatArray) {
        if(!active) return
        val l=frame[0];val r=frame[1]
        leftLow+=coefficient*(l-leftLow);rightLow+=coefficient*(r-rightLow)
        val delayedL=leftDelay[position];val delayedR=rightDelay[position]
        leftDelay[position]=leftLow;rightDelay[position]=rightLow
        position=(position+1)%leftDelay.size
        amount+=(cfg.amount-amount)*0.005f
        val scale=1f/(1f+amount)
        frame[0]=(l+amount*delayedR)*scale;frame[1]=(r+amount*delayedL)*scale
    }
    fun reset() {leftLow=0f;rightLow=0f;leftDelay.fill(0f);rightDelay.fill(0f);position=0;amount=0f}
}

/** Four damped comb filters followed by two all-pass diffusers per channel. */
internal class ReverbDsp(private val rate:Int,private val channels:Int) {
    private class Comb(val data:FloatArray) {
        var position=0;var low=0f;var feedback=0f
        fun process(input:Float,damping:Float):Float {
            val delayed=data[position]
            low=delayed*(1-damping)+low*damping
            // Normalize the input gain for a bounded DC response at all decay lengths.
            data[position]=input*(1-feedback)+low*feedback
            position=(position+1)%data.size
            return delayed
        }
        fun reset() {data.fill(0f);position=0;low=0f}
    }
    private class AllPass(val data:FloatArray) {
        var position=0
        fun process(input:Float):Float {
            val output=data[position]-input*0.5f
            data[position]=input+output*0.5f
            position=(position+1)%data.size
            return output
        }
        fun reset() {data.fill(0f);position=0}
    }
    private val combs=Array(channels) {ch-> doubleArrayOf(29.7,37.1,41.1,43.7).map {ms->Comb(FloatArray((rate*(ms+ch*0.37)/1000).roundToInt().coerceAtLeast(1))) }.toTypedArray() }
    private val diffusers=Array(channels) {ch->doubleArrayOf(5.0,1.7).map {ms->AllPass(FloatArray((rate*(ms+ch*0.13)/1000).roundToInt().coerceAtLeast(1))) }.toTypedArray() }
    private var cfg=ReverbSettings()
    private var delay=Array(channels){FloatArray(0)};private var delayPosition=0
    private var wet=0f
    val active get()=cfg.enabled && cfg.mix>0f
    fun configure(settings:ReverbSettings) {
        val next=settings.normalized()
        val length=(rate*next.preDelayMs/1000f).roundToInt()
        if(length!=delay[0].size) {delay=Array(channels){FloatArray(length)};delayPosition=0}
        if(next.enabled!=cfg.enabled || (next.mix==0f)!=(cfg.mix==0f)) reset()
        combs.forEach {channel->channel.forEach {it.feedback=10.0.pow(-3.0*it.data.size/(rate*next.decaySeconds)).toFloat().coerceAtMost(0.995f)} }
        cfg=next
    }
    fun process(frame:FloatArray) {
        if(!active) return
        wet+=(cfg.mix-wet)*0.005f
        for(ch in 0 until channels) {
            val dry=frame[ch]
            val input=if(delay[ch].isEmpty()) dry else delay[ch][delayPosition].also {delay[ch][delayPosition]=dry}
            var reverb=0f
            for(comb in combs[ch]) reverb+=comb.process(input,cfg.damping)*0.25f
            for(diffuser in diffusers[ch]) reverb=diffuser.process(reverb)
            frame[ch]=dry*(1-wet)+reverb*wet
        }
        if(delay[0].isNotEmpty()) delayPosition=(delayPosition+1)%delay[0].size
    }
    fun reset() {combs.forEach{it.forEach{c->c.reset()}};diffusers.forEach{it.forEach{d->d.reset()}};delay.forEach{it.fill(0f)};delayPosition=0;wet=0f}
}

/** Stateful audio-frame stage, used only from the Media3 playback thread. */
class SpatialEffectsDsp(rate:Int,channels:Int) {
    private val crossfeed=CrossfeedDsp(rate,channels)
    private val reverb=ReverbDsp(rate,channels)
    val active get()=crossfeed.active || reverb.active
    fun configure(r:ReverbSettings,c:CrossfeedSettings) {crossfeed.configure(c);reverb.configure(r)}
    fun process(frame:FloatArray) {crossfeed.process(frame);reverb.process(frame)}
    fun reset() {crossfeed.reset();reverb.reset()}
}
