package com.interbus.ondaplayer

import android.os.SystemClock
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import kotlinx.coroutines.*
import org.json.JSONObject

/** Owns the complete native page and its interactions. The WebView receives only modal/card compatibility signals. */
class ComposeSuaOndaHost internal constructor(private val activity:ComponentActivity,root:FrameLayout,private val web:WebView) {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val repository=SuaOndaRepository(activity.applicationContext)
    private val state=SuaOndaState()
    private var theme by mutableStateOf(NativeSessionStore.theme(activity))
    private var motion by mutableStateOf(true)
    private var opened by mutableStateOf(false)
    private var present by mutableStateOf(false)
    private var load:Job?=null
    private var summary:Job?=null
    private var periodic:Job?=null
    private var generation=0L
    private var destroyed=false
    private var foreground=true
    private var lastLoaded=0L
    private var playing=false
    private val compose=ComposeView(activity).apply {
        id=R.id.onda_compose_sua_onda
        visibility=View.GONE
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }
    init {
        root.addView(compose,FrameLayout.LayoutParams(-1,-1))
        compose.setContent {
            if(present){
                val enabled=smoothMotion(motion)
                val reveal=remember{Animatable(0f)}
                LaunchedEffect(opened,enabled){
                    reveal.animateTo(if(opened)1f else 0f,tween(if(enabled)220 else 0,easing=FastOutSlowInEasing))
                    if(!opened){present=false;compose.visibility=View.GONE}
                }
                Box(Modifier.fillMaxSize().graphicsLayer{alpha=reveal.value;translationY=(1f-reveal.value)*18*density}){SuaOndaScreen(state,theme,::action)}
            }
        }
    }
    val showing get()=opened
    fun open(raw:String){if(raw.length>32768)return;activity.runOnUiThread {
        if(destroyed)return@runOnUiThread
        val v=runCatching{JSONObject(raw)}.getOrDefault(JSONObject())
        theme=OndaTheme.clean(v.optString("theme",NativeSessionStore.theme(activity)))
        motion=v.optBoolean("motion",activity.getSharedPreferences("onda-launch",0).getBoolean("animations",true))
        if(opened)return@runOnUiThread
        opened=true;present=true;compose.visibility=View.VISIBLE;compose.bringToFront()
        visibility(true)
        reload();startUpdates()
    }}
    fun summary(){activity.runOnUiThread {
        if(destroyed||!foreground)return@runOnUiThread
        summary?.cancel()
        summary=scope.launch{try {
            val value=withContext(Dispatchers.IO){ListeningStats.get(activity).snapshot("month").toString()}
            if(!destroyed)web.evaluateJavascript("window.__ondaSuaOndaSummary?.(${JSONObject.quote(value)})",null)
        }catch(e:CancellationException){throw e}catch(_:Exception){/* Keep the last successful Home summary. */}}
    }}
    private fun reload(){
        if(!opened||state.clearing||destroyed||!foreground)return
        val token=++generation;val period=state.period
        load?.cancel();state.loading=true;state.error=""
        load=scope.launch{try {
            val data=withContext(Dispatchers.IO){repository.read(period)}
            if(opened&&token==generation){state.data=data;state.loading=false;lastLoaded=SystemClock.elapsedRealtime()}
        }catch(e:CancellationException){throw e}catch(e:Exception){if(token==generation){state.loading=false;state.error=e.message?:"Não foi possível carregar suas estatísticas."}}}
    }
    private fun startUpdates(){
        periodic?.cancel()
        // Same one-minute freshness as the old page, with no timer or database reads while hidden/backgrounded.
        if(opened&&foreground)periodic=scope.launch{while(isActive){delay(60_000);if(opened&&foreground&&!state.confirm&&!state.clearing)reload()}}
    }
    fun pause(){foreground=false;periodic?.cancel();load?.cancel();summary?.cancel();generation++}
    fun resume(){foreground=true;if(opened){if(state.data==null||state.loading||SystemClock.elapsedRealtime()-lastLoaded>1000)reload();startUpdates()}}
    fun back():Boolean {
        if(!present)return false
        if(state.clearing)return true
        if(state.confirm)state.confirm=false else close()
        return true
    }
    private fun close(){
        if(state.clearing)return
        generation++;load?.cancel();periodic?.cancel();state.confirm=false;opened=false;playing=false
        visibility(false)
    }
    private fun visibility(value:Boolean){web.evaluateJavascript("window.__ondaSuaOndaVisibility?.($value)",null)}
    private fun action(value:String){
        if(!opened||state.clearing)return
        when {
            value=="close"->close()
            value=="retry"->reload()
            value=="confirm"->state.confirm=true
            value=="keep"->state.confirm=false
            value=="erase"->erase()
            value.startsWith("period:")->{state.period=SuaOndaFormat.period(value.substringAfter(':'));reload()}
            value.startsWith("play:")->play(value.substringAfter(':'))
        }
    }
    private fun play(id:String){
        val data=state.data?:return
        if(playing||id !in data.playable)return
        val ids=data.report.tracks.map{it.id}.filter{it in data.playable}
        val start=ids.indexOf(id);if(start<0)return
        val token=generation;playing=true
        scope.launch{
            try {
                val queue=withContext(Dispatchers.IO){ids.drop(start).filter{MainActivity.hasPlayableTrack(activity,it)}.mapNotNull{data.catalog[it]}}
                if(token!=generation||!opened)return@launch
                if(queue.firstOrNull()?.optString("id")!=id){Toast.makeText(activity,"Esta faixa não está disponível no aparelho.",Toast.LENGTH_SHORT).show();reload();return@launch}
                close();NativePlayerSession.get(activity).playPlaylist(queue)
            }finally{playing=false}
        }
    }
    private fun erase(){
        if(!state.confirm)return
        state.clearing=true;generation++;load?.cancel()
        scope.launch{try {
            withContext(Dispatchers.IO){repository.clear()}
            web.evaluateJavascript("window.__ondaClearListening?.()",null)
            state.data=null;state.confirm=false;state.clearing=false
            Toast.makeText(activity,"Histórico e estatísticas apagados deste aparelho.",Toast.LENGTH_LONG).show()
            if(opened)reload();summary()
        }catch(e:CancellationException){throw e}catch(e:Exception){state.clearing=false;state.error=e.message?:"Não foi possível apagar o histórico.";Toast.makeText(activity,state.error,Toast.LENGTH_LONG).show()}}
    }
    fun destroy(){destroyed=true;generation++;scope.cancel();compose.disposeComposition()}
}
