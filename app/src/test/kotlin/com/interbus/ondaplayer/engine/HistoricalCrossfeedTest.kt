package com.interbus.ondaplayer.engine

import com.interbus.ondaplayer.data.*
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class HistoricalCrossfeedTest {
    private fun input(i:Int,rate:Int,ch:Int):Float=when {
        i==0 -> if(ch==0) .1f else -.05f
        i>=rate -> if(ch==0) .001f else -.002f
        i>=rate/2 -> ((i*(ch+1)%257)-128)/128f*.01f
        else -> 0f
    }
    @Test fun crossfeedAndCombinedChainMatchOriginalJavaBeforeDeclaredHeadroom() {
        for(rate in listOf(44100,48000)) for(combined in listOf(false,true)) {
            val name=if(combined) "combined" else "crossfeed"
            val oracle=javaClass.getResourceAsStream("/reverb/historical-$name-$rate.csv")!!.bufferedReader().useLines { lines ->
                lines.filter{!it.startsWith("#")}.associate { line -> val v=line.split(',');v[0].toInt() to doubleArrayOf(v[1].toDouble(),v[2].toDouble()) }
            }
            val dsp=SpatialEffectsDsp(rate,2)
            dsp.configure(ReverbSettings(enabled=combined,mix=.5f),CrossfeedSettings(enabled=true,amount=.5f))
            val frame=FloatArray(2)
            repeat(rate*2) { i ->
                for(ch in 0..1) frame[ch]=input(i,rate,ch)
                dsp.process(frame)
                oracle[i]?.let { expected -> for(ch in 0..1) {
                    assertEquals("$name rate=$rate sample=$i ch=$ch",expected[ch],frame[ch]/dsp.lastHeadroom,0.0000001)
                } }
            }
        }
    }
    @Test fun historicalCrossfeedStartsAtTheCurrentSampleAndMovesEnergyToTheOppositeChannel() {
        val dsp=CrossfeedDsp(48000,2)
        dsp.configure(CrossfeedSettings(enabled=true,amount=.5f))
        val frame=floatArrayOf(.1f,0f);dsp.process(frame)
        assertTrue(frame[1]>0f);assertTrue(frame[0]<.1f)
        assertTrue(frame.all{it.isFinite() && abs(it)<=.1f})
        dsp.reset();repeat(4800){val silence=floatArrayOf(0f,0f);dsp.process(silence);assertArrayEquals(floatArrayOf(0f,0f),silence,0f)}
    }
    @Test fun simultaneousParameterChangesAndDisableKeepOutputBoundedBeforeAnySinkClamp() {
        for(rate in listOf(8000,44100,48000)) {
            val dsp=SpatialEffectsDsp(rate,2)
            var r=ReverbSettings(enabled=true,mix=.6f,decaySeconds=8f)
            var c=CrossfeedSettings(enabled=true,amount=.6f)
            dsp.configure(r,c)
            val frame=FloatArray(2)
            repeat(rate*3) { i ->
                if(i==rate){r=r.copy(mix=.1f,decaySeconds=.2f);c=c.copy(delayMs=.8f,cutoffHz=1500f);dsp.configure(r,c)}
                if(i==rate*2)dsp.configure(r.copy(enabled=false),c.copy(enabled=false))
                frame[0]=if(i<rate) 1f else -1f;frame[1]=-frame[0]
                dsp.process(frame)
                if(!frame.all{it.isFinite() && abs(it)<=1.000001f})fail("Unbounded sample $rate/$i: ${frame.toList()}")
            }
            assertFalse(dsp.active)
        }
    }
}
