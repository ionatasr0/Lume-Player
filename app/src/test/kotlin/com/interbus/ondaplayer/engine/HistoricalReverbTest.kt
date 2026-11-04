package com.interbus.ondaplayer.engine

import com.interbus.ondaplayer.data.ReverbSettings
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class HistoricalReverbTest {
    private fun input(i:Int,rate:Int,ch:Int):Float = when {
        i==0 -> if(ch==0) .1f else -.05f
        i>=rate -> if(ch==0) .001f else -.002f
        i>=rate/2 -> ((i*(ch+1)%257)-128)/128f*.01f
        else -> 0f
    }
    @Test fun currentReverbMatchesOriginalJavaSamplesApartFromDeclaredHeadroom() {
        for(rate in listOf(44100,48000)) {
            val oracle=javaClass.getResourceAsStream("/reverb/historical-room-$rate.csv")!!.bufferedReader().useLines { lines ->
                lines.filter{!it.startsWith("#")}.associate { line -> val v=line.split(',');v[0].toInt() to doubleArrayOf(v[1].toDouble(),v[2].toDouble()) }
            }
            val dsp=ReverbDsp(rate,2)
            dsp.configure(ReverbSettings(enabled=true,mix=.5f,decaySeconds=.8f,damping=.35f,preDelayMs=0f))
            val frame=FloatArray(2)
            var maximumError=0.0
            repeat(rate*2) { i ->
                for(ch in 0..1) frame[ch]=input(i,rate,ch)
                dsp.process(frame)
                oracle[i]?.let { expected -> for(ch in 0..1) {
                    val restored=frame[ch]/dsp.lastHeadroom
                    maximumError=maxOf(maximumError,abs(restored-expected[ch]))
                    assertEquals("rate=$rate frame=$i ch=$ch",expected[ch],restored,0.0000001)
                } }
            }
            assertTrue(maximumError<0.0000001)
        }
    }
    @Test fun impulseProducesTheHistoricalFirstReflectionAndStereoRoomOffsets() {
        val rate=48000;val kernel=HistoricalRoomKernel(rate,2)
        val first=IntArray(2){-1}
        repeat(2400) { i ->
            kernel.advance()
            for(ch in 0..1) {
                val output=kernel.sample(if(i==0) .1 else 0.0,ch)
                if(output!=0.0 && first[ch]<0) first[ch]=i
            }
        }
        assertEquals(1426,first[0])
        assertEquals(1488,first[1])
    }
    @Test fun rawHistoricalRoomAddsEnergyAndHeadroomKeepsItsOutputFinite() {
        val effect=ReverbDsp(48000,2)
        effect.configure(ReverbSettings(enabled=true,mix=.5f))
        val frame=FloatArray(2)
        var lateEnergy=0.0
        repeat(48000) { i ->
            frame[0]=if(i==0) .01f else 0f;frame[1]=0f
            effect.process(frame)
            assertTrue(frame.all{it.isFinite() && abs(it)<=1f})
            if(i>1000) lateEnergy+=frame[0]*frame[0]
        }
        assertTrue("The effect must produce a real delayed tail",lateEnergy>0.0)
    }
}
