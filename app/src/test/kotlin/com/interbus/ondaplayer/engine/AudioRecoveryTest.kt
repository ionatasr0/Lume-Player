package com.interbus.ondaplayer.engine

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.mix.MixFlacReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Memory-only PCM capture: full-scale vectors never reach an Android audio device. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AudioRecoveryTest {
    private class Capture(val chunk: Int) : ForwardingAudioSink(DefaultAudioSink.Builder(RuntimeEnvironment.getApplication()).build()) {
        val bytes = ByteArrayOutputStream()
        override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {}
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            bytes.write(ByteArray(minOf(chunk, buffer.remaining())).also { buffer.get(it) })
            return !buffer.hasRemaining()
        }
    }

    private fun configure(sink: AudioSink, encoding: Int, rate: Int = 48000) {
        sink.configure(AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setSampleRate(rate).setChannelCount(2).setPcmEncoding(encoding).build()).build())
    }

    private fun send(sink: AudioSink, bytes: ByteArray) {
        val input = ByteBuffer.wrap(bytes).asReadOnlyBuffer()
        var attempts = 0
        while (!sink.handleBuffer(input, 0, 1)) check(++attempts <= bytes.size + 1)
        assertEquals(input.limit(), input.position())
    }

    private fun render(bytes: ByteArray, encoding: Int, cfg: LabsConfig, chunk: Int = 65536): ByteArray {
        OndaSettings.init(RuntimeEnvironment.getApplication())
        OndaSettings.updateLabs { cfg }
        val capture = Capture(chunk)
        val sink = EffectsAudioSink(capture)
        configure(sink, encoding)
        send(sink, bytes)
        return capture.bytes.toByteArray()
    }

    @Test fun rendererFactoryPinsAudioTrackProvider() {
        val factory = OndaRenderersFactory(RuntimeEnvironment.getApplication())
        val wrapped = OndaRenderersFactory::class.java.getDeclaredMethod("buildAudioSink", android.content.Context::class.java,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            .invoke(factory, RuntimeEnvironment.getApplication(), true, true)
        assertTrue(wrapped is EffectsAudioSink)
        val delegate = ForwardingAudioSink::class.java.getDeclaredField("sink").apply { isAccessible = true }.get(wrapped)
        val provider = DefaultAudioSink::class.java.getDeclaredField("audioOutputProvider").apply { isAccessible = true }.get(delegate)
        assertTrue(provider is AudioTrackAudioOutputProvider)
    }

    @Test fun activeIdentityDspPreservesEveryPcm16CodeIncludingBothRails() {
        val input = ByteBuffer.allocate(65536 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (value in -32768..32767) input.putShort(value.toShort())
        // Nonzero request below the filter threshold activates the sink with unity DSP.
        val identity = LabsConfig(gains=List(10) { 0.0005f })
        assertArrayEquals(input.array(), render(input.array(), C.ENCODING_PCM_16BIT, identity, 31))
    }

    @Test fun activeIdentityDspPreservesPacked24AndRepresentable32BitSamples() {
        val cfg = LabsConfig(gains=List(10) { 0.0005f })
        val pcm24 = ByteArrayOutputStream()
        repeat(256) {
            for (v in listOf(-8388608, -8388607, -4194304, -1, 0, 1, 4194304, 8388607)) {
                pcm24.write(v and 255); pcm24.write((v shr 8) and 255); pcm24.write((v shr 16) and 255)
            }
        }
        assertArrayEquals(pcm24.toByteArray(), render(pcm24.toByteArray(), C.ENCODING_PCM_24BIT, cfg, 17))
        val pcm32 = ByteBuffer.allocate(8 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in listOf(Int.MIN_VALUE, -1073741824, -1, 0, 1, 65536, 1073741824, Int.MAX_VALUE)) pcm32.putInt(v)
        assertArrayEquals(pcm32.array(), render(pcm32.array(), C.ENCODING_PCM_32BIT, cfg))
    }

    @Test fun disabledDspIsAnExactBypassForAllSupportedPcmEncodings() {
        val bytes = ByteArray(4096) { (it * 47).toByte() }
        for (encoding in listOf(C.ENCODING_PCM_8BIT, C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)) {
            assertArrayEquals(bytes, render(bytes, encoding, LabsConfig(eqEnabled=false), 13))
        }
    }

    @Test fun eachEffectAndCombinationRemainFiniteWithoutHittingOutputClamps() {
        val input = ByteBuffer.allocate(48000 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(48000) { i -> input.putFloat((sin(i * 0.13) * 0.01).toFloat()); input.putFloat((sin(i * 0.07) * 0.008).toFloat()) }
        val dry = LabsConfig(eqEnabled=false)
        val configs = listOf(
            dry.copy(eqEnabled=true, gains=List(31) { if (it % 2 == 0) 12f else -12f }, bass=1000),
            dry.copy(reverb=ReverbSettings(enabled=true, mix=0.6f, decaySeconds=8f)),
            dry.copy(crossfeed=CrossfeedSettings(enabled=true, amount=0.6f)),
            dry.copy(eqEnabled=true, gains=List(31) { 12f }, bass=1000,
                reverb=ReverbSettings(enabled=true, mix=0.6f), crossfeed=CrossfeedSettings(enabled=true, amount=0.6f))
        )
        for (cfg in configs) {
            val whole = render(input.array(), C.ENCODING_PCM_FLOAT, cfg)
            assertArrayEquals(whole, render(input.array(), C.ENCODING_PCM_FLOAT, cfg, 127))
            val pcm = ByteBuffer.wrap(whole).order(ByteOrder.LITTLE_ENDIAN)
            var peak = 0f
            while (pcm.hasRemaining()) {
                val v = pcm.float
                assertTrue(v.isFinite()); peak = maxOf(peak, abs(v))
            }
            assertTrue("Low-level source must not rely on clipping: peak=$peak", peak in 0.00001f..0.03f)
            assertFalse(input.array().contentEquals(whole))
        }
    }

    @Test fun invalidFloatInputsCannotPoisonEffectHistory() {
        val input = ByteBuffer.allocate(4096 * 4).order(ByteOrder.LITTLE_ENDIAN)
        input.putFloat(Float.NaN).putFloat(Float.POSITIVE_INFINITY).putFloat(Float.NEGATIVE_INFINITY).putFloat(0f)
        val output = render(input.array(), C.ENCODING_PCM_FLOAT,
            LabsConfig(gains=List(10) { 6f }, reverb=ReverbSettings(enabled=true), crossfeed=CrossfeedSettings(enabled=true)))
        val pcm = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN)
        while (pcm.hasRemaining()) assertEquals(0f, pcm.float, 0f)
    }

    @Test fun rapidFormatSwitchesResetFiltersAndPendingWrites() {
        OndaSettings.init(RuntimeEnvironment.getApplication())
        OndaSettings.updateLabs { LabsConfig(gains=List(10) { 6f }, reverb=ReverbSettings(enabled=true), crossfeed=CrossfeedSettings(enabled=true)) }
        val capture = Capture(31); val sink = EffectsAudioSink(capture)
        repeat(40) { track ->
            val encoding = if (track % 2 == 0) C.ENCODING_PCM_16BIT else C.ENCODING_PCM_FLOAT
            configure(sink, encoding, if (track % 2 == 0) 44100 else 48000)
            val silence = ByteArray(4096)
            capture.bytes.reset(); send(sink, silence)
            assertArrayEquals(silence, capture.bytes.toByteArray())
            val impulse = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
            if (encoding == C.ENCODING_PCM_FLOAT) impulse.putFloat(0, 0.01f) else impulse.putShort(0, 300)
            send(sink, impulse.array())
            if (track % 2 == 0) sink.flush() else sink.handleDiscontinuity()
            capture.bytes.reset(); send(sink, silence)
            assertArrayEquals(silence, capture.bytes.toByteArray())
        }
    }

    @Test fun realFlac16At44100And24At48000RetainEveryDecodedSampleThroughBypass() {
        for ((bits, rate) in listOf(16 to 44100, 24 to 48000)) {
            val name = "recovery-$bits-$rate"
            val flac = javaClass.getResourceAsStream("/flac/$name.flac")!!.use { it.readBytes() }
            val expected = GZIPInputStream(javaClass.getResourceAsStream("/flac/$name.pcm.gz")!!).use { it.readBytes() }
            val decoded = ByteArrayOutputStream()
            assertTrue(MixFlacReader.decode(ByteArrayInputStream(flac), false, {}, { info ->
                assertEquals(bits, info.bitsPerSample); assertEquals(rate, info.sampleRate)
            }, { pcm, _ -> decoded.write(ByteArray(pcm.remaining()).also { pcm.get(it) }) }, {}))
            val encoding = if (bits == 16) C.ENCODING_PCM_16BIT else C.ENCODING_PCM_FLOAT
            val output = render(decoded.toByteArray(), encoding, LabsConfig(eqEnabled=false), 37)
            if (bits == 16) assertArrayEquals(expected, output) else {
                val actual = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN)
                val raw = ByteBuffer.wrap(expected)
                while (raw.hasRemaining()) {
                    val v = (raw.get().toInt() and 255) or ((raw.get().toInt() and 255) shl 8) or (raw.get().toInt() shl 16)
                    assertEquals(v / 8388608f, actual.float, 0f)
                }
                assertFalse(actual.hasRemaining())
            }
        }
    }
}
