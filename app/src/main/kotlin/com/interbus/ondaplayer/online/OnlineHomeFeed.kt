package com.interbus.ondaplayer.online

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * As prateleiras da Home Online, vindas do catálogo (FEmusic_home) e guardadas em cache.
 * Só dados reais: se o catálogo não devolver uma prateleira, ela não aparece.
 */
internal object OnlineHomeFeed {
    data class Feed(val sections: List<CatalogSection>, val fetchedAt: Long)

    sealed interface State {
        val feed: Feed?
        data object Idle : State { override val feed: Feed? = null }
        data class Loading(override val feed: Feed?) : State
        data class Ready(override val feed: Feed) : State
        data class Error(val message: String, override val feed: Feed?) : State
    }

    private const val HOME = "FEmusic_home"
    private const val TTL_MS = 30 * 60 * 1000L
    private const val MAX_PAGES = 3
    private lateinit var prefs: SharedPreferences
    private val lock = Mutex()
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("onda_online_home", Context.MODE_PRIVATE)
        readCache()?.let { _state.value = State.Ready(it) }
    }

    fun isStale(): Boolean {
        val feed = _state.value.feed ?: return true
        return System.currentTimeMillis() - feed.fetchedAt > TTL_MS
    }

    /** Baixa a Home (até [MAX_PAGES] páginas), publicando cada página assim que chega. */
    suspend fun refresh(force: Boolean = false, source: CatalogSource? = null) {
        if (!force && !isStale()) return
        if (!lock.tryLock()) return
        try {
            val previous = _state.value.feed
            _state.value = State.Loading(previous)
            val sections = ArrayList<CatalogSection>()
            var continuation: String? = null
            var pages = 0
            var partial: Feed? = null
            try {
                do {
                    val page = if (source != null) source.browse(HOME, continuation) else OnlineCatalog.browse(HOME, continuation)
                    sections += page.sections.filter { it.items.isNotEmpty() && it.title.isNotBlank() }
                    val merged = Feed(sections.distinctBy { it.title }, System.currentTimeMillis())
                    if (merged.sections.isNotEmpty()) {
                        partial = merged
                        // A abertura a frio mostra resultados progressivos. Uma atualização
                        // mantém as prateleiras atuais até receber o feed completo.
                        if (previous == null) _state.value = State.Loading(merged)
                    }
                    continuation = page.continuation
                    pages++
                } while (continuation != null && pages < MAX_PAGES)
                val feed = partial
                if (feed == null) {
                    _state.value = State.Error("O catálogo não devolveu recomendações agora.", previous)
                } else {
                    _state.value = State.Ready(feed)
                    writeCache(feed)
                }
            } catch (cancelled: CancellationException) {
                _state.value = previous?.let { State.Ready(it) } ?: State.Idle
                throw cancelled
            } catch (failure: Exception) {
                val initialFeed = partial.takeIf { previous == null }
                _state.value = if (initialFeed != null) State.Ready(initialFeed).also { writeCache(initialFeed) }
                else State.Error("Não foi possível carregar a Home online. Confira a conexão.", previous)
            }
        } finally {
            lock.unlock()
        }
    }

    // ── Cache em disco: a Home abre na hora mesmo sem rede, e atualiza por trás ──

    private fun readCache(): Feed? = runCatching {
        val raw = prefs.getString("feed", null) ?: return null
        val o = JSONObject(raw)
        val at = o.optLong("at")
        val arr = o.getJSONArray("sections")
        val sections = List(arr.length()) { i ->
            val s = arr.getJSONObject(i)
            val items = s.getJSONArray("items")
            CatalogSection(
                title = s.getString("title"),
                browseId = s.optString("browse").takeIf { it.isNotBlank() },
                items = List(items.length()) { j -> decodeItem(items.getJSONObject(j)) }.filterNotNull(),
            )
        }.filter { it.items.isNotEmpty() }
        if (sections.isEmpty()) null else Feed(sections, at)
    }.getOrNull()

    private suspend fun writeCache(feed: Feed) = withContext(Dispatchers.IO) {
        if (!::prefs.isInitialized) return@withContext
        val arr = JSONArray()
        feed.sections.forEach { s ->
            arr.put(JSONObject().put("title", s.title).put("browse", s.browseId ?: "").put("items", JSONArray().apply { s.items.forEach { put(encodeItem(it)) } }))
        }
        prefs.edit().putString("feed", JSONObject().put("at", feed.fetchedAt).put("sections", arr).toString()).apply()
    }

    private fun encodeItem(i: CatalogItem) = JSONObject()
        .put("id", i.id).put("kind", i.kind.name).put("title", i.title).put("desc", i.description)
        .put("thumb", i.thumbnail ?: "").put("artist", i.artist).put("album", i.album).put("duration", i.durationMs)

    private fun decodeItem(o: JSONObject): CatalogItem? {
        val kind = runCatching { CatalogKind.valueOf(o.getString("kind")) }.getOrNull() ?: return null
        return CatalogItem(
            id = o.getString("id"), kind = kind, title = o.getString("title"), description = o.optString("desc"),
            thumbnail = o.optString("thumb").takeIf { it.isNotBlank() }, artist = o.optString("artist"), album = o.optString("album"),
            durationMs = o.optLong("duration"),
        )
    }

    /** Qual desenho combina com a prateleira: músicas em fila, ou cartões para o resto. */
    fun dominantKind(section: CatalogSection): CatalogKind =
        section.items.groupingBy { it.kind }.eachCount().maxByOrNull { it.value }?.key ?: CatalogKind.SONG
}
