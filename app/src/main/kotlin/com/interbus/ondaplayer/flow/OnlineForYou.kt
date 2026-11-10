package com.interbus.ondaplayer.flow

import com.interbus.ondaplayer.data.OnlineData
import com.interbus.ondaplayer.online.OnlineTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * As seções pessoais da Home Online, montadas pelo motor do Onda Flow:
 * - **Feitas para sua Onda:** relacionadas às músicas que você mais ouve, favoritas e histórico,
 *   classificadas com o seu perfil.
 * - **Descobrir:** só músicas que você nunca tocou, vindas de relacionadas e de artistas que você ouve.
 *
 * Sem histórico, as duas ficam vazias (e somem da Home). Nada é inventado: todo item vem do
 * catálogo ou do que é seu.
 */
internal object OnlineForYou {
    data class Picks(val forYou: List<OnlineTrack>, val discover: List<OnlineTrack>, val builtAt: Long, val seeds: List<String>)

    sealed interface State {
        val picks: Picks?
        data object Idle : State { override val picks: Picks? = null }
        data class Loading(override val picks: Picks?) : State
        data class Ready(override val picks: Picks) : State
        /** Não há histórico suficiente para recomendar. */
        data object NotEnoughHistory : State { override val picks: Picks? = null }
        data class Error(override val picks: Picks?) : State
    }

    private const val TTL_MS = 30 * 60 * 1000L
    private const val COUNT = 12
    private val lock = Mutex()
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** Para testes: começa do zero. */
    internal fun reset() { _state.value = State.Idle }

    fun isStale(now: Long = System.currentTimeMillis()): Boolean {
        val picks = _state.value.picks ?: return true
        return now - picks.builtAt > TTL_MS
    }

    suspend fun refresh(
        force: Boolean = false,
        sources: FlowSources = AppFlowSources(),
        profile: FlowProfile = FlowStore.profile.value,
        weights: FlowWeights = FlowStore.settings.value.weights,
        now: Long = System.currentTimeMillis(),
        random: Random = Random(now / TTL_MS),
    ) {
        if (!force && !isStale(now) && _state.value !is State.NotEnoughHistory) return
        if (!lock.tryLock()) return
        try {
            val online = sources.online()
            val seeds = seedsOf(online)
            if (seeds.isEmpty()) {
                _state.value = State.NotEnoughHistory
                return
            }
            val previous = _state.value.picks
            _state.value = State.Loading(previous)
            try {
                _state.value = State.Ready(build(seeds, online, sources, profile, weights, now, random))
            } catch (c: CancellationException) {
                _state.value = previous?.let { State.Ready(it) } ?: State.Idle
                throw c
            } catch (_: Exception) {
                _state.value = State.Error(previous)
            }
        } finally {
            lock.unlock()
        }
    }

    /**
     * Sementes variadas: a música mais recente e as mais tocadas de artistas diferentes.
     * Assim uma preferência sozinha não domina a Home.
     */
    internal fun seedsOf(online: OnlineData, max: Int = 3): List<OnlineTrack> {
        val ordered = (online.recentTracks.take(1) +
            online.playCounts.entries.sortedByDescending { it.value }.mapNotNull { online.track(it.key) } +
            online.favoriteTracks)
        val out = ArrayList<OnlineTrack>()
        val artists = HashSet<String>()
        for (t in ordered) {
            val key = FlowText.artistKey(t.artist)
            if (out.any { it.videoId == t.videoId } || (key.isNotBlank() && !artists.add(key))) continue
            out += t
            if (out.size >= max) break
        }
        return out
    }

    internal suspend fun build(
        seeds: List<OnlineTrack>,
        online: OnlineData,
        sources: FlowSources,
        profile: FlowProfile,
        weights: FlowWeights,
        now: Long,
        random: Random,
    ): Picks {
        val provider = FlowCandidateProvider(sources)
        val settings = FlowSettings(includeLocal = false, weights = weights)
        val all = ArrayList<FlowCandidate>()
        var failures = 0
        for (seed in seeds) {
            val result = provider.candidates(FlowTrack.of(seed), settings)
            if (FlowSource.RELATED in result.failedSources) failures++
            // Rank relativo a cada semente: o primeiro de cada uma conta como "mais parecido".
            all += result.candidates
        }
        // Nenhuma semente conseguiu falar com o catálogo: é erro de rede, não "sem recomendação".
        if (failures == seeds.size && all.none { FlowSource.RELATED in it.sources || FlowSource.ARTIST in it.sources }) {
            throw IllegalStateException("Catálogo indisponível")
        }
        return withContext(Dispatchers.Default) {
            val engine = FlowRecommendationEngine(weights)
            val heard = online.recent.toSet() + online.playCounts.keys + online.favorites
            val heardIds = heard.map { "yt:$it" }.toSet()
            val favoriteIds = online.favorites.map { "yt:$it" }.toSet()
            val base = FlowContext(
                seed = null,
                queuedIds = seeds.map { "yt:${it.videoId}" }.toSet(),
                queuedRecordings = seeds.map { FlowText.recordingKey(it.title, it.artist) }.toSet(),
                recentArtists = emptyList(),
                favorites = favoriteIds,
                profile = profile,
                now = now,
            )
            // Feitas para você: o que o catálogo relaciona ao seu gosto, de artistas variados.
            val forYou = engine.rank(all.filter { it.track.isOnline }, base, COUNT, random)
                .mapNotNull { pick -> pick.track.videoId?.let { id -> trackOf(pick.track, id) } }
            // Descobrir: só o que nunca tocou, vindo de relacionadas ou do artista — nunca do histórico.
            val fresh = all.filter { c ->
                c.track.isOnline && c.track.mediaId !in heardIds &&
                    (FlowSource.RELATED in c.sources || FlowSource.ARTIST in c.sources) &&
                    forYou.none { it.mediaId == c.track.mediaId }
            }
            val discover = engine.rank(fresh, base, COUNT, random)
                .mapNotNull { pick -> pick.track.videoId?.let { id -> trackOf(pick.track, id) } }
            Picks(forYou, discover, now, seeds.map { it.title })
        }
    }

    private fun trackOf(t: FlowTrack, videoId: String) = OnlineTrack(videoId, t.title, t.artist, t.album, t.durationMs, t.artUrl)
}
