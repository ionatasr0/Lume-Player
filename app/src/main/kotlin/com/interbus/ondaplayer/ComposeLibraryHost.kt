package com.interbus.ondaplayer

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import kotlin.math.roundToInt

/** Owns one presentation viewport. Audio, data and management remain with their existing owners. */
class ComposeLibraryHost(private val activity:ComponentActivity,root:FrameLayout,private val web:WebView){
    private val model=ViewModelProvider(activity)[LibraryPresentationModel::class.java]
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val tabMotion=NativeTabMotion()
    private val art=LibraryArtwork(activity,scope){key->send("image",key)}
    private val compose=ComposeView(activity).apply{
        id=R.id.onda_compose_library
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }
    private val view=HomeContentViewport(activity).apply{addView(compose,FrameLayout.LayoutParams(-1,-1));visibility=View.GONE}
    init{
        root.addView(view,FrameLayout.LayoutParams(1,1))
        compose.setContent{
            val state by model.state.collectAsState()
            state?.let{data->LibraryScreen(data,art::load,::send){index->
                model.request(index)?.let{offset->
                    send("page","",offset)
                    scope.launch{delay(3000);model.retryPage(offset)}
                }
            }}
        }
    }
    fun update(raw:String){if(raw.length>1024*1024){fail();return};activity.runOnUiThread{
        try{
            val data=JSONObject(raw)
            if(!model.submit(data))return@runOnUiThread
            var active=data.getBoolean("active")
            if(active){
                val rect=data.getJSONObject("rect");val scale=data.getDouble("scale");require(scale.isFinite()&&scale in .5..8.0)
                fun coordinate(name:String)=rect.getDouble(name).also{require(it.isFinite())}
                val x=(coordinate("x")*scale).roundToInt().coerceIn(0,web.width)
                val y=(coordinate("y")*scale).roundToInt().coerceIn(0,web.height)
                val width=(coordinate("width")*scale).roundToInt().coerceIn(0,web.width-x)
                val height=(coordinate("height")*scale).roundToInt().coerceIn(0,web.height-y)
                active=width>0&&height>0
                if(active){
                    applyNativeViewport(view,width,height,x,y)
                    view.chrome=data.optJSONObject("navigation")?.let{n->android.graphics.RectF((n.getDouble("x")*scale-x).toFloat(),(n.getDouble("y")*scale-y).toFloat(),((n.getDouble("x")+n.getDouble("width"))*scale-x).toFloat(),((n.getDouble("y")+n.getDouble("height"))*scale-y).toFloat())}
                    view.radius=(28*scale).toFloat();view.invalidate()
                }
            }
            view.visibility=if(active)View.VISIBLE else View.GONE
            tabMotion.update(compose,active,data.optJSONObject("transition"))
            web.evaluateJavascript("window.__ondaComposeLibraryAck?.(${data.getInt("revision")},$active,${JSONObject.quote(data.optString("session"))})",null)
        }catch(_:Exception){fail()}
    }}
    fun page(raw:String){if(raw.length>1024*1024)return;activity.runOnUiThread{runCatching{model.page(JSONObject(raw))}.onFailure{fail()}}}
    fun image(raw:String){if(raw.length>300000)return;activity.runOnUiThread{runCatching{val value=JSONObject(raw);art.complete(value.getString("key"),value.optString("data"))}}}
    private fun fail(){activity.runOnUiThread{view.visibility=View.GONE;web.evaluateJavascript("window.__ondaComposeLibraryFailed?.()",null)}}
    private fun send(type:String,key:String="",offset:Int=0){
        val generation=model.state.value?.generation?:return
        // Yield before the existing dialogs or route becomes visible. Paging/images never affect visibility.
        if(type !in listOf("page","image","query","sort","flac","favorite"))view.visibility=View.GONE
        val command=JSONObject().put("type",type).put("key",key).put("offset",offset).put("generation",generation).put("session",model.state.value?.session)
        web.evaluateJavascript("window.__ondaComposeLibraryAction?.(${JSONObject.quote(command.toString())})",null)
    }
    fun destroy(){scope.cancel();art.clear();compose.disposeComposition()}
}

/** Bounded thumbnail cache, four concurrent decodes and coalesced requests; never loads a whole shelf. */
internal class LibraryArtwork(private val context:android.content.Context,private val scope:CoroutineScope,private val request:(String)->Unit){
    private val cache=object:android.util.LruCache<String,ImageBitmap>(6*1024*1024){override fun sizeOf(key:String,value:ImageBitmap)=value.width*value.height*4}
    private val gate=Semaphore(4)
    private val pending=mutableMapOf<String,Deferred<ImageBitmap?>>()
    private val waiters=mutableMapOf<String,Int>()
    private val webImages=mutableMapOf<String,CompletableDeferred<String>>()
    suspend fun load(key:String):ImageBitmap?{
        cache.get(key)?.let{return it}
        val task=pending[key]?:scope.async{
            gate.withPermit{
                cache.get(key)?:run{
                    val bitmap=if(key.startsWith("native-art/"))withContext(Dispatchers.IO){
                        val uri=Uri.parse("https://onda/$key");val id=uri.lastPathSegment.orEmpty().removeSuffix(".jpg")
                        val size=(uri.getQueryParameter("size")?.toIntOrNull()?:192).coerceIn(64,768)
                        runCatching{AudioArt.open(context,id,size.toString(),uri.getQueryParameter("v")).data?.use{BitmapFactory.decodeStream(it)}}.getOrNull()
                    }else{
                        val result=CompletableDeferred<String>();webImages[key]=result;request(key)
                        val data=try{withTimeoutOrNull(5000){result.await()}}finally{webImages.remove(key)}
                        withContext(Dispatchers.IO){runCatching{data?.substringAfter("base64,","")?.takeIf{it.isNotEmpty()}?.let{android.util.Base64.decode(it,android.util.Base64.DEFAULT)}?.let{decodeThumbnail(it)}}.getOrNull()}
                    }
                    bitmap?.asImageBitmap()?.also{cache.put(key,it)}
                }
            }
        }.also{pending[key]=it;it.invokeOnCompletion{scope.launch{if(pending[key]===it)pending.remove(key)}}}
        waiters[key]=(waiters[key]?:0)+1
        try{return task.await()}finally{
            val count=(waiters[key]?:1)-1
            if(count==0){waiters.remove(key);if(!task.isCompleted)task.cancel()}else waiters[key]=count
        }
    }
    companion object {
        internal fun decodeThumbnail(bytes:ByteArray):android.graphics.Bitmap? = AudioArt.decode(bytes,192)
    }
    fun complete(key:String,data:String){webImages[key]?.complete(data)}
    fun clear(){pending.values.forEach{it.cancel()};pending.clear();webImages.values.forEach{it.cancel()};webImages.clear();cache.evictAll()}
}

