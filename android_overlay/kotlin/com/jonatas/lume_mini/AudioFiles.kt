package com.jonatas.lume_mini

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/**
 * Guardar, copiar e mudar arquivos de música de pasta, sempre pelo MediaStore. Mudar de pasta não
 * troca o número da faixa: playlists, favoritas e contagens continuam valendo.
 */
object AudioFiles {
    /** Onde entra o que chega de outros apps: a mesma pasta do Lume. */
    private const val RECEIVED = "Music/Lume Recebidas"

    /** O Android só aceita música dentro destas pastas. */
    private val allowed = setOf("music", "podcasts", "audiobooks", "recordings", "ringtones", "alarms", "notifications")

    fun accepts(relative: String) = relative.substringBefore('/').lowercase() in allowed

    class Place(val name: String, val mime: String?, val relative: String, val volume: String, val file: File) {
        /** A raiz do armazenamento onde o arquivo mora (memória interna ou cartão). */
        val root: String get() = file.parent.orEmpty().removeSuffix(relative).trimEnd('/')
    }

    @Suppress("DEPRECATION")
    fun place(context: Context, id: Long): Place? {
        if (Build.VERSION.SDK_INT < 29) return null
        val columns = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.DATA,
        )
        return context.contentResolver.query(uri(id), columns, null, null, null)?.use { c ->
            if (!c.moveToFirst()) null
            else Place(c.getString(0), c.getString(1), c.getString(2).orEmpty().trim('/'), c.getString(3), File(c.getString(4)))
        }
    }

    fun uri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

    /** O que explicar para a pessoa, já em palavras. */
    class Refused(message: String) : Exception(message)

    private fun checkFree(place: Place, to: String) {
        if (!accepts(to)) throw Refused("O Android não deixa guardar música nessa pasta.")
        if (File("${place.root}/$to", place.name).exists()) throw Refused("Já existe um arquivo com esse nome em ${to.substringAfterLast('/')}.")
    }

    /** Lança SecurityException se o Android ainda precisa perguntar para a pessoa. */
    fun move(context: Context, id: Long, to: String) {
        val place = place(context, id) ?: throw Refused("Não achei mais esse arquivo.")
        checkFree(place, to)
        val changed = context.contentResolver.update(uri(id), ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, "$to/") }, null, null)
        if (changed <= 0) throw Refused("O Android não moveu o arquivo.")
    }

    fun copy(context: Context, id: Long, to: String): Long {
        val place = place(context, id) ?: throw Refused("Não achei mais esse arquivo.")
        checkFree(place, to)
        return write(context, uri(id), place.name, place.mime, to, place.volume)
    }

    /** Guarda na biblioteca um arquivo que veio de outro app. Android 10 ou mais novo. */
    fun import(context: Context, from: Uri, name: String, mime: String?): Long {
        if (Build.VERSION.SDK_INT < 29) throw Refused("Guardar arquivos de outros apps precisa do Android 10 ou mais novo.")
        return write(context, from, name, mime, RECEIVED, MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }

    private fun write(context: Context, from: Uri, name: String, mime: String?, to: String, volume: String): Long {
        val resolver = context.contentResolver
        val ext = name.substringAfterLast('.', "").lowercase()
        // O tipo vem da extensão: se não combinasse, o Android trocaria o nome do arquivo.
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.takeIf { it.startsWith("audio/") }
            ?: mime?.takeIf { it.startsWith("audio/") && it != "audio/*" } ?: "audio/x-${ext.ifEmpty { "music" }}"
        val target = resolver.insert(
            MediaStore.Audio.Media.getContentUri(volume),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$to/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        ) ?: throw Refused("O Android não deixou criar o arquivo.")
        try {
            resolver.openInputStream(from)!!.use { input -> resolver.openOutputStream(target)!!.use { input.copyTo(it, 256 * 1024) } }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(target, null, null) }
            throw Refused("Não consegui copiar o arquivo. Veja se sobra espaço no celular.")
        }
        return ContentUris.parseId(target)
    }
}
