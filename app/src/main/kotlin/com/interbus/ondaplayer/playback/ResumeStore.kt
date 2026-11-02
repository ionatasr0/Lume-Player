package com.interbus.ondaplayer.playback

import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.interbus.ondaplayer.data.albumArtUri
import org.json.JSONArray

/** A fila inteira (com a origem: pasta, álbum…), guardada para voltar igual ao reabrir o app. */
object ResumeStore {
    private const val PREFS = "onda_resume"

    data class Saved(val items: List<MediaItem>, val index: Int, val positionMs: Long, val shuffle: Boolean, val origin: String, val shuffleKeys:List<String> = emptyList())

    fun save(context: Context, ids: List<Long>, index: Int, positionMs: Long, shuffle: Boolean, keys:List<String> = emptyList(),shuffleKeys:List<String> = emptyList()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ids", ids.joinToString(","))
            .putInt("index", index.coerceIn(0, (ids.size - 1).coerceAtLeast(0)))
            .putLong("position", positionMs.coerceAtLeast(0))
            .putBoolean("shuffle", shuffle)
            .putString("keys",JSONArray(keys).toString())
            .putString("shuffle_keys",JSONArray(shuffleKeys).toString())
            .apply()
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
        val found=queryItems(context,ids).associateBy{it.mediaId}
        fun strings(name:String):List<String> = runCatching{val a=JSONArray(prefs.getString(name,"[]"));List(a.length()){a.getString(it)}}.getOrDefault(emptyList())
        val keys=strings("keys")
        val surviving=ids.mapIndexedNotNull { original,id -> found[id.toString()]?.let{original to it} }
        if(surviving.isEmpty())return null
        val items=QueueIdentity.ensure(surviving.map{(original,item)->keys.getOrNull(original)?.takeIf{it.isNotBlank()}?.let{QueueIdentity.withKey(item,it)} ?: item})
        val requested=prefs.getInt("index",0)
        val match=surviving.indexOfFirst{it.first==requested}
        val index=match.coerceAtLeast(0)
        val position=if(match>=0)prefs.getLong("position",0L)else 0L
        val itemKeys=items.mapNotNull{QueueIdentity.key(it)}.toSet()
        val shuffleKeys=strings("shuffle_keys").filter{it in itemKeys}
        return Saved(items,index,position,prefs.getBoolean("shuffle",false),prefs.getString("origin","").orEmpty(),shuffleKeys)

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
