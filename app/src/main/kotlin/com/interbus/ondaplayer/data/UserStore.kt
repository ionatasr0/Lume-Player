package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val id: Long, val name: String, val trackIds: List<Long>)

data class UserData(
    val favorites: Set<Long> = emptySet(),
    val favoriteFolders: Set<String> = emptySet(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val recent: List<Long> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val favoritePlaylists: Set<Long> = emptySet(),
    /** Álbuns favoritos das Estantes, na ordem escolhida pelo usuário. */
    val favoriteAlbums: List<Long> = emptyList(),
    /** Artistas favoritos (pelo nome), na ordem escolhida. */
    val favoriteArtists: List<String> = emptyList(),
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
        // Uma gravação ainda na fila não pode passar por cima do que acabou de ser importado.
        pending.set(null)
        flush()
        ready = false
        init(context)
    }

    /** Espera a última gravação chegar às preferências (backup). Não chamar na thread principal. */
    fun flush() {
        runCatching { writer.submit {}.get(2, java.util.concurrent.TimeUnit.SECONDS) }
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
                Playlist(o.getLong("id"), o.getString("name"), List(t.length()) { t.getLong(it) })
            }
        }.getOrDefault(emptyList())
        val favLists = prefs.getStringSet("favorite_playlists", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        val albums = runCatching {
            val a = JSONArray(prefs.getString("favorite_albums", "[]") ?: "[]")
            List(a.length()) { a.getLong(it) }
        }.getOrDefault(emptyList())
        val artists = runCatching {
            val a = JSONArray(prefs.getString("favorite_artists", "[]") ?: "[]")
            List(a.length()) { a.getString(it) }
        }.getOrDefault(emptyList())
        return UserData(favs, folders, counts, recent, playlists, favLists, albums, artists)
    }

    /** Grava num fio próprio: montar o JSON das contagens a cada música não trava a tela. */
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "onda-user-store").apply { isDaemon = true } }
    private val pending = java.util.concurrent.atomic.AtomicReference<UserData?>(null)

    @Synchronized
    private fun update(block: (UserData) -> UserData) {
        if (!ready) return
        val next = block(_data.value)
        if (next == _data.value) return
        _data.value = next
        // Vários toques seguidos viram uma gravação só, sempre com o estado mais novo.
        if (pending.getAndSet(next) == null) writer.execute { pending.getAndSet(null)?.let(::persist) }
    }

    private fun persist(next: UserData) {
        val counts = JSONObject().apply { next.playCounts.forEach { (k, v) -> put(k.toString(), v) } }
        val recent = JSONArray().apply { next.recent.forEach { put(it) } }
        val playlists = JSONArray().apply {
            next.playlists.forEach { p ->
                put(JSONObject().put("id", p.id).put("name", p.name).put("tracks", JSONArray().apply { p.trackIds.forEach { put(it) } }))
            }
        }
        prefs.edit()
            .putStringSet("favorites", next.favorites.map { it.toString() }.toSet())
            .putStringSet("favorite_folders", next.favoriteFolders)
            .putString("play_counts", counts.toString())
            .putString("recent", recent.toString())
            .putString("playlists", playlists.toString())
            .putStringSet("favorite_playlists", next.favoritePlaylists.map { it.toString() }.toSet())
            .putString("favorite_albums", JSONArray().apply { next.favoriteAlbums.forEach { put(it) } }.toString())
            .putString("favorite_artists", JSONArray().apply { next.favoriteArtists.forEach { put(it) } }.toString())
            .apply()
    }

    fun toggleFavorite(id: Long) = update { d ->
        d.copy(favorites = if (id in d.favorites) d.favorites - id else d.favorites + id)
    }

    fun toggleFolder(path: String) = update { d ->
        d.copy(favoriteFolders = if (path in d.favoriteFolders) d.favoriteFolders - path else d.favoriteFolders + path)
    }

    fun toggleFavoritePlaylist(id: Long) = update { d ->
        d.copy(favoritePlaylists = if (id in d.favoritePlaylists) d.favoritePlaylists - id else d.favoritePlaylists + id)
    }

    fun toggleFavoriteAlbum(id: Long) = update { d ->
        d.copy(favoriteAlbums = if (id in d.favoriteAlbums) d.favoriteAlbums - id else d.favoriteAlbums + id)
    }

    fun toggleFavoriteArtist(name: String) = update { d ->
        d.copy(favoriteArtists = if (name in d.favoriteArtists) d.favoriteArtists - name else d.favoriteArtists + name)
    }

    fun moveFavoriteArtist(name: String, step: Int) = update { d ->
        val from = d.favoriteArtists.indexOf(name)
        val to = from + step
        if (from < 0 || to !in d.favoriteArtists.indices) d
        else d.copy(favoriteArtists = d.favoriteArtists.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Move um álbum favorito uma posição para a esquerda (-1) ou direita (+1). */
    fun moveFavoriteAlbum(id: Long, step: Int) = update { d ->
        val from = d.favoriteAlbums.indexOf(id)
        val to = from + step
        if (from < 0 || to !in d.favoriteAlbums.indices) d
        else d.copy(favoriteAlbums = d.favoriteAlbums.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun markPlayed(id: Long) = update { d ->
        d.copy(
            playCounts = d.playCounts + (id to (d.playCounts[id] ?: 0) + 1),
            recent = (listOf(id) + d.recent.filter { it != id }).take(100),
        )
    }

    fun createPlaylist(name: String, firstTrack: Long? = null): Long {
        val id = System.currentTimeMillis()
        update { d -> d.copy(playlists = d.playlists + Playlist(id, name.trim().ifEmpty { "Nova playlist" }, listOfNotNull(firstTrack))) }
        return id
    }

    /** Salva nome e músicas (na ordem) de uma playlist; [id] nulo cria uma nova. Devolve o id. */
    fun savePlaylist(id: Long?, name: String, tracks: List<Long>): Long {
        val pid = id ?: System.currentTimeMillis()
        update { d ->
            val clean = name.trim().ifEmpty { d.playlists.firstOrNull { it.id == pid }?.name ?: "Nova playlist" }
            if (d.playlists.any { it.id == pid }) d.copy(playlists = d.playlists.map { if (it.id == pid) it.copy(name = clean, trackIds = tracks.distinct()) else it })
            else d.copy(playlists = d.playlists + Playlist(pid, clean, tracks.distinct()))
        }
        return pid
    }

    fun addToPlaylist(playlistId: Long, trackId: Long) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == playlistId && trackId !in it.trackIds) it.copy(trackIds = it.trackIds + trackId) else it })
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(trackIds = it.trackIds - trackId) else it })
    }

    fun renamePlaylist(playlistId: Long, name: String) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(name = name.trim().ifEmpty { it.name }) else it })
    }

    /** Ajustes › Rede e privacidade: apaga o que alimenta o "Tocadas recentemente" e as mais tocadas. */
    fun clearHistory() = update { d -> d.copy(playCounts = emptyMap(), recent = emptyList()) }

    fun deletePlaylist(playlistId: Long) = update { d ->
        d.copy(playlists = d.playlists.filterNot { it.id == playlistId }, favoritePlaylists = d.favoritePlaylists - playlistId)
    }
}
