package com.interbus.ondaplayer.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.interbus.ondaplayer.playback.NotificationActions.ACTION_FAVORITE
import com.interbus.ondaplayer.playback.NotificationActions.ACTION_SHUFFLE
import com.interbus.ondaplayer.playback.NotificationActions.favoriteCommand
import com.interbus.ondaplayer.playback.NotificationActions.shuffleCommand
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.flow.AppFlowSources
import com.interbus.ondaplayer.flow.FlowCandidateProvider
import com.interbus.ondaplayer.flow.FlowQueueCoordinator
import com.interbus.ondaplayer.flow.FlowQueueTag
import com.interbus.ondaplayer.flow.FlowStore
import com.interbus.ondaplayer.flow.FlowTrack
import com.interbus.ondaplayer.flow.OndaFlow
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.online.OnlineAvailability
import com.interbus.ondaplayer.online.OnlineDataSources
import com.interbus.ondaplayer.online.OnlineDiagnostics
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.online.OnlineTrack
import androidx.media3.datasource.HttpDataSource
import com.interbus.ondaplayer.data.albumArtUri
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.allowsSystemDecoderFallback
import com.interbus.ondaplayer.engine.OndaRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlin.random.Random

/** Serviço de reprodução: ExoPlayer + MediaSession, efeitos do Onda Labs, notificação e retomada. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var shuffleController: FreshShuffleController
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastSave = 0L
    /** Normalização (ReplayGain) da música atual: só abaixa, nunca passa de 1. */
    private var gainFactor = 1f
    /** Fade de entrada e de saída: 0..1. */
    private var fadeFactor = 1f
    /** Músicas online cuja URL está sendo resolvida antes de a fila chegar nelas. */
    private val prefetching = HashSet<String>()
    private var retryOnline: Job? = null
    private var retryItem: String? = null
    private var onlineAttempts = 0
    private var failurePositionMs = 0L
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    companion object {
        /** O player vive no mesmo processo da interface: usado para reordenar a fila no aleatório. */
        @Volatile internal var exo: ExoPlayer? = null
            private set
        /** O Onda Flow (fila manual + automática) do serviço ativo. */
        @Volatile internal var flow: FlowQueueCoordinator? = null
            private set

        internal var updatingReferences=false
            private set
        private var onReferencesChanged:(()->Unit)?=null
        internal fun updateFileReferences(block:()->Unit) {
            val previous=updatingReferences
            updatingReferences=true
            try {block()} finally {updatingReferences=previous;if(!previous) onReferencesChanged?.invoke()}
        }
        internal fun setFullShuffleOrder(order:List<Int>) {
            val p=exo ?: return
            if(p.mediaItemCount==0 || order.size!=p.mediaItemCount || order.toSet().size!=order.size || order.any{it !in 0 until p.mediaItemCount}) return
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(),Random.nextLong()))
        }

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
            val next=upcoming.filter {it in 0 until count && it!=cur}.distinct()
            // A newly inserted item may have been shuffled before the current track.
            // Its requested upcoming placement must take precedence over that random insertion.
            val stableBefore=before.filterNot {it in next}
            val used=HashSet<Int>(stableBefore).apply{add(cur);addAll(next)}
            val rest=(0 until count).filter{it !in used}
            val order=stableBefore+cur+next+rest
            if (order.size != count) return
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
        }
    }

    override fun onCreate() {
        super.onCreate()
        OndaSettings.init(this)
        com.interbus.ondaplayer.online.OnlineQuality.attach(this)
        UserStore.init(this)
        OnlineStore.init(this)
        com.interbus.ondaplayer.data.AccountStore.init(this)
        FlowStore.init(this)

        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        // Um único ExoPlayer para as duas origens: content:// (motor local, FLAC do Onda incluído)
        // e onda-online:// (stream resolvido na hora). A fila mistura as duas sem trocar de motor.
        player = ExoPlayer.Builder(this, OndaRenderersFactory(this))
            .setMediaSourceFactory(OnlineDataSources.mediaSourceFactory(this))
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            // Stream online com a tela desligada precisa segurar também o Wi-Fi, não só a CPU.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exo = player
        shuffleController = FreshShuffleController(player)
        // Onda Flow: fila manual com prioridade, recomendações depois dela, aprendizado local.
        flow = FlowQueueCoordinator(
            player = player,
            scope = scope,
            provider = FlowCandidateProvider(AppFlowSources()),
            settings = { FlowStore.settings.value },
            profile = { FlowStore.profile.value },
            favorites = {
                UserStore.data.value.favorites.map { it.toString() }.toSet() +
                    OnlineStore.data.value.favorites.map { OnlineIds.mediaId(it) }
            },
            record = { FlowStore.record(it) },
            shuffleOrder = { setUpcomingShuffleOrder(it) },
        ).also { it.attach(); OndaFlow.coordinator = it }
        onReferencesChanged={saveResume(force=true);refreshButtons()}

        val sessionId = (getSystemService(AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
        player.audioSessionId = sessionId

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Faixa online indisponível (ou o travamento esperando por ela): pula, sem congelar.
                if (skipUnavailable(stuck = UnavailableSkip.isStuck(error))) return
                val current = player.currentMediaItem
                val onlineId = OnlineIds.videoId(current?.mediaId)
                if (onlineId != null) {
                    retryOnline?.cancel()
                    if (retryItem != onlineId) { retryItem = onlineId; onlineAttempts = 0 }
                    val recovery = onlineRetry(error, onlineAttempts)
                    val http = error.onlineCauses().filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                    OnlineDiagnostics.record(onlineId, category = if (recovery == null) "TERMINAL" else "RETRY",
                        http = http?.responseCode, attempt = onlineAttempts)
                    if (recovery == null) return
                    onlineAttempts++
                    failurePositionMs = player.currentPosition
                    // HTTP rejection is invalidated atomically by the source that owns the rejected URL.
                    if (recovery.renew && http == null) OnlineDataSources.forget(current?.localConfiguration?.uri, recovery.excludeClient)
                    val index = player.currentMediaItemIndex
                    val pos = player.currentPosition
                    val shouldPlay = player.playWhenReady
                    retryOnline = scope.launch {
                        delay(recovery.delayMs)
                        if (player.currentMediaItem != current || player.currentMediaItemIndex != index ||
                            player.currentPosition != pos || player.playerError != error || player.playWhenReady != shouldPlay) return@launch
                        player.seekTo(index, pos)
                        player.prepare()
                        player.playWhenReady = shouldPlay
                    }
                    return
                }
                // Falha operacional pode usar o sistema; frame rejeitado por
                // integridade/escala mantém o erro, sem tentar reproduzi-lo de novo.
                if (allowsSystemDecoderFallback(error) && !OndaEngine.failedThisSession) {
                    OndaEngine.failedThisSession = true
                    OndaEngine.clear()
                    val pos = player.currentPosition
                    player.prepare()
                    player.seekTo(pos)
                    player.play()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                gainFactor = 1f
                applyVolume()
                prefetchNext()
                if (UnavailableSkip.isUnavailable(player, player.currentMediaItemIndex)) skipUnavailable()
                retryOnline?.cancel()
                if (retryItem != OnlineIds.videoId(mediaItem?.mediaId)) {
                    retryItem = OnlineIds.videoId(mediaItem?.mediaId)
                    onlineAttempts = 0
                }
                // Restaurar a fila ao reabrir não é ouvir: sem play pedido, não conta no histórico.
                val restoring = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && !player.playWhenReady
                if(!updatingReferences) {
                    // Ajustes › Início e histórico › Pausar histórico.
                    if (!restoring && !OndaSettings.online.value.historyPaused) {
                        mediaItem?.mediaId?.toLongOrNull()?.let { UserStore.markPlayed(it) }
                        OnlineIds.videoId(mediaItem?.mediaId)?.let { id ->
                            mediaItem?.let { OnlineTrack.fromMediaItem(it) }?.let { OnlineStore.remember(listOf(it)) }
                            OnlineStore.markPlayed(id)
                        }
                    }
                    refreshButtons()
                    saveResume(force = true)
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                val cfg = OndaSettings.labs.value
                if (cfg.bitPerfect && playbackParameters != PlaybackParameters.DEFAULT) player.playbackParameters = PlaybackParameters.DEFAULT
            }

            override fun onTracksChanged(tracks: Tracks) {
                gainFactor = ReplayGain.factor(tracks, OndaSettings.playback.value.normalize)
                applyVolume()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshButtons()

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if(!updatingReferences) saveResume(force = true)
                prefetchNext()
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
            .setMediaButtonPreferences(buttons())
            .build()

        watchNetwork()

        scope.launch { OndaSettings.labs.collect { apply(it) } }
        scope.launch {
            OndaSettings.playback.collect { cfg ->
                player.setHandleAudioBecomingNoisy(cfg.pauseOnDisconnect)
                gainFactor = ReplayGain.factor(player.currentTracks, cfg.normalize)
                applyVolume()
            }
        }
        scope.launch { UserStore.data.collect { refreshButtons() } }
        scope.launch { OnlineStore.data.collect { refreshButtons() } }
        scope.launch {
            while (isActive) {
                tick()
                // Tocou bem por um tempo depois da falha: a próxima queda ganha tentativas novas.
                if (onlineAttempts > 0 && player.isPlaying && player.currentPosition - failurePositionMs > 10_000) onlineAttempts = 0
                delay(150)
            }
        }
    }

    /** A internet voltou (ou trocou de Wi-Fi para dados): retoma na hora a faixa que caiu. */
    private fun watchNetwork() {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch {
                    val error = player.playerError ?: return@launch
                    if (OnlineIds.videoId(player.currentMediaItem?.mediaId) == null || !player.playWhenReady ||
                        !resumesOnNetwork(error)) return@launch
                    retryOnline?.cancel()
                    onlineAttempts = 0
                    player.prepare()
                }
            }
        }
        runCatching {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback)
            networkCallback = callback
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
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        networkCallback = null
        onReferencesChanged=null
        scope.cancel()
        flow?.release()
        if (OndaFlow.coordinator === flow) OndaFlow.coordinator = null
        flow = null
        shuffleController.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // ── Notificação: favoritar e aleatório ao lado dos controles ──

    private fun buttons(): List<CommandButton> {
        val mediaId = if (::player.isInitialized) player.currentMediaItem?.mediaId else null
        val id = mediaId?.toLongOrNull()
        val onlineId = OnlineIds.videoId(mediaId)
        val liked = (id != null && id in UserStore.data.value.favorites) ||
            (onlineId != null && OnlineStore.data.value.isFavorite(onlineId))
        val shuffle = ::player.isInitialized && player.shuffleModeEnabled
        return NotificationActions.buttons(liked, shuffle)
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
        val ids = (0 until player.mediaItemCount).take(2000).map { player.getMediaItemAt(it).mediaId }
        val auto = ids.indices.filter { FlowQueueTag.isAuto(player.getMediaItemAt(it)) }
        ResumeStore.saveQueue(this, ids, player.currentMediaItemIndex, player.currentPosition, player.shuffleModeEnabled, auto = auto)
        OnlineIds.videoId(player.currentMediaItem?.mediaId)?.let { OnlineStore.saveResume(it, player.currentPosition) }
    }

    private fun apply(cfg: LabsConfig) {
        OndaEngine.enabled = cfg.engine
        player.skipSilenceEnabled = cfg.skipSilence && !cfg.bitPerfect
        val speed = com.interbus.ondaplayer.engine.PlaybackSpeed.effective(cfg.speed, cfg.bitPerfect)
        val parameters = PlaybackParameters(speed, speed)
        if (player.playbackParameters != parameters) player.playbackParameters = parameters
        applyVolume()
    }

    /** Normalização × fades. Bit-perfect: volume sempre 1, nada mexe no sinal. */
    private fun applyVolume() {
        val v = if (OndaSettings.labs.value.bitPerfect) 1f else (gainFactor * fadeFactor).coerceIn(0f, 1f)
        if (kotlin.math.abs(player.volume - v) > 0.001f) player.volume = v
    }

    /** Timer de dormir, fade de saída e posição salva para a retomada. */
    private fun tick() {
        val sleepAt = OndaSettings.sleepAt.value
        if (sleepAt != null && System.currentTimeMillis() >= sleepAt) {
            player.pause()
            OndaSettings.setSleepTimer(null)
        }
        val cfg = OndaSettings.labs.value
        val fadeIn = OndaSettings.playback.value.fadeIn
        val duration = player.duration
        val fadeMs = cfg.fadeSeconds * 1000L
        var fade = 1f
        if (!cfg.bitPerfect && player.isPlaying && duration != C.TIME_UNSET && duration > cfg.fadeSeconds * 3000L && fadeMs > 0) {
            val pos = player.currentPosition
            if (cfg.fadeOut) {
                val remaining = duration - pos
                if (remaining < fadeMs) fade = minOf(fade, (remaining.toFloat() / fadeMs).coerceIn(0.03f, 1f))
            }
            if (fadeIn && pos < fadeMs) fade = minOf(fade, (pos.toFloat() / fadeMs).coerceIn(0.03f, 1f))
        }
        fadeFactor = fade
        applyVolume()
        if (player.isPlaying) saveResume()
        // A próxima já se sabe indisponível: no fim desta, vai direto para a seguinte tocável.
        if (player.playWhenReady && player.mediaItemCount > 1) skipUnavailable()
    }

    /**
     * Resolve a URL da próxima música online enquanto a atual toca. A troca fica mais rápida e,
     * se a próxima for indisponível, o app descobre antes de chegar nela.
     */
    private fun prefetchNext() {
        if (!::player.isInitialized || player.mediaItemCount < 2) return
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return
        val id = OnlineIds.videoId(player.getMediaItemAt(next).mediaId) ?: return
        val resolver = OnlineDataSources.resolver
        if (resolver.cached(id) != null || OnlineAvailability.isUnavailable(id) || !prefetching.add(id)) return
        scope.launch {
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) { resolver.resolve(id) }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (_: Exception) {
                // Indisponível fica registrado pelo resolvedor; erro de rede será tentado de novo ao tocar.
            } finally {
                prefetching.remove(id)
            }
        }
    }

    /** Pula faixas online indisponíveis no caminho. Devolve true se mudou de faixa. */
    private fun skipUnavailable(stuck: Boolean = false): Boolean {
        val target = UnavailableSkip.target(player, stuck) ?: return false
        val play = player.playWhenReady || stuck
        OnlineDiagnostics.record(OnlineIds.videoId(player.getMediaItemAt(target).mediaId) ?: "local", category = "SKIP_UNAVAILABLE")
        player.seekTo(target, 0L)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.playWhenReady = play
        return true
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
                ACTION_FAVORITE -> {
                    val item = player.currentMediaItem
                    val localId = item?.mediaId?.toLongOrNull()
                    val online = item?.let { OnlineTrack.fromMediaItem(it) }
                    val wasFavorite = (localId != null && localId in UserStore.data.value.favorites) ||
                        (online != null && OnlineStore.data.value.isFavorite(online.videoId))
                    localId?.let { UserStore.toggleFavorite(it) }
                    online?.let { OnlineStore.toggleFavorite(it) }
                    item?.let { OndaFlow.onFavoriteToggled(FlowTrack.of(it), favorite = !wasFavorite) }
                }
                ACTION_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            refreshButtons()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            // Controladores externos (Auto, assistente, retomada) podem mandar só o mediaId:
            // número → MediaStore; "yt:<videoId>" → URI estável do stream online.
            val resolved = mediaItems.map { item ->
                val id = item.mediaId.toLongOrNull()
                val onlineId = OnlineIds.videoId(item.mediaId)
                when {
                    item.localConfiguration != null -> item
                    id != null -> item.buildUpon().setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)).build()
                    onlineId != null -> item.buildUpon().setUri(OnlineIds.streamUri(onlineId)).build()
                    else -> item
                }
            }.toMutableList()
            val occupied=(0 until player.mediaItemCount).mapNotNull { QueueIdentity.key(player.getMediaItemAt(it)) }.toSet()
            return Futures.immediateFuture(QueueIdentity.unique(resolved,occupied).toMutableList())
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch(Dispatchers.IO) {
                val saved = runCatching { ResumeStore.load(this@PlaybackService) }.getOrNull()
                if (saved != null) {
                    launch(Dispatchers.Main) { player.shuffleModeEnabled = saved.shuffle }
                    future.set(MediaSession.MediaItemsWithStartPosition(saved.items, saved.index, saved.positionMs))
                } else {
                    future.setException(UnsupportedOperationException("Nada para retomar"))
                }
            }
            return future
        }
    }
}

