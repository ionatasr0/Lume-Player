package com.interbus.ondaplayer.flow

import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.OnlineData
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.online.CatalogFilter
import com.interbus.ondaplayer.online.CatalogKind
import com.interbus.ondaplayer.online.OnlineCatalog
import com.interbus.ondaplayer.online.OnlineHomeFeed
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.online.RelatedSongs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async

/** As fontes de onde o Onda Flow tira candidatos. Separadas para os testes trocarem cada uma. */
internal interface FlowSources {
    /** Relacionadas do catálogo para uma música online, da mais parecida para a menos. */
    suspend fun related(videoId: String): List<OnlineTrack>
    /** Músicas mais conhecidas de um artista no catálogo (busca restrita a músicas, filtrada pelo nome). */
    suspend fun artistSongs(artist: String): List<OnlineTrack>
    fun library(): Library?
    fun online(): OnlineData
    fun user(): UserData
    /** Músicas que a Home online já trouxe (cache), sem nova consulta. */
    fun homeSongs(): List<OnlineTrack>
}

/** Implementação real: catálogo, biblioteca local e o que é do usuário. */
internal class AppFlowSources(private val relatedSongs: RelatedSongs = RelatedSongs()) : FlowSources {
    override suspend fun related(videoId: String): List<OnlineTrack> = relatedSongs.related(videoId).tracks
    override suspend fun artistSongs(artist: String): List<OnlineTrack> {
        val key = FlowText.artistKey(artist)
        if (key.isBlank()) return emptyList()
        return OnlineCatalog.search(artist, CatalogFilter.SONGS).items
            .filter { it.kind == CatalogKind.SONG }
            .mapNotNull { it.toTrack() }
            .filter { FlowText.artistKey(it.artist) == key }
    }
    override fun library(): Library? = (LibraryRepository.state.value as? LibraryState.Ready)?.library
    override fun online(): OnlineData = OnlineStore.data.value
    override fun user(): UserData = UserStore.data.value
    override fun homeSongs(): List<OnlineTrack> = OnlineHomeFeed.state.value.feed?.sections.orEmpty()
        .flatMap { s -> s.items.filter { it.kind == CatalogKind.SONG } }.mapNotNull { it.toTrack() }
}

/**
 * Junta candidatos de fontes confiáveis para uma música-semente. Nunca usa busca aleatória como
 * "relacionada". Fonte que falha é ignorada; se nada sobrar, a continuidade termina normalmente.
 */
internal class FlowCandidateProvider(private val sources: FlowSources) {

    data class Result(val candidates: List<FlowCandidate>, val failedSources: Set<FlowSource>)

    suspend fun candidates(seed: FlowTrack?, settings: FlowSettings, allowNetwork: Boolean = true): Result = coroutineScope {
        val out = ArrayList<FlowCandidate>()
        val failed = java.util.Collections.synchronizedSet(HashSet<FlowSource>())
        suspend fun <T> guarded(source: FlowSource, block: suspend () -> List<T>): List<T> = try {
            block()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            failed += source
            emptyList()
        }

        val videoId = seed?.videoId
        val onlineSeed = seed != null && seed.isOnline
        // Catálogo: só quando a semente é online e há rede. Relacionadas e artista em paralelo.
        val related = if (onlineSeed && allowNetwork && videoId != null) async { guarded(FlowSource.RELATED) { sources.related(videoId) } } else null
        val artist = if (onlineSeed && allowNetwork && seed != null && seed.artist.isNotBlank()) async { guarded(FlowSource.ARTIST) { sources.artistSongs(seed.artist) } } else null

        related?.await()?.take(MAX_RELATED)?.forEachIndexed { i, t -> out += FlowCandidate(FlowTrack.of(t), setOf(FlowSource.RELATED), relatedRank = i) }
        artist?.await()?.take(MAX_ARTIST)?.forEach { out += FlowCandidate(FlowTrack.of(it), setOf(FlowSource.ARTIST)) }

        // Biblioteca local: mesmo artista, mesmo álbum e mesma pasta da semente local.
        val library = if (settings.includeLocal) sources.library() else null
        if (library != null && seed != null && !seed.isOnline) {
            val local = seed.mediaId.toLongOrNull()?.let { library.byId[it] }
            if (local != null) {
                val artistKey = FlowText.artistKey(local.artist)
                library.tracks.asSequence().filter { it.id != local.id }.forEach { t ->
                    val tags = HashSet<FlowSource>()
                    if (t.albumId == local.albumId && local.albumId != 0L) tags += FlowSource.ALBUM
                    if (artistKey.isNotBlank() && FlowText.artistKey(t.artist) == artistKey) tags += FlowSource.ARTIST
                    if (t.folderPath == local.folderPath) tags += FlowSource.LIBRARY
                    if (tags.isNotEmpty()) out += FlowCandidate(FlowTrack.of(t), tags)
                }
            }
        }

        // O que é do usuário: favoritas e recentes, nas duas origens.
        val online = sources.online()
        val user = sources.user()
        online.favoriteTracks.take(MAX_USER).forEach { out += FlowCandidate(FlowTrack.of(it), setOf(FlowSource.FAVORITES)) }
        online.recentTracks.take(MAX_USER).forEach { out += FlowCandidate(FlowTrack.of(it), setOf(FlowSource.HISTORY)) }
        if (library != null) {
            user.favorites.asSequence().mapNotNull { library.byId[it] }.take(MAX_USER).forEach { out += FlowCandidate(FlowTrack.of(it), setOf(FlowSource.FAVORITES)) }
            user.recent.asSequence().mapNotNull { library.byId[it] }.take(MAX_USER).forEach { out += FlowCandidate(FlowTrack.of(it), setOf(FlowSource.HISTORY)) }
        }

        // Cache da Home: recomendações que o catálogo já deu, sem nova rede.
        if (onlineSeed || seed == null) sources.homeSongs().take(MAX_HOME).forEach { out += FlowCandidate(FlowTrack.of(it), setOf(FlowSource.HOME_CACHE)) }

        // Faixa que o catálogo acabou de recusar não vira sugestão (penalidade máxima: fica de fora).
        Result(out.filterNot { com.interbus.ondaplayer.online.OnlineAvailability.isUnavailable(it.track.videoId) }, failed.toSet())
    }

    companion object {
        const val MAX_RELATED = 25
        const val MAX_ARTIST = 15
        const val MAX_USER = 30
        const val MAX_HOME = 30
    }
}
