package com.interbus.ondaplayer.audio.engine

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicBoolean

/** Streaming, synchronous FLAC -> signed little-endian integer PCM. Call on an IO worker. */
internal object OndaFlacDecoder {
    data class Format(val sampleRate: Int, val channels: Int, val bitsPerSample: Int) {
        val bytesPerFrame: Int get() = channels * (bitsPerSample / 8)
    }

    /** Each block owns its byte array. Frames are interleaved in FLAC channel order, with no padding. */
    data class PcmBlock(val format: Format, val firstSample: Long, val frameCount: Int, val data: ByteArray)

    class Cancellation {
        private val cancelled = AtomicBoolean(false)
        fun cancel() { cancelled.set(true) }
        val isCancelled: Boolean get() = cancelled.get() || Thread.currentThread().isInterrupted
    }

    sealed class Result {
        data class Completed(val format: Format, val framesDecoded: Long, val md5Verified: Boolean) : Result()
        data class Cancelled(val framesDecoded: Long) : Result()
        data class Failed(val code: String, val message: String) : Result()
    }

    val isAvailable: Boolean get() = OndaFlacNativeBridge.loadFailure == null
    val version: String? get() = if (isAvailable) OndaFlacNativeBridge.version() else null

    /**
     * Opens a fresh source for preflight and another for decoding, closing both. No whole-song buffer.
     * Return false from onPcm to cancel. Consumer exceptions propagate after native/IO cleanup.
     * Blocks are provisional until Completed: a later CRC/MD5 failure can invalidate earlier output.
     */
    fun decode(
        openSource: () -> InputStream,
        cancellation: Cancellation = Cancellation(),
        onPcm: (PcmBlock) -> Boolean
    ): Result {
        if (cancellation.isCancelled) return Result.Cancelled(0)
        fun openChecked(): InputStream = object : FilterInputStream(openSource()) {
            private fun checkCancellation() {
                if (cancellation.isCancelled) throw InterruptedIOException("FLAC decoding cancelled")
            }
            override fun read(): Int { checkCancellation(); return super.read() }
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                checkCancellation(); return super.read(bytes, offset, length)
            }
        }
        val preflight = try { OndaFlacEngine.inspect(::openChecked) }
        catch (_: InterruptedIOException) { return Result.Cancelled(0) }
        if (preflight is OndaFlacEngine.Result.Rejected) return Result.Failed(preflight.code, preflight.message)
        val info = (preflight as OndaFlacEngine.Result.Identified).info
        if (info.bitsPerSample != 16 && info.bitsPerSample != 24) {
            return Result.Failed("UNSUPPORTED_BIT_DEPTH", "This decoder stage supports integer PCM16/PCM24 only")
        }
        if (cancellation.isCancelled) return Result.Cancelled(0)
        if (!isAvailable) return Result.Failed("NATIVE_UNAVAILABLE", "The libFLAC JNI library could not be loaded")
        var format: Format? = null
        var frames = 0L
        var detail = "libFLAC decoding failed"
        var consumerFailure: Throwable? = null
        val callbacks = object : OndaFlacNativeCallbacks {
            override fun isCancelled(): Boolean = cancellation.isCancelled
            override fun onFormat(rate: Int, channels: Int, bits: Int, total: Long, md5: String): Boolean {
                if (rate != info.sampleRate || channels != info.channels || bits != info.bitsPerSample ||
                    total != info.totalSamples || md5 != info.md5Hex) return false
                format = Format(rate, channels, bits)
                return true
            }
            override fun onPcm(bytes: ByteArray, frameCount: Int): Boolean {
                if (cancellation.isCancelled) return false
                val current = checkNotNull(format) { "PCM arrived before STREAMINFO" }
                check(frameCount > 0 && bytes.size == frameCount * current.bytesPerFrame) { "Invalid native PCM block" }
                val block = PcmBlock(current, frames, frameCount, bytes)
                frames += frameCount
                return try { onPcm(block) } catch (failure: Throwable) { consumerFailure = failure; throw failure }
            }
            override fun onError(message: String) { detail = message }
        }
        val status = try {
            openChecked().use { OndaFlacNativeBridge.decode(it, callbacks) }
        } catch (failure: Throwable) {
            if (consumerFailure === failure) throw failure
            return when (failure) {
                is InterruptedIOException -> Result.Cancelled(frames)
                is SecurityException -> Result.Failed("ACCESS_DENIED", "Permission to read the source was denied")
                is IOException -> Result.Failed("SOURCE_IO_ERROR", "Unable to read the source")
                else -> throw failure
            }
        }
        return when (status) {
            0, 1 -> Result.Completed(checkNotNull(format), frames, status == 0)
            2 -> Result.Cancelled(frames)
            else -> Result.Failed(when (status) {
                4 -> "UNSUPPORTED_FORMAT"
                5 -> "NATIVE_ALLOCATION_FAILED"
                6 -> "SAMPLE_COUNT_MISMATCH"
                7 -> "MD5_MISMATCH"
                8 -> "SOURCE_CHANGED"
                else -> "INVALID_FLAC"
            }, detail)
        }
    }
}

/** Names/signatures are consumed by JNI and retained by the native module's consumer R8 rules. */
internal interface OndaFlacNativeCallbacks {
    fun isCancelled(): Boolean
    fun onFormat(rate: Int, channels: Int, bits: Int, total: Long, md5: String): Boolean
    fun onPcm(bytes: ByteArray, frameCount: Int): Boolean
    fun onError(message: String)
}

internal object OndaFlacNativeBridge {
    val loadFailure: UnsatisfiedLinkError? by lazy {
        try { System.loadLibrary("onda_flac_jni"); null }
        catch (failure: UnsatisfiedLinkError) { failure }
    }
    external fun version(): String
    external fun decode(stream: InputStream, callbacks: OndaFlacNativeCallbacks): Int
}
