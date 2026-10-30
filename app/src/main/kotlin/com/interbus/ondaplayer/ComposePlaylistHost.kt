package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * Full-screen native editor for creating and editing playlists, above the WebView.
 * Folders share the Pastas index. SQLite commits are native; the WebView receives a read-only refresh.
 */
class ComposePlaylistHost internal constructor(private val activity:ComponentActivity,root:FrameLayout,private val web:WebView,explorer:NativeExplorer){
    private val folders=ViewModelProvider(activity)[PastasViewModel::class.java]
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var editor by mutableStateOf<PlaylistEditorState?>(null)
    private var motion by mutableStateOf(true)
    private val store=PlayerLibraryStore.get(activity)
    private val importer=NativePlaylistImporter(explorer)
    private val repository=NativePlaylistRepository(store,importer::import)
    private var original:JSONObject?=null
    private var saveId=""
    private var opening=0
    private var writing=false
    fun event(value:JSONObject)=importer.event(value)
    private val compose=ComposeView(activity).apply{id=R.id.onda_compose_playlist;visibility=View.GONE;setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)}
    private val picker=activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()){uri->if(uri!=null)photo(uri)}
    init{
        root.addView(compose,FrameLayout.LayoutParams(-1,-1))
        compose.setContent{
            val state=editor
            if(state!=null){val pastas by folders.state.collectAsState();key(state){PlaylistEnter(motion){PlaylistCreatorScreen(state,pastas,::action)}}}
        }
    }
    val showing get()=editor!=null
    /** Theme/navigation may come from the shell; playlist data and revisions come from SQLite. */
    fun open(raw:String){if(raw.length>48*1024*1024)return;activity.runOnUiThread{
        if(writing)return@runOnUiThread
        val generation=++opening
        scope.launch{try{
            val loaded=withContext(Dispatchers.IO){
                check(store.ready()){"Aguarde a importação das playlists da biblioteca."}
                val value=JSONObject(raw)
                val record=if(value.optBoolean("editing"))store.playlist(value.optString("id"))?:error("Essa playlist não existe mais.") else null
                val tracks=store.playlistCatalog().associateBy{it.optString("id")}.toMutableMap()
                for(track in value.optJSONArray("tracks")?.objects().orEmpty())if(!track.optString("id").startsWith(ExternalOpen.PREFIX))tracks.putIfAbsent(track.optString("id"),track)
                if(record!=null){
                    for(field in listOf("id","name","trackIds","coverTemplate")){
                        value.remove(field);if(record.has(field))value.put(field,record.opt(field))
                    }
                    value.put("hasPhoto",record.optString("coverData").isNotBlank())
                    val ids=record.optJSONArray("trackIds")?:JSONArray()
                    for(i in 0 until ids.length()){val id=ids.getString(i);tracks.putIfAbsent(id,JSONObject().put("id",id).put("title","Faixa indisponível"))}
                }
                value.put("tracks",JSONArray(tracks.values.map{t->JSONObject(t.toString()).put("uri",t.optJSONObject("nativeSource")?.optString("uri")?:t.optString("uri"))}))
                value to record
            }
            if(generation!=opening||writing)return@launch
            motion=loaded.first.optBoolean("motion",true);original=loaded.second
            saveId=original?.getString("id")?:java.util.UUID.randomUUID().toString()
            editor=PlaylistEditorState(PlaylistOpen(loaded.first))
            compose.visibility=View.VISIBLE;compose.bringToFront()
            val pastas=folders.state.value
            if(pastas.index.nodes.isEmpty()&&!pastas.loading)folders.refresh()
        }catch(e:CancellationException){throw e}catch(e:Exception){Toast.makeText(activity,e.message?:"Não foi possível abrir a playlist.",Toast.LENGTH_SHORT).show()}}
    }}
    /** Android Voltar: one step back inside the editor, then closes it. */
    fun back():Boolean{
        if(writing)return true
        if(editor==null){opening++;return false}
        val e=editor?:return false
        when{
            e.confirmDelete->e.confirmDelete=false
            e.step=="review"->e.step="pick"
            e.step=="pick"&&e.source=="folders"&&e.trail.isNotEmpty()->e.trail=e.trail.dropLast(1)
            else->close()
        }
        return true
    }
    private fun close(){
        if(writing)return
        opening++;original=null;editor=null;compose.visibility=View.GONE
        (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(compose.windowToken,0)
    }
    private fun action(type:String){
        val e=editor?:return
        if(writing||e.busy)return
        when(type){
            "close"->close()
            "save"->save(e)
            "delete"->write(e,true,null)
            "photo"->runCatching{picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}.onFailure{e.error="O seletor de fotos não está disponível."}
            "permission"->folders.permission()
            "open"->{
                val command=JSONObject().put("type","open").put("id",e.savedId)
                web.evaluateJavascript("Promise.resolve(window.__ondaNativeLibraryChanged?.()).then(()=>window.__ondaPlaylistNative?.(${JSONObject.quote(command.toString())}))",null);close()
            }
            "play"->scope.launch{
                val queue=withContext(Dispatchers.IO){val catalog=store.catalog().associateBy{it.optString("id")};store.playlist(e.savedId)?.optJSONArray("trackIds")?.let{ids->(0 until ids.length()).mapNotNull{catalog[ids.getString(it)]?:NativeMusicFiles.record(activity,ids.getString(it))}}.orEmpty()}
                if(queue.isNotEmpty())NativePlayerSession.get(activity).playPlaylist(queue)
                close()
            }
        }
    }
    private fun save(e:PlaylistEditorState){
        if(e.busy||e.name.trim().isEmpty()||e.selected.isEmpty())return
        val cover=when(e.cover){
            "photo"->e.photoData?.let{JSONObject().put("kind","photo").put("data",it).put("mime","image/jpeg")}?:JSONObject().put("kind","keep")
            "keep"->JSONObject().put("kind","keep")
            ""->JSONObject().put("kind","none")
            else->JSONObject().put("kind","template").put("id",e.cover)
        }
        write(e,false,cover)
    }
    private fun refreshShell(){web.evaluateJavascript("window.__ondaNativeLibraryChanged?.()",null)}
    private fun write(e:PlaylistEditorState,delete:Boolean,cover:JSONObject?){
        if(writing||e.busy)return
        writing=true;e.busy=true;e.error=""
        // Capture the draft before leaving the UI thread. The commit never waits for JavaScript.
        val base=original?.let{JSONObject(it.toString())};val name=e.name;val items=PlaylistSelection.items(e.selected);val id=saveId
        scope.launch{try{
            val saved=withContext(Dispatchers.IO){
                if(delete){store.deletePlaylist(base?:error("Playlist não encontrada."));null}
                else repository.save(id,base,name,items,cover?:error("Capa inválida"))
            }
            writing=false;e.busy=false;refreshShell()
            if(editor!==e)return@launch
            if(delete){close();Toast.makeText(activity,"Playlist excluída. As faixas continuam na biblioteca.",Toast.LENGTH_SHORT).show()}
            else{original=saved;e.savedId=saved!!.getString("id");e.step="done"}
        }catch(e:CancellationException){throw e}catch(error:Exception){if(editor===e)e.error=error.message?:"Não foi possível salvar. Sua seleção continua aqui."}
        finally{writing=false;e.busy=false}}
    }
    /** Old bundled callers can still answer; native writes never depend on these replies. */
    fun result(raw:String)=Unit
    /** Reads, rotates nothing and downsizes the chosen photo to a light JPEG for native persistence. */
    private fun photo(uri:Uri){
        val e=editor?:return
        scope.launch{
            val result=withContext(Dispatchers.IO){runCatching{
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                activity.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
                var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/(sample*2)>=1024)sample*=2
                val decoded=activity.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Imagem ilegível")
                val side=minOf(decoded.width,decoded.height);val square=Bitmap.createBitmap(decoded,(decoded.width-side)/2,(decoded.height-side)/2,side,side)
                val scaled=if(side>1024)Bitmap.createScaledBitmap(square,1024,1024,true)else square
                val bytes=ByteArrayOutputStream().use{scaled.compress(Bitmap.CompressFormat.JPEG,88,it);it.toByteArray()}
                scaled to Base64.encodeToString(bytes,Base64.NO_WRAP)
            }}
            if(editor!==e)return@launch
            result.onSuccess{(bitmap,data)->e.photo=bitmap.asImageBitmap();e.photoData=data;e.cover="photo"}.onFailure{e.error="Não foi possível usar essa foto."}
        }
    }
    fun destroy(){scope.cancel();importer.close();compose.disposeComposition()}
}

