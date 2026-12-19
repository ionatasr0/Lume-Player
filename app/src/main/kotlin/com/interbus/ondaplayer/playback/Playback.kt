package com.interbus.ondaplayer.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.radio.RadioFavorites
import com.interbus.ondaplayer.radio.RadioStation

data class NowPlaying(
    val id: Long?,
    val title: String,
    val artist: String,
    val albumId: Long,
    val isPlaying: Boolean,
    val durationMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    val queue: List<QueueEntry>,
    val index: Int,
    /** Índices da fila na ordem em que vão tocar depois da atual (respeita o aleatório). */
    val upcoming: List<Int>,
    /** Id da emissora quando o que toca é uma rádio ao vivo; null para música do aparelho. */
    val radioId: String? = null,
    /** Logo da emissora (rádio). */
    val radioArt: String = "",
) {
    val isRadio: Boolean get() = radioId != null
}

data class QueueEntry(val id: Long?, val title: String, val artist: String, val albumId: Long, val key: String = "track:$id")

/** Ponte entre a interface e o [OndaPlayer] (mesmo processo, sem controlador intermediário). */
object Playback {
    /** Verdadeiro depois de [connect]: os comandos já chegam ao player. */
    var ready: Boolean by mutableStateOf(false)
        private set
    var now: NowPlaying? by mutableStateOf(null)
        private set

    var positionRevision by mutableStateOf(0)
        private set

    private var appContext: Context? = null
    private val main = Handler(Looper.getMainLooper())

    /** De onde veio a fila (álbum, pasta, playlist…). */
    var origin: String by mutableStateOf("")
        private set

    private val listener = object : OndaPlayer.Listener {
        override fun onPlayerChanged(timelineChanged: Boolean, discontinuity: Boolean) {
            if (discontinuity) positionRevision++
            refresh(timelineChanged)
        }
    }

    fun connect(context: Context) {
        if (ready) return
        val app = context.applicationContext
        appContext = app
        OndaPlayer.init(app)
        OndaPlayer.addListener(listener)
        OndaPlayer.radioStep = { stepStation(it) }
        RadioFavorites.init(app)
        ready = true
        if (origin.isEmpty()) origin = ResumeStore.origin(app)
        refresh()
        // Reabriu o app com a fila vazia: devolve a fila inteira, parada na mesma música.
        // Ajustes › Reprodução › Retomar ao abrir.
        if (OndaPlayer.items.isEmpty() && OndaSettings.playback.value.resume) resumeFromDisk(app, play = false)
    }

    /** Recarrega a última fila salva (abrir o app, botão do fone com o app fechado). */
    fun resumeFromDisk(app: Context, play: Boolean, then: (() -> Unit)? = null) {
        Thread {
            val saved = runCatching { ResumeStore.load(app) }.getOrNull()
            main.post {
                if (saved != null && OndaPlayer.items.isEmpty()) {
                    OndaPlayer.init(app)
                    origin = saved.origin
                    OndaPlayer.setShuffle(saved.shuffle)
                    OndaPlayer.setItems(saved.items, saved.index, saved.positionMs)
                    if (play) OndaPlayer.play()
                }
                then?.invoke()
            }
        }.start()
    }

    fun release() {
        OndaPlayer.removeListener(listener)
        ready = false
        now = null
    }

    private fun refresh(timelineChanged: Boolean = true) {
        if (!ready) return
        val items = OndaPlayer.items
        if (items.isEmpty()) {
            now = null
            return
        }
        val index = OndaPlayer.index
        val item = OndaPlayer.current
        val previous = now?.takeUnless { timelineChanged || it.queue.size != items.size }
        val queue = previous?.queue ?: items.map { QueueEntry(it.id, it.title, it.artist, it.albumId, it.key) }
        now = NowPlaying(
            id = item?.id,
            title = item?.title.orEmpty(),
            artist = item?.artist.orEmpty(),
            albumId = item?.albumId ?: 0L,
            isPlaying = OndaPlayer.isPlaying,
            durationMs = OndaPlayer.durationMs().coerceAtLeast(0L),
            shuffle = OndaPlayer.shuffle,
            repeatMode = OndaPlayer.repeat,
            queue = queue,
            index = index,
            upcoming = OndaPlayer.upcomingIndices(),
            radioId = item?.radio?.id,
            radioArt = item?.radio?.favicon.orEmpty(),
        )
    }

    // ── Rádio (Lume FM) ──

    /** Emissoras da lista em que a pessoa escolheu a atual: "anterior" e "próxima" andam por ela. */
    private var radioList: List<RadioStation> = emptyList()

    /** Toca uma emissora ao vivo no lugar da fila. */
    fun playStation(station: RadioStation, list: List<RadioStation> = listOf(station)) {
        if (!ready) return
        radioList = list.ifEmpty { listOf(station) }
        origin = "Rádio"
        RadioFavorites.played(station)
        val line = listOf("Rádio", station.state.ifBlank { com.interbus.ondaplayer.radio.RadioPlaces.countryName(station.country) })
            .filter { it.isNotBlank() }.joinToString(" · ")
        val item = OndaPlayer.Item(
            OndaPlayer.newKey(), -1L, android.net.Uri.parse(station.url), station.name, line, line, 0L, 0L, station,
        )
        OndaPlayer.setShuffle(false)
        OndaPlayer.setRepeat(OndaPlayer.REPEAT_OFF)
        OndaPlayer.setItems(listOf(item), 0, 0L)
        OndaPlayer.play()
    }

    /** Pula [delta] emissoras na lista (-1 anterior, 1 próxima), voltando ao começo no fim. */
    fun stepStation(delta: Int) {
        val id = OndaPlayer.current?.radio?.id ?: return
        val list = radioList
        if (list.size < 2) return
        val at = list.indexOfFirst { it.id == id }
        if (at < 0) return
        playStation(list[(at + delta + list.size) % list.size], list)
    }

    fun position(): Long = if (ready) OndaPlayer.positionMs() else 0L

    private fun Track.toItem() = OndaPlayer.Item(OndaPlayer.newKey(), id, uri, title, artist, album, albumId, durationMs)

    fun play(tracks: List<Track>, start: Int = 0, shuffle: Boolean = false, from: String? = null) {
        if (!ready || tracks.isEmpty()) return
        if (from != null) {
            origin = from
            appContext?.let { ResumeStore.saveOrigin(it, from) }
        }
        val first = if (shuffle) tracks.indices.random() else start.coerceIn(0, tracks.lastIndex)
        // Monta a fila com o aleatório desligado e só depois liga: a ordem sorteada começa pela
        // primeira música, com todas as outras depois dela.
        OndaPlayer.setShuffle(false)
        OndaPlayer.setItems(tracks.map { it.toItem() }, first, 0L)
        OndaPlayer.play()
        if (shuffle) OndaPlayer.setShuffle(true)
    }

    fun playNext(track: Track) = playNextAll(listOf(track))

    /** Várias músicas logo depois da atual, na ordem da lista. Com a fila vazia, toca a lista do começo. */
    fun playNextAll(tracks: List<Track>) {
        if (!ready || tracks.isEmpty()) return
        if (OndaPlayer.items.isEmpty()) return play(tracks)
        OndaPlayer.insertItems(OndaPlayer.index + 1, tracks.map { it.toItem() }, nextInOrder = true)
    }

    /** Várias músicas no fim da fila. */
    fun addAllToQueue(tracks: List<Track>) {
        if (!ready || tracks.isEmpty()) return
        if (OndaPlayer.items.isEmpty()) return play(tracks)
        OndaPlayer.insertItems(OndaPlayer.items.size, tracks.map { it.toItem() }, nextInOrder = false)
    }

    fun addToQueue(track: Track) = addAllToQueue(listOf(track))

    fun toggle() {
        if (!ready) return
        if (OndaPlayer.isPlaying) OndaPlayer.pause() else OndaPlayer.play()
    }

    fun next() { if (ready) OndaPlayer.next() }
    fun previous() { if (ready) OndaPlayer.previous() }
    fun seekTo(ms: Long) { if (ready) OndaPlayer.seekToPosition(ms) }
    fun jumpTo(index: Int) {
        if (!ready) return
        OndaPlayer.seekTo(index, 0L)
        OndaPlayer.play()
    }

    fun removeAt(index: Int) { if (ready) OndaPlayer.removeAt(index) }

    /** Tira da fila tudo o que viria depois da atual. */
    fun clearUpcoming() {
        if (!ready) return
        OndaPlayer.upcomingIndices().sortedDescending().forEach { OndaPlayer.removeAt(it) }
    }

    /**
     * Muda a ordem do que vem a seguir. Com o aleatório desligado, move na fila;
     * ligado, regrava a ordem sorteada — o aleatório continua ligado.
     */
    fun reorderUpcoming(from: Int, to: Int, expectedKeys: List<String>? = null) {
        if (!ready) return
        val snapshot = now ?: return
        val list = snapshot.upcoming
        if (expectedKeys != null && list.map { snapshot.queue[it].key } != expectedKeys) return
        if (from !in list.indices || to !in list.indices || from == to) return
        if (OndaPlayer.shuffle) {
            OndaPlayer.setUpcomingOrder(list.toMutableList().apply { add(to, removeAt(from)) })
        } else {
            OndaPlayer.move(list[from], list[to])
        }
    }

    /**
     * Toca agora a música que está na posição [pos] de "A seguir" (arrastada até "Tocando agora").
     * O resto da fila fica como estava. Com o aleatório desligado, ela vira a próxima e pula para
     * ela; ligado, ela passa na frente na ordem sorteada e as demais seguem depois, sem perder nenhuma.
     */
    fun playUpcomingNow(pos: Int) {
        if (!ready) return
        val list = OndaPlayer.upcomingIndices()
        val target = list.getOrNull(pos) ?: return
        if (OndaPlayer.shuffle) {
            if (pos > 0) OndaPlayer.setUpcomingOrder(listOf(target) + list.filter { it != target })
            OndaPlayer.seekTo(target, 0L)
        } else if (pos == 0) {
            OndaPlayer.seekTo(target, 0L)
        } else {
            val next = list.first()
            OndaPlayer.move(target, next)
            OndaPlayer.seekTo(next, 0L)
        }
        OndaPlayer.play()
    }

    /** Música atual parada para o arquivo dela ser regravado (editar etiquetas). */
    class FileEditHold(val index: Int, val positionMs: Long, val playWhenReady: Boolean)

    /**
     * Se [trackId] estiver tocando, solta o arquivo antes de ele ser regravado.
     * Depois chame [releaseFileEdit] (mesmo se a gravação falhar).
     */
    fun holdForFileEdit(trackId: Long): FileEditHold? {
        if (!ready || OndaPlayer.current?.id != trackId) return null
        val hold = FileEditHold(OndaPlayer.index, OndaPlayer.positionMs(), OndaPlayer.playWhenReady)
        OndaPlayer.pause()
        OndaPlayer.hold()
        return hold
    }

    /** Atualiza nome/artista/álbum na fila e, se a música atual foi parada, volta de onde estava. */
    fun releaseFileEdit(hold: FileEditHold?, updated: Track?) {
        if (!ready) return
        if (updated != null) {
            OndaPlayer.items.forEachIndexed { i, it ->
                if (it.id == updated.id) {
                    OndaPlayer.replaceItem(i, OndaPlayer.Item(it.key, it.id, it.uri, updated.title, updated.artist, updated.album, it.albumId, it.durationMs))
                }
            }
        }
        if (hold != null && hold.index < OndaPlayer.items.size) {
            OndaPlayer.resumeAfterHold(hold.index, hold.positionMs, hold.playWhenReady)
        }
        refresh()
    }

    /** Tira da fila todas as vezes em que [trackId] aparece (arquivo excluído do aparelho). */
    fun removeEverywhere(trackId: Long) {
        if (!ready) return
        for (i in OndaPlayer.items.indices.reversed()) if (OndaPlayer.items[i].id == trackId) OndaPlayer.removeAt(i)
    }

    fun toggleShuffle() { if (ready) OndaPlayer.setShuffle(!OndaPlayer.shuffle) }

    fun cycleRepeat() {
        if (!ready) return
        OndaPlayer.setRepeat(
            when (OndaPlayer.repeat) {
                OndaPlayer.REPEAT_OFF -> OndaPlayer.REPEAT_ALL
                OndaPlayer.REPEAT_ALL -> OndaPlayer.REPEAT_ONE
                else -> OndaPlayer.REPEAT_OFF
            },
        )
    }

    /** Pedido vindo do sistema ("tocar música", assistente): "" toca tudo no aleatório. */
    var pendingSearch: String? by mutableStateOf(null)

    /** Atalho vindo de um widget: "shuffle", "favorites", "playlists" ou "search". */
    var pendingShortcut: String? by mutableStateOf(null)
}
