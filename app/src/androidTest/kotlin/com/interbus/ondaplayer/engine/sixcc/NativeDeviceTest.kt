package com.interbus.ondaplayer.engine.sixcc

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Silent output only. Does not change the device's system volume. Requires a real AAudio device. */
@RunWith(AndroidJUnit4::class)
class NativeDeviceTest {
    @Test fun jniLibFlacMatchesAllReferencePcmSamples() {
        val assets=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets
        for(rate in listOf(44100,48000,96000)) for(channels in listOf(1,2)) {
            val bits=if(rate==44100)16 else 24
            val name="$rate-$bits-$channels"
            val encoded=ByteBuffer.wrap(assets.open("$name.frames").use{it.readBytes()}).order(ByteOrder.LITTLE_ENDIAN)
            val raw=ByteBuffer.wrap(assets.open("$name.pcm").use{it.readBytes()}).order(ByteOrder.LITTLE_ENDIAN)
            val info=ByteArray(42).also{encoded.get(it)}
            val decoder=Native6cc.decoderOpen(info)
            try {
                val out=ByteBuffer.allocateDirect(65535*2*4).order(ByteOrder.LITTLE_ENDIAN)
                repeat(encoded.int) {
                    val size=encoded.int
                    val frame=ByteBuffer.allocateDirect(size).put(ByteArray(size).also{encoded.get(it)})
                    val bytes=Native6cc.decode(decoder,frame,0,size,out,false)
                    out.position(0);out.limit(bytes)
                    while(out.hasRemaining()) {
                        val value=if(bits==16)raw.short.toInt() else ((raw.get().toInt() and 255) or ((raw.get().toInt() and 255) shl 8) or (raw.get().toInt() shl 16))
                        assertEquals(value.toFloat()/(1 shl (bits-1)),out.float,0f)
                    }
                    out.clear()
                }
                assertFalse(raw.hasRemaining())
            } finally {Native6cc.decoderClose(decoder)}
        }
    }
    @Test fun silentStreamsRatesPauseResumeAndDuplicateGuard() {
        for(rate in listOf(44100,48000,96000,44100)) {
            val handle=Native6cc.open(rate,2,5)
            try {
                Native6cc.volume(handle,0f)
                val zero=ByteBuffer.allocateDirect(4096*8).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals(4096,Native6cc.write(handle,zero,0,4096,8))
                Native6cc.play(handle)
                repeat(4){Thread.sleep(25);Native6cc.pause(handle);Native6cc.play(handle)}
                val stats=Native6cc.stats(handle)
                assertEquals(rate.toLong(),stats[0]);assertEquals(2L,stats[1]);assertEquals(1L,stats[12]);assertEquals(1L,stats[13])
                assertEquals(0L,stats[10]);assertEquals(0L,stats[15])
                try {val duplicate=Native6cc.open(rate,2,5);Native6cc.close(duplicate);fail("Segunda saída não pode abrir")}
                catch(expected:IllegalStateException){assertTrue(expected.message!!.contains("segunda saída"))}
                Native6cc.finish(handle)
                val deadline=System.nanoTime()+2_000_000_000L
                while(Native6cc.pending(handle)&&System.nanoTime()<deadline)Thread.sleep(10)
                assertFalse("A saída deve drenar",Native6cc.pending(handle))
            } finally {Native6cc.close(handle)}
        }
    }
}
