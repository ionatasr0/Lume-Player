package com.interbus.ondaplayer.flow

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** O que o usuário fez de verdade com uma música; buffering e erro de rede nunca viram evento. */
sealed interface FlowEvent {
    val track: FlowTrack
    data class Started(override val track: FlowTrack) : FlowEvent
    /** Tocou até o fim (ou quase). */
    data class Completed(override val track: FlowTrack, val listenedMs: Long) : FlowEvent
    /** O usuário pulou; [listenedMs] é quanto chegou a ouvir. */
    data class Skipped(override val track: FlowTrack, val listenedMs: Long) : FlowEvent
    data class Favorited(override val track: FlowTrack) : FlowEvent
    data class Unfavorited(override val track: FlowTrack) : FlowEvent
    data class AddedManually(override val track: FlowTrack) : FlowEvent
    /** Repetiu de propósito (voltou para a mesma música ou ligou repetir-música). */
    data class Repeated(override val track: FlowTrack) : FlowEvent
}

/**
 * Perfil local de recomendações: sinais graduais e decaídos, nunca um veredito permanente.
 * Uma música pulada três vezes pesa; pulada uma vez, quase nada.
 */
data class FlowProfile(
    /** Afinidade por artista (chave normalizada). */
    val artists: Map<String, Double> = emptyMap(),
    /** Gosto por faixa (mediaId): positivo quando completa/favorita, negativo quando pula cedo. */
    val tracks: Map<String, Double> = emptyMap(),
    /** Quantas vezes cada faixa foi pulada cedo. */
    val skips: Map<String, Int> = emptyMap(),
    /** Últimas faixas tocadas (mediaId → quando), para a penalidade de repetição. */
    val recent: List<Pair<String, Long>> = emptyList(),
    val events: Long = 0L,
) {
    fun artistAffinity(key: String): Double = artists[key] ?: 0.0
    fun trackAffinity(mediaId: String): Double = tracks[mediaId] ?: 0.0
    fun skipCount(mediaId: String): Int = skips[mediaId] ?: 0
    fun lastPlayedAt(mediaId: String): Long? = recent.firstOrNull { it.first == mediaId }?.second
    val topArtists: List<String> get() = artists.entries.sortedByDescending { it.value }.map { it.key }

    companion object {
        const val MAX_TRACKS = 1500
        const val MAX_RECENT = 200
        const val EARLY_SKIP_RATIO = 0.3
    }
}

/** Persistência do Onda Flow: configurações e perfil local. Sem servidor, sem tokens, sem URLs. */
object FlowStore {
    private lateinit var prefs: SharedPreferences
    private val _settings = MutableStateFlow(FlowSettings())
    val settings: StateFlow<FlowSettings> = _settings
    private val _profile = MutableStateFlow(FlowProfile())
    val profile: StateFlow<FlowProfile> = _profile
    private var ready = false
    private var owner: Context? = null

    /** Relê do disco (depois de importar um backup). */
    @Synchronized
    fun reload(context: Context) {
        ready = false
        init(context)
    }

    @Synchronized
    fun init(context: Context) {
        val app = context.applicationContext
        // Mesmo processo, mesmo Application: nada a fazer. (Nos testes, cada um tem o seu.)
        if (ready && owner === app) return
        owner = app
        prefs = app.getSharedPreferences("onda_flow", Context.MODE_PRIVATE)
        _settings.value = readSettings()
        _profile.value = readProfile()
        ready = true
    }

    /** Só para testes: estado limpo sem tocar no disco. */
    internal fun resetForTests(settings: FlowSettings = FlowSettings(), profile: FlowProfile = FlowProfile()) {
        _settings.value = settings
        _profile.value = profile
    }

    // ── Configurações ──

    fun setEnabled(enabled: Boolean) = updateSettings { it.copy(enabled = enabled) }
    fun setWindowSize(size: Int) = updateSettings { it.copy(windowSize = size.coerceIn(FlowSettings.MIN_WINDOW, FlowSettings.MAX_WINDOW)) }
    fun setIncludeLocal(include: Boolean) = updateSettings { it.copy(includeLocal = include) }
    internal fun setWeights(weights: FlowWeights) = updateSettings { it.copy(weights = weights) }

    @Synchronized
    private fun updateSettings(block: (FlowSettings) -> FlowSettings) {
        val next = block(_settings.value)
        _settings.value = next
        if (!ready) return
        prefs.edit()
            .putBoolean("enabled", next.enabled)
            .putInt("window", next.windowSize)
            .putBoolean("local", next.includeLocal)
            .putString("weights", JSONObject()
                .put("sim", next.weights.similarity).put("rel", next.weights.relationship).put("pref", next.weights.preference)
                .put("div", next.weights.diversity).put("disc", next.weights.discovery).toString())
            .apply()
    }

    private fun readSettings(): FlowSettings = runCatching {
        val w = prefs.getString("weights", null)?.let { JSONObject(it) }
        FlowSettings(
            enabled = prefs.getBoolean("enabled", true),
            windowSize = prefs.getInt("window", 8).coerceIn(FlowSettings.MIN_WINDOW, FlowSettings.MAX_WINDOW),
            includeLocal = prefs.getBoolean("local", true),
            weights = if (w == null) FlowWeights.DEFAULT else FlowWeights(
                w.optDouble("sim", 0.35), w.optDouble("rel", 0.25), w.optDouble("pref", 0.20), w.optDouble("div", 0.15), w.optDouble("disc", 0.05),
            ),
        )
    }.getOrDefault(FlowSettings())

    // ── Aprendizado local ──

    fun record(event: FlowEvent, now: Long = System.currentTimeMillis()) = updateProfile { it.applied(event, now) }

    /** Recomeça o perfil do zero (ação do usuário em Ajustes). */
    fun resetProfile() = updateProfile { FlowProfile() }

    @Synchronized
    private fun updateProfile(block: (FlowProfile) -> FlowProfile) {
        val next = block(_profile.value).trimmed()
        _profile.value = next
        if (!ready) return
        prefs.edit().putString("profile", encode(next)).apply()
    }

    private fun FlowProfile.trimmed(): FlowProfile {
        if (tracks.size <= FlowProfile.MAX_TRACKS && recent.size <= FlowProfile.MAX_RECENT) return this
        val keepTracks = tracks.entries.sortedByDescending { kotlin.math.abs(it.value) }.take(FlowProfile.MAX_TRACKS).associate { it.key to it.value }
        return copy(tracks = keepTracks, skips = skips.filterKeys { it in keepTracks }, recent = recent.take(FlowProfile.MAX_RECENT))
    }

    private fun encode(p: FlowProfile): String = JSONObject()
        .put("artists", JSONObject().apply { p.artists.forEach { (k, v) -> put(k, v) } })
        .put("tracks", JSONObject().apply { p.tracks.forEach { (k, v) -> put(k, v) } })
        .put("skips", JSONObject().apply { p.skips.forEach { (k, v) -> put(k, v) } })
        .put("recent", JSONArray().apply { p.recent.forEach { (id, at) -> put(JSONObject().put("id", id).put("at", at)) } })
        .put("events", p.events)
        .toString()

    private fun readProfile(): FlowProfile = runCatching {
        val raw = prefs.getString("profile", null) ?: return FlowProfile()
        val o = JSONObject(raw)
        fun doubles(key: String): Map<String, Double> {
            val obj = o.optJSONObject(key) ?: return emptyMap()
            return obj.keys().asSequence().associateWith { obj.optDouble(it) }
        }
        val skipsObj = o.optJSONObject("skips")
        val recentArr = o.optJSONArray("recent")
        FlowProfile(
            artists = doubles("artists"),
            tracks = doubles("tracks"),
            skips = skipsObj?.keys()?.asSequence()?.associateWith { skipsObj.optInt(it) }.orEmpty(),
            recent = recentArr?.let { arr -> List(arr.length()) { i -> arr.getJSONObject(i).let { it.getString("id") to it.getLong("at") } } }.orEmpty(),
            events = o.optLong("events"),
        )
    }.getOrDefault(FlowProfile())
}

/** Como cada evento mexe no perfil. Os números são pequenos de propósito: o gosto muda aos poucos. */
internal fun FlowProfile.applied(event: FlowEvent, now: Long): FlowProfile {
    val track = event.track
    val artist = track.artistKey
    fun bumpArtist(delta: Double) = if (artist.isBlank()) artists else artists + (artist to (artistAffinity(artist) + delta).coerceIn(-5.0, 50.0))
    fun bumpTrack(delta: Double) = tracks + (track.mediaId to (trackAffinity(track.mediaId) + delta).coerceIn(-5.0, 20.0))
    val base = copy(events = events + 1)
    return when (event) {
        is FlowEvent.Started -> base.copy(recent = (listOf(track.mediaId to now) + recent.filter { it.first != track.mediaId }).take(FlowProfile.MAX_RECENT))
        is FlowEvent.Completed -> base.copy(artists = bumpArtist(1.0), tracks = bumpTrack(0.6))
        is FlowEvent.Skipped -> {
            val early = track.durationMs <= 0L || event.listenedMs < track.durationMs * FlowProfile.EARLY_SKIP_RATIO
            // Pular no fim não é rejeição; pular cedo pesa um pouco, e vai pesando a cada repetição.
            if (!early) base else base.copy(
                artists = bumpArtist(-0.15),
                tracks = bumpTrack(-0.35),
                skips = skips + (track.mediaId to skipCount(track.mediaId) + 1),
            )
        }
        is FlowEvent.Favorited -> base.copy(artists = bumpArtist(2.0), tracks = bumpTrack(2.0))
        is FlowEvent.Unfavorited -> base.copy(artists = bumpArtist(-1.0), tracks = bumpTrack(-1.5))
        is FlowEvent.AddedManually -> base.copy(artists = bumpArtist(0.8), tracks = bumpTrack(0.8))
        is FlowEvent.Repeated -> base.copy(artists = bumpArtist(0.5), tracks = bumpTrack(1.0))
    }
}
