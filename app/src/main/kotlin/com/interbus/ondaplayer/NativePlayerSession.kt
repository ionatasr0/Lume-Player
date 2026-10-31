package com.interbus.ondaplayer

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal data class NativePlayback(val state:ExpandedPlayerState=ExpandedPlayerState(),val track:JSONObject=JSONObject(),
    val queue:List<JSONObject> = emptyList(),val next:JSONObject?=null,val snapshot:JSONObject=JSONObject(),val direction:Int=0)

/** One presentation observer, using the existing service's Media3 projection and command protocol. */
internal class NativePlayerSession private constructor(private val context:Context) {
    companion object { @Volatile private var instance:NativePlayerSession?=null
        @JvmStatic fun get(c:Context)=instance?:synchronized(this){instance?:NativePlayerSession(c.applicationContext).also{instance=it}}
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val state=MutableStateFlow(NativePlayback())
    private var job:Job?=null;private var observers=0
    @Volatile private var selection:JSONObject?=null
    @Volatile private var motionHint=0
    @Volatile private var directSelection=false
    @Volatile private var motionTarget=""
    private val deleted=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun removed(id:String){deleted.add(id);if(selection?.optString("id")==id)selection=null;state.value=state.value.let{if(it.state.id==id)NativePlayback(queue=it.queue.filterNot{t->t.optString("id")==id}) else it}}

    fun select(track:JSONObject){
        if(!MainActivity.validId(track.optString("id")))return
        directSelection=true;motionHint=0
        selection=JSONObject(track.toString());PlaybackSignal.bump()
        val live=runCatching{JSONObject(PlaybackService.snapshot)}.getOrDefault(JSONObject())
        val matching=live.optString("id")==track.optString("id")
        val snapshot=if(matching)live else JSONObject().put("id",track.optString("id")).put("duration",track.optDouble("duration")).put("repeat",state.value.state.repeat)
        val queue=state.value.queue.let{if(it.any{t->t.optString("id")==track.optString("id")})it else it+track}
        state.value=NativePlayback(ExpandedPlayerState.read(snapshot,track,null),JSONObject(track.toString()),queue,null,snapshot,0)
    }
    @Synchronized fun acquire(){if(observers++==0)job=scope.launch{
        val saved=NativeSessionStore.read(context)
        val library=PlayerLibraryStore.get(context)
        var lastSnapshot:String?=null;var lastQueue:String?=null;var lastSelection:JSONObject?=null;var lastRevision=Long.MIN_VALUE
        var cachedQueue="";var cachedRevision=-1L;var queue=emptyList<JSONObject>();var catalog=emptyMap<String,JSONObject>()
        var seen=PlaybackSignal.version.value
        while(isActive){
            val snapshotRaw=PlaybackService.snapshot;val queueRaw=PlaybackService.queueSnapshot;val chosenNow=selection;val revisionNow=library.revision
            // Bateria: dorme até o serviço avisar que algo mudou (ou 5 s de segurança, pela biblioteca), em vez de olhar a cada 80 ms.
            if(lastSnapshot==snapshotRaw&&lastQueue==queueRaw&&lastSelection===chosenNow&&lastRevision==revisionNow){PlaybackSignal.await(seen,5000);seen=PlaybackSignal.version.value;continue}
            lastSnapshot=snapshotRaw;lastQueue=queueRaw;lastSelection=chosenNow;lastRevision=revisionNow
            val live=runCatching{JSONObject(snapshotRaw)}.getOrDefault(JSONObject()).let{if(deleted.contains(it.optString("id")))JSONObject() else it}
            val raw=queueRaw
            if(library.revision!=cachedRevision){catalog=library.catalog().associateBy{it.optString("id")};cachedRevision=library.revision;cachedQueue=""}
            if(raw!=cachedQueue){val array=runCatching{JSONArray(raw)}.getOrDefault(JSONArray());queue=(0 until array.length()).mapNotNull{array.optJSONObject(it)}.map{entry->merge(entry,catalog[entry.optString("id")])};cachedQueue=raw}
            val chosen=selection
            if(chosen!=null&&(live.optString("id")==chosen.optString("id")||live.optBoolean("playing"))){selection=null;directSelection=false;motionHint=0;motionTarget=""}
            val pending=selection
            val effective=if(pending!=null&&pending.optString("id")!=live.optString("id"))JSONObject().put("id",pending.optString("id")).put("duration",pending.optDouble("duration")).put("favorite",pending.optBoolean("favorite")).put("repeat",live.optString("repeat","off")) else live
            val resolved=PlayerPresentation.read(effective,JSONArray(queue),saved.track?.takeUnless{deleted.contains(it.optString("id"))},saved.queue,saved.position,saved.duration)
            val id=resolved.snapshot.optString("id")
            var track=merge(resolved.track,catalog[id]?:pending?.takeIf{it.optString("id")==id})
            if(track.optString("title").isBlank())track=merge(track,NativeMusicFiles.record(context,id)?:ExternalOpen.record(id))
            var currentQueue=if(queue.isEmpty()&&live.optString("id").isBlank())(0 until resolved.queue.length()).mapNotNull{resolved.queue.optJSONObject(it)} else queue
            if(pending!=null&&currentQueue.none{it.optString("id")==id})currentQueue=currentQueue+track
            val index=currentQueue.indexOfFirst{it.optString("id")==id}
            val next=when{resolved.snapshot.optString("repeat")=="one"->track;index>=0&&index+1<currentQueue.size->currentQueue[index+1];resolved.snapshot.optString("repeat")=="all"->currentQueue.firstOrNull();else->null}
            val old=state.value
            val direction=if(id==old.state.id)old.direction else if(directSelection)motionHint else smoothDirection(old,id,currentQueue,if(motionTarget==id)motionHint else 0)
            if(id!=old.state.id){motionHint=0;motionTarget="";directSelection=false}
            state.value=NativePlayback(ExpandedPlayerState.read(resolved.snapshot,track,next),track,currentQueue,next,resolved.snapshot,direction)
            // No fixed transport delay: the next iteration sleeps on PlaybackSignal when unchanged.
        }
    }}
    @Synchronized fun release(){observers=(observers-1).coerceAtLeast(0);if(observers==0){job?.cancel();job=null}}
    private val commands=kotlinx.coroutines.channels.Channel<Pair<String,JSONObject>>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    init {scope.launch{for((action,data)in commands)runCatching{
        if(data.has("queue")&&(action=="queue"||action=="play"&&data.has("shuffle"))){val queue=data.getJSONArray("queue");NativeModeStore.shuffle(context,data.optBoolean("shuffle"),(0 until queue.length()).map{queue.getJSONObject(it).optString("id")})}
        if(action=="favorite")NativeModeStore.favorite(context,data.optString("id"),data.optBoolean("favorite"))
        withContext(Dispatchers.Main.immediate){
            val service=PlaybackService.instance
            if(service!=null)service.handle(data)
            else context.startService(PlaybackIntents.command(context,action).putExtra("payload",data.toString()))
        }
    }}}
    fun command(action:String,payload:JSONObject=JSONObject()){
        if(action.startsWith("hold-")){hold(action);return}
        if(action=="swipe-previous"){
            val current=state.value;val previous=current.previousTrack()
            if(previous!=null&&previous.optString("id")!=current.state.id){playTrack(previous,-1)}else command("seek",JSONObject().put("position",0));return
        }
        if(action=="next"){motionHint=1;motionTarget=state.value.next?.optString("id").orEmpty()} else if(action=="previous"){motionHint=-1;motionTarget=if(state.value.state.position>3f)state.value.state.id else state.value.previousTrack()?.optString("id").orEmpty()}
        val data=JSONObject(payload.toString()).put("action",action)
        if(action=="play"){
            val value=state.value
            if(value.state.id.isNotBlank())data.put("track",value.track).put("queue",JSONArray(if(value.queue.any{it.optString("id")==value.state.id})value.queue else value.queue+value.track)).put("repeat",value.state.repeat).put("temporary",value.snapshot.optBoolean("temporary"))
        }
        if(action=="favorite")selection?.takeIf{it.optString("id")==data.optString("id")}?.put("favorite",data.optBoolean("favorite"))
        PlaybackSignal.bump();commands.trySend(action to data)
    }
    /** Configurações 2.0 › toque prolongado: "próxima" acelera para 2× (ou pula à frente); "anterior" volta segundos. */
    private fun hold(action:String){
        val mode=OndaSettings.choice(context,OndaSettings.HOLD_MODE);val seconds=OndaSettings.number(context,OndaSettings.HOLD_SECONDS)
        val s=state.value.state
        val elapsed=if(s.playing&&s.sampledAtMs>0)(android.os.SystemClock.elapsedRealtime()-s.sampledAtMs).coerceIn(0,5000) else 0
        val position=(s.position*1000).toLong()+elapsed;val duration=(s.duration*1000).toLong()
        fun seek(forward:Boolean)=command("seek",JSONObject().put("position",HoldPolicy.seekTarget(position,duration,seconds,forward)))
        when(action){
            "hold-next-start"->if(mode=="speed")command("holdSpeed",JSONObject().put("value",HoldPolicy.FAST_SPEED.toDouble())) else seek(true)
            "hold-next-end"->if(mode=="speed")command("holdSpeed",JSONObject().put("value",0.0))
            "hold-previous-start"->seek(false)
        }
    }
    /** One command, no synthetic paused presentation while Media3 changes the real track. */
    fun playPlaylist(tracks:List<JSONObject>) {
        val queue=tracks.filter{MainActivity.validId(it.optString("id"))}.distinctBy{it.optString("id")}
        if(queue.isEmpty())return
        selection=null;directSelection=true;motionHint=0;motionTarget=queue.first().optString("id")
        PlaybackSignal.bump();commands.trySend("play" to JSONObject().put("action","play").put("track",queue.first()).put("queue",JSONArray(queue)).put("repeat",state.value.state.repeat).put("shuffle",false).put("temporary",false))
    }
    fun playTrack(track:JSONObject,direction:Int=0){
        if(!MainActivity.validId(track.optString("id")))return
        val value=state.value;motionHint=direction;motionTarget=track.optString("id");selection=null;directSelection=true
        val queue=if(value.queue.any{it.optString("id")==track.optString("id")})value.queue else value.queue+track
        val data=JSONObject().put("action","play").put("track",track).put("queue",JSONArray(queue)).put("repeat",value.state.repeat).put("temporary",value.snapshot.optBoolean("temporary"))
        PlaybackSignal.bump();commands.trySend("play" to data)
    }
    private fun merge(base:JSONObject,extra:JSONObject?):JSONObject=JSONObject(base.toString()).also{out->if(extra!=null)for(k in extra.keys())if(extra.opt(k)!=JSONObject.NULL)out.put(k,extra.opt(k))}
}

@Composable internal fun observeNativePlayer(activity:ComponentActivity,enabled:Boolean=true):NativePlayback {
    val hub=remember(activity){NativePlayerSession.get(activity)}
    var active by remember {mutableStateOf(activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    var value by remember {mutableStateOf(hub.state.value)}
    DisposableEffect(activity){val observer=LifecycleEventObserver{_,_->active=activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)};activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer)}}
    LaunchedEffect(active,enabled){if(active&&enabled){hub.acquire();try{hub.state.collect{value=it}}finally{hub.release()}}}
    return value
}

internal object NativePlayerArt {
    data class Art(val image:ImageBitmap,val accent:Color)
    private val cache=object:android.util.LruCache<String,Art>(12*1024*1024){override fun sizeOf(key:String,value:Art)=value.image.width*value.image.height*4}
    fun peek(track:JSONObject?):Art? {
        val prefix="${track?.optString("id")}|${track?.optString("lastModified")}|${track?.optString("fileSize")}|"
        return cache.snapshot().filterKeys{it.startsWith(prefix)}.values.maxByOrNull{it.image.width}
    }
    suspend fun load(context:Context,track:JSONObject?,size:Int=1024):Art?=withContext(Dispatchers.IO){
        val id=track?.optString("id").orEmpty();if(!MainActivity.validId(id))return@withContext null
        val key="$id|${track?.optString("lastModified")}|${track?.optString("fileSize")}|$size"
        cache.get(key)?.let{return@withContext it}
        peek(track)?.takeIf{it.image.width>=size}?.let{return@withContext it}
        try{AudioArt.open(context,id,size.toString(),track?.optString("lastModified")).data?.use{input->BitmapFactory.decodeStream(input)?.let{bitmap->
            val small=android.graphics.Bitmap.createScaledBitmap(bitmap,32,32,true);val pixels=IntArray(1024);small.getPixels(pixels,0,32,0,0,32,32);val color=Color(PlayerArtworkPalette.average(pixels));if(small!==bitmap)small.recycle()
            Art(bitmap.asImageBitmap(),color).also{cache.put(key,it)}
        }}}catch(_:Exception){null}
    }
}

@Composable internal fun rememberTrackArt(context:Context,track:JSONObject?,size:Int):NativePlayerArt.Art? {
    return rememberPreparedTrackArt(context,track,size).art
}
@Composable internal fun rememberPreparedTrackArt(context:Context,track:JSONObject?,size:Int):ArtResolution {
    val id=track?.optString("id").orEmpty();val revision=track?.optString("lastModified").orEmpty()+track?.optString("fileSize").orEmpty()
    return key(id,revision,size){
        val initial=remember{NativePlayerArt.peek(track)}
        val art by produceState(ArtResolution(initial,initial!=null||id.isBlank())){value=ArtResolution(NativePlayerArt.load(context,track,size)?:initial,true)}
        art
    }
}
internal fun NativePlayback.previousTrack():JSONObject? {
    val index=queue.indexOfFirst{it.optString("id")==state.id}
    // Aleatório: no começo da fila não há histórico antes; o fim da ordem sorteada não é "a anterior".
    return when{index>0->queue[index-1];index==0&&queue.size>1&&!state.shuffle->queue.last();else->null}
}
internal fun neighborFrame(track:JSONObject?,art:ImageBitmap?,ready:Boolean=true):SmoothFrame?=track?.let{SmoothFrame(ExpandedPlayerState(id=it.optString("id"),title=it.optString("title"),artist=it.optString("artist"),quality=PlayerAudioQuality.label(it)),art,ready)}

internal data class PlayerVisual(val frame:SmoothFrame,val accent:Color?,val key:String)
internal data class ArtResolution(val art:NativePlayerArt.Art?,val ready:Boolean)
/** Commit metadata/art/palette as one visual tuple; transport remains the live service state. */
@Composable internal fun rememberPlayerVisual(context:Context,playback:NativePlayback,size:Int,cached:(JSONObject)->NativePlayerArt.Art?={NativePlayerArt.peek(it)},load:suspend (JSONObject,Int)->NativePlayerArt.Art?={track,limit->NativePlayerArt.load(context,track,limit)}):PlayerVisual {
    val track=playback.track;val id=playback.state.id
    val revision="$id|${track.optString("lastModified")}|${track.optString("fileSize")}"
    val resolution=key(revision,size){
        val initial=remember{cached(track)}
        val result by produceState(ArtResolution(initial,initial!=null||id.isBlank())){value=ArtResolution(load(track,size)?:initial,true)}
        result
    }
    var visual by remember{mutableStateOf(PlayerVisual(SmoothFrame(playback.state,resolution.art?.image),resolution.art?.accent,revision))}
    SideEffect{
        if(visual.key==revision||resolution.ready){
            val image=resolution.art?.image?:visual.frame.art.takeIf{visual.key==revision&&!resolution.ready}
            val accent=if(visual.key==revision)visual.accent?:resolution.art?.accent else resolution.art?.accent
            visual=PlayerVisual(SmoothFrame(playback.state,image),accent,revision)
        }
    }
    return visual
}


/** Bumped whenever the service publishes a new state or queue, so observers can sleep instead of polling. */
internal object PlaybackSignal {
    val version=kotlinx.coroutines.flow.MutableStateFlow(0L)
    @JvmStatic fun bump(){version.update{it+1}}
    suspend fun await(seen:Long,timeoutMs:Long){kotlinx.coroutines.withTimeoutOrNull(timeoutMs){version.first{it!=seen}}}
}

