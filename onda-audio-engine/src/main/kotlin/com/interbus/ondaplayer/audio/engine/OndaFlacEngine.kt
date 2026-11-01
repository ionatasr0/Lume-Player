package com.interbus.ondaplayer.audio.engine

import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException

/** Labs FLAC engine: read-only preflight and explicit JNI decoding. No audio output. */
internal object OndaFlacEngine {
    val DECODER_AVAILABLE: Boolean get() = OndaFlacDecoder.isAvailable
    val AUDIO_OUTPUT_AVAILABLE: Boolean get() = DECODER_AVAILABLE

    sealed class Result {
        /** Header/envelope and initial frame marker only; CRC/MD5/audio integrity remain unchecked. */
        data class Identified(val info: OndaFlacStreamInfo.Info) : Result() {
            val targetsPlannedBitDepth: Boolean get() = info.bitsPerSample == 16 || info.bitsPerSample == 24
        }
        data class Rejected(val code: String, val message: String) : Result()
    }

    /** Runs on the caller's IO thread. Owns and closes the opened stream on every outcome. */
    fun inspect(openSource: () -> InputStream): Result = try {
        openSource().use { stream ->
            val info = OndaFlacStreamInfo.read(stream)
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException("FLAC preflight cancelled")
            val first = stream.read()
            val second = stream.read()
            when {
                first < 0 || second < 0 -> Result.Rejected("MISSING_AUDIO_FRAME", "No complete initial FLAC frame marker")
                first != 0xff || (second != 0xf8 && second != 0xf9) ->
                    Result.Rejected("INVALID_FRAME_MARKER", "Invalid initial FLAC frame marker")
                else -> Result.Identified(info)
            }
        }
    } catch (e: InterruptedIOException) {
        // Cancellation belongs to the caller and must not be disguised as an invalid file.
        throw e
    } catch (e: OndaFlacStreamInfo.InvalidFlac) {
        Result.Rejected(e.reason.name, e.message ?: "Invalid native FLAC metadata")
    } catch (_: SecurityException) {
        Result.Rejected("ACCESS_DENIED", "Permission to read the source was denied")
    } catch (_: IOException) {
        Result.Rejected("SOURCE_IO_ERROR", "Unable to read the source")
    }
}

