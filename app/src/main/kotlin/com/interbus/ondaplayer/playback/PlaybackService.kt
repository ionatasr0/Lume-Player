package com.interbus.ondaplayer.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.data.albumArtUri
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.OndaFlacException
import com.interbus.ondaplayer.engine.OndaRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Serviço de reprodução: ExoPlayer + MediaSession, efeitos do Onda Labs, notificação e retomada. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var lastSave = 0L

    companion object {
        private const val ACTION_FAVORITE = "onda.FAVORITE"
        private const val ACTION_SHUFFLE = "onda.SHUFFLE"
        private val favoriteCommand = SessionCommand(ACTION_FAVORITE, Bundle.EMPTY)
        private val shuffleCommand = SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY)

        /** O player vive no mesmo processo da interface: usado para reordenar a fila no aleatório. */
        @Volatile internal var exo: ExoPlayer? = null
            private set

        /** Define a ordem do aleatório: o que já tocou, a atual e, depois, [upcoming] nesta ordem. */
        fun setUpcomingShuffleOrder(upcoming: List<Int>) {
            val p = exo ?: return
            val tl = p.currentTimeline
            if (tl.isEmpty) return
            val count = p.mediaItemCount
            val cur = p.currentMediaItemIndex
            val before = ArrayList<Int>()
            var i = tl.getFirstWindowIndex(true)
            var guard = 0
            while (i != C.INDEX_UNSET && i != cur && guard++ < count) {
                before += i
                i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            val used = HashSet<Int>(before).apply { add(cur); addAll(upcoming) }
            val rest = (0 until count).filter { it !in used }
            val order = (before + cur + upcoming.filter { it in 0 until count && it != cur } + rest).distinct()
            if (order.size != count) return
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
        }
    }

    override fun onCreate() {
        super.onCreate()
        OndaSettings.init(this)
        UserStore.init(this)

        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this, OndaRenderersFactory(this))
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exo = player

        val sessionId = (getSystemService(AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
        player.audioSessionId = sessionId
        equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, sessionId) }.getOrNull()

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Se o motor Onda falhar num FLAC, volta para o decodificador do sistema e continua.
                var cause: Throwable? = error
                var fromEngine = false
                while (cause != null) {
                    if (cause is OndaFlacException) fromEngine = true
                    cause = cause.cause
                }
                if (fromEngine && !OndaEngine.failedThisSession) {
                    OndaEngine.failedThisSession = true
                    OndaEngine.clear()
                    val pos = player.currentPosition
                    player.prepare()
                    player.seekTo(pos)
                    player.play()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                player.volume = 1f
                mediaItem?.mediaId?.toLongOrNull()?.let { UserStore.markPlayed(it) }
                refreshButtons()
                saveResume(force = true)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshButtons()

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = saveResume(force = true)
        })

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(SessionCallback())
            .setMediaButtonPreferences(buttons())
            .build()

        scope.launch { OndaSettings.labs.collect { apply(it) } }
        scope.launch { UserStore.data.collect { refreshButtons() } }
        scope.launch {
            while (isActive) {
                tick()
                delay(150)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveResume(force = true)
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        saveResume(force = true)
        exo = null
        scope.cancel()
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // ── Notificação: favoritar e aleatório ao lado dos controles ──

    private fun buttons(): List<CommandButton> {
        val id = if (::player.isInitialized) player.currentMediaItem?.mediaId?.toLongOrNull() else null
        val liked = id != null && id in UserStore.data.value.favorites
        val shuffle = ::player.isInitialized && player.shuffleModeEnabled
        return listOf(
            CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(if (shuffle) "Aleatório ligado" else "Aleatório")
                .setSessionCommand(shuffleCommand)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY)
                .build(),
            CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (liked) "Remover das favoritas" else "Favoritar")
                .setSessionCommand(favoriteCommand)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY)
                .build(),
        )
    }

    private fun refreshButtons() {
        runCatching { session?.setMediaButtonPreferences(buttons()) }
    }

    // ── Retomada: o sistema (central de controle, fone, carro) pode recomeçar a última fila ──

    private fun saveResume(force: Boolean = false) {
        if (!::player.isInitialized || player.mediaItemCount == 0) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 5000) return
        lastSave = now
        val ids = (0 until player.mediaItemCount).take(1000).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        getSharedPreferences("onda_resume", Context.MODE_PRIVATE).edit()
            .putString("ids", ids.joinToString(","))
            .putInt("index", player.currentMediaItemIndex.coerceIn(0, (ids.size - 1).coerceAtLeast(0)))
            .putLong("position", player.currentPosition.coerceAtLeast(0))
            .putBoolean("shuffle", player.shuffleModeEnabled)
            .apply()
    }

    private fun loadResume(): MediaSession.MediaItemsWithStartPosition? {
        val prefs = getSharedPreferences("onda_resume", Context.MODE_PRIVATE)
        val ids = prefs.getString("ids", null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return null
        val items = queryItems(ids)
        if (items.isEmpty()) return null
        val wantedIndex = prefs.getInt("index", 0)
        val wantedId = ids.getOrNull(wantedIndex)?.toString()
        val index = items.indexOfFirst { it.mediaId == wantedId }.let { if (it < 0) 0 else it }
        val position = if (index >= 0 && items.getOrNull(index)?.mediaId == wantedId) prefs.getLong("position", 0L) else 0L
        return MediaSession.MediaItemsWithStartPosition(items, index, position)
    }

    @Suppress("DEPRECATION")
    private fun queryItems(ids: List<Long>): List<MediaItem> {
        val found = HashMap<Long, MediaItem>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
        )
        runCatching {
            ids.chunked(400).forEach { chunk ->
                val sel = "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})"
                contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, sel, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val albumId = c.getLong(4)
                        found[id] = MediaItem.Builder()
                            .setMediaId(id.toString())
                            .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(c.getString(1))
                                    .setArtist(c.getString(2)?.takeIf { it != "<unknown>" } ?: "Artista desconhecido")
                                    .setAlbumTitle(c.getString(3))
                                    .setArtworkUri(albumArtUri(albumId))
                                    .setExtras(Bundle().apply { putLong(Playback.EXTRA_ALBUM, albumId) })
                                    .build(),
                            )
                            .build()
                    }
                }
            }
        }
        return ids.mapNotNull { found[it] }
    }

    private fun apply(cfg: LabsConfig) {
        OndaEngine.enabled = cfg.engine
        player.skipSilenceEnabled = cfg.skipSilence
        equalizer?.let { eq ->
            runCatching {
                eq.setEnabled(cfg.eqEnabled)
                val range = eq.bandLevelRange
                val bands = eq.numberOfBands.toInt()
                for (b in 0 until bands) {
                    val hz = eq.getCenterFreq(b.toShort()) / 1000f
                    val mb = (cfg.gainAt(hz) * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(b.toShort(), mb.toShort())
                }
            }
        }
        bassBoost?.let { bb ->
            runCatching {
                bb.setEnabled(cfg.eqEnabled && cfg.bass > 0)
                if (bb.strengthSupported) bb.setStrength(cfg.bass.coerceIn(0, 1000).toShort())
            }
        }
    }

    /** Timer de dormir, fade de saída e posição salva para a retomada. */
    private fun tick() {
        val sleepAt = OndaSettings.sleepAt.value
        if (sleepAt != null && System.currentTimeMillis() >= sleepAt) {
            player.pause()
            OndaSettings.setSleepTimer(null)
        }
        val cfg = OndaSettings.labs.value
        val duration = player.duration
        if (cfg.fadeOut && player.isPlaying && duration != C.TIME_UNSET && duration > cfg.fadeSeconds * 3000L) {
            val fadeMs = cfg.fadeSeconds * 1000L
            val remaining = duration - player.currentPosition
            player.volume = if (remaining < fadeMs) (remaining.toFloat() / fadeMs).coerceIn(0.03f, 1f) else 1f
        } else if (player.volume != 1f && !cfg.fadeOut) {
            player.volume = 1f
        }
        if (player.isPlaying) saveResume()
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(favoriteCommand)
                        .add(shuffleCommand)
                        .build(),
                )
                .setMediaButtonPreferences(buttons())
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_FAVORITE -> player.currentMediaItem?.mediaId?.toLongOrNull()?.let { UserStore.toggleFavorite(it) }
                ACTION_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
            }
            refreshButtons()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                val id = item.mediaId.toLongOrNull()
                if (item.localConfiguration != null || id == null) item
                else item.buildUpon()
                    .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                    .build()
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch(Dispatchers.IO) {
                val result = runCatching { loadResume() }.getOrNull()
                if (result != null) {
                    val shuffle = getSharedPreferences("onda_resume", Context.MODE_PRIVATE).getBoolean("shuffle", false)
                    launch(Dispatchers.Main) { player.shuffleModeEnabled = shuffle }
                    future.set(result)
                } else {
                    future.setException(UnsupportedOperationException("Nada para retomar"))
                }
            }
            return future
        }
    }
}
