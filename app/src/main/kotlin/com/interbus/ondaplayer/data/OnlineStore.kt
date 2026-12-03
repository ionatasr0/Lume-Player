package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import com.interbus.ondaplayer.online.OnlineTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Onde o usuário parou numa música online (para "Continuar ouvindo"). */
data class OnlineResume(val videoId: String, val positionMs: Long, val at: Long)

/** Álbum, playlist ou artista do catálogo que o usuário abriu (para voltar a eles na Home). */
data class OnlineCollection(val id: String, val kind: String, val title: String, val subtitle: String, val artUrl: String?, val at: Long)

/** Playlist do Onda (guardada no aparelho), com músicas online. Funciona sem conta. */
data class OndaPlaylist(val id: String, val name: String, val videoIds: List<String>, val createdAt: Long)

/** Um artista que o usuário ouve online: nome, quanto ouviu e a capa de uma música dele. */
data class OnlineArtistStat(val name: String, val plays: Int, val favorites: Int, val artUrl: String?)

data class OnlineData(
    /** Metadados das músicas online que o usuário tocou, favoritou ou guardou — para render sem rede. */
    val tracks: Map<String, OnlineTrack> = emptyMap(),
    val favorites: List<String> = emptyList(),
    val recent: List<String> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val resume: OnlineResume? = null,
    val collections: List<OnlineCollection> = emptyList(),
    val playlists: List<OndaPlaylist> = emptyList(),
) {
    fun playlist(id: String): OndaPlaylist? = playlists.firstOrNull { it.id == id }
    fun playlistTracks(id: String): List<OnlineTrack> = playlist(id)?.videoIds.orEmpty().mapNotNull(tracks::get)

    fun track(videoId: String): OnlineTrack? = tracks[videoId]
    fun isFavorite(videoId: String): Boolean = videoId in favorites
    val favoriteTracks: List<OnlineTrack> get() = favorites.mapNotNull(tracks::get)
    val recentTracks: List<OnlineTrack> get() = recent.mapNotNull(tracks::get)

    /**
     * Artistas mais ouvidos e favoritados, agrupados pelo nome principal (sem "- Topic" e
     * convidados). Só com o que o usuário tocou ou favoritou: nada inventado.
     */
    fun topArtists(limit: Int = 12): List<OnlineArtistStat> {
        data class Acc(var name: String, var plays: Int = 0, var favs: Int = 0, var art: String? = null, var best: Int = -1)
        val byKey = LinkedHashMap<String, Acc>()
        fun touch(t: OnlineTrack, plays: Int, fav: Boolean) {
            val name = t.artist.removeSuffix(" - Topic").split(",", " & ").first().trim()
            if (name.isBlank()) return
            val key = name.lowercase()
            val acc = byKey.getOrPut(key) { Acc(name) }
            acc.plays += plays
            if (fav) acc.favs++
            if (plays > acc.best) { acc.best = plays; acc.art = t.artUrl }
        }
        playCounts.forEach { (id, n) -> tracks[id]?.let { touch(it, n, false) } }
        favorites.forEach { id -> tracks[id]?.let { touch(it, 0, true) } }
        return byKey.values
            .filter { it.plays + it.favs > 0 }
            .sortedWith(compareByDescending<Acc> { it.plays + 3 * it.favs }.thenBy { it.name })
            .take(limit)
            .map { OnlineArtistStat(it.name, it.plays, it.favs, it.art) }
    }
}

/**
 * O que é do usuário no Onda Online: favoritas, histórico e a música em que parou.
 * Separado do [UserStore] para os ids online (texto) nunca se misturarem com os locais (número).
 */
object OnlineStore {
    private lateinit var prefs: SharedPreferences
    private val _data = MutableStateFlow(OnlineData())
    val data: StateFlow<OnlineData> = _data
    private var ready = false
    private var owner: Context? = null
    private const val MAX_TRACKS = 600
    private const val MAX_RECENT = 100
    private const val MAX_COLLECTIONS = 24

    /** Relê do disco (depois de importar um backup). */
    @Synchronized
    fun reload(context: Context) {
        ready = false
        init(context)
    }

    @Synchronized
    fun init(context: Context) {
        val app = context.applicationContext
        // Mesmo Application: nada a fazer. (Nos testes, cada um tem o seu.)
        if (ready && owner === app) return
        owner = app
        prefs = app.getSharedPreferences("onda_online", Context.MODE_PRIVATE)
        _data.value = read()
        ready = true
    }

    private fun read(): OnlineData = runCatching {
        val tracks = LinkedHashMap<String, OnlineTrack>()
        val a = JSONArray(prefs.getString("tracks", "[]") ?: "[]")
        for (i in 0 until a.length()) decodeTrack(a.getJSONObject(i))?.let { tracks[it.videoId] = it }
        val counts = HashMap<String, Int>()
        val c = JSONObject(prefs.getString("play_counts", "{}") ?: "{}")
        c.keys().forEach { k -> counts[k] = c.optInt(k) }
        val resume = prefs.getString("resume", null)?.let {
            val o = JSONObject(it)
            OnlineResume(o.getString("id"), o.optLong("position"), o.optLong("at"))
        }
        val cols = JSONArray(prefs.getString("collections", "[]") ?: "[]")
        val collections = List(cols.length()) { i ->
            val o = cols.getJSONObject(i)
            OnlineCollection(o.getString("id"), o.getString("kind"), o.optString("title"), o.optString("subtitle"),
                o.optString("art").takeIf { it.isNotBlank() }, o.optLong("at"))
        }
        val pls = JSONArray(prefs.getString("playlists", "[]") ?: "[]")
        val playlists = List(pls.length()) { i ->
            val o = pls.getJSONObject(i)
            OndaPlaylist(o.getString("id"), o.optString("name"), strings(o.optJSONArray("items")?.toString()), o.optLong("at"))
        }
        OnlineData(
            playlists = playlists,
            tracks = tracks,
            favorites = strings(prefs.getString("favorites", "[]")),
            recent = strings(prefs.getString("recent", "[]")),
            playCounts = counts,
            resume = resume,
            collections = collections,
        )
    }.getOrDefault(OnlineData())

    private fun strings(raw: String?): List<String> {
        val a = JSONArray(raw ?: "[]")
        return List(a.length()) { a.getString(it) }
    }

    private fun decodeTrack(o: JSONObject): OnlineTrack? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        return OnlineTrack(
            videoId = id,
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            durationMs = o.optLong("duration"),
            thumbnailUrl = o.optString("art").takeIf { it.isNotBlank() },
        )
    }

    private fun encodeTrack(t: OnlineTrack) = JSONObject()
        .put("id", t.videoId).put("title", t.title).put("artist", t.artist).put("album", t.album)
        .put("duration", t.durationMs).put("art", t.thumbnailUrl ?: "")

    @Synchronized
    private fun update(block: (OnlineData) -> OnlineData) {
        if (!ready) return
        val previous = _data.value
        val next = block(previous).trimmed()
        if (next == previous) return
        _data.value = next
        val edit = prefs.edit()
        if (next.tracks != previous.tracks) {
            val tracks = JSONArray().apply { next.tracks.values.forEach { put(encodeTrack(it)) } }
            edit.putString("tracks", tracks.toString())
        }
        if (next.favorites != previous.favorites) edit.putString("favorites", JSONArray(next.favorites).toString())
        if (next.recent != previous.recent) edit.putString("recent", JSONArray(next.recent).toString())
        if (next.playCounts != previous.playCounts) {
            val counts = JSONObject().apply { next.playCounts.forEach { (k, v) -> put(k, v) } }
            edit.putString("play_counts", counts.toString())
        }
        if (next.playlists != previous.playlists) {
            val playlists = JSONArray().apply {
                next.playlists.forEach { p -> put(JSONObject().put("id", p.id).put("name", p.name).put("items", JSONArray(p.videoIds)).put("at", p.createdAt)) }
            }
            edit.putString("playlists", playlists.toString())
        }
        if (next.collections != previous.collections) {
            val collections = JSONArray().apply {
                next.collections.forEach { c ->
                    put(JSONObject().put("id", c.id).put("kind", c.kind).put("title", c.title).put("subtitle", c.subtitle).put("art", c.artUrl ?: "").put("at", c.at))
                }
            }
            edit.putString("collections", collections.toString())
        }
        if (next.resume != previous.resume) {
            val resume = next.resume?.let {
                JSONObject().put("id", it.videoId).put("position", it.positionMs).put("at", it.at).toString()
            }
            edit.putString("resume", resume)
        }
        edit.apply()
    }

    /** Guarda só o que ainda interessa: favoritas, recentes e as mais tocadas. */
    private fun OnlineData.trimmed(): OnlineData {
        if (tracks.size <= MAX_TRACKS) return this
        val keep = LinkedHashSet<String>()
        keep += favorites
        keep += recent
        playlists.forEach { keep += it.videoIds }
        resume?.let { keep += it.videoId }
        playCounts.entries.sortedByDescending { it.value }.forEach { if (keep.size < MAX_TRACKS) keep += it.key }
        return copy(tracks = tracks.filterKeys { it in keep }, playCounts = playCounts.filterKeys { it in keep })
    }

    /** Lembra os metadados de músicas que entraram na fila ou apareceram em listas do usuário. */
    fun remember(tracks: List<OnlineTrack>) {
        if (tracks.isEmpty()) return
        update { d ->
            val merged = LinkedHashMap(d.tracks)
            tracks.forEach { t ->
                val old = merged[t.videoId]
                merged[t.videoId] = if (old == null) t else t.copy(
                    title = t.title.ifBlank { old.title },
                    artist = t.artist.ifBlank { old.artist },
                    album = t.album.ifBlank { old.album },
                    durationMs = if (t.durationMs > 0) t.durationMs else old.durationMs,
                    thumbnailUrl = t.thumbnailUrl ?: old.thumbnailUrl,
                )
            }
            d.copy(tracks = merged)
        }
    }

    fun toggleFavorite(track: OnlineTrack) = update { d ->
        val favs = if (track.videoId in d.favorites) d.favorites - track.videoId else listOf(track.videoId) + d.favorites
        d.copy(tracks = d.tracks + (track.videoId to (d.tracks[track.videoId] ?: track)), favorites = favs)
    }

    fun markPlayed(videoId: String) = update { d ->
        d.copy(
            playCounts = d.playCounts + (videoId to (d.playCounts[videoId] ?: 0) + 1),
            recent = (listOf(videoId) + d.recent.filter { it != videoId }).take(MAX_RECENT),
        )
    }

    fun saveResume(videoId: String, positionMs: Long) = update { d ->
        d.copy(resume = OnlineResume(videoId, positionMs.coerceAtLeast(0L), System.currentTimeMillis()))
    }

    fun clearHistory() = update { it.copy(recent = emptyList(), resume = null, collections = emptyList()) }

    // ── Playlists do Onda (no aparelho) ──

    fun createPlaylist(name: String, now: Long = System.currentTimeMillis()): String {
        val id = "onda:" + java.util.UUID.randomUUID().toString()
        update { d -> d.copy(playlists = listOf(OndaPlaylist(id, name.trim().ifBlank { "Nova playlist" }, emptyList(), now)) + d.playlists) }
        return id
    }

    /** Adiciona ao fim; uma música não se repete na mesma playlist. */
    fun addToPlaylist(id: String, track: OnlineTrack) = update { d ->
        d.copy(
            tracks = d.tracks + (track.videoId to (d.tracks[track.videoId] ?: track)),
            playlists = d.playlists.map { p -> if (p.id != id || track.videoId in p.videoIds) p else p.copy(videoIds = p.videoIds + track.videoId) },
        )
    }

    fun removeFromPlaylist(id: String, videoId: String) = update { d ->
        d.copy(playlists = d.playlists.map { p -> if (p.id == id) p.copy(videoIds = p.videoIds - videoId) else p })
    }

    fun renamePlaylist(id: String, name: String) = update { d ->
        d.copy(playlists = d.playlists.map { p -> if (p.id == id && name.isNotBlank()) p.copy(name = name.trim()) else p })
    }

    fun deletePlaylist(id: String) = update { d -> d.copy(playlists = d.playlists.filter { it.id != id }) }

    /** O usuário abriu um álbum, playlist ou artista: vai para o topo de "Álbuns e playlists". */
    fun rememberCollection(c: OnlineCollection) = update { d ->
        d.copy(collections = (listOf(c) + d.collections.filter { it.id != c.id }).take(MAX_COLLECTIONS))
    }
}
