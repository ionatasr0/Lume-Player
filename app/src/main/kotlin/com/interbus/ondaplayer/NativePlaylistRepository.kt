package com.interbus.ondaplayer

import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Playlist creation/editing needs no WebView, fetch, Blob or browser database. */
internal class NativePlaylistRepository(
    private val store:PlayerLibraryStore,
    private val importTracks:suspend (JSONArray)->List<JSONObject>
) {
    suspend fun save(id:String,original:JSONObject?,name:String,items:JSONArray,cover:JSONObject):JSONObject {
        require(name.trim().isNotEmpty()){"Dê um nome para a sua playlist."}
        require(items.length() in 1..50000){"Escolha pelo menos uma faixa."}
        val known=store.playlistCatalog().mapNotNull{r->r.optJSONObject("nativeSource")?.optString("uri")?.takeIf{it.isNotBlank()}?.let{it to r}}.toMap()
        val pending=linkedMapOf<String,JSONObject>()
        for(i in 0 until items.length()){
            val item=items.getJSONObject(i)
            if(!item.has("trackId")){
                val entry=item.getJSONObject("entry");val uri=entry.getString("uri")
                require(uri.isNotBlank())
                if(uri !in known)pending.putIfAbsent(uri,entry)
            }else require(MainActivity.validId(item.getString("trackId")))
        }
        val imported=if(pending.isEmpty())emptyList() else importTracks(JSONArray(pending.values.toList()))
        currentCoroutineContext().ensureActive()
        val byUri=known+imported.associateBy{it.getJSONObject("nativeSource").getString("uri")}
        val ids=linkedSetOf<String>()
        for(i in 0 until items.length()){
            val item=items.getJSONObject(i)
            val trackId=if(item.has("trackId"))item.getString("trackId") else byUri[item.getJSONObject("entry").getString("uri")]?.getString("id")
            check(!trackId.isNullOrBlank()){"Uma faixa não pôde ser adicionada. Sua seleção foi mantida; confira o acesso à pasta."}
            ids.add(trackId)
        }
        val now=System.currentTimeMillis()
        val record=(original?.let{JSONObject(it.toString())}?:JSONObject().put("id",id).put("createdAt",now))
            .put("name",name.trim()).put("trackIds",JSONArray(ids.toList())).put("updatedAt",now)
        when(cover.optString("kind")){
            "template"->{val template=cover.getString("id");require(template in PlaylistEditorState.OWN);record.put("coverTemplate",template);record.remove("coverData")}
            "none"->{record.remove("coverTemplate");record.remove("coverData")}
            "photo"->{require(cover.optString("mime","image/jpeg")=="image/jpeg");record.put("coverData","data:image/jpeg;base64,"+cover.getString("data"));record.remove("coverTemplate")}
            "keep"->Unit
            else->error("Capa inválida")
        }
        return store.savePlaylist(record,original,imported)
    }
}

/** Adapts the already validated native importer; only playlist request IDs are consumed. */
internal class NativePlaylistImporter(private val explorer:NativeExplorer):AutoCloseable {
    private data class Request(val result:CompletableDeferred<List<JSONObject>>,val records:MutableList<JSONObject> = mutableListOf())
    private val requests=ConcurrentHashMap<String,Request>()
    suspend fun import(entries:JSONArray):List<JSONObject> {
        val id="pl-import-"+UUID.randomUUID();val request=Request(CompletableDeferred());requests[id]=request
        try {
            return withTimeout(180000){explorer.addQuick(id,entries.toString(),false,false);request.result.await()}
        }finally{if(requests.remove(id)!=null&&!request.result.isCompleted)explorer.cancel()}
    }
    fun event(value:JSONObject):Boolean {
        val id=value.optString("requestId");if(!id.startsWith("pl-import-"))return false
        val request=requests[id]?:return true
        when(value.optString("type")){
            "batch"->synchronized(request){request.records.addAll(value.optJSONArray("items")?.objects().orEmpty())}
            "done"->if(value.optBoolean("cancelled")||value.optInt("errors")>0)request.result.completeExceptionally(IllegalStateException("Não foi possível adicionar todas as faixas. Confira o acesso às pastas e tente novamente."))
                else request.result.complete(synchronized(request){request.records.toList()})
            "error"->request.result.completeExceptionally(IllegalStateException(value.optString("message","Não foi possível adicionar as faixas.")))
        }
        return true
    }
    override fun close(){requests.values.forEach{it.result.cancel()};requests.clear()}
}
