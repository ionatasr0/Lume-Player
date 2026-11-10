package com.interbus.ondaplayer.playback

import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.data.albumArtUri
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.online.OnlineTrack

/**
 * A fila inteira (com a origem: pasta, álbum…), guardada para voltar igual ao reabrir o app.
 * Cada entrada é um mediaId: número do MediaStore para música local, "yt:<videoId>" para online.
 */
object ResumeStore {
    private const val PREFS = "onda_resume"

    data class Saved(val items: List<MediaItem>, val index: Int, val positionMs: Long, val shuffle: Boolean, val origin: String)

    fun save(context: Context, ids: List<Long>, index: Int, positionMs: Long, shuffle: Boolean, durable: Boolean=false) =
        saveQueue(context, ids.map { it.toString() }, index, positionMs, shuffle, durable)

    fun saveQueue(context: Context, mediaIds: List<String>, index: Int, positionMs: Long, shuffle: Boolean, durable: Boolean=false, auto: List<Int> = emptyList()) {
        val valid = mediaIds.indices.filter { mediaIds[it].toLongOrNull() != null || OnlineIds.isOnline(mediaIds[it]) }
        val ids = valid.map { mediaIds[it] }
        // Posições (na lista válida) dos itens que o Onda Flow adicionou: voltam marcados ao reabrir.
        val autoPositions = valid.withIndex().filter { it.value in auto }.map { it.index }
        val editor=context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ids", ids.joinToString(","))
            .putString("auto", autoPositions.joinToString(","))
            .putInt("index", index.coerceIn(0, (ids.size - 1).coerceAtLeast(0)))
            .putLong("position", positionMs.coerceAtLeast(0))
            .putBoolean("shuffle", shuffle)
        if(durable) check(editor.commit()) { "Não foi possível salvar a retomada" } else editor.apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("ids").remove("index").remove("position").remove("auto").apply()
    }

    private fun tokens(prefs: android.content.SharedPreferences): List<String> =
        prefs.getString("ids", null)?.split(',')?.filter { it.toLongOrNull() != null || OnlineIds.isOnline(it) }.orEmpty()

    fun relink(context: Context, mapping: Map<Long,Long>, deleted: Set<Long>, folder: Pair<String,String>? = null) {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val old=tokens(prefs)
        val selected=prefs.getInt("index",0)
        val keep=old.indices.filter { old[it].toLongOrNull() !in deleted }
        val ids=keep.map { i -> old[i].toLongOrNull()?.let { (mapping[it] ?: it).toString() } ?: old[i] }
        val oldAuto=prefs.getString("auto",null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty().toSet()
        val auto=keep.withIndex().filter { it.value in oldAuto }.map { it.index }
        val index=keep.indexOf(selected).takeIf { it>=0 } ?: keep.indexOfFirst { it>selected }.takeIf { it>=0 } ?: ids.lastIndex.coerceAtLeast(0)
        if(folder!=null) {
            val old=prefs.getString("origin","")
            val next=when(old) { folder.first->folder.second;folder.first.substringAfterLast('/')->folder.second.substringAfterLast('/');else->old }
            check(prefs.edit().putString("origin",next).commit())
        }
        saveQueue(context,ids,index,if(selected in keep) prefs.getLong("position",0) else 0,prefs.getBoolean("shuffle",false),durable=true,auto=auto)
    }

    fun saveOrigin(context: Context, origin: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("origin", origin).apply()
    }

    fun origin(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("origin", "").orEmpty()

    /** Lê do disco e monta os itens pelo MediaStore. Chamar fora da thread principal. */
    fun load(context: Context): Saved? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = tokens(prefs)
        if (ids.isEmpty()) return null
        val local = queryItems(context, ids.mapNotNull { it.toLongOrNull() }).associateBy { it.mediaId }
        OnlineStore.init(context)
        val online = OnlineStore.data.value
        val auto = prefs.getString("auto", null)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty().toSet()
        val items = ids.indices.mapNotNull { i ->
            val token = ids[i]
            val item = local[token] ?: OnlineIds.videoId(token)?.let { id ->
                (online.track(id) ?: OnlineTrack(id, "Música online", "")).toMediaItem()
            }
            item?.let { com.interbus.ondaplayer.flow.FlowQueueTag.tagged(it, auto = i in auto) }
        }
        if (items.isEmpty()) return null
        val wantedId = ids.getOrNull(prefs.getInt("index", 0))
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
