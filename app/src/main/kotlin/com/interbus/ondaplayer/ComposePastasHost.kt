package com.interbus.ondaplayer

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import org.json.JSONArray
import org.json.JSONObject
import java.util.function.Consumer
import kotlin.math.roundToInt

/** The shell supplies visibility/viewport only. Files, layout and navigation stay in Kotlin. */
class ComposePastasHost internal constructor(private val activity:ComponentActivity,root:FrameLayout,private val web:WebView,explorer:NativeExplorer,private val library:LibraryEngine,permission:Consumer<String>,authorize:Consumer<String>){
    private val model=ViewModelProvider(activity)[PastasViewModel::class.java]
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val repository=PastasRepository(activity,explorer,{permission.accept(it)},{authorize.accept(it)},{id,uri->library.removeFolder(id,uri)})
    private val artwork=PastasArtwork(activity,scope)
    private var active by mutableStateOf(false);private var bottom by mutableFloatStateOf(170f);private var inset by mutableFloatStateOf(20f);private var motion by mutableStateOf(true);private var swipe by mutableStateOf(true)
    private var playGeneration=0
    private var visible=false;private var refresh:Job?=null;private var initialized=false;private var stale=true
    private val watched=mutableSetOf<String>()
    private data class PendingAction(val key:String,val job:Job,val type:String,val node:PastasNode?)
    private val pending=mutableMapOf<String,PendingAction>()
    private val compose=ComposeView(activity).apply{id=R.id.onda_compose_pastas;setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)}
    private val view=HomeContentViewport(activity).apply{addView(compose,FrameLayout.LayoutParams(-1,-1));visibility=View.GONE}
    private val tabMotion=NativeTabMotion()
    private val observer=object:ContentObserver(Handler(Looper.getMainLooper())){override fun onChange(selfChange:Boolean){stale=true;refresh?.cancel();if(visible)refresh=scope.launch{delay(1500);model.refresh();stale=false}}}
    init{
        model.bind(repository);library.status("pv2-engine-status");root.addView(view,FrameLayout.LayoutParams(1,1))
        activity.contentResolver.registerContentObserver(Uri.parse("content://media"),true,observer)
        watchTrees()
        compose.setContent{
            val state by model.presentation.collectAsState()
            val hub=remember{NativePlayerSession.get(activity)}
            var playingId by remember{mutableStateOf(hub.state.value.state.id)}
            LaunchedEffect(active){if(active){hub.acquire();try{hub.state.map{it.state.id}.distinctUntilChanged().collect{playingId=it}}finally{hub.release()}}}
            val uri by produceState<String?>(null,playingId){value=withContext(Dispatchers.IO){NativeMusicFiles.uri(activity,playingId)?.toString()?:ExternalOpen.uri(playingId)?.toString()}}
            PastasScreen(state,uri,bottom,inset,motion,swipe,artwork::load,::action,model::query,model::sort,model::filter)
        }
    }
    fun event(value:JSONObject)=repository.event(value)
    fun engineEvent(value:JSONObject){value.optJSONObject("status")?.let(model::engine);repository.event(value)}
    fun update(raw:String){if(raw.length>65536)return;activity.runOnUiThread{try{
        val v=JSONObject(raw);val showing=v.getBoolean("active");visible=v.optBoolean("visible",showing)
        if(showing){
            val r=v.getJSONObject("rect");val scale=v.getDouble("scale");require(scale.isFinite()&&scale in .5..8.0)
            fun n(key:String)=r.getDouble(key).also{require(it.isFinite())}*scale
            val x=n("x").roundToInt().coerceIn(0,web.width);val y=n("y").roundToInt().coerceIn(0,web.height);val w=n("width").roundToInt().coerceIn(0,web.width-x);val h=n("height").roundToInt().coerceIn(0,web.height-y)
            require(w>0&&h>0);applyNativeViewport(view,w,h,x,y)
            view.chrome=v.optJSONObject("navigation")?.let{c->android.graphics.RectF((c.getDouble("x")*scale-x).toFloat(),(c.getDouble("y")*scale-y).toFloat(),((c.getDouble("x")+c.getDouble("width"))*scale-x).toFloat(),((c.getDouble("y")+c.getDouble("height"))*scale-y).toFloat())};view.radius=(28*scale).toFloat();view.invalidate()
            bottom=v.optDouble("bottomInset",170.0).toFloat().coerceIn(24f,2000f);inset=v.optDouble("contentInset",20.0).toFloat().coerceIn(0f,40f);motion=v.optBoolean("motion",true);swipe=v.optBoolean("swipe",true)
            if(!initialized||stale){model.refresh();initialized=true;stale=false}
            if(!active)scope.launch{runCatching{model.reloadSaved()}}
        }
        active=showing;view.visibility=if(showing)View.VISIBLE else View.GONE;tabMotion.update(compose,showing,v.optJSONObject("transition"))
        web.evaluateJavascript("window.__ondaPastasAck?.(${v.getInt("revision")},$showing)",null)
    }catch(e:Exception){model.message(e.message?:"Não foi possível abrir Pastas.");view.visibility=View.GONE;active=false}}}
    /**
     * Entry from another screen. "origin" (home/files) makes Voltar at this first page return there;
     * "all" opens Todas as músicas do aparelho and "root" the Interno/Cartão SD list.
     * The storage is re-read only when the folder is not in the current index yet.
     */
    fun open(raw:String){if(raw.length>16384)return;activity.runOnUiThread{runCatching{
        val node=JSONObject(raw);val origin=node.optString("origin").takeIf{it=="home"||it=="files"}.orEmpty()
        when{
            node.optBoolean("all")->model.openAll(origin)
            node.optBoolean("root")->model.openRoot(origin)
            else->{
                val location=node.getJSONObject("location").toString()
                val known=PastasIdentity.folder(JSONObject(location)) in model.state.value.index.nodes
                model.openLocation(location,node.optString("name","Pasta"),origin)
                if(!known){stale=true;if(visible){model.refresh();stale=false}}
            }
        }
        Unit
    }.onFailure{model.message("Referência de pasta inválida.")}}}
    fun membership(raw:String){if(raw.length>1024*1024)return;activity.runOnUiThread{runCatching{model.membership(JSONArray(raw).objects().map{it.toString()})}}}
    fun authorize(){activity.runOnUiThread{model.authorize()}}
    fun permission(){activity.runOnUiThread{model.permission()}}
    /** Android Voltar: one level up, or back to the screen that opened Pastas. */
    fun back():Boolean{if(!active)return false;if(!model.back())shell(model.exit());return true}
    private fun watchTrees(){scope.launch{val trees=withContext(Dispatchers.IO){NativeMusicFiles.readableTrees(activity)};for(uri in trees)if(watched.add(uri.toString()))runCatching{activity.contentResolver.registerContentObserver(uri,true,observer)}}}
    /** Returning to the app (e.g. closing the player) keeps the list; storage changes are flagged by the observers. */
    fun resume(){watchTrees();if(visible&&stale){model.refresh();stale=false}}
    private fun action(type:String,node:PastasNode?){
        when(type){
            "open"->node?.let(model::open)
            "back"->if(!model.back())shell(model.exit())
            "all"->model.openAll()
            "internal"->model.source(false)
            "sd"->model.source(true)
            "refresh"->model.refresh()
            "permission"->model.permission()
            "authorize"->model.authorize()
            "home","library"->shell(type)
            "star"->if(node!=null){val uri=model.state.value.engineFolders[node.key];if(uri!=null){model.working(node.key,true);scope.launch{try{repository.removeEngine(uri);model.working(node.key,false);android.widget.Toast.makeText(activity,"Pasta retirada da seleção. As faixas foram mantidas.",android.widget.Toast.LENGTH_SHORT).show();if(node.key in model.state.value.included)dispatch("star",node)}catch(e:Exception){model.working(node.key,false);model.message(e.message?:"Não foi possível remover a seleção da pasta.")}}}else dispatch(type,node)}
            "share"->node?.let{try{activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM,Uri.parse(it.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply{clipData=android.content.ClipData.newRawUri(it.name,Uri.parse(it.uri))},"Compartilhar áudio"))}catch(_:Exception){model.message("Não foi possível compartilhar este arquivo. Confira a autorização.")}}
            else->dispatch(type,node)
        }
    }
    private fun shell(destination:String){web.evaluateJavascript("document.getElementById(${JSONObject.quote(if(destination=="home")"section-home"else "section-files")})?.click()",null)}
    private fun dispatch(type:String,node:PastasNode?){
        val state=model.presentation.value
        val key=node?.key?:type;if(key in state.working)return
        val token="pa-"+java.util.UUID.randomUUID();model.working(key,true)
        val job=scope.launch{delay(120000);pending.remove(token);model.working(key,false);model.message("A ação demorou para responder. Confira o armazenamento e atualize.")};pending[token]=PendingAction(key,job,type,node)
        val mine=if(type in listOf("play","shuffle","track","play-direct","shuffle-direct"))++playGeneration else null
        scope.launch{
            var sent=false
            try{
                val tracks=withContext(Dispatchers.Default){pastasOrder(when{
                    type in listOf("choose","star","pin","shortcut")->emptyList()
                    node==null->state.tracks
                    type.endsWith("-direct")&&node.directory->state.index.entries(node.key,state.sd).filter{!it.directory&&it.audio}
                    node.directory->state.index.descendants(node.key)
                    type=="track"->state.tracks
                    else->listOf(node)
                },state.sort)}
                val metadata=JSONObject().put("token",token).put("type",type.removeSuffix("-direct")).put("origin",state.current?.name?:if(state.all)"Todas as músicas"else node?.name?:"Pastas").put("node",node?.json()).put("flac",state.filter=="flac")
                // All batches are serialized off the main thread and posted in order at once: the WebView runs
                // them sequentially, so only the final one is awaited. Before, every batch of 40 waited for a
                // round trip, delaying the first note of large folders by hundreds of milliseconds.
                val chunks=tracks.chunked(BATCH).ifEmpty{listOf(emptyList())}
                val scripts=withContext(Dispatchers.Default){chunks.mapIndexed{i,chunk->"window.__ondaPastasCommand?.(${JSONObject.quote(JSONObject(metadata.toString()).put("offset",i*BATCH).put("final",i==chunks.lastIndex).put("items",JSONArray(chunk.map{it.json()})).toString())})"}}
                if(mine!=null&&mine!=playGeneration)return@launch
                for(script in scripts.dropLast(1))web.evaluateJavascript(script,null)
                kotlinx.coroutines.suspendCancellableCoroutine<Unit>{continuation->web.evaluateJavascript(scripts.last()){if(continuation.isActive)continuation.resumeWith(Result.success(Unit))}}
                sent=true
            }catch(e:CancellationException){throw e}catch(_:Exception){model.message("Não foi possível preparar esta seleção. Atualize e tente novamente.")}
            finally{if(!sent){pending.remove(token)?.job?.cancel();model.working(key,false);web.evaluateJavascript("window.__ondaPastasCancel?.(${JSONObject.quote(token)})",null)}}
        }
    }

    fun result(raw:String){if(raw.length>32768)return;activity.runOnUiThread{runCatching{
        val result=JSONObject(raw);val command=pending.remove(result.getString("token"))?:return@runOnUiThread
        command.job.cancel();model.working(command.key,false)
        if(result.optString("error").isNotBlank())model.message(result.getString("error"))
        else if(command.type in listOf("queue","next","pin","import"))android.widget.Toast.makeText(activity,when(command.type){"queue","next"->"Músicas adicionadas à fila.";"pin"->"Atalho no início atualizado.";else->"Adição concluída."},android.widget.Toast.LENGTH_SHORT).show()
        scope.launch{try{
            model.reloadSaved()
            // An already granted SAF root can join the existing engine's automatic synchronization.
            // Subdirectories retain the Explorer's existing recursive import rules and grants.
            val node=command.node
            if(command.type=="star"&&node!=null&&node.key in model.state.value.included){
                val tree=withContext(Dispatchers.IO){NativeMusicFiles.readableTrees(activity).firstOrNull{uri->PastasIdentity.folder(NativeExplorer.treeLocation(uri,android.provider.DocumentsContract.getTreeDocumentId(uri)))==node.key}}
                if(tree!=null)library.addFolder("pv2-engine-add-"+result.getString("token"),tree)
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){model.message("Não foi possível atualizar a seleção de pastas.")}}
    }}}
    private companion object{const val BATCH=100}
    fun destroy(){active=false;activity.contentResolver.unregisterContentObserver(observer);model.unbind();repository.close();scope.cancel();artwork.clear();compose.disposeComposition()}
}

