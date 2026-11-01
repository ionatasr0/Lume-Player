package com.interbus.ondaplayer.audio.engine

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import java.io.ByteArrayInputStream

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class OndaFlacDecodeException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

/** Media3 owns bounded queues, worker thread, flush generations and partial output-buffer lifetime. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class OndaFlacMediaDecoder private constructor(
    private val backend: OndaFlacFrameBackend,
    inputSize: Int
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, OndaFlacDecodeException>(arrayOfNulls(8), arrayOfNulls(8)) {
    val info = backend.info
    val outputEncoding: Int = if (info.bitsPerSample == 24) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
    private val frameBytes = info.channels * if (info.bitsPerSample == 24) 4 else 2
    private var pendingFirstSample = false

    init {
        try { setInitialInputBufferSize(inputSize) }
        catch (error: Throwable) { super.release(); backend.close(); throw error }
    }

    override fun getName(): String = "onda-libFLAC-1.5.0"
    override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)
    override fun createOutputBuffer() = SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }
    override fun createUnexpectedDecodeException(error: Throwable) = OndaFlacDecodeException("FLAC decoding failed", error)

    override fun decode(input: DecoderInputBuffer, output: SimpleDecoderOutputBuffer, reset: Boolean): OndaFlacDecodeException? {
        return try {
            if (reset) pendingFirstSample = false
            if (output.isFirstSample) pendingFirstSample = true
            val data = requireNotNull(input.data)
            require(data.remaining() in 1..MAX_ENCODED_FRAME_BYTES) { "FLAC frame exceeds decoder limit" }
            val pcm = output.init(input.timeUs, info.maximumBlockSize * frameBytes)
            val decoded = backend.decode(data, pcm)
            require(decoded.bytes > 0 && decoded.bytes % frameBytes == 0)
            val frames = decoded.bytes / frameBytes
            // SimpleDecoder's default skips a whole frame whose timestamp precedes a seek.
            // Preserve the suffix that actually belongs after the target, with no copy or 16-bit intermediate.
            val streamOffsetUs = input.timeUs - decoded.firstSample * 1_000_000L / info.sampleRate
            fun timestamp(sample: Int): Long = streamOffsetUs + (decoded.firstSample + sample) * 1_000_000L / info.sampleRate
            var low = 0
            var high = frames
            while (low < high) {
                val mid = (low + high) ushr 1
                if (isAtLeastOutputStartTimeUs(timestamp(mid))) high = mid else low = mid + 1
            }
            output.shouldBeSkipped = low == frames
            pcm.position(low * frameBytes)
            output.timeUs = timestamp(low)
            if (!output.shouldBeSkipped && pendingFirstSample) {
                output.addFlag(C.BUFFER_FLAG_FIRST_SAMPLE)
                pendingFirstSample = false
            }
            null
        } catch (error: Exception) { OndaFlacDecodeException("Invalid FLAC frame", error) }
    }

    override fun release() {
        // SimpleDecoder joins its worker first; backend's monitor also protects interrupted join/release.
        try { super.release() } finally { backend.close() }
    }

    companion object {
        const val MAX_ENCODED_FRAME_BYTES = 4 * 1024 * 1024
        fun header(format: Format): ByteArray {
            require(format.initializationData.size == 1) { "FLAC STREAMINFO is required" }
            val header = format.initializationData[0]
            require(header.size == 42) { "Unsupported FLAC initialization" }
            val info = OndaFlacStreamInfo.read(ByteArrayInputStream(header))
            require(info.bitsPerSample == 16 || info.bitsPerSample == 24) { "Only FLAC16/24 supported" }
            require(format.sampleRate == info.sampleRate && format.channelCount == info.channels) { "Inconsistent FLAC format" }
            return header
        }
        fun create(format: Format, factory: (ByteArray) -> OndaFlacFrameBackend = { OndaFlacFrameDecoder(it) }): OndaFlacMediaDecoder {
            val header = header(format)
            val info = OndaFlacStreamInfo.read(ByteArrayInputStream(header))
            val size = if (format.maxInputSize > 0) format.maxInputSize else if (info.maximumFrameSize > 0) info.maximumFrameSize else 65536
            require(size <= MAX_ENCODED_FRAME_BYTES) { "FLAC input allocation exceeds limit" }
            val backend = factory(header)
            return try { OndaFlacMediaDecoder(backend, size) }
            catch (error: Throwable) { backend.close(); throw error }
        }
    }
}
