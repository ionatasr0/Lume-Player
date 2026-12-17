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
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.wav.WavExtractor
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
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.OndaFlacException
import com.interbus.ondaplayer.engine.OndaFx
import com.interbus.ondaplayer.engine.OndaRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import androidx.media3.inspector.MetadataRetriever
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
    private var systemEffectsUpdate: Job? = null
    private var appliedEq: Pair<Boolean, List<Float>>? = null
    private var appliedBass: Int? = null
    private var lastSave = 0L
    private var pendingResumeSave: Job? = null
    private val playing = MutableStateFlow(false)
    private var fxOutputChangePending = false
    private var fxOutputChange: Job? = null

    /** Normalização (ReplayGain) da música atual: só abaixa, nunca passa de 1. */
    private var gainFactor = 1f
    /** Fade de entrada e de saída: 0..1. */
    private var fadeFactor = 1f

    companion object {
        private const val ACTION_FAVORITE = "onda.FAVORITE"
        private const val ACTION_SHUFFLE = "onda.SHUFFLE"
        private val favoriteCommand = SessionCommand(ACTION_FAVORITE, Bundle.EMPTY)
        private val shuffleCommand = SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY)

        /** O player vive no mesmo processo da interface: usado para reordenar a fila no aleatório. */
        @Volatile internal var exo: ExoPlayer? = null
            private set

        /** Aleatório a partir da atual: ela primeiro, o resto todo embaralhado depois. */
        fun shuffleFromCurrent() {
            val p = exo ?: return
            val count = p.mediaItemCount
            if (count < 2) return
            val cur = p.currentMediaItemIndex.coerceIn(0, count - 1)
            val rest = (0 until count).filter { it != cur }.shuffled()
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder((listOf(cur) + rest).toIntArray(), Random.nextLong()))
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
        OutputRoute.init(this)

        OndaEngine.enabled = OndaSettings.labs.value.engine
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this, OndaRenderersFactory(this))
            .setMediaSourceFactory(DefaultMediaSourceFactory(LumeSource.Factory(this), ExtractorsFactory {
                arrayOf(WavExtractor(), *DefaultExtractorsFactory().createExtractors().filterNot { it is WavExtractor }.toTypedArray())
            }))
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
                // Se o motor Onda falhar num arquivo, volta para o decodificador do sistema e continua.
                var cause: Throwable? = error
                var fromEngine = false
                while (cause != null) {
                    if (cause is LumeReadFailure && !LumeRoutes.avoid(cause.sourceUri)) {
                        LumeRoutes.reject(cause.sourceUri)
                        val index = player.currentMediaItemIndex
                        val position = player.currentPosition
                        player.stop()
                        if (index in 0 until player.mediaItemCount) player.seekTo(index, position)
                        player.prepare()
                        return
                    }
                    if (cause is OndaFlacException) fromEngine = true
                    cause = cause.cause
                }
                if (fromEngine && !OndaEngine.failedThisSession) {
                    OndaEngine.failedThisSession = true
                    OndaEngine.clear()
                    player.prepare()
                    return
                }
                if (fromEngine || isTrackError(error.errorCode)) skipFailedTrack()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                LumeRoutes.display(mediaItem?.localConfiguration?.uri)
                updateNormalization()
                mediaItem?.mediaId?.toLongOrNull()?.let { UserStore.markPlayed(it) }
                refreshButtons()
                if (pendingResumeSave?.isActive != true) saveResume(force = true)
                com.interbus.ondaplayer.widget.OndaWidgetBridge.push(this@PlaybackService, player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing.value = isPlaying
                if (!isPlaying) {
                    fadeFactor = 1f
                    applyVolume()
                }
                com.interbus.ondaplayer.widget.OndaWidgetBridge.push(this@PlaybackService, player)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    LumeRoutes.display(player.currentMediaItem?.localConfiguration?.uri)
                    updateNormalization()
                    scheduleFxOutputChange()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                LumeRoutes.display(player.currentMediaItem?.localConfiguration?.uri)
                updateNormalization()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                // Ao ligar o aleatório, a música atual vira a primeira da ordem sorteada e TODAS as
                // outras vêm depois. (O padrão do Media3 sorteia a fila inteira, e a atual cai no
                // meio: aí só as que sobraram depois dela tocavam.)
                if (shuffleModeEnabled) shuffleFromCurrent()
                refreshButtons()
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_SKIP_SILENCE_ENABLED_CHANGED) &&
                    !events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED)
                ) {
                    com.interbus.ondaplayer.widget.OndaWidgetBridge.followLyrics(this@PlaybackService, player)
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (pendingResumeSave?.isActive == true) return
                pendingResumeSave = scope.launch {
                    delay(300)
                    saveResume(force = true)
                }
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
            .setBitmapLoader(OndaBitmapLoader(this))
            .setMediaButtonPreferences(buttons())
            .build()

        scope.launch { OndaSettings.labs.collect { apply(it) } }
        // Bit perfect: pede ao Android o mixer sem alteração e, enquanto valer, tira EQ, efeitos e normalização.
        scope.launch {
            combine(OndaSettings.playback, OutputRoute.route, OndaEngine.status) { cfg, route, engine ->
                Triple(cfg.bitPerfect && route.kind == OutputRoute.Kind.Usb, engine.sampleRate, engine.floatOutput)
            }.distinctUntilChanged().collect { (wanted, rate, float) ->
                val was = OutputRoute.bitPerfectActive.value
                val now = OutputRoute.applyBitPerfect(this@PlaybackService, wanted, rate, float)
                if (now != was) {
                    apply(OndaSettings.labs.value)
                    applyVolume()
                }
            }
        }
        scope.launch {
            OndaSettings.playback.collect { cfg ->
                player.setHandleAudioBecomingNoisy(cfg.pauseOnDisconnect)
                updateNormalization()
            }
        }
        scope.launch { UserStore.data.collect { refreshButtons() } }
        scope.launch {
            combine(playing, OndaSettings.sleepAt) { isPlaying, sleepAt ->
                isPlaying || sleepAt != null
            }.distinctUntilChanged().collectLatest { needsTick ->
                if (needsTick) {
                    while (isActive) {
                        tick()
                        delay(150)
                    }
                }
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
        com.interbus.ondaplayer.widget.OndaWidgetBridge.stopFollowingLyrics()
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

    private fun isTrackError(code: Int): Boolean = when (code) {
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
        else -> false
    }

    private fun skipFailedTrack() {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        // Mantém a ordem atual, inclusive no aleatório, sem voltar a uma faixa que já falhou.
        val next = timeline.getNextWindowIndex(
            player.currentMediaItemIndex, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled,
        )
        if (next == C.INDEX_UNSET) return
        player.seekToDefaultPosition(next)
        player.prepare()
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
                .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
                .build(),
            CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName(if (liked) "Remover das favoritas" else "Favoritar")
                .setSessionCommand(favoriteCommand)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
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
        if (!force && (pendingResumeSave?.isActive == true || now - lastSave < 5000)) return
        lastSave = now
        val ids = (0 until player.mediaItemCount).take(2000).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        ResumeStore.save(this, ids, player.currentMediaItemIndex, player.currentPosition, player.shuffleModeEnabled)
    }

    /** Efeitos do Onda (uma foto inteira por vez para a thread de áudio) e slowed. */
    private fun applyFx(cfg: LabsConfig) {
        com.interbus.ondaplayer.engine.OndaFx.settings = com.interbus.ondaplayer.engine.FxSettings(
            reverb = cfg.reverb / 100f,
            reverbSize = cfg.reverbSize / 100f,
            reverbDamp = cfg.reverbDamp / 100f,
            reverbPreDelayMs = cfg.reverbPreDelay.toFloat(),
            surround = cfg.surround,
            surroundSpeed = cfg.surroundSpeed / 100f,
            surroundDepth = cfg.surroundDepth / 100f,
            funMode = cfg.funMode,
            proEq = cfg.proEq,
            proGains = cfg.proGains.toFloatArray(),
            crossfeed = cfg.crossfeed,
            night = cfg.night,
            vintage = cfg.vintage,
            width = cfg.width / 100f,
            karaoke = cfg.karaoke,
            reverbType = cfg.reverbType,
            echo = cfg.echo / 100f,
            echoTimeMs = cfg.echoTime.toFloat(),
            echoFeedback = cfg.echoFeedback / 100f,
            chorus = cfg.chorus / 100f,
            exciter = cfg.exciter / 100f,
            deEsser = cfg.deEsser / 100f,
            toneBass = cfg.toneBass.toFloat(),
            toneTreble = cfg.toneTreble.toFloat(),
        )
        // Nightcore manda na velocidade; senão vale o slowed.
        val speed = when {
            cfg.funMode == com.interbus.ondaplayer.engine.OndaFx.FUN_NIGHTCORE -> 1.25f
            cfg.slowed -> (cfg.slowSpeed / 100f).coerceIn(0.5f, 1f)
            else -> 1f
        }
        val forceInt16 = speed != 1f
        if (OndaFx.forceInt16 != forceInt16) {
            OndaFx.forceInt16 = forceInt16
            fxOutputChangePending = true
            scheduleFxOutputChange()
        }
        if (player.playbackParameters.speed != speed || player.playbackParameters.pitch != speed) {
            player.playbackParameters = androidx.media3.common.PlaybackParameters(speed, speed)
        }
    }

    private fun scheduleFxOutputChange() {
        if (!fxOutputChangePending || player.playbackState != Player.STATE_READY) return
        fxOutputChange?.cancel()
        fxOutputChange = scope.launch {
            // Agrupa mudanças rápidas e espera a preparação atual terminar antes de reabrir.
            delay(150)
            if (player.playbackState != Player.STATE_READY) return@launch
            fxOutputChangePending = false
            if (!OndaFx.needsReconfigure() || player.mediaItemCount == 0) return@launch
            val index = player.currentMediaItemIndex
            val position = player.currentPosition
            player.stop()
            player.seekTo(index, position)
            player.prepare()
        }
    }

    /** Com o bit perfect ativo nada mexe no sinal: EQ, graves, efeitos, slowed e fade ficam de fora. */
    private fun effectiveLabs(cfg: LabsConfig): LabsConfig =
        if (OutputRoute.bitPerfectActive.value) LabsConfig(engine = cfg.engine, eqEnabled = false) else cfg

    private fun apply(raw: LabsConfig) {
        val cfg = effectiveLabs(raw)
        OndaEngine.enabled = cfg.engine
        player.skipSilenceEnabled = cfg.skipSilence
        applyFx(cfg)
        scheduleSystemEffects(cfg)
    }

    private fun scheduleSystemEffects(cfg: LabsConfig) {
        val eq = (cfg.eqEnabled && !cfg.proEq) to cfg.gains
        val bass = if (cfg.eqEnabled) cfg.bass.coerceIn(0, 1000) else 0
        if ((equalizer == null || eq == appliedEq) && (bassBoost == null || bass == appliedBass)) return
        if (systemEffectsUpdate?.isActive == true) return
        systemEffectsUpdate = scope.launch {
            delay(40)
            applySystemEffects(effectiveLabs(OndaSettings.labs.value))
        }
    }

    private fun applySystemEffects(cfg: LabsConfig) {
        val eqConfig = (cfg.eqEnabled && !cfg.proEq) to cfg.gains
        if (eqConfig != appliedEq) equalizer?.let { eq ->
            runCatching {
                if (!eqConfig.first) eq.setEnabled(false)
                if (appliedEq?.second != cfg.gains) {
                    val range = eq.bandLevelRange
                    for (band in 0 until eq.numberOfBands.toInt()) {
                        val hz = eq.getCenterFreq(band.toShort()) / 1000f
                        val mb = (cfg.gainAt(hz) * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                        eq.setBandLevel(band.toShort(), mb.toShort())
                    }
                }
                if (eqConfig.first) eq.setEnabled(true)
                appliedEq = eqConfig
            }
        }
        val strength = if (cfg.eqEnabled) cfg.bass.coerceIn(0, 1000) else 0
        if (strength != appliedBass) bassBoost?.let { bb ->
            runCatching {
                if (bb.strengthSupported) bb.setStrength(strength.toShort())
                bb.setEnabled(strength > 0)
                appliedBass = strength
            }
        }
    }

    // A ponte PCM não carrega tags. Ler só o cabeçalho original em paralelo,
    // cancelando a consulta se outra faixa ou modo assumir a sessão.
    private var normalizationJob: Job? = null
    private var normalizationKey: Pair<android.net.Uri, com.interbus.ondaplayer.data.NormalizeMode>? = null
    private fun updateNormalization() {
        val mode = OndaSettings.playback.value.normalize
        val uri = player.currentMediaItem?.localConfiguration?.uri
        if (uri == null || mode == com.interbus.ondaplayer.data.NormalizeMode.Off || !LumeRoutes.active(uri)) {
            normalizationJob?.cancel()
            normalizationKey = null
            gainFactor = ReplayGain.factor(player.currentTracks, mode)
            applyVolume()
            return
        }
        val key = uri to mode
        if (normalizationKey == key) return
        normalizationJob?.cancel()
        normalizationKey = key
        gainFactor = 1f
        applyVolume()
        normalizationJob = scope.launch {
            val factor = runCatching {
                MetadataRetriever.Builder(this@PlaybackService, MediaItem.fromUri(uri)).build().use { reader ->
                    val groups = reader.retrieveTrackGroups().await()
                    val tags = mutableListOf<androidx.media3.common.Metadata>()
                    for (i in 0 until groups.length) {
                        val group = groups.get(i)
                        if (group.type == C.TRACK_TYPE_AUDIO) {
                            for (j in 0 until group.length) group.getFormat(j).metadata?.let { tags.add(it) }
                        }
                    }
                    ReplayGain.originalFactor(tags, mode)
                }
            }.getOrDefault(1f)
            if (isActive && normalizationKey == key && player.currentMediaItem?.localConfiguration?.uri == uri) {
                gainFactor = factor
                applyVolume()
            }
        }
    }

    private fun applyVolume() {
        val v = if (OutputRoute.bitPerfectActive.value) 1f else (gainFactor * fadeFactor).coerceIn(0f, 1f)
        if (kotlin.math.abs(player.volume - v) > 0.001f) player.volume = v
    }

    /** Timer de dormir, fades e posição salva para a retomada. */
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
        if (player.isPlaying && duration != C.TIME_UNSET && duration > cfg.fadeSeconds * 3000L && fadeMs > 0) {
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
            }
            val occupied = (0 until player.mediaItemCount).mapNotNull { QueueIdentity.key(player.getMediaItemAt(it)) }.toSet()
            return Futures.immediateFuture(QueueIdentity.unique(resolved, occupied).toMutableList())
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
                    future.set(MediaSession.MediaItemsWithStartPosition(QueueIdentity.unique(saved.items), saved.index, saved.positionMs))
                } else {
                    future.setException(UnsupportedOperationException("Nada para retomar"))
                }
            }
            return future
        }
    }
}
