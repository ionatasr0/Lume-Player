package com.jonatas.lume_mini

import android.app.Activity
import android.content.Intent
import android.view.WindowManager
import com.interbus.ondaplayer.data.Connectivity
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.LyricsTextSize
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.lyrics.LyricRow
import com.interbus.ondaplayer.lyrics.LyricRows
import com.interbus.ondaplayer.lyrics.LyricWord
import com.interbus.ondaplayer.lyrics.Lyrics
import com.interbus.ondaplayer.lyrics.LyricsChoice
import com.interbus.ondaplayer.lyrics.LyricsRepository
import com.interbus.ondaplayer.lyrics.WordLyricsClient
import com.interbus.ondaplayer.playback.Playback
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** As letras do Lume para a tela do Flutter: quem busca, lê e escolhe é o LyricsRepository. */
class LyricsBridge(private val activity: Activity, messenger: BinaryMessenger) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val calls = MethodChannel(messenger, "lume/lyrics")
    private val states = EventChannel(messenger, "lume/lyrics/state")
    private var watching: Job? = null

    /** O seletor de arquivos do Android está aberto: para qual música e quem espera a resposta. */
    private var picking: Pair<Long, MethodChannel.Result>? = null

    init {
        LyricsRepository.init(activity)
        calls.setMethodCallHandler(::handle)
        states.setStreamHandler(object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
                watching?.cancel()
                watching = scope.launch {
                    launch {
                        combine(OndaSettings.lyrics, OndaSettings.network, OndaSettings.onlineAsked, Connectivity.online) { cfg, network, asked, internet ->
                            mapOf(
                                "synced" to cfg.synced, "word" to cfg.wordByWord, "glow" to cfg.glow, "size" to cfg.textSize.key,
                                "files" to cfg.useFiles, "embedded" to cfg.useEmbedded, "online" to cfg.useOnline, "save" to cfg.saveOffline,
                                "network" to network, "asked" to asked, "internet" to internet,
                            )
                        }.distinctUntilChanged().collect { sink.success(it) }
                    }
                    launch { LyricsRepository.arrived.collect { sink.success(mapOf("arrived" to it)) } }
                }
            }

            override fun onCancel(arguments: Any?) {
                watching?.cancel()
            }
        })
    }

    fun close() {
        calls.setMethodCallHandler(null)
        states.setStreamHandler(null)
        picking?.second?.success(null)
        picking = null
        scope.cancel()
    }

    private fun handle(call: MethodCall, result: MethodChannel.Result) {
        val id = call.argument<Number>("id")?.toLong() ?: 0L
        when (call.method) {
            "load" -> scope.launch { result.success(load(id, call.argument<Boolean>("force") == true)) }
            // Volume do trecho que toca agora; NaN não atravessa bem, então silêncio vira -99.
            "level" -> result.success(Playback.levelDb().toDouble().takeUnless(Double::isNaN) ?: -99.0)
            "hasTrack" -> scope.launch { result.success(track(id)?.let { LyricsRepository.hasTrackLyrics(activity, it) } ?: false) }
            "choose" -> {
                LyricsRepository.setChoice(activity, id, LyricsChoice.valueOf(call.argument<String>("choice")!!))
                result.success(null)
            }
            "shift" -> {
                LyricsRepository.setShift(activity, id, call.argument<Number>("ms")!!.toLong())
                result.success(null)
            }
            "clearFile" -> {
                LyricsRepository.clearManual(activity, id)
                result.success(null)
            }
            "pickFile" -> pick(id, result, FILE, Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))
            "pickFolder" -> pick(id, result, FOLDER, Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
            "answer" -> {
                OndaSettings.answerOnlineLyrics(call.argument<Boolean>("allow") == true)
                result.success(null)
            }
            "network" -> {
                OndaSettings.setNetworkAllowed(call.argument<Boolean>("allow") == true)
                result.success(null)
            }
            "set" -> {
                OndaSettings.updateLyrics {
                    it.copy(
                        synced = call.argument<Boolean>("synced")!!, wordByWord = call.argument<Boolean>("word")!!,
                        glow = call.argument<Boolean>("glow")!!, textSize = LyricsTextSize.fromKey(call.argument<String>("size")),
                        useFiles = call.argument<Boolean>("files")!!, useEmbedded = call.argument<Boolean>("embedded")!!,
                        useOnline = call.argument<Boolean>("online")!!, saveOffline = call.argument<Boolean>("save")!!,
                    )
                }
                result.success(null)
            }
            "saved" -> scope.launch {
                val count = withContext(Dispatchers.IO) { LyricsRepository.savedCount(activity) }
                result.success(mapOf("count" to count, "status" to WordLyricsClient.lastStatus))
            }
            "clearSaved" -> scope.launch {
                LyricsRepository.clearSaved(activity)
                result.success(null)
            }
            "keepOn" -> {
                val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                if (call.argument<Boolean>("on") == true) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
                result.success(null)
            }
            else -> result.notImplemented()
        }
    }

    private fun track(id: Long): Track? = (LibraryRepository.state.value as? LibraryState.Ready)?.library?.byId?.get(id)

    private suspend fun load(id: Long, force: Boolean): Map<String, Any?> {
        val lyrics = track(id)?.let { LyricsRepository.load(activity, it, force) }
        val cfg = OndaSettings.lyrics.value
        return withContext(Dispatchers.Default) {
            mapOf(
                "choice" to LyricsRepository.choice(activity, id).name,
                "hasFile" to LyricsRepository.hasManual(activity, id),
                "shift" to LyricsRepository.shift(id),
                // Vale perguntar pela busca online? Só se ela puder trazer algo mais animado que isto.
                "couldImprove" to (lyrics == null || LyricsRepository.rank(lyrics, cfg) < LyricsRepository.bestRank(cfg)),
                "lyrics" to lyrics?.let(::flat),
            )
        }
    }

    private fun flat(l: Lyrics): Map<String, Any?> = mapOf(
        "plain" to l.plain, "source" to l.source, "origin" to l.origin.name, "originLabel" to l.origin.label,
        "wordTiming" to l.hasWordTiming,
        "rows" to LyricRows.build(l.synced).map { row ->
            when (row) {
                is LyricRow.Pause -> mapOf("at" to row.timeMs, "end" to row.endMs)
                is LyricRow.Verse -> mapOf(
                    "at" to row.timeMs, "end" to row.endMs, "text" to row.line.text,
                    "words" to words(row.line.words), "back" to words(row.line.background),
                )
            }
        },
    )

    /** Três listas do mesmo tamanho pesam bem menos que um mapa por palavra. */
    private fun words(list: List<LyricWord>): Map<String, Any>? = if (list.isEmpty()) null else mapOf(
        "texts" to list.map { it.text }, "starts" to LongArray(list.size) { list[it].timeMs }, "ends" to LongArray(list.size) { list[it].endMs },
    )

    private fun pick(id: Long, result: MethodChannel.Result, code: Int, intent: Intent) {
        picking?.second?.success(null)
        picking = id to result
        @Suppress("DEPRECATION")
        runCatching { activity.startActivityForResult(intent, code) }.onFailure {
            picking = null
            result.error("lume", "Este aparelho não tem um seletor de arquivos", null)
        }
    }

    /** Responde null se a pessoa desistiu, falso se o arquivo não é uma letra. */
    fun onPicked(code: Int, data: Intent?): Boolean {
        if (code != FILE && code != FOLDER) return false
        val (id, result) = picking ?: return true
        picking = null
        val uri = data?.data
        if (uri == null) {
            result.success(null)
        } else if (code == FOLDER) {
            LyricsRepository.grantFolder(activity, uri)
            result.success(true)
        } else {
            scope.launch { result.success(LyricsRepository.setManual(activity, id, uri)) }
        }
        return true
    }

    private companion object {
        const val FILE = 81
        const val FOLDER = 82
    }
}
