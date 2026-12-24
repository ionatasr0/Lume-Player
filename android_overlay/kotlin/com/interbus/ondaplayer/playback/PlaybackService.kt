package com.interbus.ondaplayer.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.view.KeyEvent
import androidx.core.graphics.scale
import com.jonatas.lume_mini.ArtPicks
import com.jonatas.lume_mini.ArtSource
import com.jonatas.lume_mini.FloatingActivity
import com.jonatas.lume_mini.MainActivity
import com.jonatas.lume_mini.R
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.NormalizeMode
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.engine.FxSettings
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.engine.OndaFx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Serviço de reprodução: mantém o processo vivo com a tela apagada, mostra a notificação e a
 * sessão de mídia (tela de bloqueio, fone, carro) e cuida dos efeitos do sistema, do volume
 * (normalização, fades, timer de dormir) e da posição salva para a retomada.
 * Quem toca é o [OndaPlayer]; aqui não há Media3.
 */
class PlaybackService : Service() {
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var systemEffectsUpdate: Job? = null
    private var appliedEq: Pair<Boolean, List<Float>>? = null
    private var appliedBass: Int? = null
    private var lastSave = 0L
    private var pendingResumeSave: Job? = null
    private val playing = MutableStateFlow(false)
    private var foreground = false

    /** Normalização (ReplayGain) da música atual: só abaixa, nunca passa de 1. */
    private var gainFactor = 1f
    /** Fade de entrada e de saída: 0..1. */
    private var fadeFactor = 1f

    private var shownKey: String? = null
    /** A última que entrou na conta de "mais tocadas": voltar de um arquivo avulso não conta de novo. */
    private var countedKey: String? = null
    private var cover: Bitmap? = null
    private var coverKey: String? = null
    private var coverJob: Job? = null

    companion object {
        const val ACTION_KEY = "onda.KEY"
        const val EXTRA_KEYCODE = "onda.keycode"
        private const val ACTION_FAVORITE = "onda.FAVORITE"
        private const val ACTION_SHUFFLE = "onda.SHUFFLE"
        private const val ACTION_PLAY_PAUSE = "onda.PLAY_PAUSE"
        private const val ACTION_NEXT = "onda.NEXT"
        private const val ACTION_PREV = "onda.PREV"
        private const val CHANNEL = "onda_playback"
        private const val NOTIFICATION_ID = 1
        private const val COVER_PX = 384
    }

    private val listener = object : OndaPlayer.Listener {
        override fun onPlayerChanged(timelineChanged: Boolean, discontinuity: Boolean) {
            val key = OndaPlayer.current?.key
            val isPlaying = OndaPlayer.isPlaying
            val itemChanged = key != shownKey
            val playingChanged = playing.value != isPlaying
            if (itemChanged) {
                shownKey = key
                updateNormalization()
                if (!Guest.active && key != countedKey) {
                    countedKey = key
                    OndaPlayer.current?.id?.let { UserStore.markPlayed(it) }
                }
                if (pendingResumeSave?.isActive != true) saveResume(force = true)
                loadCover()
            }
            if (playingChanged) {
                playing.value = isPlaying
                if (!isPlaying) {
                    fadeFactor = 1f
                    applyVolume()
                }
            }
            if (timelineChanged && pendingResumeSave?.isActive != true) {
                pendingResumeSave = scope.launch {
                    delay(300)
                    saveResume(force = true)
                }
            }
            refreshSession()
        }
    }

    override fun onCreate() {
        super.onCreate()
        OndaSettings.init(this)
        UserStore.init(this)
        OutputRoute.init(this)
        OndaPlayer.init(this)
        scope.launch {
            ArtPicks.changes.drop(1).collect {
                coverKey = null
                loadCover()
            }
        }

        val sessionId = OndaPlayer.audioSessionId
        equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, sessionId) }.getOrNull()

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Reprodução", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null, null)
            },
        )

        session = MediaSession(this, "Onda").apply {
            setSessionActivity(
                PendingIntent.getActivity(
                    this@PlaybackService, 0,
                    Intent(this@PlaybackService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            setMediaButtonReceiver(
                PendingIntent.getBroadcast(
                    this@PlaybackService, 1,
                    Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(this@PlaybackService, OndaMediaButtonReceiver::class.java)),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = command { OndaPlayer.play() }
                override fun onPause() = OndaPlayer.pause()
                override fun onStop() = OndaPlayer.pause()
                override fun onSkipToNext() = command { OndaPlayer.next() }
                override fun onSkipToPrevious() = command { OndaPlayer.previous() }
                override fun onSeekTo(pos: Long) = OndaPlayer.seekToPosition(pos)
                override fun onCustomAction(action: String, extras: android.os.Bundle?) = custom(action)
            })
            isActive = true
        }
        OndaPlayer.addListener(listener)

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
                // O mixer novo só vale para um fluxo aberto depois do pedido, e cada taxa é outro pedido.
                if (now || was) OndaPlayer.setBitPerfect(now)
            }
        }
        scope.launch { OndaSettings.playback.collect { updateNormalization() } }
        scope.launch { UserStore.data.collect { refreshSession() } }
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
        shownKey = OndaPlayer.current?.key
        countedKey = if (Guest.active) Guest.waitingKey else shownKey
        playing.value = OndaPlayer.isPlaying
        updateNormalization()
        loadCover()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Quem inicia como serviço em primeiro plano tem poucos segundos para mostrar a notificação.
        enterForeground()
        when (intent?.action) {
            ACTION_KEY -> handleKey(intent.getIntExtra(EXTRA_KEYCODE, 0))
            ACTION_PLAY_PAUSE -> command { if (OndaPlayer.isPlaying) OndaPlayer.pause() else OndaPlayer.play() }
            ACTION_NEXT -> command { OndaPlayer.next() }
            ACTION_PREV -> command { OndaPlayer.previous() }
            ACTION_FAVORITE, ACTION_SHUFFLE -> custom(intent.action!!)
        }
        refreshSession()
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveResume(force = true)
        if (!OndaPlayer.isPlaying) {
            OndaPlayer.pause()
            stopSelf()
        }
    }

    override fun onDestroy() {
        saveResume(force = true)
        OndaPlayer.removeListener(listener)
        scope.cancel()
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { session.isActive = false; session.release() }
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    // ── Comandos do sistema ──

    /** Com a fila vazia (app recém-aberto pelo fone), primeiro devolve a última fila salva. */
    private fun command(block: () -> Unit) {
        if (OndaPlayer.items.isNotEmpty()) return block()
        Playback.resumeFromDisk(this, play = false) { block() }
    }

    private fun handleKey(code: Int) {
        when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> command { OndaPlayer.play() }
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> OndaPlayer.pause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> command { OndaPlayer.next() }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> command { OndaPlayer.previous() }
            else -> command { if (OndaPlayer.isPlaying) OndaPlayer.pause() else OndaPlayer.play() }
        }
    }

    private fun custom(action: String) {
        when (action) {
            ACTION_FAVORITE -> OndaPlayer.current?.id?.takeIf { it > 0 }?.let { UserStore.toggleFavorite(it) }
            ACTION_SHUFFLE -> OndaPlayer.setShuffle(!OndaPlayer.shuffle)
        }
        refreshSession()
    }

    // ── Sessão de mídia e notificação ──

    private fun refreshSession() {
        if (!::session.isInitialized) return
        val item = OndaPlayer.current
        val liked = item != null && item.id in UserStore.data.value.favorites
        val isPlaying = OndaPlayer.isPlaying
        val state = when {
            item == null -> PlaybackState.STATE_NONE
            isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, OndaPlayer.positionMs(), if (isPlaying) OndaPlayer.speed else 0f)
                .addCustomAction(PlaybackState.CustomAction.Builder(ACTION_SHUFFLE, if (OndaPlayer.shuffle) "Aleatório ligado" else "Aleatório", if (OndaPlayer.shuffle) R.drawable.ntf_shuffle_on else R.drawable.ntf_shuffle).build())
                .addCustomAction(PlaybackState.CustomAction.Builder(ACTION_FAVORITE, if (liked) "Remover das favoritas" else "Favoritar", if (liked) R.drawable.ntf_heart_on else R.drawable.ntf_heart).build())
                .build(),
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, item?.title.orEmpty())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, item?.artist.orEmpty())
                .putString(MediaMetadata.METADATA_KEY_ALBUM, item?.album.orEmpty())
                .putLong(MediaMetadata.METADATA_KEY_DURATION, OndaPlayer.durationMs())
                .apply { cover?.takeIf { coverKey == item?.key }?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .build(),
        )
        if (item == null) {
            leaveForeground(remove = true)
            return
        }
        val notification = buildNotification(liked)
        // Numa ligação a música volta sozinha: sem ficar em primeiro plano, o Android 12+ pode barrar a volta.
        if (isPlaying || OndaPlayer.waitingFocus) enterForeground(notification) else {
            leaveForeground(remove = false)
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun action(icon: Int, title: String, action: String, code: Int): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(this, icon), title,
            PendingIntent.getService(
                this, code, Intent(this, PlaybackService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ).build()

    private fun buildNotification(liked: Boolean = false): Notification {
        val item = OndaPlayer.current
        val isPlaying = OndaPlayer.isPlaying
        // Tocando um arquivo de outro app, o toque volta para a janelinha.
        val open = PendingIntent.getActivity(
            this, if (Guest.active) 2 else 0,
            if (Guest.active) Intent(this, FloatingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            else Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mini_notification)
            .setContentTitle(item?.title ?: "Lume")
            .setContentText(item?.artist.orEmpty())
            .setContentIntent(open)
            .setLargeIcon(cover?.takeIf { coverKey == item?.key })
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(isPlaying)
            .addAction(action(if (liked) R.drawable.ntf_heart_on else R.drawable.ntf_heart, if (liked) "Remover das favoritas" else "Favoritar", ACTION_FAVORITE, 10))
            .addAction(action(R.drawable.ntf_prev, "Anterior", ACTION_PREV, 11))
            .addAction(
                if (isPlaying) action(R.drawable.ntf_pause, "Pausar", ACTION_PLAY_PAUSE, 12)
                else action(R.drawable.ntf_play, "Tocar", ACTION_PLAY_PAUSE, 12),
            )
            .addAction(action(R.drawable.ntf_next, "Próxima", ACTION_NEXT, 13))
            .addAction(action(if (OndaPlayer.shuffle) R.drawable.ntf_shuffle_on else R.drawable.ntf_shuffle, "Aleatório", ACTION_SHUFFLE, 14))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(1, 2, 3))
            .build()
    }

    private fun enterForeground(notification: Notification = buildNotification()) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else startForeground(NOTIFICATION_ID, notification)
            foreground = true
        }
    }

    private fun leaveForeground(remove: Boolean) {
        if (foreground) {
            foreground = false
            runCatching { stopForeground(if (remove) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH) }
        } else if (remove) {
            getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }

    /** Capa da notificação e da tela de bloqueio: a mesma, por faixa, que o app mostra. */
    private fun loadCover() {
        val item = OndaPlayer.current
        coverJob?.cancel()
        if (item == null) { cover = null; coverKey = null; return }
        if (coverKey == item.key) return
        coverJob = scope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching { (if (item.id > 0) ArtSource.decode(this@PlaybackService, item.id, COVER_PX) else ArtSource.embedded(this@PlaybackService, item.uri, COVER_PX))?.forSession() }.getOrNull()
            }
            if (OndaPlayer.current?.key == item.key) {
                cover = bitmap
                coverKey = item.key
                refreshSession()
            }
        }
    }

    /**
     * A sessão e a notificação recebem a capa a cada tocar, pausar, pular ou favoritar, na thread da
     * tela. Com 1024 px (4 MB) isso engasgava a animação do momento; 384 px bastam para o sistema.
     */
    private fun Bitmap.forSession(): Bitmap {
        val side = maxOf(width, height)
        if (side <= COVER_PX) return this
        val k = COVER_PX.toFloat() / side
        return scale((width * k).toInt().coerceAtLeast(1), (height * k).toInt().coerceAtLeast(1), filter = true)
    }

    // ── Retomada: a última fila volta igual ao reabrir ──

    private fun saveResume(force: Boolean = false) {
        val items = OndaPlayer.items
        // O arquivo aberto por outro app não apaga a fila guardada.
        if (items.isEmpty() || Guest.active) return
        val now = System.currentTimeMillis()
        if (!force && (pendingResumeSave?.isActive == true || now - lastSave < 5000)) return
        lastSave = now
        ResumeStore.save(this, items.take(2000).map { it.id }, OndaPlayer.index, OndaPlayer.positionMs(), OndaPlayer.shuffle)
    }

    /** Efeitos do Onda (uma foto inteira por vez para a thread de áudio) e slowed. */
    private fun applyFx(cfg: LabsConfig) {
        OndaFx.settings = FxSettings(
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
            cfg.funMode == OndaFx.FUN_NIGHTCORE -> 1.25f
            cfg.slowed -> (cfg.slowSpeed / 100f).coerceIn(0.5f, 1f)
            else -> 1f
        }
        if (OndaPlayer.speed != speed) OndaPlayer.setSpeed(speed)
    }

    /** Com o bit perfect ativo nada mexe no sinal: EQ, graves, efeitos, slowed e fade ficam de fora. */
    private fun effectiveLabs(cfg: LabsConfig): LabsConfig =
        if (OutputRoute.bitPerfectActive.value) LabsConfig(eqEnabled = false) else cfg

    private fun apply(raw: LabsConfig) {
        val cfg = effectiveLabs(raw)
        OndaPlayer.skipSilence = cfg.skipSilence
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

    // Lê só as tags ReplayGain do arquivo, fora da thread principal, e cancela se outra faixa assumir.
    private var normalizationJob: Job? = null
    private var normalizationKey: Pair<String, NormalizeMode>? = null
    private fun updateNormalization() {
        val mode = OndaSettings.playback.value.normalize
        val item = OndaPlayer.current
        if (item == null || mode == NormalizeMode.Off) {
            normalizationJob?.cancel()
            normalizationKey = null
            gainFactor = 1f
            applyVolume()
            return
        }
        val key = item.key to mode
        if (normalizationKey == key) return
        normalizationJob?.cancel()
        normalizationKey = key
        gainFactor = 1f
        applyVolume()
        normalizationJob = scope.launch {
            val factor = withContext(Dispatchers.IO) { ReplayGain.factor(this@PlaybackService, item.uri, mode) }
            if (isActive && normalizationKey == key) {
                gainFactor = factor
                applyVolume()
            }
        }
    }

    private fun applyVolume() {
        val v = if (OutputRoute.bitPerfectActive.value) 1f else (gainFactor * fadeFactor).coerceIn(0f, 1f)
        if (kotlin.math.abs(OndaPlayer.volume - v) > 0.001f) OndaPlayer.volume = v
    }

    /** Timer de dormir, fades e posição salva para a retomada. */
    private fun tick() {
        val sleepAt = OndaSettings.sleepAt.value
        if (sleepAt != null && System.currentTimeMillis() >= sleepAt) {
            OndaPlayer.pause()
            OndaSettings.setSleepTimer(null)
        }
        val cfg = OndaSettings.labs.value
        val fadeIn = OndaSettings.playback.value.fadeIn
        val duration = OndaPlayer.durationMs()
        val fadeMs = cfg.fadeSeconds * 1000L
        var fade = 1f
        if (OndaPlayer.isPlaying && duration > cfg.fadeSeconds * 3000L && fadeMs > 0) {
            val pos = OndaPlayer.positionMs()
            if (cfg.fadeOut) {
                val remaining = duration - pos
                if (remaining < fadeMs) fade = minOf(fade, (remaining.toFloat() / fadeMs).coerceIn(0.03f, 1f))
            }
            if (fadeIn && pos < fadeMs) fade = minOf(fade, (pos.toFloat() / fadeMs).coerceIn(0.03f, 1f))
        }
        fadeFactor = fade
        applyVolume()
        if (OndaPlayer.isPlaying) saveResume()
    }
}
