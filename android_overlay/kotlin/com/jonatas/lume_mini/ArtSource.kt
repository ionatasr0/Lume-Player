package com.jonatas.lume_mini

import android.content.ContentResolver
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
import androidx.core.graphics.scale
import java.io.File

/**
 * A capa de uma faixa, direto da fonte: tag do arquivo, imagem da pasta ou o sistema.
 * É a mesma busca do ArtCache do Lume, sem o cache de imagens do Compose (na tela, quem guarda é o Flutter).
 * Sempre já perto do tamanho pedido. Chamar fora da thread principal.
 */
object ArtSource {
    /** Pasta → imagem escolhida ("" = nenhuma), para não listar a pasta a cada faixa. */
    private val folderPicks = LruCache<String, String>(256)

    fun decode(context: Context, trackId: Long, px: Int): Bitmap? {
        if (trackId <= 0) return null
        // A imagem que a pessoa escolheu para o álbum vale mais que a do arquivo.
        ArtPicks.ofTrack(context, trackId)?.let { photo(it, px) }?.let { return it }
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
        embedded(context, uri, px)?.let { return it }
        folderCover(context.contentResolver, uri, px)?.let { return it }
        if (Build.VERSION.SDK_INT < 29) return null
        return runCatching { context.contentResolver.loadThumbnail(uri, Size(px, px), null) }.getOrNull()
            ?.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
    }

    fun photo(path: String, px: Int): Bitmap? = runCatching { sampled(px) { BitmapFactory.decodeFile(path, it) } }.getOrNull()

    /** Só a capa gravada dentro do arquivo: serve também para o que não está na biblioteca. */
    fun embedded(context: Context, uri: Uri, px: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture?.let { bytes -> sampled(px) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) } }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun folderCover(resolver: ContentResolver, uri: Uri, px: Int): Bitmap? = runCatching {
        @Suppress("DEPRECATION")
        val path = resolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return@runCatching null
        val folder = File(path).parentFile ?: return@runCatching null
        val picked = folderPicks.get(folder.path) ?: pick(folder).also { folderPicks.put(folder.path, it) }
        if (picked.isEmpty() || File(picked).length() > 20L * 1024 * 1024) return@runCatching null
        sampled(px) { BitmapFactory.decodeFile(picked, it) }
    }.getOrNull()

    /** cover/folder/front/album; sem um desses nomes, a única imagem da pasta (menos nas pastas gerais). */
    private fun pick(folder: File): String {
        val images = folder.listFiles { f -> f.isFile && f.extension.lowercase() in setOf("jpg", "jpeg", "png") } ?: return ""
        val generic = folder.name.lowercase() in setOf("0", "download", "downloads", "music")
        return (listOf("cover", "folder", "front", "album")
            .firstNotNullOfOrNull { name -> images.find { it.nameWithoutExtension.equals(name, ignoreCase = true) } }
            ?: images.singleOrNull()?.takeUnless { generic })?.path.orEmpty()
    }

    private fun sampled(px: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        val bitmap = decode(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val side = minOf(bitmap.width, bitmap.height)
        if (side <= px * 5 / 4) return bitmap
        val k = px.toFloat() / side
        val small = bitmap.scale((bitmap.width * k).toInt().coerceAtLeast(1), (bitmap.height * k).toInt().coerceAtLeast(1))
        if (small !== bitmap) bitmap.recycle()
        return small
    }
}
