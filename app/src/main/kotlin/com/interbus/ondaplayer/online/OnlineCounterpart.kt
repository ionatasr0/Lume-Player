package com.interbus.ondaplayer.online

import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.flow.FlowText
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * A versão "música" (só áudio) da mesma gravação de um videoclipe, e vice-versa.
 *
 * 1. O catálogo declara a contraparte no painel da fila (botão Música/Vídeo do YouTube Music).
 * 2. Se não declarar, procura nas músicas do catálogo a faixa com o **mesmo título e o mesmo
 *    artista** (e duração parecida, quando conhecida). Nunca outra música: sem par exato, nada.
 */
internal object OnlineCounterpart {
    private val related by lazy { RelatedSongs() }
    private val known = ConcurrentHashMap<String, String>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    /** Como a última busca terminou, por videoId (só palavras fixas e ids públicos: vai para o diagnóstico). */
    val outcomes = ConcurrentHashMap<String, String>()

    suspend fun lookup(videoId: String): String? {
        known[videoId]?.let { return it }
        if (videoId in missing) return null
        val page = try {
            related.related(videoId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            outcomes[videoId] = "next_failed"
            null
        }
        page?.counterparts?.get(videoId)?.let {
            outcomes[videoId] = "declared:$it"
            known[videoId] = it
            return it
        }
        val self = page?.self ?: OnlineStore.data.value.track(videoId)
        if (self == null || self.title.isBlank() || self.artist.isBlank()) {
            outcomes[videoId] = if (page == null) "next_failed" else "no_metadata"
            missing += videoId
            return null
        }
        val songs = try {
            OnlineCatalog.search("${self.title} ${self.artist}", CatalogFilter.SONGS).items.mapNotNull { it.toTrack() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            outcomes[videoId] = "search_failed"
            return null
        }
        val match = sameRecording(self, songs)
        outcomes[videoId] = if (match != null) "search:${match.videoId}" else "no_match:${songs.size}"
        if (match != null) known[videoId] = match.videoId else missing += videoId
        return match?.videoId
    }

    /**
     * A mesma faixa: título e artista principal iguais. Só sai do título o que é embalagem do vídeo
     * ("Official Video", "Lyric", "Remaster"…); "Ao Vivo"/"Live" continua, porque é outra gravação.
     * A duração não decide (videoclipes têm introdução), só desempata pela mais próxima.
     */
    fun sameRecording(self: OnlineTrack, candidates: List<OnlineTrack>): OnlineTrack? {
        val artist = FlowText.artistKey(self.artist)
        val title = songTitle(self.title, artist)
        if (title.isBlank() || artist.isBlank()) return null
        return candidates.filter { c ->
            c.videoId != self.videoId && songTitle(c.title, artist) == title && FlowText.artistKey(c.artist) == artist
        }.minByOrNull { c -> if (self.durationMs > 0 && c.durationMs > 0) abs(self.durationMs - c.durationMs) else Long.MAX_VALUE / 2 }
    }

    private val packaging = Regex("\\s*[\\(\\[](?:official|oficial|music video|video|vídeo|clipe|lyric|lyrics|letra|audio|áudio|visualizer|remaster(?:ed)?(?: \\d{4})?|hd|4k)[^)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE)

    /** Título sem a embalagem do vídeo e sem o "Artista - " que alguns videoclipes trazem na frente. */
    internal fun songTitle(title: String, artistKey: String): String {
        val bare = title.replace(packaging, " ")
        val normalized = bare.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
        return if (artistKey.isNotBlank() && normalized.startsWith("$artistKey ")) normalized.removePrefix("$artistKey ").trim() else normalized
    }
}
