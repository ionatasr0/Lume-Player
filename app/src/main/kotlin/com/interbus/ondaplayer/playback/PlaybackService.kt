package com.interbus.ondaplayer.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.OndaFlacException
import com.interbus.ondaplayer.engine.OndaRenderersFactory
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Serviço de reprodução: ExoPlayer + MediaSession, com os efeitos do Onda Labs. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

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
            }
        })

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(SessionCallback())
            .build()

        scope.launch { OndaSettings.labs.collect { apply(it) } }
        scope.launch {
            while (isActive) {
                tick()
                delay(150)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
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

    /** Timer de dormir e fade de saída. */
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
    }

    private inner class SessionCallback : MediaSession.Callback {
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
    }
}
