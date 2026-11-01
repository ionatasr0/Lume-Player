package com.interbus.ondaplayer.audio.engine

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.interbus.ondaplayer.audio.api.AudioEngineState
import com.interbus.ondaplayer.audio.api.AudioTrackRef
import com.interbus.ondaplayer.audio.api.OndaAudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Standalone playback owner. No dependency on MainActivity, WebView, library, playlist or old DSP.
 * Construct and release on Android main thread; expose a single Media3 Player for MediaSession.
 */
@OptIn(UnstableApi::class)
class OndaAudioEngineRuntime private constructor(context: Context) : OndaAudioEngine {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(AudioEngineState())
    override val state: StateFlow<AudioEngineState> = _state
    private var ticker: Job? = null
    private var released = false

    private val playback = ExoPlayer.Builder(context.applicationContext, NativeFlacRenderers(context.applicationContext))
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    /** Intended only for the new MediaSessionService or a Media3 controller adapter. */
    val media3Player: Player get() = playback

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            updateTicker()
        }
    }

    init {
        playback.addListener(listener)
        publish()
    }

    override suspend fun load(items: List<AudioTrackRef>, startIndex: Int, startPositionMs: Long) =
        withContext(Dispatchers.Main.immediate) {
            check(!released) { "Audio engine was released" }
            require(startPositionMs >= 0) { "Negative start position" }
            require(items.isNotEmpty() && startIndex in items.indices) { "Invalid audio queue" }
            val ids = HashSet<String>()
            val mediaItems = items.map { item ->
                require(item.id.isNotBlank() && ids.add(item.id)) { "Track IDs must be nonempty and unique" }
                val uri = Uri.parse(item.uri)
                require(uri.scheme == "content" || uri.scheme == "file") { "Only local content/file URIs are supported" }
                MediaItem.Builder().setMediaId(item.id).setUri(uri).build()
            }
            playback.setMediaItems(mediaItems, startIndex, startPositionMs)
            playback.prepare()
            publish()
        }

    override fun play() = main { playback.play() }
    override fun pause() = main { playback.pause() }
    override fun seekTo(positionMs: Long) {
        require(positionMs >= 0) { "Negative seek position" }
        main { playback.seekTo(positionMs); publish() }
    }
    override fun skipNext() = main { if (playback.hasNextMediaItem()) playback.seekToNextMediaItem() }
    override fun skipPrevious() = main { if (playback.hasPreviousMediaItem()) playback.seekToPreviousMediaItem() }

    private fun main(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!released) action()
        } else handler.post { if (!released) action() }
    }

    private fun publish() {
        if (released) return
        val duration = playback.duration.takeIf { it != C.TIME_UNSET && it >= 0 } ?: 0L
        _state.value = AudioEngineState(
            currentTrackId = playback.currentMediaItem?.mediaId,
            playing = playback.isPlaying,
            positionMs = playback.currentPosition.coerceAtLeast(0),
            durationMs = duration,
            error = playback.playerError?.message
        )
    }

    private fun updateTicker() {
        ticker?.cancel()
        ticker = null
        if (playback.isPlaying) {
            ticker = scope.launch {
                while (true) {
                    delay(500L)
                    publish()
                }
            }
        }
    }

    override fun release() = main {
        released = true
        ticker?.cancel()
        scope.cancel()
        playback.removeListener(listener)
        playback.release()
        _state.value = AudioEngineState()
    }

    companion object {
        /** One runtime per playback owner. Do not create a second runtime while a session is active. */
        fun create(context: Context): OndaAudioEngineRuntime {
            check(Looper.myLooper() == Looper.getMainLooper()) { "Create the audio engine on Android main thread" }
            return OndaAudioEngineRuntime(context)
        }
    }
}

/** Native FLAC gets priority; MediaCodec keeps other audio formats. No silent FLAC fallback. */
@OptIn(UnstableApi::class)
internal class NativeFlacRenderers(context: Context) : DefaultRenderersFactory(context) {
    private val stats = OndaFlacRendererStats()

    override fun buildAudioRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean, audioSink: AudioSink, eventHandler: Handler,
        eventListener: AudioRendererEventListener, out: ArrayList<Renderer>
    ) {
        out.add(OndaFlacAudioRenderer(
            eventHandler, eventListener, OndaFlacAudioSink.create(context, stats), stats
        ))
        val nonFlacCodecs = MediaCodecSelector { mime, secure, tunneling ->
            if (MimeTypes.AUDIO_FLAC.equals(mime, true)) emptyList()
            else mediaCodecSelector.getDecoderInfos(mime, secure, tunneling)
        }
        super.buildAudioRenderers(
            context, extensionRendererMode, nonFlacCodecs,
            enableDecoderFallback, audioSink, eventHandler, eventListener, out
        )
    }
}
