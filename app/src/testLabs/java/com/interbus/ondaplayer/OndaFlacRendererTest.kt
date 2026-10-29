package com.interbus.ondaplayer

import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Actual Media3 decoder/renderer scheduling, with a deterministic native backend and AudioSink. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class OndaFlacRendererTest {
    private fun format(bits: Int = 16, samples: Long = 32) = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_FLAC).setSampleRate(1000).setChannelCount(1)
        .setPcmEncoding(if (bits == 24) C.ENCODING_PCM_24BIT else C.ENCODING_PCM_16BIT)
        .setInitializationData(listOf(FlacFixture.flac(bits, 1000, 1, samples).apply {
            this[8] = 0; this[9] = 16; this[10] = 0; this[11] = 16
        })).build()

    private class Backend(header: ByteArray, private val base: Int = 0) : OndaFlacFrameBackend {
        override val info = OndaFlacStreamInfo.read(ByteArrayInputStream(header))
        override fun decode(input: ByteBuffer, output: ByteBuffer): OndaFlacFrameDecoder.Decoded {
            val first = (input.get().toInt() and 255) * 16
            output.order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until 16) {
                if (info.bitsPerSample == 24) output.putFloat((base + first + i).toFloat() / 8388608f)
                else output.putShort((base + first + i).toShort())
            }
            output.flip()
            return OndaFlacFrameDecoder.Decoded(output.remaining(), first.toLong())
        }
        override fun close() {}
    }

    private class Stream(private val fmt: Format, private val ids: List<Int> = listOf(0, 1)) : SampleStream {
        private var formatSent = false
        private var at = 0
        override fun getFlags() = 0
        override fun isReady() = true
        override fun maybeThrowError() {}
        override fun skipData(positionUs: Long) = 0
        override fun readData(holder: FormatHolder, buffer: DecoderInputBuffer, readFlags: Int): Int {
            if (!formatSent || readFlags and 2 != 0) {
                holder.format = fmt; formatSent = true; return C.RESULT_FORMAT_READ
            }
            buffer.clear()
            if (at == ids.size) { buffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM); return C.RESULT_BUFFER_READ }
            val id = ids[at++]
            buffer.timeUs = id * 16_000L
            buffer.addFlag(C.BUFFER_FLAG_KEY_FRAME)
            buffer.ensureSpaceForWrite(1); buffer.data!!.put(id.toByte())
            return C.RESULT_BUFFER_READ
        }
    }

    private class Sink {
        val bytes = ByteArrayOutputStream()
        var maxWrite = Int.MAX_VALUE
        var blocked = false
        var flushes = 0
        var pauses = 0
        var plays = 0
        var tracks = 0
        var configs = 0
        var key: String? = null
        var params = PlaybackParameters.DEFAULT
        var format: Format? = null
        var listener: AudioSink.Listener? = null
        val api: AudioSink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
            when (method.name) {
                "getFormatSupport" -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                "supportsFormat" -> true
                "setListener" -> { listener = args[0] as AudioSink.Listener; null }
                "configure" -> {
                    val current = (args[0] as AudioSink.AudioSinkConfig).format
                    format = current; configs++
                    val value = "${current.sampleRate}/${current.channelCount}/${current.pcmEncoding}"
                    if (key != value) { key = value; tracks++ }
                    null
                }
                "handleBuffer" -> {
                    val buffer = args[0] as ByteBuffer
                    if (!blocked) {
                        val size = minOf(maxWrite, buffer.remaining())
                        val data = ByteArray(size); buffer.get(data); bytes.write(data)
                    }
                    !buffer.hasRemaining()
                }
                "flush" -> { flushes++; bytes.reset(); null }
                "pause" -> { pauses++; null }
                "play" -> { plays++; null }
                "getPlaybackParameters" -> params
                "setPlaybackParameters" -> { params = args[0] as PlaybackParameters; null }
                "getAudioAttributes" -> AudioAttributes.DEFAULT
                "getCurrentPositionUs", "getAudioTrackBufferSizeUs" -> 0L
                "isEnded" -> !blocked
                "hasPendingData", "getSkipSilenceEnabled" -> false
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    else -> null
                }
            }
        } as AudioSink
    }

    private fun renderer(sink: Sink, base: Int = 0) = OndaFlacAudioRenderer(null, null,
        OndaFlacAudioSink(sink.api, OndaFlacRendererStats()), OndaFlacRendererStats(), { true }) { fmt ->
        OndaFlacMediaDecoder.create(fmt) { Backend(it, base) }
    }.also { it.init(0, PlayerId.UNSET, Clock.DEFAULT) }

    private fun enable(renderer: OndaFlacAudioRenderer, fmt: Format, stream: Stream) {
        renderer.enable(RendererConfiguration.DEFAULT, arrayOf(fmt), stream, 0, false, true, 0, 0, MediaSource.MediaPeriodId("first"))
        renderer.start()
    }
    private fun pump(renderer: OndaFlacAudioRenderer, done: () -> Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!done() && System.nanoTime() < deadline) {
            renderer.render(0, 0)
            Thread.sleep(1)
        }
        assertTrue("Renderer did not reach expected state", done())
    }
    private fun close(renderer: OndaFlacAudioRenderer) {
        if (renderer.state == Renderer.STATE_STARTED) renderer.stop()
        if (renderer.state == Renderer.STATE_ENABLED) renderer.disable()
        renderer.reset(); renderer.release()
    }
    private fun samples(sink: Sink): List<Int> {
        val data = ByteBuffer.wrap(sink.bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        return List(data.remaining() / 2) { data.short.toInt() }
    }

    @Test fun pauseResumeRetainsPartiallyWrittenBufferWithoutFlushingOrDroppingSamples() {
        val sink = Sink().apply { maxWrite = 6 }
        val renderer = renderer(sink)
        try {
            enable(renderer, format(), Stream(format()))
            pump(renderer) { sink.bytes.size() >= 6 }
            val before = sink.flushes
            val bytes = sink.bytes.toByteArray()
            renderer.stop()
            assertEquals(before, sink.flushes)
            assertArrayEquals(bytes, sink.bytes.toByteArray())
            renderer.start(); renderer.setCurrentStreamFinal()
            pump(renderer) { renderer.isEnded }
            assertEquals((0..31).toList(), samples(sink))
        } finally { close(renderer) }
    }

    @Test fun seekInsideFramePreservesItsRemainingSamplesAndBackwardSeekClearsOldPcm() {
        val sink = Sink()
        val renderer = renderer(sink)
        try {
            val fmt = format()
            enable(renderer, fmt, Stream(fmt))
            renderer.resetPosition(5_000, true); renderer.setCurrentStreamFinal()
            pump(renderer) { renderer.isEnded }
            assertEquals((5..31).toList(), samples(sink))
            renderer.resetPosition(20_000, true)
            renderer.replaceStream(arrayOf(fmt), Stream(fmt), 0, 0, MediaSource.MediaPeriodId("forward"))
            renderer.setCurrentStreamFinal()
            pump(renderer) { renderer.isEnded }
            assertEquals((20..31).toList(), samples(sink))
            renderer.resetPosition(0, true)
            renderer.replaceStream(arrayOf(fmt), Stream(fmt), 0, 0, MediaSource.MediaPeriodId("back"))
            renderer.setCurrentStreamFinal()
            pump(renderer) { renderer.isEnded }
            assertEquals((0..31).toList(), samples(sink))
        } finally { close(renderer) }
    }

    @Test fun compatibleTrackTransitionDoesNotFlushAndKeepsOneSinkConfiguration() {
        val sink = Sink()
        val renderer = renderer(sink)
        try {
            val first = format(samples = 32)
            enable(renderer, first, Stream(first))
            pump(renderer) { renderer.hasReadStreamToEnd() && sink.bytes.size() == 64 }
            val before = sink.flushes
            val second = format(samples = 48) // different STREAMINFO forces decoder reinit, same PCM format
            renderer.replaceStream(arrayOf(second), Stream(second, listOf(0, 1, 2)), 32_000, 32_000, MediaSource.MediaPeriodId("second"))
            renderer.setCurrentStreamFinal()
            pump(renderer) { renderer.isEnded }
            assertEquals(before, sink.flushes)
            assertEquals(1, sink.tracks)
            assertEquals((0..31).toList() + (0..47).toList(), samples(sink))
        } finally { close(renderer) }
    }

    @Test fun pcm24IsDeclaredFloatAndUnknownDepthIsRejected() {
        val sink = Sink()
        val renderer = renderer(sink)
        try {
            val unsupported = format(24).buildUpon().setInitializationData(listOf(FlacFixture.flac(32, 1000, 1, 32))).build()
            assertEquals(C.FORMAT_UNSUPPORTED_SUBTYPE, RendererCapabilities.getFormatSupport(renderer.supportsFormat(unsupported)))
            val fmt = format(24)
            assertEquals(C.FORMAT_HANDLED, RendererCapabilities.getFormatSupport(renderer.supportsFormat(fmt)))
            enable(renderer, fmt, Stream(fmt)); renderer.setCurrentStreamFinal()
            pump(renderer) { renderer.isEnded }
            assertEquals(C.ENCODING_PCM_FLOAT, sink.format!!.pcmEncoding)
            val pcm = ByteBuffer.wrap(sink.bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0..31) assertEquals(i.toFloat() / 8388608f, pcm.float, 0f)
        } finally { close(renderer) }
    }

    @Test fun bufferPolicyRespectsHardwareFramesSpeedAndLowAllocation() {
        assertEquals(61_440, OndaFlacBufferPolicy.size(2048, 8, 48000, 2.0))
        assertEquals(100_008, OndaFlacBufferPolicy.size(50_003, 8, 48000, 2.0))
        assertTrue(OndaFlacBufferPolicy.size(1, 6, 44100, 1.0) % 6 == 0)
    }

    private fun nopListener(onTrack: (AudioSink.AudioTrackConfig) -> Unit = {}) = object : AudioSink.Listener {
        override fun onAudioTrackInitialized(config: AudioSink.AudioTrackConfig) { onTrack(config) }
        override fun onPositionDiscontinuity() {}
        override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {}
        override fun onSkipSilenceEnabledChanged(enabled: Boolean) {}
    }

    @Test fun realMedia3AudioTrackSinkKeepsFloatPrecisionAndReusesTrackAcrossCompatibleFormats() {
        val stats = OndaFlacRendererStats()
        val sink = OndaFlacAudioSink.create(RuntimeEnvironment.getApplication(), stats)
        sink.setClock(Clock.DEFAULT)
        sink.setPlayerId(PlayerId.UNSET)
        sink.setListener(nopListener { config ->
            assertEquals(C.ENCODING_PCM_FLOAT, config.encoding)
            assertEquals(48000, config.sampleRate)
        })
        val pcm = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(48000)
            .setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_FLOAT).build()
        fun write(at: Long) {
            val data = ByteBuffer.allocateDirect(480 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
            repeat(480 * 2) { data.putFloat((it - 480).toFloat() / 8388608f) }; data.flip()
            val deadline = System.nanoTime() + 3_000_000_000L
            while (data.hasRemaining() && System.nanoTime() < deadline) sink.handleBuffer(data, at, 1)
            assertFalse("AudioTrack did not accept PCM", data.hasRemaining())
        }
        try {
            assertEquals(AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY, sink.getFormatSupport(pcm))
            sink.configure(AudioSink.AudioSinkConfig.Builder(pcm).build())
            sink.play(); write(0)
            assertEquals(1L, stats.initializedTracks.get())
            val flushes = stats.flushes.get()
            sink.pause(); sink.play()
            assertEquals(flushes, stats.flushes.get())
            sink.configure(AudioSink.AudioSinkConfig.Builder(pcm.buildUpon().setId("next-song").build()).build())
            write(10_000)
            assertEquals("Compatible tracks must share AudioTrack", 1L, stats.initializedTracks.get())
        } finally { sink.reset(); sink.release() }
    }

    @Test fun underrunCountersAndPrecisionGuardAreObservable() {
        val sink = Sink()
        val stats = OndaFlacRendererStats()
        val wrapped = OndaFlacAudioSink(sink.api, stats)
        wrapped.setListener(nopListener())
        sink.listener!!.onUnderrun(100, 20, 50)
        assertEquals(1L, stats.underruns.get())
        try {
            wrapped.configure(AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setSampleRate(48000).setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_24BIT).build()).build())
            fail("Unexpected PCM conversion must be refused")
        } catch (_: IllegalArgumentException) { }
    }
}
