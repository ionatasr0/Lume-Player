package com.interbus.ondaplayer

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A bookmark for the same native service. Reading never creates a service or plays audio. (Migrado de Java.) */
internal object NativeSessionStore {
    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences("onda_native_session", Context.MODE_PRIVATE)

    class State {
        @JvmField var track: JSONObject? = null
        @JvmField var queue: JSONArray = JSONArray()
        @JvmField var repeat: String = "off"
        @JvmField var error: String = ""
        @JvmField var position: Long = 0
        @JvmField var duration: Long = 0
        @JvmField var volume: Float = .75f
        @JvmField var muted = false
        @JvmField var playing = false
        @JvmField var buffering = false
        @JvmField var light = false
        @JvmField var amoled = false
        @JvmField var temporary = false
    }

    // Fluidez/bateria: widgets read the bookmark every few seconds while music plays. The queue (up to 2000 songs)
    // is parsed again only when its saved text changed.
    private val queueLock = Any()
    private var queueRaw: String? = null
    private var queueParsed: JSONArray = JSONArray()
    private fun queue(raw: String): JSONArray = synchronized(queueLock) {
        if (raw != queueRaw) { queueParsed = runCatching { JSONArray(raw) }.getOrDefault(JSONArray()); queueRaw = raw }
        queueParsed
    }

    @JvmStatic fun read(context: Context): State {
        val p = prefs(context); val state = State()
        try { val json = p.getString("track", "").orEmpty(); if (json.isNotEmpty()) state.track = JSONObject(json) } catch (_: JSONException) {}
        state.queue = queue(p.getString("queue", "[]") ?: "[]")
        state.temporary = p.getBoolean("temporary", false)
        state.position = p.getLong("position", 0); state.duration = p.getLong("duration", 0); state.repeat = p.getString("repeat", "off") ?: "off"
        state.volume = p.getFloat("volume", .75f); state.muted = p.getBoolean("muted", false)
        val theme = theme(context); state.light = theme == "light"; state.amoled = theme == "amoled"
        if (PlaybackService.instance != null) try {
            val live = JSONObject(PlaybackService.snapshot)
            if (live.optBoolean("temporary") || live.optString("id").startsWith(ExternalOpen.PREFIX)) {
                val currentQueue = JSONArray(PlaybackService.queueSnapshot)
                for (i in 0 until currentQueue.length()) {
                    val item = currentQueue.optJSONObject(i)
                    if (item != null && item.optString("id") == live.optString("id")) { state.track = item; state.queue = currentQueue; state.repeat = live.optString("repeat", state.repeat); break }
                }
            }
            val track = state.track ?: return state
            if (track.optString("id") == live.optString("id")) {
                state.playing = live.optBoolean("playing"); state.buffering = live.optBoolean("buffering"); state.error = live.optString("error")
                state.position = (live.optDouble("position") * 1000).toLong(); state.duration = (live.optDouble("duration") * 1000).toLong()
                state.volume = live.optDouble("volume", state.volume.toDouble()).toFloat(); state.muted = live.optBoolean("muted", state.muted)
            }
        } catch (_: JSONException) {}
        return state
    }

    @JvmStatic fun available(context: Context, track: JSONObject?): Boolean {
        if (track == null || track.optBoolean("video") || !MainActivity.validId(track.optString("id"))) return false
        val id = track.optString("id")
        if (ExternalOpen.has(id) || restoreExternal(context, id)) return true
        return if (track.optBoolean("demo")) track.optString("asset").matches(Regex("audio/(orbita|horizonte|mare)\\.mp3"))
        else MainActivity.musicFile(context, id).isFile || NativeMusicFiles.uri(context, id) != null || OndaVault.has(context, id)
    }

    @JvmStatic fun save(context: Context, track: JSONObject?, queue: JSONArray, repeat: String, position: Long, duration: Long, volume: Float, muted: Boolean) =
        save(context, track, queue, repeat, position, duration, volume, muted, false)

    /**
     * Songs played from Pastas › No aparelho (ext- ids) are saved too, with what it takes to register them again,
     * so reopening the app comes back to the last song even when it never entered the library.
     */
    @JvmStatic fun save(context: Context, track: JSONObject?, queue: JSONArray, repeat: String, position: Long, duration: Long, volume: Float, muted: Boolean, temporary: Boolean) {
        if (track == null) return
        val trackId = track.optString("id")
        if (trackId.startsWith(ExternalOpen.PREFIX) && ExternalOpen.describe(trackId) == null) return
        val p = prefs(context); val edit = p.edit()
        val externals = JSONObject(); val durable = JSONArray()
        for (i in 0 until minOf(queue.length(), 2000)) {
            val item = queue.optJSONObject(i) ?: continue; val id = item.optString("id")
            if (id.startsWith(ExternalOpen.PREFIX)) { val d = ExternalOpen.describe(id) ?: continue; externals.put(id, d) }
            durable.put(item)
        }
        if (trackId.startsWith(ExternalOpen.PREFIX)) externals.put(trackId, ExternalOpen.describe(trackId))
        val externalJson = externals.toString()
        if (externalJson != p.getString("externals", "{}")) edit.putString("externals", externalJson)
        edit.putBoolean("temporary", temporary || trackId.startsWith(ExternalOpen.PREFIX))
        val trackJson = track.toString(); val queueJson = durable.toString()
        if (trackJson != p.getString("track", "")) edit.putString("track", trackJson)
        if (queueJson != p.getString("queue", "[]")) edit.putString("queue", queueJson)
        edit.putString("repeat", repeat).putLong("position", maxOf(0, position)).putLong("duration", maxOf(0, duration)).putFloat("volume", volume).putBoolean("muted", muted).apply()
    }

    /** Registers a saved ext- song again (after a restart) if its file is still readable. */
    @JvmStatic fun restoreExternal(context: Context, id: String?): Boolean {
        if (id == null || !id.startsWith(ExternalOpen.PREFIX)) return false
        return try { ExternalOpen.restore(context, id, JSONObject(prefs(context).getString("externals", "{}") ?: "{}").optJSONObject(id)) } catch (_: JSONException) { false }
    }

    /** The saved queue with only the songs that can still play (ext- songs are registered again on the way). */
    @JvmStatic fun restoredQueue(context: Context, queue: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until queue.length()) {
            val item = queue.optJSONObject(i) ?: continue; val id = item.optString("id")
            if (!id.startsWith(ExternalOpen.PREFIX) || ExternalOpen.has(id) || restoreExternal(context, id)) out.put(item)
        }
        return out
    }

    @JvmStatic fun selectVideo(context: Context, data: JSONObject) {
        val track = data.optJSONObject("track") ?: return
        if (!track.optBoolean("video")) return
        val old = read(context); val queue = data.optJSONArray("queue")
        save(context, track, queue ?: old.queue, data.optString("repeat", old.repeat), 0, (track.optDouble("duration") * 1000).toLong(),
            data.optDouble("volume", old.volume.toDouble()).toFloat(), data.optBoolean("muted", old.muted))
    }

    @JvmStatic fun saveVolume(context: Context, volume: Float, muted: Boolean) { prefs(context).edit().putFloat("volume", volume).putBoolean("muted", muted).apply() }

    @JvmStatic fun setTheme(context: Context, theme: String?): Boolean {
        val next = OndaTheme.clean(theme); val p = prefs(context)
        if (next == p.getString("theme", "dark")) return false
        p.edit().putString("theme", next).apply(); return true
    }

    @JvmStatic fun theme(context: Context): String = prefs(context).getString("theme", "dark") ?: "dark"

    @JvmStatic fun listeningHistory(context: Context): JSONObject =
        try { JSONObject(prefs(context).getString("listening_history", "{\"version\":1,\"entries\":{}}") ?: "{}") } catch (_: JSONException) { JSONObject() }

    /** Apagar histórico (Sua Onda): também esquece as "Últimas tocadas" deste aparelho. */
    @JvmStatic fun clearListeningHistory(context: Context) { prefs(context).edit().remove("listening_history").commit() }

    @JvmStatic fun recordListening(context: Context, id: String?) {
        if (!MainActivity.validId(id)) return
        try {
            val history = listeningHistory(context); val entries = history.optJSONObject("entries") ?: JSONObject()
            val count = entries.optJSONObject(id!!)?.optInt("count") ?: 0
            entries.put(id, JSONObject().put("count", minOf(1000000, count + 1)).put("lastPlayed", System.currentTimeMillis()))
            if (entries.length() > 5000) {
                var oldest: String? = null; var at = Long.MAX_VALUE
                for (key in entries.keys()) { val time = entries.getJSONObject(key).optLong("lastPlayed"); if (time < at) { oldest = key; at = time } }
                if (oldest != null) entries.remove(oldest)
            }
            history.put("version", 1).put("entries", entries); prefs(context).edit().putString("listening_history", history.toString()).apply()
        } catch (_: JSONException) {}
    }

    @JvmStatic fun snapshot(context: Context): String {
        val s = read(context); val track = s.track
        if (!available(context, track)) return "{}"
        return try {
            JSONObject().put("id", track!!.optString("id")).put("playing", false).put("buffering", false)
                .put("position", s.position / 1000.0).put("duration", s.duration / 1000.0).put("volume", s.volume.toDouble()).put("muted", s.muted)
                .put("video", false).put("repeat", s.repeat).put("error", "").put("queue", restoredQueue(context, s.queue)).put("temporary", s.temporary).toString()
        } catch (_: JSONException) { "{}" }
    }
}
