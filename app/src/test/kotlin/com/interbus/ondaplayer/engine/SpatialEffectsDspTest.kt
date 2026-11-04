package com.interbus.ondaplayer.engine
import com.interbus.ondaplayer.data.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SpatialEffectsDspTest {
    @Test fun crossfeedTransfersALowPassDelayedSignalToTheOppositeEar() {
        val cf=CrossfeedDsp(48000,2);cf.configure(CrossfeedSettings(enabled=true,amount=0.5f,delayMs=.25f))
        var oppositeEnergy=0.0;var firstOpposite=-1
        repeat(2400) { i->
            val frame=floatArrayOf(if(i==0) 1f else 0f,0f);cf.process(frame)
            if(frame[1]!=0f && firstOpposite<0) firstOpposite=i
            oppositeEnergy+=frame[1]*frame[1]
        }
        assertTrue(firstOpposite in 8..20);assertTrue(oppositeEnergy>0.000001)
    }
    @Test fun crossfeedLeavesMonoAndSurroundChannelsUntouched() {
        for(channels in listOf(1,6,8)) {
            val cf=CrossfeedDsp(48000,channels);cf.configure(CrossfeedSettings(enabled=true))
            val input=FloatArray(channels){it*0.1f};val frame=input.copyOf();cf.process(frame)
            assertArrayEquals(input,frame,0f)
        }
    }
    @Test fun reverbHasAnAudibleDelayedTailRatherThanOnlyChangingGain() {
        val rv=ReverbDsp(48000,2);rv.configure(ReverbSettings(enabled=true,mix=0.5f,decaySeconds=2f))
        var lateEnergy=0.0
        repeat(48000) {i->val frame=floatArrayOf(if(i==0) 1f else 0f,0f);rv.process(frame);if(i>1000) lateEnergy+=frame[0]*frame[0]}
        assertTrue(lateEnergy>0.00001)
    }
    @Test fun decayControlChangesLateTailEnergy() {
        fun tail(decay:Float):Double {
            val rv=ReverbDsp(24000,1);rv.configure(ReverbSettings(enabled=true,mix=0.6f,decaySeconds=decay,damping=0f,preDelayMs=0f))
            var energy=0.0
            repeat(48000){i->val frame=floatArrayOf(if(i==0) 1f else 0f);rv.process(frame);if(i>24000)energy+=frame[0]*frame[0]}
            return energy
        }
        assertTrue(tail(4f)>tail(0.4f)*10)
    }
    @Test fun resetRemovesAllHistoryAndDisabledEffectsAreExactBypasses() {
        val dsp=SpatialEffectsDsp(48000,2);dsp.configure(ReverbSettings(enabled=true),CrossfeedSettings(enabled=true))
        repeat(4000){i->dsp.process(floatArrayOf(if(i==0) 1f else 0f,0f))}
        dsp.reset();repeat(6000){val frame=floatArrayOf(0f,0f);dsp.process(frame);assertArrayEquals(floatArrayOf(0f,0f),frame,0f)}
        dsp.configure(ReverbSettings(),CrossfeedSettings())
        // Disabling now finishes the 20 ms fade instead of cutting its state.
        repeat(24000) { dsp.process(floatArrayOf(0f,0f)) }
        val frame=floatArrayOf(0.3f,-0.2f);dsp.process(frame)
        assertArrayEquals(floatArrayOf(0.3f,-0.2f),frame,0f)
    }
    @Test fun combinedEffectsRemainFiniteAtSupportedRatesAndChannelCounts() {
        for(rate in listOf(8000,44100,96000,192000)) for(channels in listOf(1,2,6)) {
            val dsp=SpatialEffectsDsp(rate,channels);dsp.configure(ReverbSettings(enabled=true,mix=0.6f,decaySeconds=8f),CrossfeedSettings(enabled=true,amount=0.6f))
            val frame=FloatArray(channels)
            repeat(rate/4){i->for(ch in frame.indices)frame[ch]=sin(i*0.06+ch).toFloat()*0.7f;dsp.process(frame);assertTrue(frame.all{it.isFinite() && abs(it)<2f})}
        }
    }
    @Test fun preferencesAreFiniteAndBoundedEvenWhenCorrupted() {
        val rv=ReverbSettings(mix=Float.NaN,decaySeconds=Float.POSITIVE_INFINITY,damping=5f,preDelayMs=-3f).normalized()
        assertEquals(0.18f,rv.mix,0f);assertEquals(0.8f,rv.decaySeconds,0f);assertEquals(0.95f,rv.damping,0f);assertEquals(0f,rv.preDelayMs,0f)
        val cf=CrossfeedSettings(amount=100f,cutoffHz=Float.NaN,delayMs=Float.NEGATIVE_INFINITY).normalized()
        assertEquals(0.6f,cf.amount,0f);assertEquals(700f,cf.cutoffHz,0f);assertEquals(0f,cf.delayMs,0f)
    }
}
