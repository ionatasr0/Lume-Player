package com.jonatas.lume_mini

import android.content.Context
import com.jonatas.lume.data.LibraryRepository
import com.jonatas.lume.data.LibraryState
import com.jonatas.lume.data.LumeSettings
import com.jonatas.lume.data.UserStore
import com.jonatas.lume.engine.LumeEngine
import com.jonatas.lume.playback.Guest
import com.jonatas.lume.playback.LumePlayer
import com.jonatas.lume.playback.OutputRoute
import com.jonatas.lume.playback.Playback
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Liga a tela (Flutter) ao player do Lume. A fila oficial mora aqui, no lado Android: a tela manda
 * comandos e recebe o estado. Tudo na thread principal, como o LumePlayer pede.
 */
class PlayerBridge(private val context: Context, messenger: BinaryMessenger) :
    MethodChannel.MethodCallHandler, EventChannel.StreamHandler, LumePlayer.Listener {
    private val commands = MethodChannel(messenger, "lume/player")
    private val events = EventChannel(messenger, "lume/player/state")
    private var sink: EventChannel.EventSink? = null

    /** Faixas cujo nome a tela já conhece: a fila seguinte vai só com os números. */
    private val described = HashSet<Long>()
    /** A chave do Lume é um texto longo; para a tela vai um número. */
    private val keys = HashMap<String, Int>()
    private var nextKey = 0
    private var watching: Job? = null

    init {
        commands.setMethodCallHandler(this)
        events.setStreamHandler(this)
    }

    fun close() {
        watching?.cancel()
        LumePlayer.removeListener(this)
        commands.setMethodCallHandler(null)
        events.setStreamHandler(null)
        sink = null
    }

    override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
        this.sink = sink
        described.clear()
        // O Playback entra antes na lista de ouvintes: quando a ponte é avisada, ele já está em dia.
        Playback.connect(context)
        LumePlayer.removeListener(this)
        LumePlayer.addListener(this)
        send(queue = true)
        watching?.cancel()
        // O que muda fora da fila: saída de som, favoritas e timer. Cada um vai sozinho, só quando muda.
        watching = CoroutineScope(Dispatchers.Main.immediate).launch {
            launch {
                combine(OutputRoute.route, OutputRoute.bitPerfectActive) { route, exact ->
                    mapOf("output" to mapOf("kind" to route.kind.name.lowercase(), "name" to route.name, "bitPerfect" to exact))
                }.collect { sink.success(it) }
            }
            launch {
                UserStore.data.map { it.favorites }.distinctUntilChanged()
                    .collect { sink.success(mapOf("favorites" to it.toLongArray())) }
            }
            launch {
                UserStore.data.map { it.favoriteFolders }.distinctUntilChanged()
                    .collect { sink.success(mapOf("starred" to it.toList())) }
            }
            launch { LumeSettings.sleepAt.collect { sink.success(mapOf("sleepAt" to (it ?: 0L))) } }
        }
    }

    override fun onCancel(arguments: Any?) {
        watching?.cancel()
        LumePlayer.removeListener(this)
        sink = null
    }

    override fun onPlayerChanged(timelineChanged: Boolean, discontinuity: Boolean) = send(timelineChanged)

    private fun send(queue: Boolean) {
        val out = sink ?: return
        // A janelinha tem a própria tela; aqui a fila segue como estava.
        if (Guest.active) return
        val state = HashMap<String, Any?>()
        if (queue) {
            val items = LumePlayer.items
            val live = HashMap<String, Int>(items.size * 2)
            state["ids"] = LongArray(items.size) { items[it].id }
            state["keys"] = IntArray(items.size) { i -> (keys[items[i].key] ?: nextKey++).also { live[items[i].key] = it } }
            keys.clear()
            keys.putAll(live)
            state["songs"] = items.filter { described.add(it.id) }.map {
                mapOf(
                    "id" to it.id, "title" to it.title, "artist" to it.artist, "album" to it.album, "albumId" to it.albumId,
                    "durationMs" to it.durationMs, "uri" to it.uri.toString(),
                )
            }
        }
        state["index"] = LumePlayer.index
        state["upcoming"] = LumePlayer.upcomingIndices().toIntArray()
        state["playing"] = LumePlayer.isPlaying
        state["positionMs"] = LumePlayer.positionMs()
        state["durationMs"] = LumePlayer.durationMs()
        state["speed"] = LumePlayer.speed.toDouble()
        state["shuffle"] = LumePlayer.shuffle
        state["repeat"] = LumePlayer.repeat
        state["origin"] = Playback.origin
        state["error"] = LumePlayer.lastError
        out.success(state)
    }

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        // Uma tela antiga fechando depois de esta abrir desliga o Playback; aqui ele volta.
        Playback.connect(context)
        when (call.method) {
            "pulse" -> return result.success(pulse())
            "engine" -> return result.success(engine())
            "play" -> {
                val ids = call.argument<LongArray>("ids") ?: LongArray(0)
                // Esses nomes vieram da própria tela: não precisa devolver.
                ids.forEach(described::add)
                val start = call.argument<Int>("start") ?: 0
                val tracks = tracks(call)
                // Se alguma faixa sumiu do aparelho, a escolhida continua sendo a que toca.
                val at = ids.take(start).count { library?.byId?.containsKey(it) == true }
                Playback.play(tracks, at, call.argument<Boolean>("shuffle") == true, call.argument<String>("from"))
            }
            "playNext" -> Playback.playNextAll(tracks(call))
            "addToQueue" -> Playback.addAllToQueue(tracks(call))
            "toggle" -> Playback.toggle()
            "next" -> Playback.next()
            "previous" -> Playback.previous()
            "seek" -> Playback.seekTo(call.argument<Number>("ms")!!.toLong())
            "jumpTo" -> indexOf(call, "key")?.let(Playback::jumpTo)
            "remove" -> indexOf(call, "key")?.let(Playback::removeAt)
            // Por chave, e não por posição: se a faixa trocou no meio do arrastar, nada sai do lugar errado.
            "move" -> {
                val upcoming = LumePlayer.upcomingIndices()
                val from = upcoming.indexOf(indexOf(call, "key"))
                val to = upcoming.indexOf(indexOf(call, "target"))
                if (from >= 0 && to >= 0) Playback.reorderUpcoming(from, to)
                send(queue = false)
            }
            "playNow" -> {
                val at = LumePlayer.upcomingIndices().indexOf(indexOf(call, "key"))
                if (at >= 0) Playback.playUpcomingNow(at)
            }
            "clearUpcoming" -> Playback.clearUpcoming()
            "shuffle" -> Playback.toggleShuffle()
            "favorite" -> UserStore.toggleFavorite(call.argument<Number>("id")!!.toLong())
            "star" -> UserStore.toggleFolder(call.argument<String>("path")!!)
            "sleep" -> LumeSettings.setSleepTimer(call.argument<Int>("minutes"))
            "repeat" -> Playback.cycleRepeat()
            else -> return result.notImplemented()
        }
        result.success(null)
    }

    private val library get() = (LibraryRepository.state.value as? LibraryState.Ready)?.library

    private fun tracks(call: MethodCall) = (call.argument<LongArray>("ids") ?: LongArray(0)).toList().mapNotNull { library?.byId?.get(it) }

    private fun indexOf(call: MethodCall, name: String): Int? {
        val wanted = call.argument<Int>(name) ?: return null
        return LumePlayer.items.indexOfFirst { keys[it.key] == wanted }.takeIf { it >= 0 }
    }

    /** Onde a música está e o que o motor contou do arquivo aberto. */
    private fun pulse(): Map<String, Any?> = LumeEngine.status.value.let {
        mapOf(
            "id" to LumePlayer.current?.id, "positionMs" to LumePlayer.positionMs(), "underruns" to LumePlayer.underruns,
            "active" to it.active, "codec" to it.codec, "bits" to it.bitsPerSample, "rate" to it.sampleRate, "speed" to LumePlayer.speed.toDouble(),
        )
    }

    private fun engine(): Map<String, Any?> = LumeEngine.status.value.let {
        mapOf(
            "active" to it.active, "codec" to it.codec, "bits" to it.bitsPerSample, "rate" to it.sampleRate,
            "float" to it.floatOutput, "underruns" to LumePlayer.underruns, "output" to OutputRoute.route.value.name, "api" to LumePlayer.outputApi,
        )
    }
}
