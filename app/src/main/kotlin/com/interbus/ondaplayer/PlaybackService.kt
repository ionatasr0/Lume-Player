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
@UnstableApi
class PlaybackService : MediaSessionService() {

  companion object {
    @JvmField @Volatile @JvmStatic var instance: PlaybackService? = null
    @JvmField @Volatile @JvmStatic var snapshot: String = "{}"
    @JvmField @Volatile @JvmStatic var queueSnapshot: String = "[]"
    @JvmField val ACTION_SHUFFLE: String = "onda.shuffle"
    @JvmField val ACTION_FAVORITE: String = "onda.favorite"
    @JvmField @Volatile @JvmStatic var pendingSleepDeadline: Long = 0
    @JvmField @Volatile @JvmStatic var pendingSleepAfterTrack: Boolean = false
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

  // FULL BODY CONTINUES IN REPO ARTIFACT - truncated for tool limit; will complete next
  private val handler = Handler(Looper.getMainLooper())
  private var closing = false
  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = null
}
