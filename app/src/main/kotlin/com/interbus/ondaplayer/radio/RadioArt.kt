package com.interbus.ondaplayer.radio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Capas das emissoras (o logo do diretório). Ficam numa memória pequena e em disco (cache do app),
 * já reduzidas para 256 px, para a lista rolar leve no aparelho fraco. Logo que não abre (SVG,
 * endereço quebrado) fica marcado e a tela mostra a capa desenhada com as iniciais.
 */
object RadioArt {
    private val memory = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val broken = HashSet<String>()
    /** Poucas ao mesmo tempo: rolar rápido não abre 40 conexões. */
    private val gate = Semaphore(4)
    private const val SIZE = 256

    fun cached(url: String): Bitmap? = if (url.isBlank()) null else memory.get(url)

    fun isBroken(url: String): Boolean = url.isBlank() || synchronized(broken) { url in broken }

    suspend fun load(context: Context, url: String): Bitmap? {
        if (isBroken(url)) return null
        memory.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                memory.get(url)?.let { return@withPermit it }
                val file = File(File(context.cacheDir, "radio-art").apply { mkdirs() }, hash(url))
                val bitmap = (if (file.exists()) decode(file.readBytes()) else null) ?: download(url)?.let { bytes ->
                    decode(bytes)?.also { bmp ->
                        runCatching { file.outputStream().use { bmp.compress(Bitmap.CompressFormat.WEBP, 85, it) } }
                    }
                }
                if (bitmap == null) synchronized(broken) { broken += url } else memory.put(url, bitmap)
                bitmap
            }
        }
    }

    private fun download(url: String): ByteArray? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 6_000
            c.readTimeout = 8_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "LumeFM/1.0")
            if (c.responseCode !in 200..299) return@runCatching null
            if ((c.contentLengthLong) > 3_000_000L) return@runCatching null
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (out.size() < 3_000_000) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    private fun decode(bytes: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SIZE && bounds.outHeight / (sample * 2) >= SIZE) sample *= 2
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
        val scale = SIZE.toFloat() / maxOf(raw.width, raw.height)
        if (scale >= 1f) raw else Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
            .also { if (it !== raw) raw.recycle() }
    }.getOrNull()

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
