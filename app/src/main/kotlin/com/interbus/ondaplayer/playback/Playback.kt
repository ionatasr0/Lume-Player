package com.interbus.ondaplayer.playback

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
import androidx.media3.datasource.HttpDataSource
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.online.OnlineTrack

/**
 * Mensagens de erro online para a interface. Nunca renderizar cause.localizedMessage:
 * erros de rede podem conter URL assinada, tokens e identificadores de sessão.
 */
internal fun describeOnlinePlaybackError(error: androidx.media3.common.PlaybackException): String {
    val causes = generateSequence<Throwable>(error) { it.cause }.take(12).toList()
    val httpCode = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()?.responseCode
    return when {
        httpCode == 403 || httpCode == 401 -> "Servidor recusou o áudio (HTTP $httpCode)."
        httpCode == 404 || httpCode == 410 -> "Arquivo de áudio indisponível ou expirado (HTTP $httpCode)."
        httpCode == 429 -> "Servidor limitou temporariamente o acesso (HTTP 429)."
        httpCode != null -> "Falha na transferência de áudio (HTTP $httpCode)."
        causes.any { it is UnknownHostException } -> "Não foi possível encontrar o servidor de áudio."
        causes.any { it is SocketTimeoutException } || error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "A conexão com o servidor de áudio demorou demais."
        causes.any { it is com.interbus.ondaplayer.online.OnlineStreamException } -> {
            when (causes.filterIsInstance<com.interbus.ondaplayer.online.OnlineStreamException>().first().category) {
                "UNAVAILABLE", "NO_MUSIC_VIDEO" -> "Esta música não está disponível para reprodução."
                "AGE_RESTRICTED", "EXPLICIT_UNSUPPORTED", "AUTHORIZATION_REQUIRED" -> "A reprodução desta música exige autorização não disponível no Onda."
                "RATE_LIMITED" -> "Servidor limitou temporariamente a extração de áudio. Aguarde antes de tentar novamente."
                "UNSUPPORTED_TRANSPORT" -> "O transporte de áudio desta música não é compatível."
                else -> "Não foi possível obter um stream válido desta música."
            }
        }
        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ->
            "O decodificador não conseguiu reproduzir este áudio."
        else -> "Falha na reprodução online (código ${error.errorCode})."
    }
}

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
    /** Whole playback order; changing the current item does not remove rows from the queue UI. */
    val playOrder: List<Int> = queue.indices.toList(),
    /** Música online: o videoId e a capa (URL). Nulos quando a música é local. */
    val onlineId: String? = null,
    val artUrl: String? = null,
    /** O motor ainda está carregando/armazenando o stream. */
    val buffering: Boolean = false,
    /** Mensagem do último erro de reprodução, se houver. */
    val error: String? = null,
) {
    val isOnline: Boolean get() = onlineId != null
    /** Identidade da faixa para animações: o id local ou o videoId online. */
    val trackKey: String get() = onlineId ?: (id ?: 0L).toString()
    val cover: CoverRef get() = CoverRef(albumId, id ?: 0L, artUrl)
    /** A música atual como faixa online, se for uma. */
    val onlineTrack: OnlineTrack? get() = onlineId?.let { OnlineTrack(it, title, artist, "", durationMs, artUrl) }
}

/** O que é preciso para desenhar uma capa: álbum e faixa locais, ou a URL da capa online. */
data class CoverRef(val albumId: Long, val trackId: Long, val artUrl: String?)

data class QueueEntry(
    val key: String,
    val id: Long?,
    val title: String,
    val artist: String,
    val albumId: Long,
    val onlineId: String? = null,
    val artUrl: String? = null,
    val durationMs: Long = 0L,
    /** Entrou pelo Onda Flow (fila automática), não pela mão do usuário. */
    val auto: Boolean = false,
) {
    val cover: CoverRef get() = CoverRef(albumId, id ?: 0L, artUrl)
    val onlineTrack: OnlineTrack? get() = onlineId?.let { OnlineTrack(it, title, artist, "", durationMs, artUrl) }
}

/** Ponte entre a interface e o PlaybackService (via MediaController). */
object Playback {
    var controller: MediaController? by mutableStateOf(null)
        private set
    var now: NowPlaying? by mutableStateOf(null)
        private set

    /** Só para testes de interface: publica um estado de reprodução sem MediaController. */
    @androidx.annotation.VisibleForTesting
    internal fun publishForTests(state: NowPlaying?) { now = state }

    private var connecting = false
    private var appContext: Context? = null

    /** De onde veio a fila (álbum, pasta, playlist…). */
    var origin: String by mutableStateOf("")
        private set

    fun connect(context: Context) {
        if (controller != null || connecting) return
        connecting = true
        val app = context.applicationContext
        appContext = app
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            if (origin.isEmpty()) origin = ResumeStore.origin(app)
            refresh()
            // Reabriu o app com o serviço parado: devolve a fila inteira, parada na mesma música.
            // Ajustes › Reprodução › Retomar ao abrir.
            if (c.mediaItemCount == 0 && com.interbus.ondaplayer.data.OndaSettings.playback.value.resume) restore(app, c)
        }, ContextCompat.getMainExecutor(app))
    }

    private fun restore(app: Context, c: MediaController) {
        Thread {
            val saved = runCatching { ResumeStore.load(app) }.getOrNull() ?: return@Thread
            ContextCompat.getMainExecutor(app).execute {
                if (controller !== c || c.mediaItemCount > 0) return@execute
                origin = saved.origin
                c.shuffleModeEnabled = saved.shuffle
                c.setMediaItems(saved.items, saved.index, saved.positionMs)
                c.prepare()
            }
        }.start()
    }

    fun release() {
        controller?.release()
        controller = null
        now = null
    }

    private fun refresh() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            now = null
            return
        }
        val item = c.currentMediaItem
        val md = item?.mediaMetadata
        val queue = List(c.mediaItemCount) { i ->
            val mi = c.getMediaItemAt(i)
            QueueEntry(
                key = QueueIdentity.key(mi) ?: c.currentTimeline.getWindow(i, androidx.media3.common.Timeline.Window()).uid.toString(),
                id = mi.mediaId.toLongOrNull(),
                title = mi.mediaMetadata.title?.toString().orEmpty(),
                artist = mi.mediaMetadata.artist?.toString().orEmpty(),
                albumId = mi.mediaMetadata.extras?.getLong(EXTRA_ALBUM) ?: 0L,
                onlineId = OnlineIds.videoId(mi.mediaId),
                artUrl = mi.mediaMetadata.extras?.getString(EXTRA_ART_URL),
                durationMs = mi.mediaMetadata.extras?.getLong(EXTRA_DURATION) ?: 0L,
                auto = com.interbus.ondaplayer.flow.FlowQueueTag.isAuto(mi),
            )
        }
        val upcoming = ArrayList<Int>()
        val timeline = c.currentTimeline
        val playOrder=ArrayList<Int>()
        if (!timeline.isEmpty) {
            var i=timeline.getFirstWindowIndex(c.shuffleModeEnabled)
            while(i!=C.INDEX_UNSET && playOrder.size<c.mediaItemCount) {
                playOrder+=i;i=timeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,c.shuffleModeEnabled)
            }
        }
        if (!timeline.isEmpty) {
            var i = c.currentMediaItemIndex
            while (upcoming.size < c.mediaItemCount) {
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
                if (i == C.INDEX_UNSET) break
                upcoming += i
            }
        }
        val knownDuration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: md?.extras?.getLong(EXTRA_DURATION) ?: 0L
        now = NowPlaying(
            id = item?.mediaId?.toLongOrNull(),
            title = md?.title?.toString().orEmpty(),
            artist = md?.artist?.toString().orEmpty(),
            albumId = md?.extras?.getLong(EXTRA_ALBUM) ?: 0L,
            isPlaying = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING),
            durationMs = knownDuration.coerceAtLeast(0L),
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            queue = queue,
            index = c.currentMediaItemIndex,
            upcoming = upcoming,
            playOrder = playOrder,
            onlineId = OnlineIds.videoId(item?.mediaId),
            artUrl = md?.extras?.getString(EXTRA_ART_URL),
            buffering = c.playbackState == Player.STATE_BUFFERING,
            error = c.playerError?.let { e ->
                if (OnlineIds.isOnline(item?.mediaId)) describeOnlinePlaybackError(e)
                else e.cause?.localizedMessage?.takeIf { it.isNotBlank() } ?: e.localizedMessage ?: "Não foi possível tocar"
            },
        )
    }

    fun position(): Long = controller?.currentPosition ?: 0L

    fun play(tracks: List<Track>, start: Int = 0, shuffle: Boolean = false, from: String? = null) =
        playItems(tracks.map { it.toMediaItem() }, start, shuffle, from)

    /** Toca músicas online no mesmo player e na mesma fila das locais. */
    fun playOnline(tracks: List<OnlineTrack>, start: Int = 0, shuffle: Boolean = false, from: String? = null) {
        if (tracks.isEmpty()) return
        OnlineStore.remember(tracks)
        playItems(tracks.map { it.toMediaItem() }, start, shuffle, from)
    }

    private fun playItems(items: List<MediaItem>, start: Int, shuffle: Boolean, from: String?) {
        val c = controller ?: return
        if (items.isEmpty()) return
        if (from != null) {
            origin = from
            appContext?.let { ResumeStore.saveOrigin(it, from) }
        }
        val first = if (shuffle) items.indices.random() else start.coerceIn(0, items.lastIndex)
        c.setMediaItems(items, first, 0L)
        c.shuffleModeEnabled = shuffle
        c.prepare()
        c.play()
    }

    fun playNext(track: Track) = queueAll(listOf(track),next=true)
    fun addToQueue(track: Track) = queueAll(listOf(track),next=false)
    fun playNextOnline(tracks: List<OnlineTrack>) = queueOnline(tracks, next = true)
    fun addToQueueOnline(tracks: List<OnlineTrack>) = queueOnline(tracks, next = false)

    fun queueOnline(tracks: List<OnlineTrack>, next: Boolean) {
        if (tracks.isEmpty()) return
        OnlineStore.remember(tracks)
        queueItems(tracks.map { it.toMediaItem() }, next)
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
    fun removeAt(index: Int) { controller?.removeMediaItem(index) }
    fun moveItem(from: Int, to: Int) { controller?.moveMediaItem(from, to) }

    /**
     * Tira da fila só as músicas escolhidas pelo usuário que viriam depois da atual.
     * As sugestões do Onda Flow ficam (elas têm botão próprio); sem Flow, equivale a limpar tudo.
     */
    fun clearManualUpcoming() {
        val c = controller ?: return
        val snapshot = now ?: return
        snapshot.upcoming.filter { snapshot.queue.getOrNull(it)?.auto == false }
            .sortedDescending().forEach { if (it < c.mediaItemCount) c.removeMediaItem(it) }
    }

    /** Tira da fila tudo o que viria depois da atual. */
    fun clearUpcoming() {
        val c = controller ?: return
        val list = now?.upcoming ?: return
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
        val next = QueueOrder.moved(list, list.map { snapshot.queue[it].key }, expectedKeys, from, to) ?: return
        if (c.shuffleModeEnabled) {
            PlaybackService.setUpcomingShuffleOrder(next)
        } else {
            c.moveMediaItem(list[from], list[to])
        }
    }

    fun queueAll(tracks: List<Track>, next: Boolean) = queueItems(tracks.map { it.toMediaItem() }, next)

    private fun queueItems(items: List<MediaItem>, next: Boolean) {
        if(items.isEmpty()) return
        // Com o Onda Flow ativo no serviço, "adicionar à fila" entra antes das recomendações.
        PlaybackService.flow?.let { it.enqueueManual(items, next); return }
        val p=PlaybackService.exo ?: controller ?: return
        if(p.mediaItemCount==0) {p.setMediaItems(items);p.prepare();p.play();return}
        val upcoming=ArrayList<Int>()
        if(p.shuffleModeEnabled) {
            var i=p.currentMediaItemIndex
            while(upcoming.size<p.mediaItemCount) {
                i=p.currentTimeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,true)
                if(i==C.INDEX_UNSET) break
                upcoming+=i
            }
        }
        val at=if(next) p.currentMediaItemIndex+1 else p.mediaItemCount
        p.addMediaItems(at,items)
        if(p.shuffleModeEnabled) PlaybackService.setUpcomingShuffleOrder(QueueOrder.afterInsertion(upcoming,at,items.size,next))
    }

    /** Tenta de novo depois de um erro (stream expirado, rede): mantém a fila e a posição. */
    fun retry() {
        val c = controller ?: return
        if (c.playerError == null) return
        // Tentar de novo é pedido do usuário: esquece o veredito de indisponível desta faixa.
        com.interbus.ondaplayer.online.OnlineIds.videoId(c.currentMediaItem?.mediaId)?.let { com.interbus.ondaplayer.online.OnlineAvailability.clear(it) }
        c.prepare()
        c.play()
    }

    /** Esvazia a fila inteira e para o player. */
    fun clearAll() {
        val c = controller ?: return
        c.stop()
        c.clearMediaItems()
        appContext?.let { ResumeStore.clear(it) }
    }
    internal fun pauseFiles(ids: Set<Long>) {
        val p=PlaybackService.exo ?: controller ?: return
        if(p.currentMediaItem?.mediaId?.toLongOrNull() in ids) p.pause()
    }
    internal fun relinkFiles(mapping: Map<Long,Long>, deleted: Set<Long>, folder: Pair<String,String>? = null) {
        if(folder!=null) origin=when(origin) { folder.first->folder.second;folder.first.substringAfterLast('/')->folder.second.substringAfterLast('/');else->origin }
        val p=PlaybackService.exo ?: controller ?: return
        val position=p.currentPosition
        val current=p.currentMediaItem?.mediaId?.toLongOrNull()
        val selectedIndex=p.currentMediaItemIndex
        val count=p.mediaItemCount
        val oldOrder=ArrayList<Int>()
        if(p.shuffleModeEnabled && !p.currentTimeline.isEmpty) {
            var next=p.currentTimeline.getFirstWindowIndex(true)
            while(next!=C.INDEX_UNSET && oldOrder.size<count) {
                oldOrder+=next;next=p.currentTimeline.getNextWindowIndex(next,Player.REPEAT_MODE_OFF,true)
            }
        }
        val kept=(0 until count).filter {p.getMediaItemAt(it).mediaId.toLongOrNull() !in deleted}
        val newIndex=kept.withIndex().associate {it.value to it.index}
        PlaybackService.updateFileReferences {
            for(i in count-1 downTo 0) {
                val item=p.getMediaItemAt(i); val id=item.mediaId.toLongOrNull() ?: continue
                if(id in deleted) p.removeMediaItem(i)
                else mapping[id]?.let { replacement -> p.replaceMediaItem(i,item.buildUpon().setMediaId(replacement.toString())
                    .setUri(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,replacement)).build()) }
            }
            if(oldOrder.isNotEmpty()) PlaybackService.setFullShuffleOrder(oldOrder.mapNotNull {newIndex[it]})
            val restoredIndex=newIndex[selectedIndex]
            if(current!=null && current in mapping && restoredIndex!=null) {p.seekTo(restoredIndex,position);p.prepare()}
        }
        refresh()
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
    const val EXTRA_ART_URL = "onda.online.artUrl"
    const val EXTRA_DURATION = "onda.online.durationMs"

    /** Link do YouTube/YouTube Music compartilhado com o app: a interface abre no player quando puder. */
    var pendingOnlineLink: String? by mutableStateOf(null)

    /** Pedido vindo do sistema ("tocar música", assistente): "" toca tudo no aleatório. */
    var pendingSearch: String? by mutableStateOf(null)
}

fun Track.toMediaItem(): MediaItem = QueueIdentity.withKey(MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artUri)
            .setExtras(Bundle().apply { putLong(Playback.EXTRA_ALBUM, albumId) })
            .build(),
    )
    .build())

