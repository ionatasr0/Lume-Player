package com.interbus.ondaplayer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import org.json.JSONObject
import java.util.function.Consumer

/**
 * Onda Labs and Audio Lab Pro in Compose, full screen above the WebView. Commands use the same path as the
 * WebView panel (MainActivity command → PlaybackService/DspConfigStore), so audio behavior is unchanged.
 */
class ComposeLabsHost internal constructor(private val activity:ComponentActivity,root:FrameLayout,private val web:WebView,private val dispatch:Consumer<String>){
    private var state by mutableStateOf<LabsUiState?>(null)
    private val compose=ComposeView(activity).apply{id=R.id.onda_compose_labs;visibility=View.GONE;setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)}
    private val actions=object:LabsActions{
        override fun command(value:JSONObject){
            dispatch.accept(value.toString())
            // Fade and speed are saved preferences; keep the screen in step even before the service exists.
            if(value.optString("action")=="audioLab"&&value.has("operation")&&value.optString("operation")!="copy")waitReload=true
        }
        override fun presets(operation:String,payload:JSONObject)=runCatching{JSONObject(DspPresetStore.command(activity,operation,payload.toString()))}.getOrElse{JSONObject().put("error","Não foi possível ler os presets.")}
        override fun message(text:String){Toast.makeText(activity,text,Toast.LENGTH_SHORT).show()}
        override fun copy(text:String){(activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Preset do Onda",text))}
        override fun paste():String=(activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip?.takeIf{it.itemCount>0}?.getItemAt(0)?.coerceToText(activity)?.toString().orEmpty()
        override fun spectrum(enabled:Boolean):Pair<ShortArray,Int>?{
            val tap=PlaybackService.audioLabSpectrumTap()?:return null
            tap.lease(enabled&&compose.visibility==View.VISIBLE)
            if(!enabled)return null
            val window=tap.latest()?:return null
            return window.samples to window.rate
        }
        override fun close(){this@ComposeLabsHost.close()}
    }
    private var waitReload=false
    init{
        root.addView(compose,FrameLayout.LayoutParams(-1,-1))
        compose.setContent{state?.let{s->key(s){PlaylistEnter(s.motion){
            // Configurações 2.0 › "Deslizar entre Labs e Sua Onda": a swipe to the right goes back to Sua Onda.
            val swipe=s.page=="labs"&&OndaSettings.flag(activity,OndaSettings.SWIPE_LABS)
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.then(if(swipe)androidx.compose.ui.Modifier.pointerInput(Unit){
                var total=0f
                detectHorizontalDragGestures(onDragStart={total=0f},onDragEnd={if(total>120.dp.toPx()){close();web.evaluateJavascript("document.getElementById('nav-sua-onda')?.click()",null)}}){_,d->total+=d}
            } else androidx.compose.ui.Modifier)){OndaLabsScreen(s,actions)}
        }}}}
    }
    /** {experiment, colors, motion}. "audio-lab-pro" opens the Pro directly. */
    fun open(raw:String){if(raw.length>65536)return;activity.runOnUiThread{runCatching{
        val v=JSONObject(raw)
        val colors=PlaylistColors(v.optJSONArray("colors")?.let{a->(0 until a.length()).map{playlistColor(a.optString(it))}}.orEmpty())
        val s=state?:LabsUiState(colors,OndaFlavor.NAME=="labs",v.optBoolean("motion",true))
        s.motion=v.optBoolean("motion",true)
        s.page=if(v.optString("experiment")=="audio-lab-pro")"pro" else "labs"
        refresh(s);state=s
        compose.visibility=View.VISIBLE;compose.bringToFront()
    }.onFailure{Toast.makeText(activity,"Não foi possível abrir o Onda Labs.",Toast.LENGTH_SHORT).show()}}}
    private fun refresh(s:LabsUiState){
        s.snapshot=runCatching{JSONObject(PlaybackService.audioLabSnapshot(activity))}.getOrDefault(JSONObject())
        s.fade=PlaybackService.fadeEnabled(activity);s.fadeMs=PlaybackService.fadeMs(activity).toInt()
        s.speed=PlaybackService.speed(activity).toDouble();s.pitch=AudioPreferences.pitchMode(activity)
        s.revision++
    }
    /** Service snapshot (same JSON the WebView receives in __ondaAudioLabState). */
    fun audioLab(json:String){val s=state?:return;runCatching{
        val value=JSONObject(json)
        value.optString("requestError").takeIf{it.isNotBlank()}?.let{actions.message(it)}
        val replaced=waitReload||value.optBoolean("pro")!=s.snapshot.optBoolean("pro")
        s.snapshot=value
        if(replaced){waitReload=false;s.revision++}
    }}
    fun back():Boolean{val s=state?:return false;if(s.page=="pro")s.page="labs" else close();return true}
    val showing get()=state!=null
    private fun close(){actions.spectrum(false);state=null;compose.visibility=View.GONE;web.evaluateJavascript("window.__ondaLabsClosed?.()",null)}
    fun resume(){state?.let{refresh(it)}}
    fun destroy(){compose.disposeComposition()}
}
