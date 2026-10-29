package com.interbus.ondaplayer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

internal fun JSONArray.objects()=(0 until length()).map{getJSONObject(it)}
internal fun locationKey(raw:String):String {val o=JSONObject(raw);return o.keys().asSequence().filterNot{it.startsWith("_")}.sorted().joinToString("|"){it+"="+o.opt(it)}}
internal object PastasIdentity{
    private fun volume(v:String)=if(v.lowercase(Locale.ROOT) in listOf("external_primary","primary")||v=="external"&&android.os.Build.VERSION.SDK_INT<29)"primary" else v.lowercase(Locale.ROOT)
    fun source(o:JSONObject):String=if(o.optString("kind")=="media")o.optString("legacyRoot").let{if(it.isEmpty())volume(o.optString("volume"))else if(it.startsWith("/storage/emulated")||it==android.os.Environment.getExternalStorageDirectory().absolutePath)"primary"else it.substringAfterLast('/').lowercase(Locale.ROOT)}else {
        val id=o.optString("documentId");if(Uri.parse(o.optString("treeUri")).authority=="com.android.externalstorage.documents"&&id.contains(':'))volume(id.substringBefore(':'))else "saf:"+o.optString("treeUri")
    }
    fun folder(o:JSONObject):String=if(o.optString("kind")=="media")"dir:"+source(o)+":"+o.optString("path").trim('/') else {
        if(Uri.parse(o.optString("treeUri")).authority=="com.android.externalstorage.documents")"dir:"+source(o)+":"+o.optString("documentId").substringAfter(':').trim('/') else "dir:"+Uri.parse(o.optString("treeUri")).authority+":"+o.optString("documentId")
    }
    fun file(o:JSONObject):String{val l=o.getJSONObject("location");return if(l.optString("kind")=="media")"file:"+source(l)+":"+(o.optString("folder",l.optString("path"))+o.optString("name")).trim('/') else if(Uri.parse(l.optString("treeUri")).authority=="com.android.externalstorage.documents")"file:"+source(l)+":"+l.optString("documentId").substringAfter(':').trim('/') else o.optString("uri").ifEmpty{locationKey(l.toString())}}
    fun removable(source:String)=!source.startsWith("saf:")&&source!="primary"&&!source.startsWith("/storage/emulated")
}
internal data class PastasNode(val key:String,val name:String,val location:String,val directory:Boolean=true,val uri:String="",val title:String=name,val artist:String="",val duration:Double=0.0,val size:Long=0,val modified:Long=0,val audio:Boolean=!directory){
    fun json()=JSONObject().put("name",name).put("location",JSONObject(location)).put("directory",directory).put("audio",audio).put("uri",uri).put("title",title).put("artist",artist).put("duration",duration).put("size",size).put("modified",modified)
    val format get()=name.substringAfterLast('.',"").uppercase(Locale.ROOT)
}
internal data class PastasSummary(val count:Int=0,val duration:Double=0.0,val covers:List<PastasNode> = emptyList(),val subfolders:Int=0,val durationComplete:Boolean=true)
internal data class PastasIndex(val roots:Map<String,List<String>> = emptyMap(),val nodes:Map<String,PastasNode> = emptyMap(),val children:Map<String,List<String>> = emptyMap(),val summaries:Map<String,PastasSummary> = emptyMap(),val songs:List<PastasNode> = emptyList(),val problems:List<String> = emptyList(),val parents:Map<String,String> = emptyMap()){
    fun entries(key:String?,sd:Boolean):List<PastasNode> =(if(key==null)roots.filterKeys{PastasIdentity.removable(it)==sd}.values.flatten()else children[key].orEmpty()).distinct().mapNotNull(nodes::get)
    fun ancestry(key:String):List<String>{val path=mutableListOf<String>();val seen=mutableSetOf<String>();var current:String?=key;while(current!=null&&current in nodes&&seen.add(current)){path.add(current);current=parents[current]};return path.asReversed()}
    fun descendants(key:String):List<PastasNode>{val out=linkedMapOf<String,PastasNode>();val pending=ArrayDeque<String>();val seen=mutableSetOf<String>();pending.add(key);while(pending.isNotEmpty()){val k=pending.removeFirst();if(!seen.add(k))continue;nodes[k]?.let{if(!it.directory){if(it.audio)out[it.key]=it}else pending.addAll(children[k].orEmpty())}};return out.values.toList()}
}
/** Builds one de-duplicated file graph. No audio registration, imports or database writes. */
internal class PastasIndexBuilder{
    private val nodes=linkedMapOf<String,PastasNode>();private val children=linkedMapOf<String,MutableSet<String>>();private val roots=linkedMapOf<String,MutableSet<String>>();private val problems=mutableListOf<String>()
    fun problem(message:String){problems.add(message)}
    private fun put(node:PastasNode,parent:String?,source:String){nodes.putIfAbsent(node.key,node);if(parent==null)roots.getOrPut(source){linkedSetOf()}.add(node.key)else if(parent!=node.key)children.getOrPut(parent){linkedSetOf()}.add(node.key)}
    fun media(root:JSONObject,rows:List<JSONObject>){val loc=root.getJSONObject("location");val source=PastasIdentity.source(loc);roots.getOrPut(source){linkedSetOf()}
        for(e in rows){if(!e.optBoolean("audio")||e.optBoolean("directory"))continue
            var parent:String?=null;var path=""
            for(part in e.optString("folder").trim('/').split('/').filter{it.isNotEmpty()}){path+=part+"/";val l=JSONObject(loc.toString()).put("path",path).apply{remove("all")};val n=PastasNode(PastasIdentity.folder(l),part,l.toString());put(n,parent,source);parent=n.key}
            put(song(e),parent,source)
        }
    }
    fun treeFolder(node:JSONObject,parent:String?,source:String){val l=node.getJSONObject("location");put(PastasNode(PastasIdentity.folder(l),node.optString("name","Pasta"),l.toString()),parent,source)}
    fun treeFile(node:JSONObject,parent:String,source:String){if(!node.optBoolean("directory"))put(song(node),parent,source)}
    private fun song(e:JSONObject)=PastasNode(PastasIdentity.file(e),e.getString("name"),e.getJSONObject("location").toString(),false,e.optString("uri"),e.optString("title").ifBlank{e.getString("name").substringBeforeLast('.')},e.optString("artist"),e.optDouble("duration",0.0).takeIf{it.isFinite()&&it>0}?:0.0,e.optLong("size",0),e.optLong("modified",0),e.optBoolean("audio",true))
    fun build():PastasIndex{
        val immutable=children.mapValues{it.value.toList()};val partial=PastasIndex(roots.mapValues{it.value.toList()},nodes.toMap(),immutable,parents=buildMap{immutable.forEach{(parent,items)->items.forEach{putIfAbsent(it,parent)}}})
        // One pass per folder over its songs; covers stop after the first four distinct files.
        val summaries=nodes.values.filter{it.directory}.associate{n->val songs=partial.descendants(n.key);var duration=0.0;var complete=true;for(song in songs){duration+=song.duration;if(song.duration<=0)complete=false}
            n.key to PastasSummary(songs.size,duration,songs.asSequence().distinctBy{it.uri}.take(4).toList(),immutable[n.key].orEmpty().count{nodes[it]?.directory==true},complete)}
        return partial.copy(summaries=summaries,songs=nodes.values.filter{!it.directory&&it.audio}.distinctBy{it.key},problems=problems.toList())
    }
}
internal interface PastasData{
    suspend fun roots():JSONObject
    suspend fun index(roots:JSONObject,progress:suspend(PastasIndex)->Unit):PastasIndex
    suspend fun saved():List<String>
    suspend fun authorize():JSONObject
    suspend fun permission():JSONObject
}
/** Adapts the existing cancellable NativeExplorer service, including its batch backpressure. */
internal class PastasRepository(private val context:Context,private val explorer:NativeExplorer,private val permissionRequest:(String)->Unit,private val treeRequest:(String)->Unit,private val removeEngineRequest:(String,String)->Unit={_,_->}):PastasData{
    private data class Pending(val result:CompletableDeferred<JSONObject>,val rows:MutableList<JSONObject> = mutableListOf())
    private val metadataCache=android.util.LruCache<String,String>(4096)
    private val requests=java.util.concurrent.ConcurrentHashMap<String,Pending>();private val serial=AtomicLong();private val prefix="pv2-"+java.util.UUID.randomUUID().toString().take(8)+"-"
    fun event(value:JSONObject):Boolean{
        val id=value.optString("requestId");if(!id.startsWith(prefix))return false
        val p=requests[id]?:return true
        when(value.optString("type")){
            "batch"->{p.rows.addAll(value.optJSONArray("items")?.objects().orEmpty());explorer.acknowledgeList(id)}
            "done"->{p.rows.addAll(value.optJSONArray("items")?.objects().orEmpty());p.result.complete(JSONObject(value.toString()).put("items",JSONArray(p.rows)))}
            "error"->p.result.completeExceptionally(IllegalStateException(value.optString("message","Não foi possível ler esta pasta.")))
        };return true
    }
    private suspend fun request(start:(String)->Unit):JSONObject{val id=prefix+serial.incrementAndGet();val p=Pending(CompletableDeferred());requests[id]=p;try{return withTimeout(60000){start(id);p.result.await()}}finally{requests.remove(id);explorer.cancelList(id)}}
    override suspend fun roots()=request(explorer::roots)
    override suspend fun saved()=request{explorer.savedFolders(it,"list","{}")}.optJSONArray("folders")?.objects()?.map{it.toString()}.orEmpty()
    override suspend fun authorize()=request(treeRequest)
    override suspend fun permission()=request(permissionRequest)
    suspend fun removeEngine(uri:String)=request{removeEngineRequest(it,uri)}
    private suspend fun list(loc:JSONObject):List<JSONObject>{val r=request{explorer.list(it,JSONObject(loc.toString()).put("_refresh",true).toString())};check(!r.optBoolean("cancelled")&&r.optBoolean("complete",true)){"Leitura interrompida. Atualize para tentar novamente."};return r.getJSONArray("items").objects()}
    override suspend fun index(roots:JSONObject,progress:suspend(PastasIndex)->Unit):PastasIndex{
        val builder=PastasIndexBuilder()
        val known=withContext(Dispatchers.IO){PlayerLibraryStore.get(context).catalog().associateBy{it.optJSONObject("nativeSource")?.optString("uri")}}
        for(root in roots.optJSONArray("roots")?.objects().orEmpty()){
            currentCoroutineContext().ensureActive()
            try{val rows=list(JSONObject(root.getJSONObject("location").toString()).put("all",true).put("_refresh",true));withContext(Dispatchers.Default){rows.forEach{applyKnown(it,known[it.optString("uri")])};builder.media(root,rows)};progress(withContext(Dispatchers.Default){builder.build()})}catch(e:CancellationException){throw e}catch(e:Exception){builder.problem(e.message?:"Armazenamento indisponível.")}
        }
        val visited=mutableSetOf<String>()
        for(root in roots.optJSONArray("folders")?.objects().orEmpty()){
            if(root.optString("error").isNotEmpty()){builder.problem(root.optString("error"));continue}
            val source=PastasIdentity.source(root.getJSONObject("location"));val todo=ArrayDeque<Pair<JSONObject,String?>>() ;todo.add(root to null)
            while(todo.isNotEmpty()){
                currentCoroutineContext().ensureActive();val (folder,parent)=todo.removeFirst();val loc=folder.getJSONObject("location");val key=PastasIdentity.folder(loc);builder.treeFolder(folder,parent,source);if(!visited.add(key))continue
                try{for(e in list(loc)){if(e.optBoolean("directory"))todo.add(e to key)else{
                    applyKnown(e,known[e.optString("uri")])
                    if(e.optBoolean("audio")&&!e.has("duration")){
                        val tags=withContext(Dispatchers.IO){val revision=e.optString("uri")+"|"+e.optLong("size")+"|"+e.optLong("modified");JSONObject(metadataCache.get(revision)?:metadata(e.optString("uri")).toString().also{metadataCache.put(revision,it)})}
                        applyKnown(e,tags)
                    }
                    builder.treeFile(e,key,source)
                }}}catch(e:CancellationException){throw e}catch(e:Exception){builder.problem(e.message?:"Pasta indisponível.")}
            }
            progress(withContext(Dispatchers.Default){builder.build()})
        }
        return withContext(Dispatchers.Default){builder.build()}
    }
    private fun applyKnown(entry:JSONObject,record:JSONObject?){if(record==null)return;for(field in listOf("title","artist","album"))if(record.optString(field).isNotBlank())entry.put(field,record.getString(field));if(record.optDouble("duration",0.0)>0)entry.put("duration",record.getDouble("duration"))}
    private fun metadata(uri:String):JSONObject{val reader=MediaMetadataRetriever();val result=JSONObject();try{reader.setDataSource(context,Uri.parse(uri));listOf("title" to MediaMetadataRetriever.METADATA_KEY_TITLE,"artist" to MediaMetadataRetriever.METADATA_KEY_ARTIST,"album" to MediaMetadataRetriever.METADATA_KEY_ALBUM).forEach{(field,key)->reader.extractMetadata(key)?.takeIf{it.isNotBlank()}?.let{result.put(field,it)}};result.put("duration",reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toDoubleOrNull()?.div(1000)?:0.0)}catch(_:Exception){}finally{runCatching{reader.release()}};return result}
    fun close(){requests.values.forEach{it.result.cancel()};requests.keys.toList().forEach(explorer::cancelList);requests.clear()}
}
