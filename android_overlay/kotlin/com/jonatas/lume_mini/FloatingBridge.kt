package com.jonatas.lume_mini

import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.playback.Guest
import com.interbus.ondaplayer.playback.OndaPlayer
import com.interbus.ondaplayer.playback.OutputRoute
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** O player visto pela janelinha: uma faixa só, na mesma língua da [PlayerBridge]. */
class FloatingBridge(messenger: BinaryMessenger) : MethodChannel.MethodCallHandler, EventChannel.StreamHandler, OndaPlayer.Listener {
    private val commands = MethodChannel(messenger, "lume/player").also { it.setMethodCallHandler(this) }
    private val events = EventChannel(messenger, "lume/player/state").also { it.setStreamHandler(this) }
    private var sink: EventChannel.EventSink? = null
    private var watching: Job? = null

    fun close() {
        onCancel(null)
        commands.setMethodCallHandler(null)
        events.setStreamHandler(null)
    }

    override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
        this.sink = sink
        OndaPlayer.addListener(this)
        onPlayerChanged(timelineChanged = true, discontinuity = false)
        watching?.cancel()
        watching = CoroutineScope(Dispatchers.Main.immediate).launch {
            combine(OutputRoute.route, OutputRoute.bitPerfectActive) { route, exact ->
                mapOf("output" to mapOf("kind" to route.kind.name.lowercase(), "name" to route.name, "bitPerfect" to exact))
            }.collect { sink.success(it) }
        }
    }

    override fun onCancel(arguments: Any?) {
        watching?.cancel()
        OndaPlayer.removeListener(this)
        sink = null
    }

    override fun onPlayerChanged(timelineChanged: Boolean, discontinuity: Boolean) {
        val out = sink ?: return
        val item = OndaPlayer.current
        if (!Guest.active || item == null) return
        out.success(
            mapOf(
                "ids" to longArrayOf(item.id), "keys" to intArrayOf(0),
                "songs" to listOf(
                    mapOf(
                        "id" to item.id, "title" to item.title, "artist" to item.artist, "album" to item.album, "albumId" to item.albumId,
                        "durationMs" to item.durationMs, "uri" to item.uri.toString(),
                    ),
                ),
                "index" to 0, "upcoming" to IntArray(0), "playing" to OndaPlayer.isPlaying, "positionMs" to OndaPlayer.positionMs(),
                "durationMs" to OndaPlayer.durationMs(), "speed" to OndaPlayer.speed.toDouble(), "shuffle" to false, "repeat" to 0,
                "origin" to "", "error" to OndaPlayer.lastError,
            ),
        )
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        if (Guest.active) when (call.method) {
            "toggle" -> if (OndaPlayer.isPlaying) OndaPlayer.pause() else OndaPlayer.play()
            "seek" -> OndaPlayer.seekToPosition(call.argument<Number>("ms")!!.toLong())
            "pulse" -> return result.success(
                OndaEngine.status.value.let {
                    mapOf(
                        "id" to OndaPlayer.current?.id, "positionMs" to OndaPlayer.positionMs(), "underruns" to OndaPlayer.underruns,
                        "active" to it.active, "codec" to it.codec, "bits" to it.bitsPerSample, "rate" to it.sampleRate, "speed" to OndaPlayer.speed.toDouble(),
                    )
                },
            )
            else -> return result.notImplemented()
        }
        result.success(null)
    }
}
