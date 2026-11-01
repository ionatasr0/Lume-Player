package com.interbus.ondaplayer.audio.engine

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Frame adapter for the Media3 scheduler; integer PCM16 or exactly representable PCM24 as float32. */
internal interface OndaFlacFrameBackend : AutoCloseable {
    val info: OndaFlacStreamInfo.Info
    fun decode(input: ByteBuffer, output: ByteBuffer): OndaFlacFrameDecoder.Decoded
}

internal class OndaFlacFrameDecoder(header: ByteArray) : OndaFlacFrameBackend {
    private val initialization = header.copyOf()
    override val info = OndaFlacStreamInfo.read(ByteArrayInputStream(initialization))
    val bytesPerFrame: Int = info.channels * if (info.bitsPerSample == 24) 4 else 2
    private var handle = 0L

    init {
        require(initialization.size == 42) { "Expected native STREAMINFO header" }
        require(info.bitsPerSample == 16 || info.bitsPerSample == 24) { "Only PCM16/24 is supported" }
        check(OndaFlacDecoder.isAvailable) { "libFLAC JNI unavailable" }
        handle = OndaFlacFrameNative.create(initialization)
        check(handle != 0L) { "Unable to create native frame decoder" }
    }

    data class Decoded(val bytes: Int, val firstSample: Long)

    /** Owns the native handle under one monitor, including release; no cross-thread use-after-free. */
    @Synchronized override fun decode(input: ByteBuffer, output: ByteBuffer): Decoded {
        check(handle != 0L) { "Frame decoder closed" }
        require(input.isDirect && output.isDirect) { "Direct buffers required" }
        require(output.position() == 0) { "PCM output must start at zero" }
        require(!output.isReadOnly) { "Read-only PCM output" }
        val written = OndaFlacFrameNative.decode(handle, input, input.position(), input.remaining(), output, output.remaining())
        output.order(ByteOrder.LITTLE_ENDIAN)
        output.limit(written)
        output.position(0)
        return Decoded(written, OndaFlacFrameNative.sampleIndex(handle))
    }

    @Synchronized override fun close() {
        if (handle != 0L) { OndaFlacFrameNative.release(handle); handle = 0L }
    }
}

internal object OndaFlacFrameNative {
    external fun create(header: ByteArray): Long
    external fun decode(handle: Long, input: ByteBuffer, offset: Int, length: Int, output: ByteBuffer, capacity: Int): Int
    external fun sampleIndex(handle: Long): Long
    external fun release(handle: Long)
}
