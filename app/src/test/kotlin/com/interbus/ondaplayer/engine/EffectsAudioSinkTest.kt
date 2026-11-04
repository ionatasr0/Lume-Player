package com.interbus.ondaplayer.engine
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.interbus.ondaplayer.data.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class EffectsAudioSinkTest {
    private class Target(private val chunk: Int): ForwardingAudioSink(DefaultAudioSink.Builder(RuntimeEnvironment.getApplication()).build()) {
        val received=ByteArrayOutputStream()
        override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {}
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            val bytes=ByteArray(minOf(chunk,buffer.remaining())); buffer.get(bytes); received.write(bytes)
            return !buffer.hasRemaining()
        }
    }
    private fun render(bytes: ByteArray, chunk: Int, perfect: Boolean, encoding: Int): ByteArray {
        OndaSettings.init(RuntimeEnvironment.getApplication())
        OndaSettings.updateLabs { LabsConfig(gains=List(31){3f},bitPerfect=perfect,reverb=ReverbSettings(enabled=true),crossfeed=CrossfeedSettings(enabled=true)) }
        val target=Target(chunk); val sink=EffectsAudioSink(target)
        sink.configure(AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(48000).setChannelCount(2).setPcmEncoding(encoding).build()).build())
        val input=ByteBuffer.wrap(bytes).asReadOnlyBuffer()
        var attempts=0
        while(!sink.handleBuffer(input,0,1)) { check(attempts++<10000) }
        assertEquals(input.limit(),input.position())
        return target.received.toByteArray()
    }
    @Test fun partialWritesNeverFilterReadOnlyDecoderBuffersTwice() {
        for(encoding in listOf(C.ENCODING_PCM_16BIT,C.ENCODING_PCM_FLOAT)) {
            val b=ByteBuffer.allocate(encoding.let{if(it==C.ENCODING_PCM_FLOAT) 8192 else 4096}).order(ByteOrder.nativeOrder())
            while(b.hasRemaining()) if(encoding==C.ENCODING_PCM_FLOAT) b.putFloat(0.3f) else b.putShort(12000)
            assertArrayEquals(render(b.array(),65536,false,encoding),render(b.array(),64,false,encoding))
        }
    }
    @Test fun bitPerfectBypassPreservesEveryByteEvenWithActiveGains() {
        val bytes=ByteArray(4096){(it*17).toByte()}
        assertArrayEquals(bytes,render(bytes,64,true,C.ENCODING_PCM_16BIT))
        assertArrayEquals(bytes,render(bytes,64,true,C.ENCODING_PCM_FLOAT))
    }
    @Test fun seekFlushDiscontinuityAndNewStreamsClearAllEffectHistory() {
        OndaSettings.init(RuntimeEnvironment.getApplication())
        OndaSettings.updateLabs { LabsConfig(eqEnabled=false,reverb=ReverbSettings(enabled=true),crossfeed=CrossfeedSettings(enabled=true)) }
        val target=Target(65536);val sink=EffectsAudioSink(target)
        sink.configure(AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(48000).setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_FLOAT).build()).build())
        fun buffer(impulse:Boolean):ByteBuffer=ByteBuffer.allocate(8000*8).order(ByteOrder.nativeOrder()).apply { if(impulse) putFloat(0,0.7f) }.asReadOnlyBuffer()
        fun send(b:ByteBuffer) { while(!sink.handleBuffer(b,0,1)) {} }
        fun assertSilence() {target.received.reset();send(buffer(false));assertTrue(target.received.toByteArray().all{it==0.toByte()})}
        send(buffer(true));assertTrue(target.received.toByteArray().any{it!=0.toByte()})
        sink.flush();assertSilence()
        send(buffer(true));sink.handleDiscontinuity();assertSilence()
        send(buffer(true));sink.setOutputStreamOffsetUs(1_000_000);assertSilence()
    }
    @Test fun decoded16And24BitFlacBuffersKeepTheirFormatWithSimultaneousEffects() {
        for(bits in listOf(16,24)) {
            val decoded=FlacPreservationTest().decode(bits)
            val block=ByteArray(decoded.remaining()).also{decoded.get(it)}
            val data=ByteArray(block.size*512)
            repeat(512){block.copyInto(data,it*block.size)}
            val encoding=if(bits==24) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
            val result=render(data,64,false,encoding)
            assertEquals(data.size,result.size)
            if(bits==24) {
                val pcm=ByteBuffer.wrap(result).order(ByteOrder.nativeOrder())
                while(pcm.hasRemaining()) assertTrue(pcm.float.let{it.isFinite() && kotlin.math.abs(it)<=1f})
            }
        }
    }

    @Test fun disablingBothEffectsKeepsTheSinkAliveUntilItsFadeReachesExactBypass() {
        OndaSettings.init(RuntimeEnvironment.getApplication())
        OndaSettings.updateLabs { LabsConfig(eqEnabled=false,reverb=ReverbSettings(enabled=true,mix=0.6f),crossfeed=CrossfeedSettings(enabled=true,amount=0.6f)) }
        val target=Target(65536);val sink=EffectsAudioSink(target)
        sink.configure(AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(48000).setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_FLOAT).build()).build())
        fun constant(frames:Int)=ByteBuffer.allocate(frames*8).order(ByteOrder.LITTLE_ENDIAN).apply { repeat(frames){putFloat(0.2f);putFloat(-0.1f)} }.array()
        fun send(bytes:ByteArray) {val input=ByteBuffer.wrap(bytes).asReadOnlyBuffer();while(!sink.handleBuffer(input,0,1)) {}}
        send(constant(48000))
        val before=ByteBuffer.wrap(target.received.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).getFloat(target.received.size()-8)
        OndaSettings.updateLabs { it.copy(reverb=it.reverb.copy(enabled=false),crossfeed=it.crossfeed.copy(enabled=false)) }
        target.received.reset();send(constant(1))
        val first=ByteBuffer.wrap(target.received.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).float
        assertTrue("Sink must finish the fade instead of cutting to dry",kotlin.math.abs(first-before)<0.001f)
        assertNotEquals(0.2f,first)
        send(constant(24000))
        target.received.reset();val dry=constant(128);send(dry)
        assertArrayEquals(dry,target.received.toByteArray())
    }

    @Test fun historicalReverbAndCrossfeedChangeDecodedFlacThroughTheProductionSinkAndOffIsExact() {
        OndaSettings.init(RuntimeEnvironment.getApplication())
        for(bits in listOf(16,24)) for(mode in 0..2) {
            val reverb=ReverbSettings(enabled=mode!=1,mix=.5f)
            val crossfeed=CrossfeedSettings(enabled=mode!=0,amount=.5f)
            val decoded=FlacPreservationTest().decode(bits)
            val block=ByteArray(decoded.remaining()).also{decoded.get(it)}
            val data=ByteArray(block.size*512)
            repeat(512){block.copyInto(data,it*block.size)}
            val encoding=if(bits==24) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
            val target=Target(37);val sink=EffectsAudioSink(target)
            sink.configure(AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(48000).setChannelCount(2).setPcmEncoding(encoding).build()).build())
            fun send() {val input=ByteBuffer.wrap(data).asReadOnlyBuffer();while(!sink.handleBuffer(input,0,1)) {}}
            OndaSettings.updateLabs { LabsConfig(eqEnabled=false,reverb=reverb,crossfeed=crossfeed) }
            send()
            val wet=target.received.toByteArray()
            assertFalse("FLAC$bits mode=$mode must change PCM, not only a UI flag",data.contentEquals(wet))
            // Match one complete room pass sample by sample, proving that the
            // production sink neither bypasses nor applies the recovered room twice.
            val reference=SpatialEffectsDsp(48000,2).apply { configure(reverb,crossfeed) }
            val source=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val actual=ByteBuffer.wrap(wet).order(ByteOrder.LITTLE_ENDIAN)
            val frame=FloatArray(2)
            while(source.hasRemaining()) {
                for(ch in 0..1) frame[ch]=if(bits==24) source.float else source.short/32768f
                reference.process(frame)
                for(ch in 0..1) {
                    if(bits==24) assertEquals(frame[ch],actual.float,0.0000001f)
                    else assertEquals((frame[ch]*32768f).roundToInt().coerceIn(-32768,32767).toShort(),actual.short)
                }
            }
            if(bits==24) {
                val pcm=ByteBuffer.wrap(wet).order(ByteOrder.LITTLE_ENDIAN)
                while(pcm.hasRemaining()) {val v=pcm.float;assertTrue(v.isFinite() && kotlin.math.abs(v)<=0.500001f)}
            }
            OndaSettings.updateLabs { LabsConfig(eqEnabled=false) }
            sink.flush();target.received.reset();send()
            assertArrayEquals(data,target.received.toByteArray())
        }
    }

}
