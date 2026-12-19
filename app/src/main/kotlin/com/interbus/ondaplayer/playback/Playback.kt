package com.interbus.ondaplayer.playback

import android.os.Looper
import android.os.Handler
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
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
) {
    val isRadio: Boolean get() = radioId != null
}

data class QueueEntry(val id: Long?, val title: String, val artist: String, val albumId: Long, val key: String = "track:$id")

/** Ponte entre a interface e o PlaybackService (via MediaController). */
object Playback {
    var controller: MediaController? by mutableStateOf(null)
        private set
    var now: NowPlaying? by mutableStateOf(null)
        private set

    var positionRevision by mutableStateOf(0)
        private set

    private var pendingController: ListenableFuture<MediaController>? = null
    private var appContext: Context? = null

    /** De onde veio a fila (álbum, pasta, playlist…). */
    var origin: String by mutableStateOf("")
        private set

    fun connect(context: Context) {
        if (controller != null || pendingController != null) return
        val app = context.applicationContext
        appContext = app
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        pendingController = future
        future.addListener({
            if (pendingController !== future) return@addListener
            pendingController = null
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) {
                        positionRevision++
                    }
                    val liveRadio = events.contains(Player.EVENT_MEDIA_METADATA_CHANGED) &&
                        player.currentMediaItem?.mediaId?.startsWith(RADIO_PREFIX) == true
                    if (liveRadio || events.containsAny(
                            Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYBACK_STATE_CHANGED,
                            Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                        )
                    ) refresh(timelineChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))
                }
            })
            if (origin.isEmpty()) origin = ResumeStore.origin(app)
            refresh()
            // Reabriu o app com o serviço parado: devolve a fila inteira, parada na mesma música.
            // Ajustes › Reprodução › Retomar ao abrir.
            if (c.mediaItemCount == 0 && OndaSettings.playback.value.resume) restore(app, c)
        }, ContextCompat.getMainExecutor(app))
    }

    private fun restore(app: Context, c: MediaController) {
        Thread {
            val saved = runCatching { ResumeStore.load(app) }.getOrNull() ?: return@Thread
            ContextCompat.getMainExecutor(app).execute {
                if (controller !== c || c.mediaItemCount > 0) return@execute
                origin = saved.origin
                c.shuffleModeEnabled = saved.shuffle
                c.setMediaItems(QueueIdentity.unique(saved.items), saved.index, saved.positionMs)
                c.prepare()
            }
        }.start()
    }

    fun release() {
        val pending = pendingController
        pendingController = null
        pending?.let { MediaController.releaseFuture(it) }
        controller?.release()
        controller = null
        now = null
    }

    /**
     * Logo depois de tirar algo da fila, o MediaController adivinha a nova fila SEM a ordem do
     * aleatório: "A seguir" aparecia com poucas faixas e embaralhava de volta em seguida.
     * Até o serviço responder, vale a ordem que já estava na tela, sem o que foi tirado.
     */
    private class Expected(val upcoming: List<String>, val current: String)

    private var expected: Expected? = null
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { expected = null; refresh() }

    private fun expectRemoval(removed: Set<Int>) {
        val snapshot = now ?: return
        if (!snapshot.shuffle || snapshot.index in removed) return
        val current = snapshot.queue.getOrNull(snapshot.index)?.key ?: return
        // Toques em sequência partem do que já se esperava, não de uma resposta pela metade.
        val gone = removed.mapNotNullTo(HashSet()) { snapshot.queue.getOrNull(it)?.key }
        val before = expected?.upcoming ?: snapshot.upcoming.map { snapshot.queue[it].key }
        expected = Expected(before.filterNot { it in gone }, current)
        main.removeCallbacks(expire)
        main.postDelayed(expire, 1500)
    }

    private fun settledUpcoming(queue: List<QueueEntry>, index: Int, computed: List<Int>): List<Int> {
        val wanted = expected ?: return computed
        if (queue.getOrNull(index)?.key != wanted.current || computed.map { queue[it].key } == wanted.upcoming) {
            expected = null
            main.removeCallbacks(expire)
            return computed
        }
        val byKey = queue.indices.associateBy { queue[it].key }
        return wanted.upcoming.mapNotNull { byKey[it] }
    }

    private fun refresh(timelineChanged: Boolean = true) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            now = null
            return
        }
        val item = c.currentMediaItem
        val md = item?.mediaMetadata
        val previous = now?.takeUnless { timelineChanged || it.queue.size != c.mediaItemCount }
        val queue = previous?.queue ?: List(c.mediaItemCount) { i ->
            val mi = c.getMediaItemAt(i)
            QueueEntry(
                key = QueueIdentity.key(mi) ?: "legacy:$i:${mi.mediaId}",
                id = mi.mediaId.toLongOrNull(),
                title = mi.mediaMetadata.title?.toString().orEmpty(),
                artist = mi.mediaMetadata.artist?.toString().orEmpty(),
                albumId = mi.mediaMetadata.extras?.getLong(EXTRA_ALBUM) ?: 0L,
            )
        }
        val upcoming = if (previous != null &&
            previous.index == c.currentMediaItemIndex && previous.shuffle == c.shuffleModeEnabled
        ) previous.upcoming else buildList {
            val timeline = c.currentTimeline
            if (!timeline.isEmpty) {
                var i = c.currentMediaItemIndex
                while (size < c.mediaItemCount) {
                    i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
                    if (i == C.INDEX_UNSET) break
                    add(i)
                }
            }
        }
        val radioId = item?.mediaId?.takeIf { it.startsWith(RADIO_PREFIX) }?.removePrefix(RADIO_PREFIX)
        // Rádio: o nome da emissora é o título até a emissora informar a música (ICY); aí a música
        // vira o título e a emissora passa para a linha de baixo.
        val stationName = md?.title?.toString().orEmpty()
        val liveTitle = if (radioId != null) c.mediaMetadata.title?.toString()?.trim().orEmpty() else ""
        val songOnAir = liveTitle.isNotEmpty() && !liveTitle.equals(stationName, ignoreCase = true)
        now = NowPlaying(
            id = item?.mediaId?.toLongOrNull(),
            title = if (songOnAir) liveTitle else stationName,
            artist = if (radioId != null) (if (songOnAir) stationName else md?.artist?.toString().orEmpty()) else md?.artist?.toString().orEmpty(),
            albumId = md?.extras?.getLong(EXTRA_ALBUM) ?: 0L,
            isPlaying = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING),
            durationMs = c.duration.coerceAtLeast(0L),
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            queue = queue,
            index = c.currentMediaItemIndex,
            upcoming = settledUpcoming(queue, c.currentMediaItemIndex, upcoming),
            radioId = radioId,
        )
    }

    fun position(): Long = controller?.currentPosition ?: 0L

    fun play(tracks: List<Track>, start: Int = 0, shuffle: Boolean = false, from: String? = null) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (from != null) {
            origin = from
            appContext?.let { ResumeStore.saveOrigin(it, from) }
        }
        val first = if (shuffle) tracks.indices.random() else start.coerceIn(0, tracks.lastIndex)
        // Monta a fila com o aleatório desligado e só depois liga: o serviço então sorteia a ordem
        // começando pela primeira música, com todas as outras depois dela.
        c.shuffleModeEnabled = false
        c.setMediaItems(tracks.map { it.toMediaItem() }, first, 0L)
        c.prepare()
        c.play()
        if (shuffle) c.shuffleModeEnabled = true
    }

    /** Toca uma emissora ao vivo no lugar da fila. Só com Ajustes › Rede e privacidade ligado. */
    fun playStation(station: RadioStation, list: List<RadioStation> = listOf(station)) {
        val c = controller ?: return
        if (!OndaSettings.network.value) return
        radioList = list.ifEmpty { listOf(station) }
        origin = "Rádio"
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setMediaItem(station.toMediaItem())
        c.prepare()
        c.play()
    }

    /** Emissoras da lista em que a pessoa escolheu a atual: "anterior" e "próxima" andam por ela. */
    private var radioList: List<RadioStation> = emptyList()

    /** Pula [delta] emissoras na lista (-1 anterior, 1 próxima), voltando ao começo no fim. */
    fun stepStation(delta: Int) {
        val id = now?.radioId ?: return
        val list = radioList
        if (list.size < 2) return
        val at = list.indexOfFirst { it.id == id }
        if (at < 0) return
        playStation(list[(at + delta + list.size) % list.size], list)
    }

    fun playNext(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem())
    }

    /**
     * Várias músicas logo depois da atual, na ordem da lista, num pedido só. Com a fila vazia,
     * toca a lista do começo (antes a última música tocava primeiro e o resto vinha depois).
     */
    fun playNextAll(tracks: List<Track>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (c.mediaItemCount == 0) return play(tracks)
        c.addMediaItems(c.currentMediaItemIndex + 1, tracks.map { it.toMediaItem() })
    }

    /** Várias músicas no fim da fila, num pedido só. */
    fun addAllToQueue(tracks: List<Track>) {
        val c = controller ?: return
        if (tracks.isEmpty()) return
        if (c.mediaItemCount == 0) return play(tracks)
        c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.addMediaItem(track.toMediaItem())
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            c.play()
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun jumpTo(index: Int) { controller?.let { it.seekToDefaultPosition(index); it.play() } }
    fun removeAt(index: Int) {
        expectRemoval(setOf(index))
        controller?.removeMediaItem(index)
    }

    /** Tira da fila tudo o que viria depois da atual. */
    fun clearUpcoming() {
        val c = controller ?: return
        val list = now?.upcoming ?: return
        expectRemoval(list.toSet())
        list.sortedDescending().forEach { if (it < c.mediaItemCount) c.removeMediaItem(it) }
    }

    /**
     * Muda a ordem do que vem a seguir. Com o aleatório desligado, move na fila;
     * ligado, regrava a ordem sorteada — o aleatório continua ligado.
     */
    fun reorderUpcoming(from: Int, to: Int, expectedKeys: List<String>? = null) {
        val c = controller ?: return
        val snapshot = now ?: return
        val list = snapshot.upcoming
        if (expectedKeys != null && list.map { snapshot.queue[it].key } != expectedKeys) return
        if (from !in list.indices || to !in list.indices || from == to) return
        if (c.shuffleModeEnabled) {
            val next = list.toMutableList().apply { add(to, removeAt(from)) }
            PlaybackService.setUpcomingShuffleOrder(next)
        } else {
            c.moveMediaItem(list[from], list[to])
        }
    }

    /**
     * Toca agora a música que está na posição [pos] de "A seguir" (arrastada até "Tocando agora").
     * O resto da fila fica como estava. Com o aleatório desligado, ela vira a próxima e pula para
     * ela; ligado, salta direto para ela.
     */
    fun playUpcomingNow(pos: Int) {
        val c = controller ?: return
        val list = now?.upcoming ?: return
        val target = list.getOrNull(pos) ?: return
        if (c.shuffleModeEnabled || pos == 0) {
            c.seekToDefaultPosition(target)
        } else {
            val next = list.first()
            c.moveMediaItem(target, next)
            c.seekToDefaultPosition(next)
        }
        c.play()
    }

    /** Música atual parada para o arquivo dela ser regravado (editar etiquetas). */
    class FileEditHold(val index: Int, val positionMs: Long, val playWhenReady: Boolean)

    /**
     * Se [trackId] estiver tocando, para o player e solta o arquivo antes de ele ser regravado.
     * Depois chame [releaseFileEdit] (mesmo se a gravação falhar).
     */
    fun holdForFileEdit(trackId: Long): FileEditHold? {
        val c = controller ?: return null
        if (c.currentMediaItem?.mediaId != trackId.toString()) return null
        val hold = FileEditHold(c.currentMediaItemIndex, c.currentPosition, c.playWhenReady)
        c.pause()
        c.stop()
        return hold
    }

    /** Atualiza nome/artista/álbum na fila e, se a música atual foi parada, volta de onde estava. */
    fun releaseFileEdit(hold: FileEditHold?, updated: Track?) {
        val c = controller ?: return
        if (updated != null) {
            for (i in 0 until c.mediaItemCount) {
                val mi = c.getMediaItemAt(i)
                if (mi.mediaId != updated.id.toString()) continue
                val md = mi.mediaMetadata.buildUpon()
                    .setTitle(updated.title).setArtist(updated.artist).setAlbumTitle(updated.album)
                    .build()
                c.replaceMediaItem(i, mi.buildUpon().setMediaMetadata(md).build())
            }
        }
        if (hold != null && hold.index < c.mediaItemCount) {
            c.prepare()
            c.seekTo(hold.index, hold.positionMs)
            if (hold.playWhenReady) c.play()
        }
        refresh()
    }

    /** Tira da fila todas as vezes em que [trackId] aparece (arquivo excluído do aparelho). */
    fun removeEverywhere(trackId: Long) {
        val c = controller ?: return
        val id = trackId.toString()
        expectRemoval((0 until c.mediaItemCount).filterTo(HashSet()) { c.getMediaItemAt(it).mediaId == id })
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId == id) c.removeMediaItem(i)
    }

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    const val EXTRA_ALBUM = "onda.albumId"

    /** Os itens de rádio têm mediaId "radio:<id da emissora>"; o das músicas é só o número. */
    const val RADIO_PREFIX = "radio:"

    /** Pedido vindo do sistema ("tocar música", assistente): "" toca tudo no aleatório. */
    var pendingSearch: String? by mutableStateOf(null)

    /** Atalho vindo de um widget: "shuffle", "favorites", "playlists" ou "search". */
    var pendingShortcut: String? by mutableStateOf(null)
}

fun Track.toMediaItem(): MediaItem = QueueIdentity.withKey(MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(uri) // a capa sai do próprio arquivo (ver OndaBitmapLoader)
            .setExtras(Bundle().apply { putLong(Playback.EXTRA_ALBUM, albumId) })
            .build(),
    )
    .build())

fun RadioStation.toMediaItem(): MediaItem = QueueIdentity.withKey(MediaItem.Builder()
    .setMediaId(Playback.RADIO_PREFIX + id)
    .setUri(url)
    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(listOf("Rádio", state.ifBlank { country }).filter { it.isNotBlank() }.joinToString(" · "))
            .setIsPlayable(true)
            .setExtras(Bundle().apply { putLong(Playback.EXTRA_ALBUM, 0L) })
            .build(),
    )
    .build())
