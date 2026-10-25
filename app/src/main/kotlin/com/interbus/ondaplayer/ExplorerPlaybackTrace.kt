package com.interbus.ondaplayer

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.analytics.AnalyticsListener

/** Bounded process-only measurements. No filenames, URIs, disk writes or audio processing. */
internal class ExplorerLatencyRecorder(private val now: () -> Long = { SystemClock.elapsedRealtime() }) {
    private data class Sample(val start: Long, val stages: LinkedHashMap<String, Long> = linkedMapOf(), var webMs: Double? = null, var track: String = "")
    private val samples = linkedMapOf<String, Sample>()
    private var active = ""

    @Synchronized fun begin(token: String) {
        if (!token.matches(Regex("xp-[a-z0-9-]{1,64}")) || samples.containsKey(token)) return
        samples[token] = Sample(now())
        while (samples.size > 30) samples.remove(samples.keys.first())
    }
    @Synchronized fun mark(token: String, stage: String) {
        val sample = samples[token] ?: return
        if (stage !in STAGES) return
        sample.stages.putIfAbsent(stage, maxOf(0, now() - sample.start))
    }
    @Synchronized fun command(token: String, webMs: Double) {
        val sample = samples[token] ?: return
        mark(token, "command")
        if (webMs.isFinite() && webMs >= 0 && webMs <= 300_000) sample.webMs = webMs
    }
    @Synchronized fun select(token: String, track: String) {
        active = if (samples.containsKey(token)) token else ""
        samples[active]?.let { it.track = track; mark(active, "service") }
    }
    @Synchronized fun current(track: String, stage: String, eventTimeMs: Long = now()) {
        val sample = samples[active] ?: return
        // A delayed event from the old selection must not complete a newer tap.
        if (sample.track != track || eventTimeMs < sample.start + (sample.stages["service"] ?: return)) return
        mark(active, stage)
    }
    @Synchronized fun snapshot(): JSONObject {
        val rows = JSONArray()
        for ((token, sample) in samples) {
            val row = JSONObject().put("token", token).put("nativeMs", JSONObject(sample.stages as Map<*, *>))
            sample.webMs?.let { row.put("webTapToCommandMs", it) }
            rows.put(row)
        }
        return JSONObject().put("scope", "bridge-to-player; audioAdvancing is not acoustic latency").put("samples", rows)
    }
    companion object { private val STAGES = setOf("previewQueued", "previewStart", "previewReady", "command", "service", "timeline", "ready", "audioAdvancing", "error") }
}

internal object ExplorerPlaybackTrace {
    private val recorder = ExplorerLatencyRecorder()
    @JvmStatic fun begin(token: String) = recorder.begin(token)
    @JvmStatic fun mark(token: String, stage: String) = recorder.mark(token, stage)
    @JvmStatic fun command(token: String, webMs: Double) = recorder.command(token, webMs)
    @JvmStatic fun select(token: String, track: String) = recorder.select(token, track)
    @JvmStatic fun current(track: String, stage: String, timeMs: Long) = recorder.current(track, stage, timeMs)
    @JvmStatic fun snapshot(): JSONObject = recorder.snapshot()
}

/** Only timestamps Media3 events, without changing the player, renderer or sink. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class ExplorerPlaybackAnalytics : AnalyticsListener {
    private fun mark(eventTime: AnalyticsListener.EventTime, stage: String) {
        if (eventTime.timeline.isEmpty) return
        val id = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem.mediaId
        ExplorerPlaybackTrace.current(id, stage, eventTime.realtimeMs)
    }
    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        if (state == Player.STATE_READY) mark(eventTime, "ready")
    }
    override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) { mark(eventTime, "error") }
    override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
        mark(eventTime, "audioAdvancing")
    }
}
