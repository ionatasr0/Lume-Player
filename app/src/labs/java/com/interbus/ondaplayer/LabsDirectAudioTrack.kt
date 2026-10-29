package com.interbus.ondaplayer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Experimental direct PCM renderer for Labs only.
 * Independent from Media3/MediaSession; never run alongside the regular ExoPlayer.
 * First prototype accepts local content/file URIs and PCM16 decoder output.
 */
internal class LabsDirectAudioTrack(private val context: Context) : AutoCloseable {
    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    @Volatile private var pendingSeekUs = -1L
    @Volatile private var worker: Thread? = null
    @Volatile var lastError: String? = null
        private set

    @Synchronized fun start(uri: Uri) {
        stop()
        lastError = null
        pendingSeekUs = -1L
        paused.set(false)
        running.set(true)
        worker = Thread({ decode(uri) }, "onda-labs-direct-audiotrack").apply { start() }
    }

    fun pause() { paused.set(true) }
    fun resume() { paused.set(false) }
    fun seekTo(positionMs: Long) { pendingSeekUs = positionMs.coerceAtLeast(0L) * 1000L }

    @Synchronized fun stop() {
        running.set(false)
        paused.set(false)
        worker?.interrupt()
        val previous = worker
        if (previous !== Thread.currentThread()) {
            try { previous?.join(1500) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
        worker = null
    }

    private fun decode(uri: Uri) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            extractor.setDataSource(context, uri, null)
            var index = -1
            for (i in 0 until extractor.trackCount) {
                if (extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    index = i; break
                }
            }
            require(index >= 0) { "No audio stream" }
            extractor.selectTrack(index)
            val input = extractor.getTrackFormat(index)
            val mime = requireNotNull(input.getString(MediaFormat.KEY_MIME))
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(input, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (running.get() && !outputDone) {
                if (Thread.currentThread().isInterrupted) break
                val seek = pendingSeekUs
                if (seek >= 0) {
                    pendingSeekUs = -1L
                    track?.pause()
                    track?.flush()
                    extractor.seekTo(seek, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    codec.flush()
                    inputDone = false
                }
                if (paused.get()) {
                    track?.pause()
                    try { Thread.sleep(12) } catch (_: InterruptedException) { break }
                    continue
                }
                if (track?.playState == AudioTrack.PLAYSTATE_PAUSED) track.play()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(inIndex))
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when (outIndex) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = codec.outputFormat
                        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        require(channels == 1 || channels == 2) { "Unsupported channel count: $channels" }
                        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                        require(encoding == AudioFormat.ENCODING_PCM_16BIT) { "Prototype supports PCM16 only: $encoding" }
                        track?.release()
                        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                        val min = AudioTrack.getMinBufferSize(rate, mask, encoding)
                        require(min > 0) { "AudioTrack buffer unsupported" }
                        track = AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate)
                                .setChannelMask(mask).setEncoding(encoding).build())
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .setBufferSizeInBytes(min * 4).build()
                        require(track.state == AudioTrack.STATE_INITIALIZED) { "AudioTrack initialization failed" }
                        track.play()
                    }
                    in 0..Int.MAX_VALUE -> {
                        val output = codec.getOutputBuffer(outIndex)
                        if (info.size > 0 && output != null) {
                            val audio = requireNotNull(track) { "Missing output format" }
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            while (output.hasRemaining() && running.get() && pendingSeekUs < 0) {
                                if (paused.get()) break
                                val written = audio.write(output, output.remaining(), AudioTrack.WRITE_NON_BLOCKING)
                                if (written < 0) error("AudioTrack write failed: $written")
                                if (written == 0) Thread.sleep(2)
                            }
                        }
                        outputDone = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        codec.releaseOutputBuffer(outIndex, false)
                    }
                }
            }
        } catch (e: Exception) {
            if (running.get()) lastError = e.message ?: e.javaClass.simpleName
        } finally {
            running.set(false)
            try { track?.pause(); track?.flush(); track?.release() } catch (_: Exception) {}
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
            extractor.release()
        }
    }

    override fun close() = stop()
}
