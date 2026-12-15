package com.interbus.ondaplayer.engine

import android.content.ContentResolver
import android.net.Uri
import java.util.concurrent.ConcurrentHashMap

/** Dados de um WMA ou APE lidos pelo FFmpeg (o Android não sabe abrir esses formatos). */
data class WmaMeta(
    val durationMs: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val lossless: Boolean = false,
)

/** Ponte com libondawma (FFmpeg mínimo, só ASF + WMA). Ver tools/build-ffmpeg-wma.sh. */
object WmaNative {
    /** Falso em aparelhos sem a biblioteca (só há arm64): os WMA nem aparecem. */
    val available: Boolean by lazy { runCatching { System.loadLibrary("ondawma") }.isSuccess }

    external fun open(fd: Int): Long
    external fun close(handle: Long)
    /** [taxa, canais, float, duração em µs] */
    external fun info(handle: Long): LongArray
    external fun tag(handle: Long, key: String): ByteArray?
    external fun read(handle: Long, out: ByteArray, offset: Int, length: Int): Int
    external fun seek(handle: Long, frame: Long): Int

    private val metaCache = ConcurrentHashMap<String, WmaMeta>()

    fun meta(resolver: ContentResolver, uri: Uri, sizeBytes: Long): WmaMeta? {
        if (!available) return null
        val key = "$uri:$sizeBytes"
        metaCache[key]?.let { return it }
        val lossless = runCatching { resolver.openInputStream(uri)?.use(WmaCodec::isLossless) }.getOrNull() == true
        return runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { file ->
                val handle = open(file.fd)
                if (handle == 0L) return@use null
                try {
                    fun text(name: String) = tag(handle, name)?.toString(Charsets.UTF_8)?.trim()?.ifEmpty { null }
                    WmaMeta(info(handle)[3] / 1000, text("title"), text("artist") ?: text("album_artist"), text("album"), lossless)
                        .also { metaCache[key] = it }
                } finally {
                    close(handle)
                }
            }
        }.getOrNull()
    }
}
