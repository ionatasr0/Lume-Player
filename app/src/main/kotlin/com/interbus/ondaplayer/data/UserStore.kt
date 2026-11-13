package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** [cover]: "onda", "noite", "clara" (capas desenhadas da Nova playlist V2) ou "capas" (mosaico das capas dos álbuns). */
data class Playlist(val id: Long, val name: String, val trackIds: List<Long>, val cover: String = PLAYLIST_COVER_ALBUMS)

const val PLAYLIST_COVER_ALBUMS = "capas"
enum class PlaylistOrderResult { Saved, Stale, Invalid, NotFound, StorageError }

data class UserData(
    val favorites: Set<Long> = emptySet(),
    val favoriteFolders: Set<String> = emptySet(),
    val pinnedFolders: Set<String> = emptySet(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val recent: List<Long> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
)

/** O que é do usuário: favoritas, pastas favoritadas, contagem de plays, recentes e playlists. */
object UserStore {
    private lateinit var prefs: SharedPreferences
    private val _data = MutableStateFlow(UserData())
    val data: StateFlow<UserData> = _data
    private var ready = false

    /** Arquivo de preferências, para o backup. */
    const val PREFS = "onda_user"

    /** Relê do disco (depois de importar um backup). */
    @Synchronized
    fun reload(context: Context) {
        ready = false
        init(context)
    }

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _data.value = read()
        ready = true
    }

    private fun read(): UserData {
        val favs = prefs.getStringSet("favorites", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        val folders = prefs.getStringSet("favorite_folders", emptySet()).orEmpty().toSet()
        val counts = HashMap<Long, Int>()
        runCatching {
            val o = JSONObject(prefs.getString("play_counts", "{}") ?: "{}")
            o.keys().forEach { k -> k.toLongOrNull()?.let { counts[it] = o.optInt(k) } }
        }
        val recent = runCatching {
            val a = JSONArray(prefs.getString("recent", "[]") ?: "[]")
            List(a.length()) { a.getLong(it) }
        }.getOrDefault(emptyList())
        val playlists = runCatching {
            val a = JSONArray(prefs.getString("playlists", "[]") ?: "[]")
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                val t = o.getJSONArray("tracks")
                Playlist(o.getLong("id"), o.getString("name"), List(t.length()) { t.getLong(it) }, o.optString("cover", PLAYLIST_COVER_ALBUMS))
            }
        }.getOrDefault(emptyList())
        return UserData(favorites=favs, favoriteFolders=folders, pinnedFolders=prefs.getStringSet("pinned_folders",emptySet()).orEmpty().toSet(), playCounts=counts, recent=recent, playlists=playlists)
    }

    @Synchronized
    private fun update(durable: Boolean=false, block: (UserData) -> UserData) {
        if (!ready) return
        val next = block(_data.value)
        _data.value = next
        val counts = JSONObject().apply { next.playCounts.forEach { (k, v) -> put(k.toString(), v) } }
        val recent = JSONArray().apply { next.recent.forEach { put(it) } }
        val playlists = JSONArray().apply {
            next.playlists.forEach { p ->
                put(JSONObject().put("id", p.id).put("name", p.name).put("cover", p.cover).put("tracks", JSONArray().apply { p.trackIds.forEach { put(it) } }))
            }
        }
        val editor=prefs.edit()
            .putStringSet("favorites", next.favorites.map { it.toString() }.toSet())
            .putStringSet("favorite_folders", next.favoriteFolders)
            .putStringSet("pinned_folders", next.pinnedFolders)
            .putString("play_counts", counts.toString())
            .putString("recent", recent.toString())
            .putString("playlists", playlists.toString())
        if(durable) check(editor.commit()) { "Não foi possível salvar as referências" } else editor.apply()
    }

    fun toggleFavorite(id: Long) = update { d ->
        d.copy(favorites = if (id in d.favorites) d.favorites - id else d.favorites + id)
    }

    fun toggleFolder(path: String) = update { d ->
        d.copy(favoriteFolders = if (path in d.favoriteFolders) d.favoriteFolders - path else d.favoriteFolders + path)
    }

    fun togglePinnedFolder(path: String) = update { d -> d.copy(pinnedFolders=if(path in d.pinnedFolders) d.pinnedFolders-path else d.pinnedFolders+path) }

    internal fun remapped(d: UserData, mapping: Map<Long,Long>, deleted: Set<Long>, folder: Pair<String,String>? = null): UserData {
        fun id(old: Long): Long? = if(old in deleted) null else mapping[old] ?: old
        fun paths(values: Set<String>) = values.map { path -> if(folder!=null && (path==folder.first || path.startsWith(folder.first+"/"))) folder.second+path.removePrefix(folder.first) else path }.toSet()
        val counts=HashMap<Long,Int>()
        d.playCounts.forEach { (key,value) -> id(key)?.let { counts[it]=(counts[it] ?: 0)+value } }
        return d.copy(favorites=d.favorites.mapNotNull(::id).toSet(),favoriteFolders=paths(d.favoriteFolders),pinnedFolders=paths(d.pinnedFolders),
            playCounts=counts,recent=d.recent.mapNotNull(::id).distinct(),playlists=d.playlists.map { it.copy(trackIds=it.trackIds.mapNotNull(::id).distinct()) })
    }
    fun relinkFiles(mapping: Map<Long,Long>, deleted: Set<Long>, folder: Pair<String,String>? = null) = update(durable=true) { remapped(it,mapping,deleted,folder) }

    fun markPlayed(id: Long) = update { d ->
        d.copy(
            playCounts = d.playCounts + (id to (d.playCounts[id] ?: 0) + 1),
            recent = (listOf(id) + d.recent.filter { it != id }).take(100),
        )
    }

    @Synchronized
    fun createPlaylist(name: String, firstTrack: Long? = null): Long {
        val id = maxOf(System.currentTimeMillis(),(_data.value.playlists.maxOfOrNull { it.id } ?: 0L)+1L)
        update { d -> d.copy(playlists = d.playlists + Playlist(id, name.trim().ifEmpty { "Nova playlist" }, listOfNotNull(firstTrack))) }
        return id
    }

    /** Nova playlist V2: já nasce com as faixas escolhidas, na ordem revisada, e com a capa. */
    @Synchronized
    fun createPlaylist(name: String, trackIds: List<Long>, cover: String): Long {
        val id = maxOf(System.currentTimeMillis(),(_data.value.playlists.maxOfOrNull { it.id } ?: 0L)+1L)
        update { d -> d.copy(playlists = d.playlists + Playlist(id, name.trim().ifEmpty { "Nova playlist" }, trackIds.distinct(), cover)) }
        return id
    }

    fun addToPlaylist(playlistId: Long, trackId: Long) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == playlistId && trackId !in it.trackIds) it.copy(trackIds = it.trackIds + trackId) else it })
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(trackIds = it.trackIds - trackId) else it })
    }

    /** Optimistic, durable save; never changes the player or overwrites concurrent track edits. Call on IO. */
    @Synchronized
    fun reorderPlaylist(playlistId: Long, expected: List<Long>, ordered: List<Long>): PlaylistOrderResult {
        if (!ready) return PlaylistOrderResult.NotFound
        val current = _data.value.playlists.firstOrNull { it.id == playlistId } ?: return PlaylistOrderResult.NotFound
        if (ordered.size != expected.size || ordered.groupingBy { it }.eachCount() != expected.groupingBy { it }.eachCount()) return PlaylistOrderResult.Invalid
        if (current.trackIds == ordered) return PlaylistOrderResult.Saved
        if (current.trackIds != expected) return PlaylistOrderResult.Stale
        val next = _data.value.copy(playlists = _data.value.playlists.map { if (it.id == playlistId) it.copy(trackIds = ordered.toList()) else it })
        val encoded = JSONArray().apply { next.playlists.forEach { p ->
            put(JSONObject().put("id",p.id).put("name",p.name).put("cover",p.cover).put("tracks",JSONArray(p.trackIds)))
        } }.toString()
        val previous = prefs.getString("playlists",null)
        if (!runCatching { prefs.edit().putString("playlists",encoded).commit() }.getOrDefault(false)) {
            val rollback=prefs.edit()
            if(previous==null) rollback.remove("playlists") else rollback.putString("playlists",previous)
            runCatching { rollback.commit() }
            return PlaylistOrderResult.StorageError
        }
        _data.value = next
        return PlaylistOrderResult.Saved
    }

    fun renamePlaylist(playlistId: Long, name: String) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(name = name.trim().ifEmpty { it.name }) else it })
    }

    fun deletePlaylist(playlistId: Long) = update { d -> d.copy(playlists = d.playlists.filterNot { it.id == playlistId }) }

    /** Ajustes › Início e histórico: apaga as músicas do aparelho tocadas recentemente e a contagem. */
    fun clearHistory() = update { d -> d.copy(playCounts = emptyMap(), recent = emptyList()) }
}
