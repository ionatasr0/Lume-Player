package com.interbus.ondaplayer

import java.io.InputStream

/**
 * Labs-only FLAC preflight. Reads STREAMINFO without decoding audio.
 * The native libFLAC decoder will consume the same validated source in a later step.
 */
internal object OndaFlacStreamInfo {
    data class Info(
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int,
        val totalSamples: Long,
        val minimumBlockSize: Int,
        val maximumBlockSize: Int
    ) {
        val durationMs: Long
            get() = if (sampleRate == 0) 0 else totalSamples / sampleRate * 1000L +
                (totalSamples % sampleRate) * 1000L / sampleRate
    }

    fun read(stream: InputStream): Info {
        val marker = ByteArray(4)
        readFully(stream, marker)
        require(marker.contentEquals(byteArrayOf(0x66, 0x4c, 0x61, 0x43))) { "Not a native FLAC stream" }
        var last = false
        while (!last) {
            val header = ByteArray(4)
            readFully(stream, header)
            last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7f
            val length = (header[1].toInt() and 0xff shl 16) or
                (header[2].toInt() and 0xff shl 8) or (header[3].toInt() and 0xff)
            require(length <= 16 * 1024 * 1024) { "Invalid FLAC metadata length" }
            if (type == 0) {
                require(length == 34) { "Invalid STREAMINFO length" }
                val bytes = ByteArray(34)
                readFully(stream, bytes)
                val minBlock = u16(bytes, 0)
                val maxBlock = u16(bytes, 2)
                val packed = (10..17).fold(0L) { acc, i -> (acc shl 8) or (bytes[i].toLong() and 0xff) }
                val rate = ((packed ushr 44) and 0xfffff).toInt()
                val channels = (((packed ushr 41) and 0x7) + 1).toInt()
                val bits = (((packed ushr 36) and 0x1f) + 1).toInt()
                val samples = packed and 0xfffffffffL
                require(rate in 1..655350 && minBlock > 0 && maxBlock >= minBlock) { "Invalid FLAC STREAMINFO" }
                return Info(rate, channels, bits, samples, minBlock, maxBlock)
            }
            skipFully(stream, length)
        }
        error("FLAC STREAMINFO not found")
    }

    private fun u16(bytes: ByteArray, offset: Int) =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    private fun readFully(stream: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val n = stream.read(target, offset, target.size - offset)
            require(n > 0) { "Truncated FLAC metadata" }
            offset += n
        }
    }

    private fun skipFully(stream: InputStream, length: Int) {
        var remaining = length
        val buffer = ByteArray(4096)
        while (remaining > 0) {
            val n = stream.read(buffer, 0, minOf(buffer.size, remaining))
            require(n > 0) { "Truncated FLAC metadata" }
            remaining -= n
        }
    }
}
