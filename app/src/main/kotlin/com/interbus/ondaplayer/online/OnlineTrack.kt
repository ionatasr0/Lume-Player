package com.interbus.ondaplayer.online

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueIdentity

/**
 * Uma música do catálogo online. Vive na mesma fila que as músicas locais, mas com um
 * identificador que nunca se confunde com um id do MediaStore: "yt:<videoId>".
 */
data class OnlineTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
) {
    val mediaId: String get() = OnlineIds.mediaId(videoId)
    val artUrl: String get() = thumbnailUrl?.takeIf { it.isNotBlank() } ?: OnlineIds.fallbackThumbnail(videoId)

    fun toMediaItem(): MediaItem = QueueIdentity.withKey(
        MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(OnlineIds.streamUri(videoId))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album.ifBlank { null })
                    .setArtworkUri(Uri.parse(artUrl))
                    .setExtras(
                        Bundle().apply {
                            putLong(Playback.EXTRA_ALBUM, 0L)
                            putString(Playback.EXTRA_ART_URL, artUrl)
                            putLong(Playback.EXTRA_DURATION, durationMs)
                        },
                    )
                    .build(),
            )
            .build(),
    )

    companion object {
        /** Reconstrói a faixa a partir de um item da fila (restauração, notificação, favoritos). */
        fun fromMediaItem(item: MediaItem): OnlineTrack? {
            val id = OnlineIds.videoId(item.mediaId) ?: return null
            val md = item.mediaMetadata
            return OnlineTrack(
                videoId = id,
                title = md.title?.toString().orEmpty(),
                artist = md.artist?.toString().orEmpty(),
                album = md.albumTitle?.toString().orEmpty(),
                durationMs = md.extras?.getLong(Playback.EXTRA_DURATION) ?: 0L,
                thumbnailUrl = md.extras?.getString(Playback.EXTRA_ART_URL),
            )
        }
    }
}

/** Regras de identidade das músicas online: prefixo no mediaId e um esquema próprio na URI. */
object OnlineIds {
    const val PREFIX = "yt:"
    const val SCHEME = "onda-online"
    private val videoPattern = Regex("[A-Za-z0-9_-]{11}")

    fun isValidVideoId(id: String): Boolean = videoPattern.matches(id)
    fun mediaId(videoId: String): String = PREFIX + videoId
    fun videoId(mediaId: String?): String? =
        mediaId?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf(::isValidVideoId)
    fun isOnline(mediaId: String?): Boolean = videoId(mediaId) != null

    /** A URI do item nunca muda; a URL real do stream é resolvida na hora de tocar. */
    fun streamUri(videoId: String): Uri = Uri.parse("$SCHEME://stream/$videoId")
    fun videoIdOf(uri: Uri): String? =
        uri.takeIf { it.scheme == SCHEME }?.lastPathSegment?.takeIf(::isValidVideoId)

    fun fallbackThumbnail(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    fun shareUrl(videoId: String): String = "https://music.youtube.com/watch?v=$videoId"
}
