package com.interbus.ondaplayer.flow

import android.os.Bundle
import androidx.media3.common.MediaItem
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.toMediaItem
import java.util.Locale

/**
 * Uma faixa vista pelo Onda Flow, seja local (MediaStore) ou online (catálogo).
 * O mediaId é o mesmo da fila: número para local, "yt:<videoId>" para online.
 */
data class FlowTrack(
    val mediaId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artUrl: String? = null,
    val albumId: Long = 0L,
    private val local: Track? = null,
    private val online: OnlineTrack? = null,
) {
    val isOnline: Boolean get() = online != null
    val videoId: String? get() = online?.videoId

    fun toMediaItem(): MediaItem = local?.toMediaItem() ?: online!!.toMediaItem()

    /** Chave para reconhecer a mesma gravação em origens diferentes: título + artista normalizados. */
    val recordingKey: String get() = FlowText.recordingKey(title, artist)
    val artistKey: String get() = FlowText.artistKey(artist)

    companion object {
        fun of(track: Track) = FlowTrack(
            mediaId = track.id.toString(), title = track.title, artist = track.artist, album = track.album,
            durationMs = track.durationMs, albumId = track.albumId, local = track,
        )
        fun of(track: OnlineTrack) = FlowTrack(
            mediaId = track.mediaId, title = track.title, artist = track.artist, album = track.album,
            durationMs = track.durationMs, artUrl = track.artUrl, online = track,
        )
        /** Reconstrói a faixa a partir de um item da fila (só os metadados: basta para pontuar). */
        fun of(item: MediaItem): FlowTrack {
            val md = item.mediaMetadata
            val online = OnlineTrack.fromMediaItem(item)
            return FlowTrack(
                mediaId = item.mediaId,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                durationMs = md.extras?.getLong(Playback.EXTRA_DURATION) ?: 0L,
                artUrl = md.extras?.getString(Playback.EXTRA_ART_URL),
                albumId = md.extras?.getLong(Playback.EXTRA_ALBUM) ?: 0L,
                online = online,
            )
        }
    }
}

/** Normalizações de texto usadas na deduplicação e no agrupamento por artista. */
object FlowText {
    private val noise = Regex("\\s*[\\(\\[](?:official|oficial|lyric|lyrics|audio|áudio|video|vídeo|clipe|remaster(?:ed)?(?: \\d{4})?|hd|4k|live|ao vivo|feat\\.?[^)\\]]*|ft\\.?[^)\\]]*)[^)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE)
    private val punctuation = Regex("[^\\p{L}\\p{N} ]")
    private val spaces = Regex("\\s+")
    private val topic = Regex("\\s*-\\s*topic$", RegexOption.IGNORE_CASE)

    fun normalize(text: String): String =
        text.lowercase(Locale.ROOT).replace(noise, "").replace(punctuation, " ").replace(spaces, " ").trim()

    fun artistKey(artist: String): String {
        val first = artist.replace(topic, "").split(Regex("\\s*(?:,|&| e | feat\\.? | ft\\.? | x )\\s*", RegexOption.IGNORE_CASE)).firstOrNull().orEmpty()
        return normalize(first)
    }

    fun recordingKey(title: String, artist: String): String = normalize(title) + "|" + artistKey(artist)
}

/** De onde um candidato veio: pesa na pontuação e aparece nos diagnósticos. */
enum class FlowSource { RELATED, ARTIST, ALBUM, LIBRARY, HISTORY, FAVORITES, HOME_CACHE }

/** Uma música candidata a entrar na fila automática, com o que se sabe dela. */
data class FlowCandidate(
    val track: FlowTrack,
    val sources: Set<FlowSource>,
    /** Posição na lista de relacionadas do catálogo (0 = mais parecida); nulo quando não veio dela. */
    val relatedRank: Int? = null,
)

/**
 * Pesos do Onda Flow. Somam 1,0; quando um sinal não existe para nenhum candidato
 * (por exemplo, o catálogo não trouxe relacionadas), seu peso é redistribuído.
 */
data class FlowWeights(
    val similarity: Double = 0.35,
    val relationship: Double = 0.25,
    val preference: Double = 0.20,
    val diversity: Double = 0.15,
    val discovery: Double = 0.05,
) {
    init {
        require(listOf(similarity, relationship, preference, diversity, discovery).all { it >= 0 }) { "Pesos negativos" }
    }
    val total: Double get() = similarity + relationship + preference + diversity + discovery

    companion object {
        val DEFAULT = FlowWeights()
    }
}

/** Configurações do Onda Flow guardadas pelo usuário. */
data class FlowSettings(
    val enabled: Boolean = true,
    /** Quantas recomendações ficam prontas depois da fila manual. */
    val windowSize: Int = 8,
    /** O Flow pode continuar com músicas locais quando a atual é local ou não há rede. */
    val includeLocal: Boolean = true,
    val weights: FlowWeights = FlowWeights.DEFAULT,
) {
    companion object {
        const val MIN_WINDOW = 5
        const val MAX_WINDOW = 10
    }
}

/** Marca de item adicionado pelo Onda Flow (fila automática), gravada nos extras do MediaItem. */
object FlowQueueTag {
    const val EXTRA = "onda.flow.auto"

    fun isAuto(item: MediaItem): Boolean = item.mediaMetadata.extras?.getBoolean(EXTRA, false) == true

    fun tagged(item: MediaItem, auto: Boolean): MediaItem {
        if (isAuto(item) == auto) return item
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle()).apply { if (auto) putBoolean(EXTRA, true) else remove(EXTRA) }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }
}
