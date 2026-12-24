package com.interbus.ondaplayer.playback

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore

/** A fila inteira (com a origem: pasta, álbum…), guardada para voltar igual ao reabrir o app. */
object ResumeStore {
    private const val PREFS = "onda_resume"

    data class Saved(val items: List<OndaPlayer.Item>, val index: Int, val positionMs: Long, val shuffle: Boolean, val origin: String)

    fun save(context: Context, ids: List<Long>, index: Int, positionMs: Long, shuffle: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ids", ids.joinToString(","))
            .putInt("index", index.coerceIn(0, (ids.size - 1).coerceAtLeast(0)))
            .putLong("position", positionMs.coerceAtLeast(0))
            .putBoolean("shuffle", shuffle)
            .apply()
    }

    /** Põe uma música no fim da fila guardada. */
    fun append(context: Context, id: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getString("ids", null).orEmpty()
        prefs.edit().putString("ids", if (ids.isEmpty()) "$id" else "$ids,$id").apply()
    }

    fun saveOrigin(context: Context, origin: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("origin", origin).apply()
    }

    fun origin(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("origin", "").orEmpty()

    /** Lê do disco e monta os itens pelo MediaStore. Chamar fora da thread principal. */
    fun load(context: Context): Saved? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = prefs.getString("ids", null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return null
        val items = queryItems(context, ids)
        if (items.isEmpty()) return null
        val wantedId = ids.getOrNull(prefs.getInt("index", 0))?.toString()
        val found = items.indexOfFirst { it.id.toString() == wantedId }
        val index = if (found < 0) 0 else found
        val position = if (found >= 0) prefs.getLong("position", 0L) else 0L
        return Saved(items, index, position, prefs.getBoolean("shuffle", false), prefs.getString("origin", "").orEmpty())
    }

    @Suppress("DEPRECATION")
    fun queryItems(context: Context, ids: List<Long>): List<OndaPlayer.Item> {
        val found = HashMap<Long, OndaPlayer.Item>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
        )
        runCatching {
            ids.distinct().chunked(400).forEach { chunk ->
                val sel = "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})"
                context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, sel, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        found[id] = OndaPlayer.Item(
                            key = "",
                            id = id,
                            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                            title = c.getString(1).orEmpty(),
                            artist = c.getString(2)?.takeIf { it != "<unknown>" } ?: "Artista desconhecido",
                            album = c.getString(3).orEmpty(),
                            albumId = c.getLong(4),
                            durationMs = c.getLong(5),
                        )
                    }
                }
            }
        }
        // A mesma música pode estar mais de uma vez na fila: cada ocorrência ganha a sua chave.
        return ids.mapNotNull { id -> found[id]?.let { OndaPlayer.Item(OndaPlayer.newKey(), it.id, it.uri, it.title, it.artist, it.album, it.albumId, it.durationMs) } }
    }
}
