package com.interbus.ondaplayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.annotation.OptIn
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.ArrayList
import java.util.LinkedHashMap
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One MediaSessionService and one ExoPlayer; existing JSON bridge and policies retained. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

  companion object {
    @JvmField @Volatile var instance: PlaybackService? = null
    @JvmField @Volatile var snapshot: String = "{}"
    @JvmField @Volatile var queueSnapshot: String = "[]"
    @JvmField val ACTION_SHUFFLE: String = "onda.shuffle"
    @JvmField val ACTION_FAVORITE: String = "onda.favorite"
    @JvmField @Volatile var pendingSleepDeadline: Long = 0
    /** Configurações 2.0 › Equalizador › Android: the session the system equalizer panel attaches to. */
    @JvmStatic fun audioSessionId(): Int = (instance?.player as? ExoPlayer)?.audioSessionId ?: 0
    @JvmField @Volatile var pendingSleepAfterTrack: Boolean = false
    const val NOTIFICATION = 8

    @JvmStatic
    fun audioLabChanged() {
      val service = instance
      if (service != null && !service.closing) {
        service.handler.removeCallbacks(service.labPublisher)
        service.handler.post(service.labPublisher)
      }
    }

    @JvmStatic
    fun audioLabSpectrumTap(): SpectrumTap? {
      val service = instance
      return if (service != null && service.controller != null) service.controller!!.audioLab.spectrum else null
    }

    @JvmStatic
    fun audioLabSnapshot(context: Context): String {
      val service = instance
      return DspConfigStore.snapshot(
        context,
        if (service != null && service.controller != null) service.controller!!.audioLab else null
      )
    }

    @JvmStatic fun boost(context: Context): Float = AudioPreferences.boost(context)
    @JvmStatic fun setBoost(context: Context, value: Float) = AudioPreferences.setBoost(context, value)
    @JvmStatic fun fadeEnabled(context: Context): Boolean = AudioPreferences.fadeEnabled(context)
    @JvmStatic fun fadeMs(context: Context): Int = AudioPreferences.fadeMs(context)
    @JvmStatic fun setFade(context: Context, enabled: Boolean, ms: Long) = AudioPreferences.setFade(context, enabled, ms)
    @JvmStatic fun clampSpeed(value: Float): Float = AudioPreferences.clampSpeed(value)
    @JvmStatic fun speed(context: Context): Float = AudioPreferences.speed(context)
    @JvmStatic fun setSpeed(context: Context, value: Float) = AudioPreferences.setSpeed(context, value)
    @JvmStatic fun normalizationEnabled(context: Context): Boolean = AudioPreferences.normalization(context)
    @JvmStatic fun setNormalization(context: Context, enabled: Boolean) = AudioPreferences.setNormalization(context, enabled)

    @JvmStatic
    fun holdForFile(id: String?): Boolean {
      val s = instance
      if (s == null || s.closing || s.current == null || id == null ||
        id != s.current!!.optString("id") || s.player!!.mediaItemCount == 0
      ) return false
      val was = s.player!!.playWhenReady
      if (was) s.pause()
      return was
    }

    @JvmStatic
    fun reopenAfterFile(id: String?, play: Boolean) {
      val s = instance
      if (s == null || s.closing || id == null) return
      if (s.normalizer != null) s.normalizer!!.forget(id)
      if (s.current == null || id != s.current!!.optString("id") || s.player!!.mediaItemCount == 0) return
      val at = s.position()
      s.player!!.stop()
      s.player!!.prepare()
      s.player!!.seekTo(at)
      if (play) s.play() else s.emit(true)
    }

    @JvmStatic
    fun playbackDiagnostics(context: Context): String {
      val service = instance
      return try {
        val result =
          if (service != null && service.diagnostics != null && !service.closing) service.diagnostics!!.snapshot()
          else JSONObject().put("idle", true)
        result.put("explorerLatency", ExplorerPlaybackTrace.snapshot())
        result.toString()
      } catch (_: JSONException) {
        "{}"
      }
    }

    @JvmStatic
    fun replayGain(tracks: Tracks): Double? {
      val tag = Pattern.compile(
        "REPLAYGAIN_TRACK_GAIN[\\s:=]+(?:values=\\[)?\\s*([+-]?\\d+(?:[.,]\\d+)?)",
        Pattern.CASE_INSENSITIVE
      )
      for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_AUDIO) continue
        for (i in 0 until group.length) {
          val metadata = group.getTrackFormat(i).metadata ?: continue
          for (e in 0 until metadata.length()) {
            val m = tag.matcher(metadata.get(e).toString())
            if (m.find()) return OndaLoudness.parseReplayGain(m.group(1))
          }
        }
      }
      return null
    }
  }

  private val handler = Handler(Looper.getMainLooper())
  private var controller: OndaAudioController? = null
  private var player: Player? = null
  private var equalizer: NativeEqualizer? = null
  private var diagnostics: PlaybackDiagnostics? = null
  // Objetivo 3: normalização = ganho fixo por música no volume do player (não processa amostras).
  private var normalizer: VolumeNormalizer? = null
  private val labPublisher = Runnable {
    if (this.closing || controller == null || equalizer == null) return@Runnable
    val lab = controller!!.audioLab
    equalizer!!.suspend(lab.config().enabled || lab.processing)
    applyVolume()
    MainActivity.publishAudioLab(DspConfigStore.snapshot(this, lab))
  }

  private var session: MediaSession? = null
  private var queue: JSONArray = JSONArray()
  private var current: JSONObject? = null
  private var repeat: String = "off"
  private var error: String = ""
  private var resumeTrackId: String = ""
  private var prepared = false
  private var playWhenReady = false
  private var countedListen = false
  private var closing = false
  private var loading = false
  private var volume = 0.75f
  private var sleepGain = 1f
  private var fadeGain = 1f
  // Configurações 2.0: fade ao pausar e retomar, fones e toque prolongado (preferências em OndaSettings).
  private var pauseGain = 1f
  private var pauseFading = 0
  private var pauseFadeFrom = 1f
  private var pauseFadeStart = 0L
  private val pauseFader = object : Runnable {
    override fun run() { stepPauseFade() }
  }
  private var headsets: HeadsetWatcher? = null
  private var pausedByDisconnect = false
  private var disconnectedAt = 0L
  // Onda Labs: fade de saída (0.200 b2: só na saída).
  private var fadeEnabled = false
  private var fadeMs: Int = FadePolicy.DEFAULT_MS
  private val fader = object : Runnable {
    override fun run() {
      if (closing) return
      updateFade()
      if (fadeEnabled && isPlaying()) handler.postDelayed(this, 40)
    }
  }
  private var muted = false
  private var shuffle = false
  // Operação Labs 29/10: faixas que tocaram (mais recente por último), para o aleatório não perder o histórico.
  private val played = ArrayList<String>()
  private var sleepAfterTrack = false
  private var historyScheduled = false
  private var lastWidgetSync = -1L
  private var widgetSyncScheduled = false
  private val widgetPublisher = Runnable {
    widgetSyncScheduled = false
    if (!closing) {
      lastWidgetSync = SystemClock.elapsedRealtime()
      persistSession()
      OndaWidgets.updateAll(this)
    }
  }
  private var resumePosition = 0L
  private var loadingPosition = 0L
  private var sleepDeadline = 0L
  private var lastDuration = 0L
  private val order = ArrayList<String>()
  private var listenPosition = 0L
  private var listenHeard = 0L
  private var listenPending = 0L
  private var listenWasPlaying = false
  private var listenCounted = false
  private var listenTrack: JSONObject? = null
  private val sleeper = Runnable { checkSleep() }
  private val historyRecorder = Runnable {
    historyScheduled = false
    if (!closing && isPlaying() && !countedListen && current != null) {
      countedListen = true
      NativeSessionStore.recordListening(this, current!!.optString("id"))
    }
  }
  private val ticker = object : Runnable {
    override fun run() {
      if (closing) return
      sampleListening()
      emit(false)
      if (isPlaying()) handler.postDelayed(this, 500)
    }
  }

  fun usesLegacySource(id: String): Boolean =
    controller != null && controller!!.referencesLegacy(this, id)

  /** Soma o avanço real da posição desde a amostra anterior, se estava tocando. */
  private fun sampleListening() {
    if (listenTrack == null || player == null || !prepared) return
    val now = position()
    val delta = ListenPolicy.heardDelta(listenWasPlaying, listenPosition, now)
    listenPosition = now
    listenWasPlaying = isPlaying()
    if (delta <= 0) return
    listenHeard += delta
    listenPending += delta
    if (!listenCounted && ListenPolicy.validPlay(listenHeard, duration())) {
      listenCounted = true
      flushListening(true)
      return
    }
    if (ListenPolicy.shouldFlush(listenPending)) flushListening(false)
  }

  private fun flushListening(countedPlay: Boolean) {
    if (listenTrack == null || (listenPending <= 0 && !countedPlay)) return
    ListeningStats.get(this).add(listenTrack, listenPending, countedPlay)
    listenPending = 0
  }

  /** Nova execução da faixa: carregar, repetir ou voltar ao início. */
  private fun startListening(track: JSONObject?) {
    flushListening(false)
    listenTrack = track
    listenHeard = 0
    listenPending = 0
    listenCounted = false
    listenWasPlaying = false
    listenPosition = 0
  }

  private fun stopSampling() {
    sampleListening()
    listenWasPlaying = false
    flushListening(false)
  }


  override fun onCreate() {
    super.onCreate()
    instance = this
    equalizer = NativeEqualizer(this)
    val manager = getSystemService(NotificationManager::class.java)
    val channel = NotificationChannel("onda_playback", "Reprodução do Onda", NotificationManager.IMPORTANCE_LOW)
    channel.description = "Controles da música, Bluetooth e tela bloqueada"
    channel.setShowBadge(false)
    manager.createNotificationChannel(channel)
    controller = OndaAudioController(this)
    player = controller!!.player()
    player!!.addListener(events)
    // O ExoPlayer já nasce com um audioSessionId e só avisa quando ele muda: o EQ liga no id inicial também.
    equalizer!!.suspend(controller!!.audioLab.config().enabled)
    if (player is ExoPlayer) equalizer!!.attach((player as ExoPlayer).audioSessionId)
    // O processador do Onda não normaliza mais: só Forçar volume e Audio Lab passam por ele.
    controller!!.loudness.setEnabled(false)
    normalizer = VolumeNormalizer(this, handler) { applyVolume() }
    normalizer!!.setEnabled(normalizationEnabled(this))
    applySpeed()
    controller!!.loudness.setBoost(boost(this))
    fadeEnabled = fadeEnabled(this)
    fadeMs = fadeMs(this)
    // Operação FLAC nativo: caminho do áudio (processado ou fiel) e o diagnóstico do que está tocando.
    val fidelity = controller!!.fidelity()
    if (fidelity != null) fidelity.speed = speed(this)
    diagnostics = PlaybackDiagnostics(this, controller) { if (normalizer != null) normalizer!!.snapshot() else null }
    if (player is ExoPlayer) (player as ExoPlayer).addAnalyticsListener(diagnostics!!)
    if (player is ExoPlayer) (player as ExoPlayer).addAnalyticsListener(ExplorerPlaybackAnalytics())
    val provider = DefaultMediaNotificationProvider.Builder(this).setNotificationId(NOTIFICATION).setChannelId("onda_playback").build()
    provider.setSmallIcon(R.drawable.ic_wave)
    setMediaNotificationProvider(provider)
    headsets = HeadsetWatcher(this, handler) { kind -> onHeadsetConnected(kind) }
    val transport = SessionTransport(player, object : SessionTransport.Commands {
      override fun play() {
        // Some cars and headsets send "play" right after disconnecting: never through the speaker.
        if (HeadsetPolicy.blockSystemPlay(OndaSettings.flag(this@PlaybackService, OndaSettings.NO_SPEAKER), pausedByDisconnect,
            SystemClock.elapsedRealtime() - disconnectedAt, headsets?.headsetConnected() == true)) return
        userPlay()
      }
      override fun pause() { userPause() }
      override fun stop() { shutdown() }
      override fun next() { advance(1, false) }
      override fun previous() { this@PlaybackService.previous() }
      override fun seek(position: Long) { this@PlaybackService.seek(position) }
      override fun select(index: Int, position: Long) {
        if (index >= 0 && index < player!!.mediaItemCount) {
          val track = trackById(player!!.getMediaItemAt(index).mediaId)
          if (track != null) {
            followInShuffle(track.optString("id"))
            resumeTrackId = track.optString("id")
            resumePosition = position
            load(track, player!!.playWhenReady)
          }
        }
      }
      override fun repeat(mode: Int) {
        repeat = when (mode) {
          Player.REPEAT_MODE_ONE -> "one"
          Player.REPEAT_MODE_ALL -> "all"
          else -> "off"
        }
        controller!!.repeat(repeat)
        persistSession()
        emit(true)
      }
      override fun shuffle(enabled: Boolean) {
        if (enabled != shuffle) toggleShuffle()
      }
      override fun prepare() {
        if (player!!.mediaItemCount == 0 && current != null) load(current, false)
        else player!!.prepare()
      }
    })
    session = MediaSession.Builder(this, transport).setSessionActivity(openApp()).setCallback(object : MediaSession.Callback {
      override fun onConnect(session: MediaSession, info: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
        val base = super.onConnect(session, info)
        if (!base.isAccepted) return base
        // Media3 1.11: o resultado padrão traz os comandos vazios (o "padrão" é resolvido depois). Montar a partir dele
        // deixava todo controlador — inclusive o da notificação — sem nenhum comando, e o player sumia do painel.
        // Usa os conjuntos padrão explícitos, sem trocar a biblioteca por URIs externas.
        val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
          .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS).remove(Player.COMMAND_SET_MEDIA_ITEM).build()
        // Aleatório/Favoritar: notificação (alimenta painel e tela bloqueada), carro e controladores confiáveis.
        val extras = session.isMediaNotificationController(info) || session.isAutomotiveController(info) ||
          session.isAutoCompanionController(info) || info.isTrusted
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
        if (extras) {
          commands.add(SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY)).add(SessionCommand(ACTION_FAVORITE, Bundle.EMPTY))
        }
        val result = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
          .setAvailablePlayerCommands(playerCommands).setAvailableSessionCommands(commands.build())
        // A notificação (e por ela o painel/tela bloqueada) recebe os botões já na conexão, como pede o Media3.
        if (extras) result.setMediaButtonPreferences(buttons())
        return result.build()
      }

      override fun onCustomCommand(
        session: MediaSession,
        info: MediaSession.ControllerInfo,
        command: SessionCommand,
        args: Bundle
      ): ListenableFuture<SessionResult> {
        if (ACTION_SHUFFLE == command.customAction) toggleShuffle()
        else if (ACTION_FAVORITE == command.customAction) toggleFavorite()
        else return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
      }

      override fun onPlaybackResumption(
        session: MediaSession,
        info: MediaSession.ControllerInfo
      ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        if (current == null) restoreBookmark()
        if (current == null) return Futures.immediateFailedFuture(IllegalStateException("No saved audio"))
        return try {
          controller!!.synchronize(queue, current)
          val items = ArrayList<MediaItem>()
          for (i in 0 until player!!.mediaItemCount) items.add(player!!.getMediaItemAt(i))
          Futures.immediateFuture(
            MediaSession.MediaItemsWithStartPosition(items, controller!!.indexOf(current!!.optString("id")), resumePosition)
          )
        } catch (error: Exception) {
          Futures.immediateFailedFuture(error)
        }
      }
    }).build()
    addSession(session!!)
    restoreBookmark()
    updateButtons()
    if (pendingSleepDeadline > 0 || pendingSleepAfterTrack) {
      sleepDeadline = pendingSleepDeadline
      sleepAfterTrack = pendingSleepAfterTrack
      pendingSleepDeadline = 0
      pendingSleepAfterTrack = false
      controller!!.pauseAtEnd(sleepAfterTrack)
      if (sleepDeadline > 0) handler.postDelayed(sleeper, 1000)
    }
  }

  override fun onGetSession(info: MediaSession.ControllerInfo): MediaSession? = session

  private fun restoreBookmark() {
    val saved = NativeSessionStore.read(this)
    if (NativeSessionStore.available(this, saved.track)) {
      current = saved.track
      queue = NativeSessionStore.restoredQueue(this, saved.queue)
      temporaryQueue = saved.temporary
      queueSnapshot = queue.toString()
      repeat = saved.repeat
      volume = saved.volume
      muted = saved.muted
      resumeTrackId = current!!.optString("id")
      resumePosition = saved.position
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
    val result = super.onStartCommand(intent, flags, id)
    if (!PlaybackIntents.trusted(this, intent)) return result
    try {
      val command =
        if (intent!!.hasExtra("payload")) JSONObject(intent.getStringExtra("payload")!!)
        else JSONObject().put("action", intent.action)
      if ("play" == command.optString("action")) ensureForeground()
      if (intent.action != null && intent.action!!.startsWith(OndaWidgets.ACTION_PREFIX)) {
        handleWidget(intent.action!!.substring(OndaWidgets.ACTION_PREFIX.length))
      } else {
        handle(command)
      }
    } catch (_: Exception) {
      fail("Não foi possível iniciar a reprodução.")
    }
    return START_NOT_STICKY
  }


  fun handle(data: JSONObject) {
    val action = data.optString("action")
    when (action) {
      "queue" -> {
        val previous = queueSnapshot + "|" + repeat + "|" + shuffle
        setQueue(data)
        // Presentation observers also need a fresh projection while audio is paused.
        if (previous != queueSnapshot + "|" + repeat + "|" + shuffle) emit(true)
      }
      "video" -> {
        val video = data.optJSONObject("track")
        if (video != null && video.optBoolean("video")) {
          pause()
          releasePlayer()
          current = video
          setQueue(data)
          finishVideoSelection()
        }
      }
      "metadata" -> editMetadata(data.optJSONObject("track"))
      "audioLab" -> {
        try {
          val value = DspConfigStore.command(this, data)
          equalizer!!.suspend(value.enabled || controller!!.audioLab.processing)
          if ("copy" != data.optString("operation")) controller!!.audioLab.configure(value)
          labPublisher.run()
        } catch (e: IllegalArgumentException) {
          MainActivity.publishAudioLab(DspConfigStore.errorSnapshot(this, controller!!.audioLab, e.message))
        }
      }
      "equalizer" -> {
        equalizer!!.configure(data.optJSONObject("settings"))
        applyVolume()
      }
      "play" -> {
        val traceTrack = data.optJSONObject("track")
        ExplorerPlaybackTrace.select(data.optString("explorerTrace"), if (traceTrack == null) "" else traceTrack.optString("id"))
        val track = data.optJSONObject("track")
        val selecting = track != null && (current == null || track.optString("id") != current!!.optString("id"))
        // load() synchronizes once, with the selected track, rather than first rebuilding for the old one.
        setQueue(data, synchronize = !selecting)
        volume = max(0f, min(1f, data.optDouble("volume", volume.toDouble()).toFloat()))
        muted = data.optBoolean("muted", muted)
        if (track != null && selecting) {
          followInShuffle(track.optString("id"))
          resumeTrackId = track.optString("id")
          resumePosition = max(0L, data.optLong("position", 0))
          load(track, true)
        } else {
          userPlay()
        }
      }
      "pause" -> userPause()
      "stop" -> shutdown()
      "seek" -> seek(data.optLong("position"))
      "volume" -> {
        volume = max(0f, min(1f, data.optDouble("volume", volume.toDouble()).toFloat()))
        muted = data.optBoolean("muted", muted)
        applyVolume()
        NativeSessionStore.saveVolume(this, volume, muted)
        emit(false)
      }
      "next" -> advance(1, false)
      "previous" -> previous()
      // Notificação (Android 8–12 usa as ações da notificação; 13+ usa as ações personalizadas da sessão).
      "shuffle_toggle" -> toggleShuffle()
      "favorite_toggle" -> toggleFavorite()
      // O app avisa quando a favorita muda por lá, para o coração da notificação acompanhar.
      "favorite" -> {
        setFavoriteFlag(data.optString("id"), data.optBoolean("favorite"))
        emit(true)
      }
      "sleep" -> setSleep(data)
      // 0.14.2.3: Normalização de volume (Configurações > Seu som).
      // 0.14.2.4: velocidade da reprodução (0,5× a 2×, mantendo o tom).
      // Operação Labs 29/10: "mode" = preserve (tom mantido) | vary (tom acompanha: slowed/sped up clássico).
      "speed" -> {
        if (data.has("value")) setSpeed(this, data.optDouble("value", 1.0).toFloat())
        if (data.has("mode")) AudioPreferences.setPitchMode(this, data.optString("mode"))
        applySpeed()
        emit(true)
      }
      "normalize" -> {
        setNormalization(this, data.optBoolean("enabled", true))
        normalizer!!.setEnabled(data.optBoolean("enabled", true))
        emit(true)
      }
      // 0.200: Forçar volume (100% a 300%) e fade in/out do Onda Labs.
      "boost" -> {
        setBoost(this, data.optDouble("value", 1.0).toFloat())
        controller!!.loudness.setBoost(boost(this))
        emit(true)
      }
      "fade" -> {
        setFade(this, data.optBoolean("enabled", false), data.optLong("ms", FadePolicy.DEFAULT_MS.toLong()))
        fadeEnabled = fadeEnabled(this)
        fadeMs = fadeMs(this)
        if (!fadeEnabled) {
          fadeGain = 1f
          applyVolume()
        } else startFade()
        emit(true)
      }
      // Operação FLAC nativo: "Saída em alta resolução" (Configurações › Seu som).
      // Objetivo 3: alta resolução não tem mais chave; o comando antigo é aceito e ignorado.
      "hires" -> {}
      // Configurações 2.0: a preferência já foi salva pela tela; aqui só o que precisa valer na hora.
      "settings" -> (player as? ExoPlayer)?.setHandleAudioBecomingNoisy(OndaSettings.flag(this, OndaSettings.PAUSE_ON_DISCONNECT))
      // Toque prolongado em "próxima": 2× enquanto o dedo está na tela, sem salvar a velocidade.
      "holdSpeed" -> {
        val value = data.optDouble("value", 0.0).toFloat()
        val fidelity = controller!!.fidelity()
        if (value > 0f) {
          if (fidelity != null) fidelity.speed = value
          controller!!.reapplyAudioPath()
          player!!.setPlaybackSpeed(value)
        } else {
          applySpeed()
          refreshFidelity()
        }
      }
    }
    // Ajustes que decidem entre o caminho processado e o fiel: aplica na hora, na mesma posição.
    when (action) {
      "speed", "boost", "audioLab" -> refreshFidelity()
    }
  }

  private var temporaryQueue = false
  private var timelineKey = ""

  private fun setQueue(data: JSONObject, synchronize: Boolean = true) {
    val incoming = data.optJSONArray("queue")
    if (incoming != null) {
      temporaryQueue = data.optBoolean("temporary")
      queue = incoming
      queueSnapshot = incoming.toString()
      PlaybackSignal.bump()
    }
    if (data.has("repeat")) repeat = data.optString("repeat", "off")
    if (data.has("shuffle")) shuffle = data.optBoolean("shuffle")
    val incomingOrder = data.optJSONArray("order")
    if (incomingOrder != null) {
      order.clear()
      for (i in 0 until incomingOrder.length()) order.add(incomingOrder.optString(i))
    }
    // O app reenvia a fila a cada redesenho; só refaz a timeline quando algo mudou de verdade.
    val key = queueSnapshot + "|" + repeat + "|" + shuffle + "|" + (if (current != null) current!!.optString("id") else "")
    if (key != timelineKey) {
      timelineKey = key
      if (synchronize) syncTimeline()
    }
  }

  private fun editMetadata(edited: JSONObject?) {
    if (edited == null || current == null || edited.optString("id") != current!!.optString("id")) return
    try {
      for (field in arrayOf("title", "artist", "album")) {
        if (edited.has(field)) current!!.put(field, edited.optString(field))
      }
      for (i in 0 until queue.length()) {
        val item = queue.optJSONObject(i)
        if (item != null && item.optString("id") == current!!.optString("id")) {
          for (field in arrayOf("title", "artist", "album")) item.put(field, current!!.optString(field))
        }
      }
      queueSnapshot = queue.toString()
      timelineKey = ""
      syncTimeline()
      emit(true)
    } catch (_: JSONException) {}
  }

  private fun handleWidget(request: String) {
    if (request != "toggle" && request != "next" && request != "previous") return
    // The foreground PendingIntent is sent only by a deliberate launcher button tap.
    ensureForeground()
    if (current == null) {
      val saved = NativeSessionStore.read(this)
      if (NativeSessionStore.available(this, saved.track)) {
        current = saved.track
        queue = saved.queue
        queueSnapshot = queue.toString()
        repeat = saved.repeat
        volume = saved.volume
        muted = saved.muted
        resumeTrackId = current!!.optString("id")
        resumePosition = saved.position
      }
    }
    val available = current != null && !current!!.optBoolean("video") &&
      (player!!.mediaItemCount > 0 || NativeSessionStore.available(this, current))
    val action = WidgetPlaybackPolicy.action(request, isPlaying(), playWhenReady, available)
    when (action) {
      "play" -> userPlay()
      "pause" -> userPause()
      "next" -> {
        resumeTrackId = ""
        resumePosition = 0
        advance(1, false)
      }
      "previous" -> {
        if (player!!.mediaItemCount == 0 && position() > 3000) {
          resumePosition = 0
          play()
        } else {
          resumeTrackId = ""
          resumePosition = 0
          previous()
        }
      }
      else -> {
        dropForeground()
        OndaWidgets.updateAll(this)
        if (current == null) stopSelf()
      }
    }
    if (!isPlaying() && !playWhenReady) dropForeground()
  }

  private fun persistSession() {
    // Pastas › No aparelho sessions are saved too (ExternalOpen descriptions), so reopening resumes them.
    var at = position()
    if (player!!.mediaItemCount == 0 && resumeTrackId == (if (current != null) current!!.optString("id") else "")) {
      at = resumePosition
    }
    NativeSessionStore.save(this, current, queue, repeat, at, duration(), volume, muted, temporaryQueue)
  }

  private fun syncWidgets(force: Boolean) {
    val now = SystemClock.elapsedRealtime()
    if (!WidgetPlaybackPolicy.updateDue(force, now, lastWidgetSync) || widgetSyncScheduled) return
    // Keep persistence, artwork decoding and launcher IPC out of the transport command stack.
    // Do not reschedule: continuous seeking must not postpone the bookmark indefinitely.
    widgetSyncScheduled = true
    handler.postDelayed(widgetPublisher, 100)
  }

  private fun syncTimeline() {
    if (current == null || current!!.optBoolean("video") || player!!.mediaItemCount == 0) return
    try {
      controller!!.synchronize(queue, current)
      controller!!.repeat(repeat)
      controller!!.shuffle(shuffle)
    } catch (_: Exception) {
      fail("Esta música está sem acesso. Confira a permissão ou reconecte o armazenamento.")
    }
  }

  private fun releasePlayer() {
    stopSampling()
    prepared = false
    countedListen = false
    loadingPosition = 0
    handler.removeCallbacks(ticker)
    if (equalizer != null) equalizer!!.detach()
    if (controller != null) controller!!.clear()
  }

  private fun load(track: JSONObject?, autoplay: Boolean) {
    handler.removeCallbacks(historyRecorder)
    historyScheduled = false
    stopSampling()
    current = track
    error = ""
    playWhenReady = autoplay
    startListening(track)
    countedListen = false
    val id = track!!.optString("id")
    val bookmarked = if (id == resumeTrackId) resumePosition else 0L
    resumeTrackId = ""
    resumePosition = 0
    loadingPosition = bookmarked
    if (!MainActivity.validId(id)) {
      fail("Arquivo inválido.")
      return
    }
    if (!track.optBoolean("video") && (played.isEmpty() || played[played.size - 1] != id)) {
      played.add(id)
      if (played.size > 200) played.subList(0, played.size - 200).clear()
    }
    if (track.optBoolean("video")) {
      releasePlayer()
      finishVideoSelection()
      return
    }
    normalizer!!.track(track, queue)
    loading = true
    try {
      controller!!.synchronize(queue, current)
      controller!!.repeat(repeat)
      controller!!.shuffle(shuffle)
      controller!!.pauseAtEnd(sleepAfterTrack)
      ExplorerPlaybackTrace.current(id, "timeline", SystemClock.elapsedRealtime())
      controller!!.select(id, WidgetPlaybackPolicy.resumePosition(bookmarked, TrackInfo.durationMs(track)), autoplay)
      loadingPosition = 0
      applyVolume()
    } catch (_: Exception) {
      fail("Esta música está sem acesso. Confira a permissão, o cartão ou escolha outra faixa.")
    } finally {
      loading = false
    }
    emit(true)
  }

  private fun finishVideoSelection() {
    playWhenReady = false
    equalizer!!.selectVideo()
    dropForeground()
    emit(false)
    syncWidgets(true)
  }

  private fun ensureForeground() {
    // Bootstrap only: MediaSessionService owns all subsequent updates, with the same ID.
    if (isPlaying()) return
    val n = Notification.Builder(this, "onda_playback").setSmallIcon(R.drawable.ic_wave).setContentTitle("Onda Player")
      .setContentText("Preparando seu som…").setContentIntent(openApp()).setCategory(Notification.CATEGORY_TRANSPORT).setOnlyAlertOnce(true).build()
    startForeground(NOTIFICATION, n)
  }

  private fun play() {
    if (current == null) restoreBookmark()
    if (current == null) {
      shutdown()
      return
    }
    if (current!!.optBoolean("video")) {
      emit(false)
      return
    }
    // Primeiro plano: o Media3 cuida ao tocar; o aviso provisório fica só para partidas a frio (onStartCommand/widget).
    if (player!!.mediaItemCount == 0) {
      load(current, true)
      return
    }
    playWhenReady = true
    if (player!!.playbackState == Player.STATE_ENDED) seek(0)
    if (player!!.playbackState == Player.STATE_IDLE) player!!.prepare()
    applyVolume()
    player!!.play()
  }

  /** Play asked by the person (app, notification, widget, headset): fades in when "Fade ao pausar e retomar" is on. */
  private fun userPlay() {
    val fade = OndaSettings.flag(this, OndaSettings.PAUSE_FADE)
    if (fade && (pauseFading == -1 || !isPlaying())) {
      if (pauseFading != -1) pauseGain = 0f
      play()
      beginPauseFade(1)
    } else {
      cancelPauseFade()
      play()
    }
  }

  /** Pause asked by the person: the volume goes down first, then the player pauses. */
  private fun userPause() {
    if (pauseFading == -1) return
    if (OndaSettings.flag(this, OndaSettings.PAUSE_FADE) && isPlaying() && !closing) beginPauseFade(-1)
    else { cancelPauseFade(); pause() }
  }

  private fun beginPauseFade(direction: Int) {
    pauseFadeFrom = pauseGain
    pauseFading = direction
    pauseFadeStart = SystemClock.elapsedRealtime()
    handler.removeCallbacks(pauseFader)
    handler.post(pauseFader)
  }

  private fun stepPauseFade() {
    if (closing || pauseFading == 0) return
    val ms = OndaSettings.number(this, OndaSettings.PAUSE_FADE_MS)
    val elapsed = SystemClock.elapsedRealtime() - pauseFadeStart
    val x = PauseFadePolicy.gain(elapsed, ms, pauseFading > 0)
    pauseGain = if (pauseFading > 0) pauseFadeFrom + (1f - pauseFadeFrom) * x else pauseFadeFrom * x
    applyVolume()
    if (elapsed < ms) { handler.postDelayed(pauseFader, 16); return }
    val out = pauseFading < 0
    pauseFading = 0
    if (out) { pause(); pauseGain = 1f } else pauseGain = 1f
    applyVolume()
  }

  private fun cancelPauseFade() {
    handler.removeCallbacks(pauseFader)
    pauseFading = 0
    if (pauseGain != 1f) { pauseGain = 1f; applyVolume() }
  }

  private fun onHeadsetConnected(kind: HeadsetPolicy.Kind) {
    val rules = HeadsetPolicy.Rules(OndaSettings.flag(this, OndaSettings.RESUME_BLUETOOTH), OndaSettings.flag(this, OndaSettings.RESUME_WIRED), OndaSettings.flag(this, OndaSettings.ONLY_IF_CAUSED))
    if (!HeadsetPolicy.shouldResume(rules, kind, isPlaying(), current != null && !current!!.optBoolean("video"), pausedByDisconnect)) return
    // Bluetooth takes a moment to become the audio route; starting earlier would blip on the speaker.
    handler.postDelayed({ if (!closing && !isPlaying() && headsets?.headsetConnected() == true) { pausedByDisconnect = false; userPlay() } }, 1200)
  }

  private fun pause() {
    playWhenReady = false
    stopSampling()
    player!!.pause()
    handler.removeCallbacks(ticker)
    handler.removeCallbacks(historyRecorder)
    historyScheduled = false
    emit(true)
  }

  // Sem faixa carregada (falha ou widget sem música) não sobra o aviso "Preparando seu som…" na barra.
  private fun dropForeground() {
    if (!isPlaying() && player!!.mediaItemCount == 0) stopForeground(STOP_FOREGROUND_REMOVE)
  }

  private fun seek(target: Long) {
    if (player!!.mediaItemCount == 0) {
      resumePosition = max(0L, target)
      return
    }
    val bounded = max(0L, if (duration() > 0) min(duration(), target) else target)
    sampleListening()
    if (bounded == 0L && listenTrack != null && listenHeard > 0) startListening(current)
    player!!.seekTo(bounded)
    listenPosition = bounded
    emit(true)
  }


  private fun trackById(id: String): JSONObject? {
    if (current != null && id == current!!.optString("id")) return current
    for (i in 0 until queue.length()) {
      val track = queue.optJSONObject(i)
      if (track != null && id == track.optString("id")) return track
    }
    return null
  }

  private fun completeListening(end: Long) {
    if (listenWasPlaying && end > listenPosition && end - listenPosition <= ListenPolicy.MAX_STEP_MS) {
      listenHeard += end - listenPosition
      listenPending += end - listenPosition
    }
    if (!listenCounted && ListenPolicy.validPlay(listenHeard, lastDuration)) {
      listenCounted = true
      flushListening(true)
    } else flushListening(false)
    listenWasPlaying = false
  }

  private val events = object : Player.Listener {
    override fun onAudioSessionIdChanged(id: Int) {
      if (closing) return
      equalizer!!.attach(id)
      applyVolume()
    }

    override fun onPositionDiscontinuity(
      oldPosition: Player.PositionInfo,
      newPosition: Player.PositionInfo,
      reason: Int
    ) {
      if (closing) return
      if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) completeListening(oldPosition.positionMs)
      else if (reason == Player.DISCONTINUITY_REASON_SEEK) listenPosition = newPosition.positionMs
    }

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
      if (closing || loading || item == null) return
      val track = trackById(item.mediaId)
      if (track != null && (current == null || item.mediaId != current!!.optString("id") || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) stopSampling()
        handler.removeCallbacks(historyRecorder)
        historyScheduled = false
        current = track
        startListening(track)
        countedListen = false
        loadingPosition = 0
        lastDuration = duration()
        error = ""
      }
      controller!!.loudness.reset()
      if (track != null) normalizer!!.track(track, queue)
      // Música nova: volume normal de novo (o fade da anterior acabou).
      if (isPlaying() || player!!.playWhenReady) startFade()
    }

    // Tocando: acompanha o fim da música. Pausou: para de calcular.
    override fun onIsPlayingChanged(playing: Boolean) {
      if (closing) return
      if (playing) startFade() else handler.removeCallbacks(fader)
    }

    // ReplayGain da faixa (se o arquivo tiver): ganho exato no lugar da medição.
    override fun onTracksChanged(tracks: Tracks) {
      if (closing) return
      normalizer!!.replayGain(replayGain(tracks))
    }

    override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
      if (!closing) playWhenReady = ready
      if (!ready && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
        pausedByDisconnect = true
        disconnectedAt = SystemClock.elapsedRealtime()
      } else if (ready) pausedByDisconnect = false
      if (!closing && !ready && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepAfterTrack) {
        finishTrackForSleep()
      }
    }

    override fun onPlaybackStateChanged(state: Int) {
      if (closing) return
      if (state == Player.STATE_READY) {
        prepared = true
        lastDuration = duration()
      } else if (state == Player.STATE_ENDED) {
        completeListening(lastDuration)
        if (sleepAfterTrack) finishTrackForSleep()
        else if ("one" == repeat) {
          seek(0)
          play()
        } else advance(1, true)
      }
      // Publish the coherent state in onEvents, after all individual callbacks in this batch.
    }

    override fun onEvents(player: Player, events: Player.Events) {
      if (closing || !events.containsAny(
          Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
          Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
          Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED
        )) return
      playWhenReady = player.playWhenReady
      prepared = player.playbackState == Player.STATE_READY
      if (prepared) lastDuration = duration()
      handler.removeCallbacks(ticker)
      if (player.isPlaying) {
        // READY need not change when resuming or advancing gaplessly.
        handler.postDelayed(ticker, 500)
        if (!countedListen && !historyScheduled) {
          historyScheduled = true
          handler.postDelayed(historyRecorder, 15000)
        }
      } else {
        stopSampling()
        handler.removeCallbacks(historyRecorder)
        historyScheduled = false
      }
      emit(true)
    }

    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
      if (closing) return
      fail("Não foi possível tocar esta música.")
    }
  }

  private fun advance(delta: Int, fromEnd: Boolean) {
    val next = neighbor(delta, fromEnd)
    if (next != null) load(next, true)
    else {
      pause()
      seek(0)
    }
  }

  private fun previous() {
    if (position() > 3000) {
      seek(0)
      return
    }
    if (shuffle) {
      // Aleatório: Anterior segue o histórico real; no começo da fila recomeça a atual (sem pausar
      // e sem saltar para o fim da ordem embaralhada, o que deixava a fila "sem nada a seguir").
      val ids = queueIds()
      val last = if (played.size >= 2) played[played.size - 2] else null
      val at = PlayerModesPolicy.shufflePreviousIndex(ids, current?.optString("id"), "all" == repeat, last)
      val target = if (at >= 0) trackById(ids[at]) else null
      if (target != null) load(target, true) else seek(0)
      return
    }
    advance(-1, false)
  }

  private fun queueIds(): List<String> {
    val ids = ArrayList<String>()
    for (i in 0 until queue.length()) {
      val item = queue.optJSONObject(i)
      if (item != null) ids.add(item.optString("id"))
    }
    return ids
  }

  /** Reordena a fila pelos ids (itens repetidos ou ausentes não entram), sem tocar nos objetos das faixas. */
  private fun reorderQueue(ids: List<String>) {
    val byId = LinkedHashMap<String, JSONObject>()
    for (i in 0 until queue.length()) {
      val item = queue.optJSONObject(i)
      if (item != null && !byId.containsKey(item.optString("id"))) byId[item.optString("id")] = item
    }
    val reordered = JSONArray()
    for (id in ids) {
      val item = byId.remove(id)
      if (item != null) reordered.put(item)
    }
    for (item in byId.values) reordered.put(item)
    queue = reordered
    queueSnapshot = queue.toString()
  }

  /** Aleatório: escolher uma faixa adiante a coloca logo depois da atual, para o Anterior voltar à que tocava. */
  private fun followInShuffle(target: String) {
    val from = current?.optString("id") ?: return
    if (!shuffle || from == target) return
    val ids = queueIds()
    val moved = PlayerModesPolicy.follow(ids, from, target)
    if (moved != ids) reorderQueue(moved)
  }

  private fun neighbor(delta: Int, fromEnd: Boolean): JSONObject? {
    if (queue.length() == 0) return null
    val id = if (current != null) current!!.optString("id") else ""
    val ids = ArrayList<String>()
    for (i in 0 until queue.length()) {
      val item = queue.optJSONObject(i)
      if (item != null) ids.add(item.optString("id"))
    }
    if (ids.isEmpty()) return null
    var index = ids.indexOf(id)
    if (index < 0) index = 0
    val next = index + delta
    if (next < 0) return if ("all" == repeat) trackById(ids[ids.size - 1]) else null
    if (next >= ids.size) return if ("all" == repeat) trackById(ids[0]) else if (fromEnd) null else null
    return trackById(ids[next])
  }

  private fun toggleShuffle() {
    shuffle = !shuffle
    val ids = queueIds()
    val currentId = if (current != null) current!!.optString("id") else ""
    if (!shuffle) {
      // Desligar volta à ordem original guardada (as faixas novas ficam no fim), sem perder nenhuma.
      if (order.isNotEmpty()) reorderQueue(PlayerModesPolicy.restore(ids, order))
      NativeModeStore.shuffle(this, false, ArrayList(order))
      syncTimeline()
      persistSession()
      emit(true)
      return
    }
    // A ordem original é a de antes de embaralhar; nunca é trocada pela ordem sorteada.
    if (order.isEmpty()) order.addAll(LinkedHashSet(ids))
    reorderQueue(PlayerModesPolicy.shuffleKeepingHistory(ids, currentId.ifEmpty { null }, played, java.util.Random()))
    NativeModeStore.shuffle(this, shuffle, order)
    syncTimeline()
    persistSession()
    emit(true)
  }

  private fun toggleFavorite() {
    if (current == null || current!!.optBoolean("video")) return
    val id = current!!.optString("id")
    val favorite = !current!!.optBoolean("favorite")
    setFavoriteFlag(id, favorite)
    NativeModeStore.favorite(this, id, favorite)
    emit(true)
  }

  private fun setFavoriteFlag(id: String?, favorite: Boolean) {
    if (id.isNullOrEmpty()) return
    try {
      if (current != null && id == current!!.optString("id")) current!!.put("favorite", favorite)
      for (i in 0 until queue.length()) {
        val item = queue.optJSONObject(i)
        if (item != null && id == item.optString("id")) item.put("favorite", favorite)
      }
      queueSnapshot = queue.toString()
    } catch (_: JSONException) {}
  }

  // ---- 0.14.2.1: Temporizador ----
  private fun setSleep(data: JSONObject) {
    handler.removeCallbacks(sleeper)
    sleepGain = 1f
    val mode = data.optString("mode")
    sleepAfterTrack = "track" == mode
    sleepDeadline = if ("time" == mode) PlayerModesPolicy.deadline(SystemClock.elapsedRealtime(), data.optLong("minutes")) else 0
    if (sleepDeadline > 0) handler.postDelayed(sleeper, 1000)
    controller!!.pauseAtEnd(sleepAfterTrack)
    applyVolume()
    emit(true)
  }

  private fun clearSleep() {
    handler.removeCallbacks(sleeper)
    sleepDeadline = 0
    sleepAfterTrack = false
    sleepGain = 1f
    controller!!.pauseAtEnd(false)
    applyVolume()
  }

  private fun checkSleep() {
    if (sleepDeadline <= 0) return
    val now = SystemClock.elapsedRealtime()
    if (PlayerModesPolicy.expired(now, sleepDeadline)) {
      // Pausado quando o prazo acaba: só desliga o temporizador. Tocando: pausa (o volume já desceu no fade).
      if (isPlaying()) pause()
      clearSleep()
      emit(true)
      return
    }
    val gain = if (isPlaying()) PlayerModesPolicy.sleepGain(now, sleepDeadline) else 1f
    if (gain != sleepGain) {
      sleepGain = gain
      applyVolume()
    }
    handler.postDelayed(sleeper, if (gain < 1f) 250 else 1000)
  }

  /** "Fim da música": para quando a faixa acaba e deixa a próxima pronta, sem tocar. */
  private fun finishTrackForSleep() {
    val next = if ("one" == repeat) current else neighbor(1, true)
    clearSleep()
    pause()
    if (next != null) load(next, false) else seek(0)
  }

  private fun isPlaying(): Boolean = player != null && player!!.isPlaying

  private fun position(): Long {
    if (player != null && player!!.mediaItemCount > 0) return max(0L, player!!.currentPosition)
    return if (current != null && resumeTrackId == current!!.optString("id")) resumePosition else loadingPosition
  }

  private fun duration(): Long {
    val value = if (player != null) player!!.duration else C.TIME_UNSET
    return if (value != C.TIME_UNSET) max(0L, value) else TrackInfo.durationMs(current)
  }

  // 0.14.2.3: o volume do app foi aposentado; quem manda é o volume do Android. Ficam só o fade do timer e a margem do EQ.
  private fun applyVolume() {
    if (player != null) {
      player!!.volume =
        if (muted) 0f
        else pauseGain * sleepGain * fadeGain * equalizer!!.volumeScale() * (if (normalizer != null) normalizer!!.gain() else 1f)
    }
  }

  /** Acompanha a posição para descer o volume no fim. A música sempre começa no volume normal (sem fade de entrada). */
  private fun startFade() {
    handler.removeCallbacks(fader)
    if (!fadeEnabled) {
      if (fadeGain != 1f) {
        fadeGain = 1f
        applyVolume()
      }
      return
    }
    handler.post(fader)
  }

  private fun updateFade() {
    val gain = if (fadeEnabled) FadePolicy.gain(position(), if ("one" == repeat) 0 else duration(), fadeMs) else 1f
    if (abs(gain - fadeGain) > .002f || (gain == 1f && fadeGain != 1f)) {
      fadeGain = gain
      applyVolume()
    }
  }

  private fun refreshFidelity() {
    if (controller == null) return
    val fidelity = controller!!.fidelity()
    if (fidelity != null) fidelity.speed = speed(this)
    controller!!.reapplyAudioPath()
  }

  /** Velocidade e tom num PlaybackParameters só (o Media3 aplica no Sonic ou no AudioTrack do motor FLAC). */
  private fun applySpeed() {
    val value = speed(this)
    val pitch = AudioPreferences.pitchFor(value, AudioPreferences.pitchMode(this))
    // Tom mantido (padrão, igual à Standard de antes): só a velocidade muda.
    if (pitch == 1f && player!!.playbackParameters.pitch == 1f) player!!.setPlaybackSpeed(speed(this))
    else player!!.playbackParameters = androidx.media3.common.PlaybackParameters(value, pitch)
  }

  private fun openApp(): PendingIntent {
    return PendingIntent.getActivity(
      this, 0,
      Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
  }

  private var buttonsKey = ""

  // Botões extras como ações personalizadas da sessão (SLOT_OVERFLOW): é delas que o painel do Android 13+
  // e a tela bloqueada tiram os dois botões além de Anterior/Play/Próxima. Os slots "secundários" não viravam ações.
  private fun updateButtons() {
    if (session == null) return
    val key = shuffle.toString() + "|" + favorite()
    if (key == buttonsKey) return
    buttonsKey = key
    session!!.setMediaButtonPreferences(buttons())
  }

  private fun buttons(): ImmutableList<CommandButton> {
    return ImmutableList.of(
      CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
        .setSessionCommand(SessionCommand(ACTION_SHUFFLE, Bundle.EMPTY))
        .setDisplayName(if (shuffle) "Desativar aleatório" else "Ativar aleatório")
        .setIconResId(if (shuffle) R.drawable.ic_notify_shuffle_on else R.drawable.ic_notify_shuffle)
        .setSlots(CommandButton.SLOT_OVERFLOW).build(),
      CommandButton.Builder(if (favorite()) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
        .setSessionCommand(SessionCommand(ACTION_FAVORITE, Bundle.EMPTY))
        .setDisplayName(if (favorite()) "Remover das favoritas" else "Favoritar")
        .setIconResId(if (favorite()) R.drawable.ic_notify_favorite_on else R.drawable.ic_notify_favorite)
        .setSlots(CommandButton.SLOT_OVERFLOW).build()
    )
  }

  private fun emit(notify: Boolean) {
    if (closing || session == null) return
    try {
      snapshot = JSONObject()
        .put("id", if (current != null) current!!.optString("id") else "")
        .put("playing", isPlaying())
        .put("buffering", playWhenReady && player!!.playbackState == Player.STATE_BUFFERING)
        .put("position", position() / 1000.0)
        .put("duration", duration() / 1000.0)
        .put("volume", volume.toDouble())
        .put("muted", muted)
        .put("video", current != null && current!!.optBoolean("video"))
        .put("error", error)
        .put("repeat", repeat)
        .put("shuffle", shuffle)
        .put("temporary", temporaryQueue)
        .put("favorite", favorite())
        .put("modesChanged", NativeModeStore.pending(this))
        .put("sleep", sleepState())
        .put("speed", speed(this).toDouble())
        .put("pitchMode", AudioPreferences.pitchMode(this))
        .put("boost", boost(this).toDouble())
        .put("fade", fadeEnabled)
        .put("fadeMs", fadeMs)
        .toString()
      // Atualizações periódicas (posição) só vão ao WebView com o app na tela; ao voltar, onResume publica o estado.
      if (notify || MainActivity.visible) MainActivity.publishState(snapshot)
      PlaybackSignal.bump()
    } catch (_: JSONException) {}
    if (notify) updateButtons()
    syncWidgets(notify)
  }

  private fun favorite(): Boolean = current != null && current!!.optBoolean("favorite")

  @Throws(JSONException::class)
  private fun sleepState(): Any {
    if (sleepDeadline > 0) {
      return JSONObject()
        .put("mode", "time")
        .put("remaining", PlayerModesPolicy.remainingSeconds(SystemClock.elapsedRealtime(), sleepDeadline))
    }
    return if (sleepAfterTrack) JSONObject().put("mode", "track") else JSONObject.NULL
  }

  private fun fail(message: String) {
    error = message
    playWhenReady = false
    releasePlayer()
    dropForeground()
    emit(true)
  }

  private fun shutdown() {
    cancelPauseFade()
    pause()
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  /** Configurações 2.0 › Comportamento › "Parar ao fechar nos recentes". */
  override fun onTaskRemoved(rootIntent: Intent?) {
    if (OndaSettings.flag(this, OndaSettings.STOP_ON_RECENTS)) {
      shutdown()
      return
    }
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    persistSession()
    headsets?.close()
    headsets = null
    stopSampling()
    closing = true
    instance = null
    handler.removeCallbacksAndMessages(null)
    if (normalizer != null) normalizer!!.close()
    if (player != null) player!!.removeListener(events)
    if (equalizer != null) equalizer!!.detach()
    if (session != null) {
      removeSession(session!!)
      session!!.release()
      session = null
    }
    if (controller != null) {
      controller!!.close()
      controller = null
    }
    ListeningStats.get(this).drain()
    snapshot = "{}"
    queueSnapshot = "[]"
    OndaWidgets.updateAll(this)
    super.onDestroy()
  }
}
