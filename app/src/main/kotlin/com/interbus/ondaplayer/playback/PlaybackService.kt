package com.interbus.ondaplayer.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.interbus.ondaplayer.MainActivity
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.data.albumArtUri
import com.interbus.ondaplayer.engine.sixcc.SixCcRenderers
import com.interbus.ondaplayer.engine.OndaEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Serviço 6CC: timeline Media3 + MediaSession, saída AAudio exclusiva, sem DSP ou fallback. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastSave = 0L
    private var faultReported = 0
    private lateinit var routes:RouteRecovery
    private lateinit var routeMonitor:WiredRouteMonitor

    companion object {
        private val favoriteCommand=NotificationActions.favoriteCommand
        private val shuffleCommand=NotificationActions.shuffleCommand
        /** O player vive no mesmo processo da interface: usado para reordenar a fila no aleatório. */
        @Volatile internal var exo: ExoPlayer? = null
            private set

        private var pendingShuffleKeys:List<String>?=null
        internal fun restoreShuffleOrder(keys:List<String>) { pendingShuffleKeys=keys.takeIf{it.isNotEmpty()};applyRestoredShuffle() }
        private fun applyRestoredShuffle() {
            val p=exo ?: return
            val wanted=pendingShuffleKeys ?: return
            val keys=(0 until p.mediaItemCount).map{QueueIdentity.key(p.getMediaItemAt(it)) ?: return}
            if(keys.size!=wanted.size || keys.toSet()!=wanted.toSet())return
            pendingShuffleKeys=null
            val indices=keys.withIndex().associate{it.value to it.index}
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(wanted.map{indices.getValue(it)}.toIntArray(),Random.nextLong()))
        }

        /** Define a ordem do aleatório: o que já tocou, a atual e, depois, [upcoming] nesta ordem. */
        fun setUpcomingShuffleOrder(upcoming:List<Int>) {exo?.let{QueueShuffle.apply(it,upcoming)}}

    }

    override fun onCreate() {
        super.onCreate()
        OndaSettings.init(this)
        UserStore.init(this)

        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this, SixCcRenderers(this))
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exo = player

        val routePlayer=object:RoutePlayer {
            override fun snapshot():RouteSnapshot? {
                val item=player.currentMediaItem ?: return null
                val key=QueueIdentity.key(item) ?: return null
                val playing=player.playWhenReady && player.playbackState!=Player.STATE_ENDED && (player.playbackState!=Player.STATE_IDLE || player.playerError!=null)
                return RouteSnapshot(key,player.currentPosition.coerceAtLeast(0),playing)
            }
            override fun suspendOutput(){player.pause();player.stop()}
            override fun matches(snapshot:RouteSnapshot):Boolean {return QueueIdentity.key(player.currentMediaItem ?: return false)==snapshot.key}
            override fun prepareRoute(snapshot:RouteSnapshot,resume:Boolean) {
                val index=(0 until player.mediaItemCount).firstOrNull{QueueIdentity.key(player.getMediaItemAt(it))==snapshot.key} ?: return
                // Stop/flush is ordered before seek/prepare on the same playback thread.
                player.seekTo(index,snapshot.positionMs);player.prepare();player.playWhenReady=resume
                android.util.Log.i("Onda6CC","AAudio reconstruído para rota atual; posição=${snapshot.positionMs}, retomar=$resume")
            }
        }
        routes=RouteRecovery(scope,routePlayer,{routeMonitor.present()},{OndaSettings.labs.value.resumeOnWired})
        routeMonitor=WiredRouteMonitor(this){change->routes.request(change)}

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val nativeFault=if(com.interbus.ondaplayer.engine.sixcc.SixCcStatus.nativeLoaded)com.interbus.ondaplayer.engine.sixcc.Native6cc.latestError()else 0
                if(nativeFault==-899 && isOutputError(error)) {
                    if(routes.pending){faultReported=-899;return}
                    if(faultReported!=-899){faultReported=-899;if(routes.request(RouteChange.DISCONNECTED))return}
                }
                routes.cancel();player.pause();player.stop();OndaEngine.clear()
                faultReported=nativeFault
                android.util.Log.e("Onda6CC","Falha sem fallback",error)
                val message=if(nativeFault!=0 && isOutputError(error))"AAudio: falha $nativeFault; reconecte e tente reproduzir" else "6CC: ${error.cause?.message ?: error.message}"
                android.widget.Toast.makeText(this@PlaybackService,message,android.widget.Toast.LENGTH_LONG).show()
            }

            override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int) {
                if(!playWhenReady && reason==Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)routes.cancel()
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.mediaId?.toLongOrNull()?.let { UserStore.markPlayed(it) }
                refreshButtons()
                saveResume(force = true)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshButtons()

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {applyRestoredShuffle();saveResume(force=true)}
        })

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(SessionCallback())
            .setSessionExtras(NotificationActions.extras())
            .setCustomLayout(buttons())
            .setMediaButtonPreferences(buttons())
            .build()

        scope.launch { OndaSettings.labs.collect { apply(it) } }
        scope.launch { UserStore.data.collect { refreshButtons() } }
        scope.launch {
            while (isActive) {
                tick()
                delay(150)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveResume(force = true)
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        saveResume(force = true)
        exo = null
        pendingShuffleKeys=null
        routes.cancel()
        routeMonitor.close()
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // ── Notificação: favoritar e aleatório ao lado dos controles ──

    private fun buttons(): List<CommandButton> {
        val id = if (::player.isInitialized) player.currentMediaItem?.mediaId?.toLongOrNull() else null
        val liked = id != null && id in UserStore.data.value.favorites
        val shuffle = ::player.isInitialized && player.shuffleModeEnabled
        return NotificationActions.buttons(liked,shuffle,player.currentMediaItem!=null)
    }

    private fun refreshButtons() {
        session?.let { it.setCustomLayout(buttons());it.setMediaButtonPreferences(buttons()) }
    }

    // ── Retomada: o sistema (central de controle, fone, carro) pode recomeçar a última fila ──

    private fun saveResume(force: Boolean = false) {
        if (!::player.isInitialized || player.mediaItemCount == 0) return
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 5000) return
        lastSave = now
        val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        val keys=(0 until player.mediaItemCount).map{QueueIdentity.key(player.getMediaItemAt(it)).orEmpty()}
        val shuffleKeys=ArrayList<String>()
        val timeline=player.currentTimeline
        var index=timeline.getFirstWindowIndex(true)
        while(index!=C.INDEX_UNSET && shuffleKeys.size<keys.size){shuffleKeys+=keys[index];index=timeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,true)}
        ResumeStore.save(this,ids,player.currentMediaItemIndex,player.currentPosition,player.shuffleModeEnabled,keys,shuffleKeys)
    }

    private fun apply(cfg: LabsConfig) {
        // Native 6CC is mandatory in this branch. Stored legacy effects cannot reconnect it.
        OndaEngine.enabled = true
        player.skipSilenceEnabled = false
        player.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
    }

    /** Timer de dormir, fade de saída e posição salva para a retomada. */
    private fun tick() {
        if(com.interbus.ondaplayer.engine.sixcc.SixCcStatus.nativeLoaded) {
            val fault=com.interbus.ondaplayer.engine.sixcc.Native6cc.latestError()
            if(fault==0)faultReported=0
            else if(fault!=faultReported) {
                faultReported=fault
                if(fault==-899) {
                    if(!routes.pending && !routes.request(RouteChange.DISCONNECTED)) {
                        routes.cancel();player.pause();player.stop()
                        android.widget.Toast.makeText(this,"AAudio: rota indisponível; tente reproduzir novamente",android.widget.Toast.LENGTH_LONG).show()
                    }
                } else {
                    routes.cancel();player.pause();player.stop();OndaEngine.clear()
                    android.widget.Toast.makeText(this,"AAudio: falha $fault; sem fallback",android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        val sleepAt = OndaSettings.sleepAt.value
        if (sleepAt != null && System.currentTimeMillis() >= sleepAt) {
            player.pause()
            OndaSettings.setSleepTimer(null)
        }
        if (player.isPlaying) saveResume()
    }

    private fun isOutputError(error:Throwable):Boolean {
        var cause:Throwable?=error
        while(cause!=null){if(cause is com.interbus.ondaplayer.engine.sixcc.AAudioControlException || cause is androidx.media3.exoplayer.audio.AudioSink.InitializationException || cause is androidx.media3.exoplayer.audio.AudioSink.WriteException)return true;cause=cause.cause}
        return false
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onPlayerCommandRequest(session:MediaSession,controller:MediaSession.ControllerInfo,playerCommand:Int):Int {
            if(playerCommand in setOf(Player.COMMAND_PLAY_PAUSE,Player.COMMAND_STOP,Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,Player.COMMAND_SEEK_BACK,Player.COMMAND_SEEK_FORWARD,Player.COMMAND_SEEK_TO_DEFAULT_POSITION,Player.COMMAND_SEEK_TO_NEXT,Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,Player.COMMAND_SEEK_TO_PREVIOUS,Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,Player.COMMAND_SEEK_TO_MEDIA_ITEM,Player.COMMAND_CHANGE_MEDIA_ITEMS))routes.cancel()
            return SessionResult.RESULT_SUCCESS
        }
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(favoriteCommand)
                        .add(shuffleCommand)
                        .add(QueueCommands.move)
                        .build(),
                )
                .setCustomLayout(buttons())
                .setMediaButtonPreferences(buttons())
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val result=if(customCommand.customAction==QueueCommands.ACTION) QueueCommands.execute(player,args)
                else NotificationActions.execute(player,customCommand.customAction)
            refreshButtons()
            return Futures.immediateFuture(SessionResult(result))
        }

        private fun resolveItems(items:List<MediaItem>):List<MediaItem> = items.map {item->
            val id=item.mediaId.toLongOrNull()
            if(item.localConfiguration!=null || id==null)item else item.buildUpon()
                .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,id)).build()
        }
        override fun onAddMediaItems(mediaSession:MediaSession,controller:MediaSession.ControllerInfo,mediaItems:MutableList<MediaItem>):ListenableFuture<MutableList<MediaItem>> {
            val reserved=(0 until player.mediaItemCount).mapNotNull{QueueIdentity.key(player.getMediaItemAt(it))}.toSet()
            return Futures.immediateFuture(QueueIdentity.ensure(resolveItems(mediaItems),reserved).toMutableList())
        }
        override fun onSetMediaItems(mediaSession:MediaSession,controller:MediaSession.ControllerInfo,mediaItems:MutableList<MediaItem>,startIndex:Int,startPositionMs:Long):ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val resolved=QueueIdentity.ensure(resolveItems(mediaItems))
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolved,startIndex,startPositionMs))
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch(Dispatchers.IO) {
                val saved = runCatching { ResumeStore.load(this@PlaybackService) }.getOrNull()
                if (saved != null) {
                    kotlinx.coroutines.withContext(Dispatchers.Main) { restoreShuffleOrder(saved.shuffleKeys);player.shuffleModeEnabled = saved.shuffle }
                    future.set(MediaSession.MediaItemsWithStartPosition(saved.items, saved.index, saved.positionMs))
                } else {
                    future.setException(UnsupportedOperationException("Nada para retomar"))
                }
            }
            return future
        }
    }
}
