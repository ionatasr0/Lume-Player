package com.interbus.ondaplayer

import java.io.IOException
import java.io.InputStream

/** Small, read-only signature probe. A filename or provider MIME is not a codec. */
internal object AudioFileProbe {

  class Result(
    @JvmField val format: String,
    @JvmField val mime: String,
    @JvmField val sampleRate: Int,
    @JvmField val channels: Int,
    @JvmField val bitDepth: Int,
    @JvmField val duration: Double,
  )

  @Throws(IOException::class)
  private fun read(input: InputStream, bytes: ByteArray): Boolean {
    var at = 0
    while (at < bytes.size) {
      val n = input.read(bytes, at, bytes.size - at)
      if (n < 0) return false
      if (n == 0) {
        val b = input.read()
        if (b < 0) return false
        bytes[at++] = b.toByte()
      } else {
        at += n
      }
    }
    return true
  }

  @Throws(IOException::class)
  private fun skip(input: InputStream, remaining: Long): Boolean {
    var left = remaining
    while (left > 0) {
      val n = input.skip(left)
      if (n > 0) left -= n
      else if (input.read() < 0) return false
      else left--
    }
    return true
  }

  @JvmStatic
  @Throws(IOException::class)
  fun inspect(input: InputStream): Result? {
    val prefix = ByteArray(4)
    if (!read(input, prefix)) return null

    // Some FLAC files have an ID3v2 prefix. Skip that tag, not the audio itself.
    if (prefix[0] == 'I'.code.toByte() &&
      prefix[1] == 'D'.code.toByte() &&
      prefix[2] == '3'.code.toByte()
    ) {
      val rest = ByteArray(6)
      if (!read(input, rest)) return null
      if ((prefix[3] != 2.toByte() && prefix[3] != 3.toByte() && prefix[3] != 4.toByte()) ||
        (rest[2].toInt() and 128) != 0 ||
        (rest[3].toInt() and 128) != 0 ||
        (rest[4].toInt() and 128) != 0 ||
        (rest[5].toInt() and 128) != 0
      ) {
        return null
      }
      val size = (rest[2].toLong() shl 21) or
        (rest[3].toLong() shl 14) or
        (rest[4].toLong() shl 7) or
        rest[5].toLong()
      // Bounded even if a malformed tag advertises hundreds of megabytes.
      val footer = if (prefix[3] == 4.toByte() && (rest[1].toInt() and 16) != 0) 10L else 0L
      if (size > 16L * 1024 * 1024 || !skip(input, size + footer) || !read(input, prefix)) {
        return null
      }
    }

    if (prefix[0] == 'f'.code.toByte() &&
      prefix[1] == 'L'.code.toByte() &&
      prefix[2] == 'a'.code.toByte() &&
      prefix[3] == 'C'.code.toByte()
    ) {
      val header = ByteArray(4)
      val info = ByteArray(34)
      if (!read(input, header) ||
        (header[0].toInt() and 127) != 0 ||
        (header[1].toInt() and 255) != 0 ||
        (header[2].toInt() and 255) != 0 ||
        (header[3].toInt() and 255) != 34 ||
        !read(input, info)
      ) {
        return null
      }
      val rate = ((info[10].toInt() and 255) shl 12) or
        ((info[11].toInt() and 255) shl 4) or
        ((info[12].toInt() and 240) shr 4)
      val channels = ((info[12].toInt() and 14) shr 1) + 1
      val depth = (((info[12].toInt() and 1) shl 4) or ((info[13].toInt() and 240) shr 4)) + 1
      val samples = ((info[13].toLong() and 15) shl 32) or
        ((info[14].toLong() and 255) shl 24) or
        ((info[15].toLong() and 255) shl 16) or
        ((info[16].toLong() and 255) shl 8) or
        (info[17].toLong() and 255)
      if (rate <= 0 || depth < 4 || depth > 32) return null
      return Result("FLAC", "audio/flac", rate, channels, depth, samples / rate.toDouble())
    }

    val a = prefix[0].toInt() and 255
    val b = prefix[1].toInt() and 255
    val c = prefix[2].toInt() and 255
    if (a == 255 &&
      (b and 224) == 224 &&
      (b and 24) != 8 &&
      (b and 6) == 2 &&
      (c and 240) != 0 &&
      (c and 240) != 240 &&
      (c and 12) != 12
    ) {
      return Result("MP3", "audio/mpeg", 0, 0, 0, 0.0)
    }

    if (prefix[0] == 'O'.code.toByte() &&
      prefix[1] == 'g'.code.toByte() &&
      prefix[2] == 'g'.code.toByte() &&
      prefix[3] == 'S'.code.toByte()
    ) {
      // The Ogg container may contain FLAC, Opus or Vorbis: leave its codec to metadata.
      return null
    }

    return null
  }
}
