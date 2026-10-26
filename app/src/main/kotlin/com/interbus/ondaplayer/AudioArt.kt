package com.interbus.ondaplayer

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Onda 1.0.3 — capas na hora, sem adicionar à biblioteca.
 *
 * Pastas lista as músicas pelo índice do Android; a capa vem da miniatura que o próprio sistema
 * gera e guarda (ContentResolver.loadThumbnail, Android 10+). Sem miniatura (ou Android 9), lê a
 * imagem embutida no arquivo. Só leitura: nenhum arquivo do aparelho é alterado.
 */
internal object AudioArt {
    private const val LIST_SIZE = 192
    private const val LIBRARY_SIZE = 512
    private val VOLUME = Regex("[a-z0-9_-]{1,40}")
    private val MEDIA_ID = Regex("\\d{1,18}")

    private val cache = object : LruCache<String, ByteArray>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }
    /** Músicas sem capa: não tenta de novo a cada rolagem. */
    private val missing = ArtworkMissCache({ android.os.SystemClock.elapsedRealtime() })
    private val stripes = Array(8) { Any() }
    private val decoders = java.util.concurrent.Semaphore(2)

    @JvmStatic
    fun validVolume(volume: String?): Boolean = volume != null && VOLUME.matches(volume)

    @JvmStatic
    fun validMediaId(id: String?): Boolean = id != null && MEDIA_ID.matches(id)

    /** Rota "native-audio-thumb/<volume>/<id>.jpg": miniatura de uma música do índice do Android. */
    @JvmStatic
    fun listThumb(context: Context, volume: String, mediaId: String, revision: String?): WebResourceResponse {
        if (!validVolume(volume) || !validMediaId(mediaId)) return notFound()
        if (!NativeMusicFiles.permitted(context) || !MusicStorage.volumes(context).contains(volume)) return notFound()
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(volume)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val uri = ContentUris.withAppendedId(collection, mediaId.toLong())
        return jpeg(thumb(context, uri, LIST_SIZE, revision.orEmpty()))
    }

    /**
     * Capa de uma música da biblioteca adicionada pela leitura rápida: gera da miniatura do sistema
     * e guarda em art/<id>.jpg, como a importação completa faz. Devolve null sem capa.
     */
    @JvmStatic
    fun libraryArt(context: Context, uri: Uri, target: File): File? {
        val bytes = thumb(context, uri, LIBRARY_SIZE) ?: return null
        val started = LibraryDiagnostics.start()
        var outcome = LibraryDiagnostics.Outcome.OK
        return try {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, target.name + ".part")
            FileOutputStream(temp).use { it.write(bytes) }
            if (temp.renameTo(target)) target else { outcome = LibraryDiagnostics.Outcome.IO_ERROR; null }
        } catch (e: Exception) {
            outcome = LibraryDiagnostics.failure(e)
            null
        } finally {
            LibraryDiagnostics.finish(LibraryDiagnostics.Operation.ART_WRITE, started, outcome)
        }
    }

    @JvmStatic @JvmOverloads
    fun thumb(context: Context, uri: Uri, size: Int, revision: String = ""): ByteArray? {
        val bounded = size.coerceIn(64, 1024)
        val key = "$bounded|$uri|$revision"
        synchronized(stripes[(key.hashCode() and Int.MAX_VALUE) % stripes.size]) {
            cache.get(key)?.let { return it }
            if (missing.blocked(key)) return null
            decoders.acquireUninterruptibly()
            try {
                val bitmap = if (bounded >= 512) embedded(context, uri, bounded) ?: system(context, uri, bounded)
                    else system(context, uri, bounded) ?: embedded(context, uri, bounded)
                if (bitmap == null) { missing.record(key); return null }
                return try {
                    val out = ByteArrayOutputStream()
                    val max = maxOf(bitmap.width, bitmap.height)
                    val scaled = if (max > bounded) Bitmap.createScaledBitmap(bitmap, maxOf(1, bitmap.width * bounded / max), maxOf(1, bitmap.height * bounded / max), true) else bitmap
                    try { scaled.compress(Bitmap.CompressFormat.JPEG, 90, out) } finally { if (scaled !== bitmap) scaled.recycle() }
                    out.toByteArray().also { cache.put(key, it) }
                } finally { bitmap.recycle() }
            } catch (error: OutOfMemoryError) {
                missing.record(key)
                LibraryDiagnostics.finish(LibraryDiagnostics.Operation.ART_EMBEDDED, LibraryDiagnostics.start(), LibraryDiagnostics.Outcome.RESOURCE_LIMIT)
                return null
            } finally { decoders.release() }
        }
    }

    @JvmStatic fun open(context: Context, id: String, requested: String?, requestedRevision: String?): WebResourceResponse {
        val record = NativeMusicFiles.record(context, id)
        val source = ExternalOpen.uri(id) ?: record?.let { NativeMusicFiles.checkedUri(context, it) }
        if (source != null) {
            val revision = "${requestedRevision.orEmpty().take(200)}|${record?.optLong("fileSize")}|${record?.optLong("lastModified")}|${record?.optString("contentHash")}"
            val size = requested?.toIntOrNull()?.coerceIn(64, 1024) ?: 1024
            return jpeg(thumb(context, source, size, revision))
        }
        val legacy = MainActivity.artFile(context, id)
        if (!legacy.isFile) return notFound()
        return WebResourceResponse("image/jpeg", null, 200, "OK", mapOf("Cache-Control" to "no-store"), legacy.inputStream())
    }

    private fun system(context: Context, uri: Uri, size: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < 29) return null
        val started = LibraryDiagnostics.start()
        var outcome = LibraryDiagnostics.Outcome.OK
        return try {
            context.contentResolver.loadThumbnail(uri, Size(size, size), null).also { if (it == null) outcome = LibraryDiagnostics.Outcome.NOT_AVAILABLE }
        } catch (e: Exception) {
            outcome = LibraryDiagnostics.thumbnailFailure(e)
            null
        } finally {
            LibraryDiagnostics.finish(LibraryDiagnostics.Operation.ART_SYSTEM, started, outcome)
        }
    }

    private fun embedded(context: Context, uri: Uri, size: Int): Bitmap? {
        val started = LibraryDiagnostics.start()
        var outcome = LibraryDiagnostics.Outcome.OK
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(context, uri)
            val bytes = reader.embeddedPicture ?: run { outcome = LibraryDiagnostics.Outcome.NO_ART; return null }
            if (bytes.size > 16 * 1024 * 1024) { outcome = LibraryDiagnostics.Outcome.RESOURCE_LIMIT; return null }
            decode(bytes, size).also { if (it == null) outcome = LibraryDiagnostics.Outcome.INVALID_IMAGE }
        } catch (e: Exception) {
            outcome = LibraryDiagnostics.failure(e)
            null
        } catch (e: OutOfMemoryError) {
            outcome = LibraryDiagnostics.Outcome.RESOURCE_LIMIT
            null
        } finally {
            try { reader.release() } catch (e: Exception) { }
            LibraryDiagnostics.finish(LibraryDiagnostics.Operation.ART_EMBEDDED, started, outcome)
        }
    }

    /** Decodifica já reduzida (inSampleSize) e ajusta ao lado maior pedido. */
    internal fun decode(bytes: ByteArray, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, size) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val max = maxOf(decoded.width, decoded.height)
        if (max <= size) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, maxOf(1, decoded.width * size / max), maxOf(1, decoded.height * size / max), true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    /** Maior potência de 2 que ainda deixa o lado maior >= size. */
    @JvmStatic
    fun sampleSize(width: Int, height: Int, size: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= size) sample *= 2
        return sample
    }

    private fun jpeg(bytes: ByteArray?): WebResourceResponse {
        if (bytes == null) return notFound()
        return WebResourceResponse("image/jpeg", null, 200, "OK", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(bytes))
    }

    private fun notFound() = WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

/** Short backoff, not a permanent assertion that a file has no artwork. */
internal class ArtworkMissCache(private val now: () -> Long, capacity: Int = 2048) {
    private val entries = LruCache<String, Long>(capacity)
    fun record(key: String) { entries.put(key, now()) }
    fun blocked(key: String): Boolean {
        val at = entries.get(key) ?: return false
        if (now() - at in 0L until 5000L) return true
        entries.remove(key); return false
    }
}
