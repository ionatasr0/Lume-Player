package com.interbus.ondaplayer.flow

import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OnlineData
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.online.OnlineTrack

internal fun onlineTrack(n: Int, artist: String = "Artista $n", title: String = "Música $n", album: String = "", durationMs: Long = 200_000) =
    OnlineTrack("v%010d".format(n), title, artist, album, durationMs, null)

internal fun localTrack(id: Long, artist: String = "Local $id", title: String = "Faixa $id", albumId: Long = 7L, folder: String = "/Music") =
    Track(id, title, artist, "Disco $albumId", albumId, 180_000, 1, 2020, folder, folder.substringAfterLast('/'), "audio/flac", 0L)

internal fun candidate(n: Int, vararg sources: FlowSource, rank: Int? = null, artist: String = "Artista $n", title: String = "Música $n") =
    FlowCandidate(FlowTrack.of(onlineTrack(n, artist, title)), sources.toSet(), rank)

internal fun context(
    seed: FlowTrack? = null,
    queued: List<FlowTrack> = emptyList(),
    recentArtists: List<String> = emptyList(),
    favorites: Set<String> = emptySet(),
    profile: FlowProfile = FlowProfile(),
    now: Long = 1_000_000_000_000L,
) = FlowContext(seed, queued.map { it.mediaId }.toSet(), queued.map { it.recordingKey }.toSet(), recentArtists, favorites, profile, now)

/** Fontes controladas: nada de rede. */
internal class FakeSources(
    var related: List<OnlineTrack> = emptyList(),
    var artist: List<OnlineTrack> = emptyList(),
    var library: Library? = null,
    var online: OnlineData = OnlineData(),
    var user: UserData = UserData(),
    var home: List<OnlineTrack> = emptyList(),
    var failRelated: Boolean = false,
    var failArtist: Boolean = false,
) : FlowSources {
    var relatedCalls = 0
    var artistCalls = 0
    override suspend fun related(videoId: String): List<OnlineTrack> { relatedCalls++; if (failRelated) throw java.io.IOException("sem rede"); return related }
    override suspend fun artistSongs(artist: String): List<OnlineTrack> { artistCalls++; if (failArtist) throw java.io.IOException("sem rede"); return this.artist }
    override fun library(): Library? = library
    override fun online(): OnlineData = online
    override fun user(): UserData = user
    override fun homeSongs(): List<OnlineTrack> = home
}
