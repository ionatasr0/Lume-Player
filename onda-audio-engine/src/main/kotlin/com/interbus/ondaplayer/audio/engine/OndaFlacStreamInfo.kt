package com.interbus.ondaplayer.audio.engine

import java.io.InputStream
import java.io.InterruptedIOException

/** Labs-only metadata preflight; never decodes, allocates PCM, or opens an audio output. */
internal object OndaFlacStreamInfo {
    enum class Failure {
        NOT_NATIVE_FLAC, TRUNCATED_METADATA, STREAMINFO_REQUIRED, DUPLICATE_STREAMINFO,
        INVALID_STREAMINFO, FORBIDDEN_METADATA_TYPE, METADATA_LIMIT_EXCEEDED
    }

    class InvalidFlac(val reason: Failure, message: String) : IllegalArgumentException(message)

    data class Info(
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int,
        val totalSamples: Long,
        val minimumBlockSize: Int,
        val maximumBlockSize: Int,
        val minimumFrameSize: Int,
        val maximumFrameSize: Int,
        val md5Hex: String,
        /** Offset from the native fLaC marker to the first audio frame. */
        val firstFrameOffset: Long,
        val metadataBlockCount: Int
    ) {
        val hasKnownDuration: Boolean get() = totalSamples != 0L
        // Kept for callers of the original parser. Zero samples means unknown, not an empty song.
        val durationMs: Long get() = totalSamples * 1000L / sampleRate
    }

    // Product limits, not FLAC format limits. Skip large artwork without allocating its payload.
    internal const val MAX_METADATA_BYTES = 64L * 1024 * 1024
    internal const val MAX_METADATA_BLOCKS = 4096

    /** Leaves the caller-owned stream at the first frame. Validates envelopes, not tag contents. */
    fun read(stream: InputStream): Info {
        val marker = ByteArray(4)
        readFully(stream, marker)
        ensure(marker.contentEquals(byteArrayOf(0x66, 0x4c, 0x61, 0x43)),
            Failure.NOT_NATIVE_FLAC, "Expected native fLaC signature (Ogg/ID3 wrappers are unsupported)")
        val header = ByteArray(4)
        val scratch = ByteArray(4096)
        var info: Info? = null
        var consumed = 4L
        var blocks = 0
        while (true) {
            ensure(blocks < MAX_METADATA_BLOCKS, Failure.METADATA_LIMIT_EXCEEDED, "Too many metadata blocks")
            readFully(stream, header)
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7f
            val length = u24(header, 1)
            consumed += 4L + length
            ensure(consumed - 4 <= MAX_METADATA_BYTES, Failure.METADATA_LIMIT_EXCEEDED, "Metadata exceeds Labs 64 MiB limit")
            ensure(type != 127, Failure.FORBIDDEN_METADATA_TYPE, "FLAC metadata type 127 is forbidden")
            ensure(blocks != 0 || type == 0, Failure.STREAMINFO_REQUIRED, "STREAMINFO must be the first block")
            if (type == 0) {
                ensure(info == null, Failure.DUPLICATE_STREAMINFO, "Duplicate STREAMINFO")
                ensure(length == 34, Failure.INVALID_STREAMINFO, "STREAMINFO must contain exactly 34 bytes")
                val bytes = ByteArray(34)
                readFully(stream, bytes)
                info = parse(bytes)
            } else {
                var remaining = length
                while (remaining > 0) {
                    val count = minOf(scratch.size, remaining)
                    readFully(stream, scratch, count)
                    remaining -= count
                }
            }
            blocks++
            if (last) return requireNotNull(info).copy(firstFrameOffset = consumed, metadataBlockCount = blocks)
        }
    }

    private fun parse(bytes: ByteArray): Info {
        val minBlock = u16(bytes, 0)
        val maxBlock = u16(bytes, 2)
        val minFrame = u24(bytes, 4)
        val maxFrame = u24(bytes, 7)
        val packed = (10..17).fold(0L) { acc, i -> (acc shl 8) or (bytes[i].toLong() and 0xff) }
        val rate = ((packed ushr 44) and 0xfffff).toInt()
        val channels = (((packed ushr 41) and 0x7) + 1).toInt()
        val bits = (((packed ushr 36) and 0x1f) + 1).toInt()
        val samples = packed and 0xfffffffffL
        ensure(rate > 0 && minBlock >= 16 && maxBlock >= minBlock && bits in 4..32 &&
            (minFrame == 0 || maxFrame == 0 || maxFrame >= minFrame),
            Failure.INVALID_STREAMINFO, "Invalid FLAC audio STREAMINFO values")
        val hex = "0123456789abcdef"
        val md5 = buildString(32) {
            for (i in 18..33) {
                val value = bytes[i].toInt() and 0xff
                append(hex[value ushr 4]); append(hex[value and 15])
            }
        }
        return Info(rate, channels, bits, samples, minBlock, maxBlock, minFrame, maxFrame, md5, 0, 0)
    }

    private fun u16(bytes: ByteArray, offset: Int) =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    private fun u24(bytes: ByteArray, offset: Int) =
        ((bytes[offset].toInt() and 0xff) shl 16) or u16(bytes, offset + 1)

    private fun ensure(condition: Boolean, reason: Failure, message: String) {
        if (!condition) throw InvalidFlac(reason, message)
    }

    private fun readFully(stream: InputStream, target: ByteArray, length: Int = target.size) {
        var offset = 0
        while (offset < length) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException("FLAC preflight cancelled")
            val n = stream.read(target, offset, length - offset)
            ensure(n >= 0, Failure.TRUNCATED_METADATA, "Truncated FLAC metadata")
            if (n == 0) {
                val next = stream.read()
                ensure(next >= 0, Failure.TRUNCATED_METADATA, "Truncated FLAC metadata")
                target[offset++] = next.toByte()
            } else offset += n
        }
    }
}
