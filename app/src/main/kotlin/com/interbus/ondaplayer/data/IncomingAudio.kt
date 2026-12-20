package com.interbus.ondaplayer.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap

/**
 * Áudio que chega de fora (por exemplo, "Abrir com" numa mensagem): é copiado para a biblioteca do
 * aparelho (Música/Lume Recebidas) e passa a aparecer em Todas as músicas. Depois dá para mover o
 * arquivo para outra pasta. Só vale no Android 10 ou mais novo, onde o app pode criar e mover os
 * próprios arquivos sem pedir permissão extra.
 */
object IncomingAudio {
    const val DIR = "Music/Lume Recebidas/"
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    private fun displayName(context: Context, uri: Uri, mime: String?): String {
        var name: String? = null
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0)
                }
            }
        }
        if (name.isNullOrBlank()) name = uri.lastPathSegment?.substringAfterLast('/')
        val n = (name ?: "audio").replace(Regex("[\\\\/:*?\"<>|]"), "-")
        if (n.substringAfterLast('.', "").length in 2..5) return n
        val ext = mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "mp3"
        return "$n.$ext"
    }

    /** Copia o áudio para a biblioteca. Devolve o id do MediaStore, ou nulo se não deu. */
    fun import(context: Context, uri: Uri): Long? {
        if (!supported) return null
        val resolver = context.contentResolver
        // Já é um arquivo da biblioteca? Então só toca.
        if (uri.authority == MediaStore.AUTHORITY) return runCatching { ContentUris.parseId(uri) }.getOrNull()
        val mime = resolver.getType(uri)?.takeIf { it.startsWith("audio/") || it == "application/ogg" } ?: "audio/mpeg"
        val name = displayName(context, uri, mime)
        val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        // Mesmo nome na mesma pasta: reaproveita em vez de copiar de novo.
        resolver.query(
            coll, arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.RELATIVE_PATH}=?", arrayOf(name, DIR), null,
        )?.use { c -> if (c.moveToFirst()) return c.getLong(0) }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, DIR)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val out = resolver.insert(coll, values) ?: return null
        return try {
            resolver.openInputStream(uri)?.use { input ->
                resolver.openOutputStream(out)?.use { input.copyTo(it) } ?: error("sem saída")
            } ?: error("sem entrada")
            resolver.update(out, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            ContentUris.parseId(out)
        } catch (e: Exception) {
            runCatching { resolver.delete(out, null, null) }
            null
        }
    }

    /** Move um arquivo que o Lume criou para outra pasta de armazenamento (caminho como "Music/Rock/"). */
    fun move(context: Context, id: Long, relativeDir: String): Boolean {
        if (!supported) return false
        val dir = if (relativeDir.endsWith("/")) relativeDir else "$relativeDir/"
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), id)
        return runCatching {
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.RELATIVE_PATH, dir) }, null, null) > 0
        }.getOrDefault(false)
    }
}
