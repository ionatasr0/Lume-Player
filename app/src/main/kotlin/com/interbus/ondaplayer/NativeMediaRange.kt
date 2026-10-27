package com.interbus.ondaplayer

internal object NativeMediaRange {
  /**
   * Parses a Range header (`bytes=start-end` or `bytes=-suffix`) into
   * `[first, last]` inclusive offsets, or `null` when the header is absent /
   * [length] is invalid. Returns `longArrayOf(-1, -1)` for a malformed range.
   */
  @JvmStatic
  fun parse(header: String?, length: Long): LongArray? {
    if (header == null || length < 0) return null
    if (!header.matches(Regex("bytes=\\d*-\\d*"))) return longArrayOf(-1, -1)
    return try {
      val parts = header.substring(6).split("-", limit = 0)
      val first: Long
      val last: Long
      if (parts[0].isEmpty()) {
        val count = parts[1].toLong()
        if (count <= 0) return longArrayOf(-1, -1)
        first = maxOf(0L, length - count)
        last = length - 1
      } else {
        first = parts[0].toLong()
        last = if (parts[1].isEmpty()) length - 1 else minOf(parts[1].toLong(), length - 1)
      }
      if (first >= 0 && first < length && last >= first) longArrayOf(first, last)
      else longArrayOf(-1, -1)
    } catch (_: NumberFormatException) {
      longArrayOf(-1, -1)
    }
  }
}
