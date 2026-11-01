package com.interbus.ondaplayer.playback

import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.interbus.ondaplayer.data.albumArtUri

/** A fila inteira (com a origem: pasta, álbum…), guardada para voltar igual ao reabrir o app. */
object ResumeStore {
    private const val PREFS = "onda_resume"

    data class Saved(val items: List<MediaItem>, val index: Int, val positionMs: Long, val shuffle: Boolean, val origin: String)

    fun save(context: Context, ids: List<Long>, index: Int, positionMs: Long, shuffle: Boolean, durable: Boolean=false) {
        val editor=context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ids", ids.joinToString(","))
            .putInt("index", index.coerceIn(0, (ids.size - 1).coerceAtLeast(0)))
            .putLong("position", positionMs.coerceAtLeast(0))
            .putBoolean("shuffle", shuffle)
        if(durable) check(editor.commit()) { "Não foi possível salvar a retomada" } else editor.apply()
    }

    fun relink(context: Context, mapping: Map<Long,Long>, deleted: Set<Long>, folder: Pair<String,String>? = null) {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val old=prefs.getString("ids",null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        val selected=prefs.getInt("index",0)
        val keep=old.indices.filter { old[it] !in deleted }
        val ids=keep.map { mapping[old[it]] ?: old[it] }
        val index=keep.indexOf(selected).takeIf { it>=0 } ?: keep.indexOfFirst { it>selected }.takeIf { it>=0 } ?: ids.lastIndex.coerceAtLeast(0)
        if(folder!=null) {
            val old=prefs.getString("origin","")
            val next=when(old) { folder.first->folder.second;folder.first.substringAfterLast('/')->folder.second.substringAfterLast('/');else->old }
            check(prefs.edit().putString("origin",next).commit())
        }
        save(context,ids,index,if(selected in keep) prefs.getLong("position",0) else 0,prefs.getBoolean("shuffle",false),durable=true)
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
        val found = items.indexOfFirst { it.mediaId == wantedId }
        val index = if (found < 0) 0 else found
        val position = if (found >= 0) prefs.getLong("position", 0L) else 0L
        return Saved(items, index, position, prefs.getBoolean("shuffle", false), prefs.getString("origin", "").orEmpty())
    }

    @Suppress("DEPRECATION")
    fun queryItems(context: Context, ids: List<Long>): List<MediaItem> {
        val found = HashMap<Long, MediaItem>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
        )
        runCatching {
            ids.distinct().chunked(400).forEach { chunk ->
                val sel = "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})"
                context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, sel, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val albumId = c.getLong(4)
                        found[id] = MediaItem.Builder()
                            .setMediaId(id.toString())
                            .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(c.getString(1))
                                    .setArtist(c.getString(2)?.takeIf { it != "<unknown>" } ?: "Artista desconhecido")
                                    .setAlbumTitle(c.getString(3))
                                    .setArtworkUri(albumArtUri(albumId))
                                    .setExtras(Bundle().apply { putLong(Playback.EXTRA_ALBUM, albumId) })
                                    .build(),
                            )
                            .build()
                    }
                }
            }
        }
        return ids.mapNotNull { found[it] }
    }
}
