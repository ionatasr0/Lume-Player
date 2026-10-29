package com.interbus.ondaplayer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject

internal fun pastasOrder(rows:List<PastasNode>,sort:String)=when(sort){"date"->rows.sortedWith(compareBy<PastasNode>{!it.directory}.thenByDescending{it.modified});"size"->rows.sortedWith(compareBy<PastasNode>{!it.directory}.thenByDescending{it.size});else->rows.sortedWith(compareBy<PastasNode>{!it.directory}.thenBy(String.CASE_INSENSITIVE_ORDER){it.title})}
internal data class PastasState(
    val index:PastasIndex=PastasIndex(),val sd:Boolean=false,val trail:List<String> = emptyList(),
    val all:Boolean=false,val loading:Boolean=false,val permitted:Boolean=false,val included:Set<String> = emptySet(),
    val engineFolders:Map<String,String> = emptyMap(),val working:Set<String> = emptySet(),val error:String="",val query:String="",val sort:String="name",val filter:String="audio",val projectedEntries:List<PastasNode>?=null,val projectedTracks:List<PastasNode>?=null,
    /** Screen that opened Pastas ("home" or "files"); empty = ordinary folder hierarchy. */
    val origin:String="",
    /** Position ("root", "all" or a folder key) where Voltar leaves Pastas for [origin]. */
    val entry:String=""
){
    val position get()=if(all)"all" else trail.lastOrNull()?:"root"
    /** True when Voltar at this position returns to the screen that opened Pastas. */
    val exits get()=origin.isNotEmpty()&&position==entry
    /** Folder on screen. Todas as músicas do aparelho has none, even if a folder trail is kept for Voltar. */
    val current get()=if(all)null else trail.lastOrNull()?.let(index.nodes::get)
    val path get():List<String>{val node=current?:return emptyList();val location=JSONObject(node.location);val relative=if(location.optString("kind")=="media")location.optString("path")else if(android.net.Uri.parse(location.optString("treeUri")).authority=="com.android.externalstorage.documents")location.optString("documentId").substringAfter(':')else return trail.mapNotNull{index.nodes[it]?.name};return relative.split('/').filter{it.isNotBlank()}}
    val hasSd get()=index.roots.keys.any(PastasIdentity::removable)
    val entries get()=projectedEntries?:(if(all)index.songs else index.entries(trail.lastOrNull(),sd)).filter{(query.isBlank()||(it.name+" "+it.title+" "+it.artist).contains(query,true))&&(it.directory||filter=="all"||it.audio&&(filter!="flac"||it.format=="FLAC"))}.let{pastasOrder(it,sort)}
    fun selected(node:PastasNode)=node.key in included||node.key in engineFolders
    fun summary(node:PastasNode)=index.summaries[node.key]?:PastasSummary()
    val tracks get()=projectedTracks?:(if(all)index.songs else current?.let{index.descendants(it.key)}?:emptyList()).filter{filter!="flac"||it.format=="FLAC"}.filter{query.isBlank()||(it.name+" "+it.title+" "+it.artist).contains(query,true)}.let{pastasOrder(it,sort)}
}
/** Navigation and selection projections only. Existing storage and playback remain authoritative. */
internal class PastasViewModel(private val savedState:SavedStateHandle=SavedStateHandle()):ViewModel(){
    private val mutable=MutableStateFlow(PastasState(sd=savedState["sd"]?:false,all=savedState["all"]?:false,trail=savedState.get<ArrayList<String>>("trail")?.toList().orEmpty(),origin=savedState["origin"]?:"",entry=savedState["entry"]?:""));val state=mutable.asStateFlow()
    private var projectionIndex:PastasIndex?=null
    private var projectionArguments:List<Any?>?=null
    private var projectionEntries=emptyList<PastasNode>();private var projectionTracks=emptyList<PastasNode>()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val presentation=state.mapLatest{input->
        val arguments=listOf(input.sd,input.trail,input.all,input.query,input.sort,input.filter)
        if(projectionIndex!==input.index||projectionArguments!=arguments){
            val lists=withContext(Dispatchers.Default){input.entries to input.tracks}
            projectionIndex=input.index;projectionArguments=arguments;projectionEntries=lists.first;projectionTracks=lists.second
        }
        input.copy(projectedEntries=projectionEntries,projectedTracks=projectionTracks)
    }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),mutable.value)
    private var backend:PastasData?=null;private var load:Job?=null;private var generation=0
    private val histories=mutableMapOf(false to savedState.get<ArrayList<String>>("internal-trail")?.toList().orEmpty(),true to savedState.get<ArrayList<String>>("sd-trail")?.toList().orEmpty())
    private val auxiliary=mutableSetOf<Job>()
    init{viewModelScope.launch{state.map{listOf(it.sd,it.all,it.trail,it.origin,it.entry)}.distinctUntilChanged().collect{val s=state.value;savedState["sd"]=s.sd;savedState["all"]=s.all;savedState["trail"]=ArrayList(s.trail);savedState["origin"]=s.origin;savedState["entry"]=s.entry}}}
    private fun auxiliary(block:suspend CoroutineScope.()->Unit){val job=viewModelScope.launch(block=block);auxiliary.add(job);job.invokeOnCompletion{auxiliary.remove(job)}}
    fun bind(data:PastasData){backend=data}
    fun unbind(){generation++;load?.cancel();auxiliary.toList().forEach{it.cancel()};backend=null}
    fun refresh(){val repository=backend?:return;load?.cancel();val token=++generation
        val hadIndex=state.value.index.nodes.isNotEmpty()
        load=viewModelScope.launch{
            mutable.update{it.copy(loading=true,error="")}
            try{
                val roots=repository.roots();if(token!=generation)return@launch
                mutable.update{it.copy(permitted=roots.optBoolean("permitted"))};reloadSaved()
                val index=repository.index(roots){part->if(token==generation&&!hadIndex)mutable.update{it.copy(index=part)}}
                if(token==generation)mutable.update{old->old.copy(index=index,loading=false,error=index.problems.distinct().joinToString("\n"),trail=old.trail.lastOrNull()?.let{index.ancestry(it)}?:emptyList())}
            }catch(e:CancellationException){throw e}catch(e:Exception){if(token==generation)mutable.update{it.copy(loading=false,error=e.message?:"Não foi possível ler o armazenamento.")}}
        }
    }
    fun membership(rows:List<String>){val included=rows.map(::JSONObject).filter{it.optBoolean("included",true)}.mapNotNull{it.optJSONObject("location")?.let(PastasIdentity::folder)}.toSet();mutable.update{it.copy(included=included)}}
    suspend fun reloadSaved(){backend?.saved()?.let(::membership)}
    fun engine(status:JSONObject){val folders=status.optJSONArray("folders")?.objects().orEmpty().mapNotNull{folder->runCatching{val uri=android.net.Uri.parse(folder.getString("uri"));val loc=NativeExplorer.treeLocation(uri,android.provider.DocumentsContract.getTreeDocumentId(uri));PastasIdentity.folder(loc) to uri.toString()}.getOrNull()}.toMap();mutable.update{it.copy(engineFolders=folders)}}
    fun authorize(){val repo=backend?:return;auxiliary{try{val result=repo.authorize();refresh();openLocation(result.getJSONObject("location").toString(),result.optString("name","Pasta"))}catch(e:CancellationException){throw e}catch(e:Exception){message(e.message.orEmpty())}}}
    fun permission(){val repo=backend?:return;auxiliary{try{repo.permission();refresh()}catch(e:CancellationException){throw e}catch(e:Exception){message(e.message.orEmpty())}}}
    fun source(sd:Boolean){histories[state.value.sd]=state.value.trail;savedState[if(state.value.sd)"sd-trail"else "internal-trail"]=ArrayList(state.value.trail);mutable.update{it.copy(sd=sd,trail=histories[sd].orEmpty(),all=false,query="")}}
    fun open(node:PastasNode){if(node.directory)mutable.update{it.copy(trail=it.trail+node.key,all=false,query="")}}
    /** [origin] null keeps the current return target (internal navigation). */
    fun openAll(origin:String?=null){mutable.update{if(origin==null)it.copy(all=true,query="")else it.copy(all=true,trail=emptyList(),query="",origin=origin,entry="all")}}
    /** Folder list (Interno/Cartão SD) opened from another screen, e.g. "Todas as pastas" on Início. */
    fun openRoot(origin:String?=null){mutable.update{if(origin==null)it.copy(all=false,trail=emptyList(),query="")else it.copy(all=false,trail=emptyList(),query="",origin=origin,entry="root")}}
    /** Destination for leaving Pastas; clears the return target so later visits use the hierarchy. */
    fun exit():String{val target=state.value.origin;mutable.update{it.copy(origin="",entry="")};return target.ifEmpty{"home"}}
    fun back():Boolean {val old=state.value;return when{old.query.isNotEmpty()->{query("");true};old.exits->false;old.all->{mutable.update{it.copy(all=false)};true};old.trail.isNotEmpty()->{mutable.update{it.copy(trail=it.trail.dropLast(1),query="")};true};else->false}}
    fun openLocation(location:String,name:String="Pasta",origin:String?=null){
        val o=JSONObject(location);val key=PastasIdentity.folder(o);val source=PastasIdentity.source(o)
        mutable.update{old->val index=old.index;old.copy(sd=PastasIdentity.removable(source),all=false,query="",trail=old.index.ancestry(key).ifEmpty{listOf(key)},index=if(key in index.nodes)index else index.copy(nodes=index.nodes+(key to PastasNode(key,name,location))),origin=origin?:old.origin,entry=if(origin==null)old.entry else key)}
    }
    fun query(value:String){mutable.update{it.copy(query=value.take(500))}}
    fun sort(value:String){mutable.update{it.copy(sort=value)}}
    fun filter(value:String){mutable.update{it.copy(filter=value)}}
    fun working(key:String,on:Boolean){mutable.update{it.copy(working=if(on)it.working+key else it.working-key)}}
    fun message(value:String){mutable.update{it.copy(error=value)}}
}
