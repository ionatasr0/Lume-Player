package com.interbus.ondaplayer

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap
import org.json.JSONArray
import org.json.JSONObject

/** One owner, one Player, one looper. The service owns policy; this class owns the
 * timeline and audio resources. Future Labs engines must use a separate owner. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class OndaAudioController(
    private val player: Player,
    private val resolver: Resolver,
    @JvmField val loudness: OndaLoudness,
    @JvmField val audioLab: AudioLabBackend
) : AutoCloseable {
    fun interface Resolver {
        @Throws(Exception::class)
        fun resolve(track: JSONObject): MediaItem
    }

    private var closed = false
    private val nativeSources = resolver as? NativeSources

    constructor(context: Context) : this(
        context.applicationContext, NativeSources(context.applicationContext), OndaLoudness()
    )

    private constructor(context: Context, sources: NativeSources, loudness: OndaLoudness) : this(
        context, sources, loudness,
        AudioLabBackend(DspConfigStore.read(context)) { PlaybackService.audioLabChanged() }
    )

    private constructor(
        context: Context, sources: NativeSources, loudness: OndaLoudness, audioLab: AudioLabBackend
    ) : this(context, sources, loudness, audioLab, OndaRendererFactory.create(context, loudness, audioLab))

    private constructor(
        context: Context, sources: NativeSources, loudness: OndaLoudness,
        audioLab: AudioLabBackend, renderers: LoudnessRenderers
    ) : this(
        ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(sources.factory())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            .setHandleAudioBecomingNoisy(OndaSettings.flag(context, OndaSettings.PAUSE_ON_DISCONNECT)).setWakeMode(C.WAKE_MODE_LOCAL).build(),
        sources, loudness, audioLab
    ) {
        // Native session effects need PCM through AudioTrack rather than offload.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setAudioOffloadPreferences(
                TrackSelectionParameters.AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(
                        TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                    ).build()
            ).build()
        this.renderers = renderers
    }

    constructor(player: Player, resolver: Resolver) : this(player, resolver, OndaLoudness())
    constructor(player: Player, resolver: Resolver, loudness: OndaLoudness) : this(
        player, resolver, loudness, AudioLabBackend(DspConfig.preset("flat", false)) {}
    )

    /** Standard renderers with the shared normalization/Audio Lab PCM chain. */
    open class LoudnessRenderers(
        context: Context, private val loudness: OndaLoudness, private val audioLab: AudioLabBackend
    ) : DefaultRenderersFactory(context) {
        open fun engineDiagnostics(): JSONObject = JSONObject()
        @JvmField val fidelity = Fidelity()
        @Volatile @JvmField var sink: OndaAudioSink? = null
        private val app = context.applicationContext
        @Volatile private var pcm16Decoders: Set<String> = FlacDecoderCompatibility.knownPcm16(app)

        init {
            // Objetivo 3: FLAC pelo decodificador do Android primeiro; os do fabricante ficam de reserva.
            setMediaCodecSelector(FlacDecoderCompatibility.SELECTOR)
            setEnableDecoderFallback(true)
        }

        override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory =
            FlacDecoderCompatibility(super.getCodecAdapterFactory()) { pcm16Decoders }

        override fun buildAudioSink(
            context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            val processed = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(OndaDspAudioProcessor(loudness, audioLab)))
                .build()
            val faithful = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(true)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams).build()
            return OndaAudioSink(processed, faithful) { fidelity.faithful(loudness, audioLab) }
                .also { created ->
                    created.onFloatRejected = { decoder ->
                        FlacDecoderCompatibility.rememberPcm16(app, decoder)
                        pcm16Decoders = pcm16Decoders + decoder
                    }
                    sink = created
                }
        }
    }

    /**
     * Read from the playback thread. Objetivo 3: sem chave de alta resolução e sem depender da
     * normalização (que agora é ganho no volume); só o que realmente processa amostras usa PCM16.
     */
    class Fidelity {
        @Volatile @JvmField var speed = 1f
        fun blocker(loudness: OndaLoudness, lab: AudioLabBackend): String =
            HiResPolicy.blocker(lab.config().enabled, loudness.boost(), speed)
        fun faithful(loudness: OndaLoudness, lab: AudioLabBackend): Boolean = blocker(loudness, lab).isEmpty()
    }

    private var renderers: LoudnessRenderers? = null
    fun fidelity(): Fidelity? = renderers?.fidelity
    fun sink(): OndaAudioSink? = renderers?.sink
    fun engineDiagnostics(): JSONObject = renderers?.engineDiagnostics() ?: JSONObject()

    /** Re-negotiate decoder PCM at the same position when the requested audio path changes. */
    fun reapplyAudioPath(): Boolean {
        val current = sink()
        if (closed || current == null || !current.needsReconfigure() || player !is ExoPlayer) return false
        if (player.playbackState == Player.STATE_IDLE || player.mediaItemCount == 0) return false
        val index = player.currentMediaItemIndex
        val position = player.currentPosition
        val play = player.playWhenReady
        player.stop()
        player.prepare()
        player.seekTo(index, maxOf(0L, position))
        player.playWhenReady = play
        return true
    }

    fun player(): Player = player

    private fun requireOpen() {
        check(!closed) { "Audio controller released" }
    }

    fun indexOf(id: String): Int {
        for (i in 0 until player.mediaItemCount) {
            if (id == player.getMediaItemAt(i).mediaId) return i
        }
        return C.INDEX_UNSET
    }

    /** Diff the timeline in place: moving/adding queue entries must not restart audio. */
    @Throws(Exception::class)
    fun synchronize(queue: JSONArray, current: JSONObject?) {
        requireOpen()
        val desired = ArrayList<JSONObject>()
        val seen = HashSet<String>()
        for (i in 0 until queue.length()) {
            val track = queue.optJSONObject(i) ?: continue
            if (track.optBoolean("video")) continue
            val id = track.optString("id")
            if (MainActivity.validId(id) && seen.add(id)) {
                desired.add(if (current != null && id == current.optString("id")) current else track)
            }
        }
        if (current != null && !current.optBoolean("video") && seen.add(current.optString("id"))) {
            desired.add(0, current)
        }
        val items = ArrayList<MediaItem>()
        for (track in desired) {
            try {
                items.add(resolver.resolve(track))
            } catch (error: Exception) {
                if (current != null && track.optString("id") == current.optString("id")) throw error
                // Keep unavailable queue entries visible; report an error when reached.
                items.add(MediaItem.Builder().setMediaId(track.optString("id"))
                    .setUri("onda-unavailable://" + track.optString("id"))
                    .setMediaMetadata(metadata(track)).build())
            }
        }
        for (i in items.indices) {
            val wanted = items[i]
            var at = C.INDEX_UNSET
            for (j in i until player.mediaItemCount) {
                if (wanted.mediaId == player.getMediaItemAt(j).mediaId) {
                    at = j
                    break
                }
            }
            if (at == C.INDEX_UNSET) player.addMediaItem(i, wanted)
            else {
                if (at != i) {
                    val active = player.currentMediaItem
                    // Move neighbours around the playing source rather than removing/reinserting it.
                    if (active != null && wanted.mediaId == active.mediaId) player.moveMediaItems(i, at, i + 1)
                    else player.moveMediaItem(at, i)
                }
                if (wanted != player.getMediaItemAt(i)) player.replaceMediaItem(i, wanted)
            }
        }
        if (player.mediaItemCount > items.size) player.removeMediaItems(items.size, player.mediaItemCount)
        nativeSources?.retain(items.mapTo(HashSet()) { it.mediaId })
    }

    fun select(id: String, position: Long, autoplay: Boolean) {
        requireOpen()
        val index = indexOf(id)
        require(index != C.INDEX_UNSET) { "Track absent from native queue" }
        player.seekTo(index, maxOf(0L, position))
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.playWhenReady = autoplay
    }

    fun repeat(repeat: String?) {
        requireOpen()
        player.repeatMode = when (repeat) {
            "one" -> Player.REPEAT_MODE_ONE
            "all" -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun shuffle(enabled: Boolean) {
        requireOpen()
        // The existing queue policy already shuffled its IDs. Do not shuffle twice.
        if (player is ExoPlayer) player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(player.mediaItemCount))
        player.shuffleModeEnabled = enabled
    }

    fun pauseAtEnd(value: Boolean) {
        if (player is ExoPlayer) player.setPauseAtEndOfMediaItems(value)
    }

    fun clear() {
        requireOpen()
        player.playWhenReady = false
        player.stop()
        player.clearMediaItems()
        nativeSources?.clear()
    }

    fun referencesLegacy(context: Context, id: String): Boolean {
        if (closed) return false
        val legacy = Uri.fromFile(MainActivity.musicFile(context, id))
        if (nativeSources != null) {
            val opened = nativeSources.opened[id]
            return indexOf(id) != C.INDEX_UNSET && (opened == null || legacy == opened)
        }
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            if (item.mediaId == id && item.localConfiguration?.uri == legacy) return true
        }
        return false
    }

    override fun close() {
        if (closed) return
        closed = true
        player.release()
        nativeSources?.clear()
    }

    /** Resolve permission/identity on ExoPlayer's loader, never query every document on the UI thread. */
    class NativeSources(context: Context) : Resolver {
        private val context = context.applicationContext
        private val tracks: ConcurrentMap<String, JSONObject> = ConcurrentHashMap()
        @JvmField val opened: ConcurrentMap<String, Uri> = ConcurrentHashMap()

        fun factory(): MediaSource.Factory = DefaultMediaSourceFactory(
            ResolvingDataSource.Factory(DefaultDataSource.Factory(context)) { spec ->
                if (spec.uri.scheme != "onda-track") throw IOException("Invalid internal audio source")
                val id = spec.uri.lastPathSegment ?: throw FileNotFoundException("Track no longer queued")
                val track = tracks[id] ?: throw FileNotFoundException("Track no longer queued")
                val source = sourceUri(context, track)
                opened[id] = source
                spec.withUri(source)
            }
        )

        @Throws(Exception::class)
        override fun resolve(track: JSONObject): MediaItem {
            val id = track.optString("id")
            if (!MainActivity.validId(id) || track.optBoolean("video")) throw IOException("Invalid audio track")
            tracks[id] = JSONObject(track.toString())
            val meta = metadata(track).buildUpon()
            val art = MainActivity.artFile(context, id)
            if (art.isFile) meta.setArtworkUri(Uri.fromFile(art))
            return MediaItem.Builder().setMediaId(id).setUri("onda-track:///" + id)
                .setMediaMetadata(meta.build()).build()
        }

        fun retain(ids: Set<String>) {
            for (id in HashSet(tracks.keys)) if (!ids.contains(id)) ExternalOpen.release(id)
            tracks.keys.retainAll(ids)
            opened.keys.retainAll(ids)
        }

        fun clear() {
            tracks.clear()
            opened.clear()
        }
    }

    companion object {
        @JvmStatic
        fun metadata(track: JSONObject): MediaMetadata {
            val info = TrackInfo.from(track)
            return MediaMetadata.Builder().setTitle(info.titleOr("Onda Player"))
                .setArtist(info.artistOr("")).setAlbumTitle(info.albumOr("")).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()
        }

        @JvmStatic
        @Throws(IOException::class)
        fun sourceUri(context: Context, track: JSONObject): Uri {
            val id = track.optString("id")
            if (!MainActivity.validId(id) || track.optBoolean("video")) throw IOException("Invalid audio track")
            val external = ExternalOpen.uri(id) // "Abrir com Onda"
            if (external != null) return external
            if (track.optBoolean("demo")) {
                val asset = track.optString("asset")
                if (!asset.matches(Regex("audio/(orbita|horizonte|mare)\\.mp3"))) throw IOException("Invalid asset")
                return Uri.parse("asset:///www/" + asset)
            }
            if (NativeMusicFiles.referenced(context, id)) {
                val original = NativeMusicFiles.uri(context, id)
                if (original != null) return original
                val fallback = if (NativeMusicFiles.legacyFallback(context, id)) MainActivity.musicFile(context, id)
                    else OndaVault.file(context, id)
                if (fallback == null || !fallback.isFile) throw FileNotFoundException("Original unavailable")
                return Uri.fromFile(fallback)
            }
            val legacy = MainActivity.musicFile(context, id)
            val file = if (legacy.isFile) legacy else OndaVault.file(context, id)
            if (file == null || !file.isFile) throw FileNotFoundException("Original unavailable")
            return Uri.fromFile(file)
        }
    }
}
