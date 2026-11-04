package com.interbus.ondaplayer.engine

import com.interbus.ondaplayer.data.*
import kotlin.math.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class SpatialTransitionsTest {
    @Test fun crossfeedMatchesConfiguredDcMixAndNeverRaisesTheInputPeak() {
        for(rate in listOf(8000,44100,48000,192000)) for(amount in listOf(0.1f,0.25f,0.6f)) {
            val effect=CrossfeedDsp(rate,2)
            effect.configure(CrossfeedSettings(enabled=true,amount=amount))
            val frame=FloatArray(2)
            repeat(rate) {
                frame[0]=0.2f;frame[1]=-0.1f;effect.process(frame)
                assertTrue(frame.all { it.isFinite() && abs(it)<=0.200001f })
            }
            assertEquals((0.2f-0.1f*amount)/(1+amount),frame[0],0.00001f)
            assertEquals((-0.1f+0.2f*amount)/(1+amount),frame[1],0.00001f)
        }
    }
    @Test fun liveParameterChangesAndDisableAreSmoothAtEveryRate() {
        for(rate in listOf(8000,44100,48000,96000)) {
            val dsp=SpatialEffectsDsp(rate,2)
            var r=ReverbSettings(enabled=true,mix=0.1f)
            var c=CrossfeedSettings(enabled=true,amount=0.1f)
            dsp.configure(r,c)
            var previous=0.2f
            var maximumStep=0f
            val frame=FloatArray(2)
            repeat(rate*3) { i ->
                when(i) {
                    rate -> { r=r.copy(mix=0.6f,preDelayMs=80f,decaySeconds=8f,damping=0.95f);c=c.copy(amount=0.6f,cutoffHz=1500f,delayMs=0.8f);dsp.configure(r,c) }
                    rate*2 -> { dsp.configure(r.copy(enabled=false),c.copy(enabled=false)) }
                }
                frame[0]=0.2f;frame[1]=-0.1f;dsp.process(frame)
                maximumStep=maxOf(maximumStep,abs(frame[0]-previous));previous=frame[0]
            }
            assertTrue("rate=$rate step=$maximumStep",maximumStep<0.01f)
            assertFalse(dsp.active)
            assertArrayEquals(floatArrayOf(0.2f,-0.1f),frame,0f)
        }
    }
    @Test fun spatialOutputIsBoundedBeforeAnySinkClampEvenAtMaximumSettings() {
        val rng=Random(59)
        for(rate in listOf(8000,44100,48000)) {
            val dsp=SpatialEffectsDsp(rate,2)
            dsp.configure(ReverbSettings(enabled=true,mix=0.6f,decaySeconds=8f,damping=0f,preDelayMs=0f),CrossfeedSettings(enabled=true,amount=0.6f))
            val frame=FloatArray(2)
            repeat(rate*3) { i ->
                frame[0]=when { i<rate->1f;i<rate*2->if(i%2==0) -1f else 1f;else->rng.nextFloat()*2-1 }
                frame[1]=-frame[0]
                dsp.process(frame)
                if(!frame.all { it.isFinite() && abs(it)<=1.000001f }) fail("Peak before clamp: ${frame.toList()}")
            }
        }
    }
    @Test fun tailFadesOutBeforeExactBypassAndNeverReturnsOnReenable() {
        val rate=48000
        val dsp=SpatialEffectsDsp(rate,2)
        val r=ReverbSettings(enabled=true,mix=0.6f,preDelayMs=0f)
        dsp.configure(r,CrossfeedSettings())
        val frame=FloatArray(2)
        repeat(rate) { frame.fill(0f);dsp.process(frame) }
        frame[0]=0.2f;dsp.process(frame)
        repeat(2000) { frame.fill(0f);dsp.process(frame) }
        dsp.configure(r.copy(enabled=false),CrossfeedSettings())
        var tailEnergy=0.0
        repeat(1000) { frame.fill(0f);dsp.process(frame);tailEnergy+=frame[0]*frame[0] }
        assertTrue("Disable must not discard the active tail",tailEnergy>0.0)
        repeat(rate) { frame.fill(0f);dsp.process(frame) };assertFalse(dsp.active)
        dsp.configure(r,CrossfeedSettings())
        repeat(rate/2) { frame.fill(0f);dsp.process(frame);assertArrayEquals(floatArrayOf(0f,0f),frame,0f) }
    }
    @Test fun invalidSamplesDoNotPoisonDelayOrFeedbackHistory() {
        val dsp=SpatialEffectsDsp(48000,2)
        dsp.configure(ReverbSettings(enabled=true),CrossfeedSettings(enabled=true))
        dsp.process(floatArrayOf(Float.NaN,Float.POSITIVE_INFINITY))
        repeat(24000) { val frame=floatArrayOf(0f,0f);dsp.process(frame);assertArrayEquals(floatArrayOf(0f,0f),frame,0f) }
    }
}
