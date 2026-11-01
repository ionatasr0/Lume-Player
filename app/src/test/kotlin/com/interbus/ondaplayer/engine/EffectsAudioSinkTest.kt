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
        OndaSettings.updateLabs { LabsConfig(gains=List(31){3f},bitPerfect=perfect) }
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
}
