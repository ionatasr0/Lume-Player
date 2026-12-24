package com.jonatas.lume.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.jonatas.lume.data.LumeSettings
import com.jonatas.lume.data.Track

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
)

data class QueueEntry(val id: Long?, val title: String, val artist: String, val albumId: Long, val key: String = "track:$id")

/** Ponte entre a interface e o [LumePlayer] (mesmo processo, sem controlador intermediário). */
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

    private val listener = object : LumePlayer.Listener {
        override fun onPlayerChanged(timelineChanged: Boolean, discontinuity: Boolean) {
            if (discontinuity) positionRevision++
            refresh(timelineChanged)
        }
    }

    fun connect(context: Context) {
        if (ready) return
        val app = context.applicationContext
        appContext = app
        LumePlayer.init(app)
        LumePlayer.addListener(listener)
        ready = true
        if (origin.isEmpty()) origin = ResumeStore.origin(app)
        refresh()
        // Reabriu o app com a fila vazia: devolve a fila inteira, parada na mesma música.
        // Ajustes › Reprodução › Retomar ao abrir.
        if (LumePlayer.items.isEmpty() && LumeSettings.playback.value.resume) resumeFromDisk(app, play = false)
    }

    /** Recarrega a última fila salva (abrir o app, botão do fone com o app fechado). */
    fun resumeFromDisk(app: Context, play: Boolean, then: (() -> Unit)? = null) {
        Thread {
            val saved = runCatching { ResumeStore.load(app) }.getOrNull()
            main.post {
                if (saved != null && LumePlayer.items.isEmpty()) {
                    LumePlayer.init(app)
                    origin = saved.origin
                    LumePlayer.setShuffle(saved.shuffle)
                    LumePlayer.setItems(saved.items, saved.index, saved.positionMs)
                    if (play) LumePlayer.play()
                }
                then?.invoke()
            }
        }.start()
    }

    fun release() {
        LumePlayer.removeListener(listener)
        ready = false
        now = null
    }

    private fun refresh(timelineChanged: Boolean = true) {
        if (!ready) return
        val items = LumePlayer.items
        if (items.isEmpty()) {
            now = null
            return
        }
        val index = LumePlayer.index
        val item = LumePlayer.current
        val previous = now?.takeUnless { timelineChanged || it.queue.size != items.size }
        val queue = previous?.queue ?: items.map { QueueEntry(it.id, it.title, it.artist, it.albumId, it.key) }
        now = NowPlaying(
            id = item?.id,
            title = item?.title.orEmpty(),
            artist = item?.artist.orEmpty(),
            albumId = item?.albumId ?: 0L,
            isPlaying = LumePlayer.isPlaying,
            durationMs = LumePlayer.durationMs().coerceAtLeast(0L),
            shuffle = LumePlayer.shuffle,
            repeatMode = LumePlayer.repeat,
            queue = queue,
            index = index,
            upcoming = LumePlayer.upcomingIndices(),
        )
    }

    fun position(): Long = if (ready) LumePlayer.positionMs() else 0L

    /** Volume (dBFS) do trecho que toca agora, para as letras brilharem mais nas partes fortes. */
    fun levelDb(): Float = if (ready) LumePlayer.levelDb() else Float.NaN

    private fun Track.toItem() = LumePlayer.Item(LumePlayer.newKey(), id, uri, title, artist, album, albumId, durationMs)

    fun play(tracks: List<Track>, start: Int = 0, shuffle: Boolean = false, from: String? = null) {
        if (!ready || tracks.isEmpty()) return
        if (from != null) {
            origin = from
            appContext?.let { ResumeStore.saveOrigin(it, from) }
        }
        val first = if (shuffle) tracks.indices.random() else start.coerceIn(0, tracks.lastIndex)
        // Monta a fila com o aleatório desligado e só depois liga: a ordem sorteada começa pela
        // primeira música, com todas as outras depois dela.
        LumePlayer.setShuffle(false)
        LumePlayer.setItems(tracks.map { it.toItem() }, first, 0L)
        LumePlayer.play()
        if (shuffle) LumePlayer.setShuffle(true)
    }

    /** Uma música que chegou de fora entra logo depois da atual e assume, sem perder a fila. */
    fun playInQueue(item: LumePlayer.Item, positionMs: Long, play: Boolean) {
        if (!ready) return
        if (LumePlayer.items.isEmpty()) LumePlayer.setItems(listOf(item), 0, positionMs)
        else {
            LumePlayer.insertItems(LumePlayer.index + 1, listOf(item), nextInOrder = true)
            LumePlayer.seekTo(LumePlayer.items.indexOfFirst { it.key == item.key }, positionMs)
        }
        if (play) LumePlayer.play()
    }

    fun playNext(track: Track) = playNextAll(listOf(track))

    /** Várias músicas logo depois da atual, na ordem da lista. Com a fila vazia, toca a lista do começo. */
    fun playNextAll(tracks: List<Track>) {
        if (!ready || tracks.isEmpty()) return
        if (LumePlayer.items.isEmpty()) return play(tracks)
        LumePlayer.insertItems(LumePlayer.index + 1, tracks.map { it.toItem() }, nextInOrder = true)
    }

    /** Várias músicas no fim da fila. */
    fun addAllToQueue(tracks: List<Track>) {
        if (!ready || tracks.isEmpty()) return
        if (LumePlayer.items.isEmpty()) return play(tracks)
        LumePlayer.insertItems(LumePlayer.items.size, tracks.map { it.toItem() }, nextInOrder = false)
    }

    fun addToQueue(track: Track) = addAllToQueue(listOf(track))

    fun toggle() {
        if (!ready) return
        if (LumePlayer.isPlaying) LumePlayer.pause() else LumePlayer.play()
    }

    fun next() { if (ready) LumePlayer.next() }
    fun previous() { if (ready) LumePlayer.previous() }
    fun seekTo(ms: Long) { if (ready) LumePlayer.seekToPosition(ms) }
    fun jumpTo(index: Int) {
        if (!ready) return
        LumePlayer.seekTo(index, 0L)
        LumePlayer.play()
    }

    fun removeAt(index: Int) { if (ready) LumePlayer.removeAt(index) }

    /** Tira da fila tudo o que viria depois da atual. */
    fun clearUpcoming() {
        if (!ready) return
        LumePlayer.upcomingIndices().sortedDescending().forEach { LumePlayer.removeAt(it) }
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
        if (LumePlayer.shuffle) {
            LumePlayer.setUpcomingOrder(list.toMutableList().apply { add(to, removeAt(from)) })
        } else {
            LumePlayer.move(list[from], list[to])
        }
    }

    /**
     * Toca agora a música que está na posição [pos] de "A seguir" (arrastada até "Tocando agora").
     * O resto da fila fica como estava. Com o aleatório desligado, ela vira a próxima e pula para
     * ela; ligado, ela passa na frente na ordem sorteada e as demais seguem depois, sem perder nenhuma.
     */
    fun playUpcomingNow(pos: Int) {
        if (!ready) return
        val list = LumePlayer.upcomingIndices()
        val target = list.getOrNull(pos) ?: return
        if (LumePlayer.shuffle) {
            if (pos > 0) LumePlayer.setUpcomingOrder(listOf(target) + list.filter { it != target })
            LumePlayer.seekTo(target, 0L)
        } else if (pos == 0) {
            LumePlayer.seekTo(target, 0L)
        } else {
            val next = list.first()
            LumePlayer.move(target, next)
            LumePlayer.seekTo(next, 0L)
        }
        LumePlayer.play()
    }

    /** Música atual parada para o arquivo dela ser regravado (editar etiquetas). */
    class FileEditHold(val index: Int, val positionMs: Long, val playWhenReady: Boolean)

    /**
     * Se [trackId] estiver tocando, solta o arquivo antes de ele ser regravado.
     * Depois chame [releaseFileEdit] (mesmo se a gravação falhar).
     */
    fun holdForFileEdit(trackId: Long): FileEditHold? {
        if (!ready || LumePlayer.current?.id != trackId) return null
        val hold = FileEditHold(LumePlayer.index, LumePlayer.positionMs(), LumePlayer.playWhenReady)
        LumePlayer.pause()
        LumePlayer.hold()
        return hold
    }

    /** Atualiza nome/artista/álbum na fila e, se a música atual foi parada, volta de onde estava. */
    fun releaseFileEdit(hold: FileEditHold?, updated: Track?) {
        if (!ready) return
        if (updated != null) {
            LumePlayer.items.forEachIndexed { i, it ->
                if (it.id == updated.id) {
                    LumePlayer.replaceItem(i, LumePlayer.Item(it.key, it.id, it.uri, updated.title, updated.artist, updated.album, it.albumId, it.durationMs))
                }
            }
        }
        if (hold != null && hold.index < LumePlayer.items.size) {
            LumePlayer.resumeAfterHold(hold.index, hold.positionMs, hold.playWhenReady)
        }
        refresh()
    }

    /** Tira da fila todas as vezes em que [trackId] aparece (arquivo excluído do aparelho). */
    fun removeEverywhere(trackId: Long) {
        if (!ready) return
        for (i in LumePlayer.items.indices.reversed()) if (LumePlayer.items[i].id == trackId) LumePlayer.removeAt(i)
    }

    fun toggleShuffle() { if (ready) LumePlayer.setShuffle(!LumePlayer.shuffle) }

    fun cycleRepeat() {
        if (!ready) return
        LumePlayer.setRepeat(
            when (LumePlayer.repeat) {
                LumePlayer.REPEAT_OFF -> LumePlayer.REPEAT_ALL
                LumePlayer.REPEAT_ALL -> LumePlayer.REPEAT_ONE
                else -> LumePlayer.REPEAT_OFF
            },
        )
    }

    /** Pedido vindo do sistema ("tocar música", assistente): "" toca tudo no aleatório. */
    var pendingSearch: String? by mutableStateOf(null)

    /** Arquivo de áudio que outro app pediu para abrir com o Lume. */
    var pendingOpen: android.net.Uri? by mutableStateOf(null)

    /** Atalho vindo de um widget: "shuffle", "favorites", "playlists" ou "search". */
    var pendingShortcut: String? by mutableStateOf(null)
}
