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
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * Full-screen native editor for creating and editing playlists, above the WebView.
 * Folders come from the same index as Pastas; saving goes through the WebView, which owns playlists.
 */
class ComposePlaylistHost internal constructor(private val activity:ComponentActivity,root:FrameLayout,private val web:WebView){
    private val folders=ViewModelProvider(activity)[PastasViewModel::class.java]
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var editor by mutableStateOf<PlaylistEditorState?>(null)
    private var motion by mutableStateOf(true)
    private var token="";private var timeout:Job?=null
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
    /** Opens the editor. The WebView sends the library, the theme and, when editing, the playlist. */
    fun open(raw:String){if(raw.length>48*1024*1024)return;activity.runOnUiThread{runCatching{
        val value=JSONObject(raw);motion=value.optBoolean("motion",true)
        editor=PlaylistEditorState(PlaylistOpen(value))
        compose.visibility=View.VISIBLE;compose.bringToFront()
        val pastas=folders.state.value
        if(pastas.index.nodes.isEmpty()&&!pastas.loading)folders.refresh()
    }.onFailure{Toast.makeText(activity,"Não foi possível abrir a playlist.",Toast.LENGTH_SHORT).show()}}}
    /** Android Voltar: one step back inside the editor, then closes it. */
    fun back():Boolean{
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
        timeout?.cancel();token="";editor=null;compose.visibility=View.GONE
        (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(compose.windowToken,0)
    }
    private fun action(type:String){
        val e=editor?:return
        when(type){
            "close"->close()
            "save"->save(e)
            "delete"->send(e,JSONObject().put("type","delete").put("id",e.open.id))
            "photo"->runCatching{picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))}.onFailure{e.error="O seletor de fotos não está disponível."}
            "permission"->folders.permission()
            "open","play"->{web.evaluateJavascript("window.__ondaPlaylistNative?.(${JSONObject.quote(JSONObject().put("type",type).put("id",e.savedId).toString())})",null);close()}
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
        send(e,JSONObject().put("type","save").put("id",if(e.open.editing)e.open.id else "").put("name",e.name.trim()).put("cover",cover).put("items",PlaylistSelection.items(e.selected)))
    }
    private fun send(e:PlaylistEditorState,payload:JSONObject){
        val mine="pl-"+java.util.UUID.randomUUID();token=mine;e.busy=true;e.error=""
        timeout?.cancel();timeout=scope.launch{delay(180000);if(token==mine){token="";e.busy=false;e.error="Demorou para salvar. Confira a biblioteca e tente de novo."}}
        scope.launch{
            val script=withContext(Dispatchers.Default){"(window.__ondaPlaylistNative?(window.__ondaPlaylistNative(${JSONObject.quote(payload.put("token",mine).toString())}),true):false)"}
            web.evaluateJavascript(script){if(it!="true"&&token==mine){token="";timeout?.cancel();e.busy=false;e.error="Atualize o app para salvar playlists por aqui."}}
        }
    }
    /** Answer from the WebView: {token, ok, id, error, deleted, message}. */
    fun result(raw:String){if(raw.length>32768)return;activity.runOnUiThread{runCatching{
        val r=JSONObject(raw);val e=editor?:return@runOnUiThread
        if(r.optString("token")!=token||token.isEmpty())return@runOnUiThread
        token="";timeout?.cancel();e.busy=false
        if(!r.optBoolean("ok")){e.error=r.optString("error").ifBlank{"Não foi possível salvar. Sua seleção continua aqui."};return@runOnUiThread}
        if(r.optBoolean("deleted")){close();Toast.makeText(activity,"Playlist excluída. As faixas continuam na biblioteca.",Toast.LENGTH_SHORT).show();return@runOnUiThread}
        e.savedId=r.optString("id");e.step="done"
        r.optString("message").takeIf{it.isNotBlank()}?.let{Toast.makeText(activity,it,Toast.LENGTH_LONG).show()}
    }}}
    /** Reads, rotates nothing and downsizes the chosen photo to a light JPEG for the WebView. */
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
    fun destroy(){scope.cancel();compose.disposeComposition()}
}
