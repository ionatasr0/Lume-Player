package com.interbus.ondaplayer.engine

import android.content.ContentResolver
import android.net.Uri
import android.system.Os

data class WmaMeta(
    val durationMs: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val lossless: Boolean = false,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitsPerSample: Int = 0,
)

/** Somente cabeçalhos e tags. A indexação não abre um decodificador. */
object WmaNative {
    fun meta(resolver: ContentResolver, uri: Uri, sizeBytes: Long): WmaMeta? = runCatching {
        resolver.openFileDescriptor(uri, "r")?.use { file ->
            val size = file.statSize.takeIf { it > 0 } ?: sizeBytes
            AudioHeaders.read(size) { offset, length ->
                val bytes = ByteArray(length)
                var pos = 0
                while (pos < length) {
                    val n = Os.pread(file.fileDescriptor, bytes, pos, length-pos, offset+pos)
                    if (n <= 0) break
                    pos += n
                }
                if (pos == length) bytes else bytes.copyOf(pos)
            }
        }
    }.getOrNull()
}
