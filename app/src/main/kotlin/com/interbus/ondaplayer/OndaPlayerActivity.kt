package com.interbus.ondaplayer

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import kotlinx.coroutines.*
import org.json.JSONObject

/** The music surface and its tools. PlaybackService remains the only audio/session owner. */
class OndaPlayerActivity:ComponentActivity() {
    private lateinit var tools:NativePlayerTools
    private var fileResult:String?=null
    private var editorWasPlaying=false
    internal var pendingLyricsTrack:String?=null
    private val fileEditor=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){answer->
        if(answer.resultCode==RESULT_OK){
            fileResult=answer.data?.getStringExtra(OndaMusicFileActivity.EXTRA_RESULT)
            fileResult?.let{raw->
                setResult(RESULT_OK,Intent().putExtra("file_result",raw))
                val patch=runCatching{JSONObject(raw)}.getOrNull()
                if(patch!=null){
                    Thread({PlayerLibraryStore.get(this).command("track-patch",patch.toString())},"onda-player-metadata").start()
                    val track=JSONObject(NativePlayerSession.get(this).state.value.track.toString());patch.optJSONObject("track")?.let{fields->for(k in fields.keys())track.put(k,fields.opt(k))}
                    val hub=NativePlayerSession.get(this)
                    hub.command("metadata",JSONObject().put("track",track))
                    if(patch.optBoolean("deleted")){
                        val old=hub.state.value;val remaining=old.queue.filterNot{it.optString("id")==patch.optString("id")}
                        hub.removed(patch.optString("id"));hub.command("queue",JSONObject().put("queue",org.json.JSONArray(remaining)).put("repeat",old.state.repeat).put("shuffle",old.state.shuffle).put("temporary",old.snapshot.optBoolean("temporary")))
                        if(remaining.isEmpty())hub.command("stop")else{hub.select(remaining.first());if(editorWasPlaying)hub.command("play")}
                    }
                }
            }
        }
    }
    internal fun editPlayerFile(track:JSONObject,theme:String){editorWasPlaying=NativePlayerSession.get(this).state.value.state.playing;fileEditor.launch(Intent(this,OndaMusicFileActivity::class.java).putExtra(OndaMusicFileActivity.EXTRA_TRACK,track.toString()).putExtra(OndaMusicFileActivity.EXTRA_THEME,theme))}
    internal fun navigateFromPlayer(payload:JSONObject){setResult(RESULT_OK,Intent().putExtra("player_navigation",payload.toString()).putExtra("file_result",fileResult));finish()}
    private val handoffOwner=Any()
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC)
        editorWasPlaying=savedInstanceState?.getBoolean("editor_playing")?:false
        fileResult=savedInstanceState?.getString("file_result");pendingLyricsTrack=savedInstanceState?.getString("lyrics_target")
        intent.getStringExtra("track")?.let{runCatching{NativePlayerSession.get(this).select(JSONObject(it))}}
        tools=NativePlayerTools(this)
        val view=OndaComposeExperiment.createHostView(this,R.id.onda_player_native)
        setContentView(view)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false)
        // Barras do sistema transparentes: a superfície do player (fundo da música) passa por baixo delas.
        // Antes elas ficavam opacas (padrão do tema) e pretas por cima do fundo adaptativo.
        window.statusBarColor=android.graphics.Color.TRANSPARENT;window.navigationBarColor=android.graphics.Color.TRANSPARENT
        if(android.os.Build.VERSION.SDK_INT>=29){window.isStatusBarContrastEnforced=false;window.isNavigationBarContrastEnforced=false}
        val theme=OndaTheme.clean(intent.getStringExtra("theme"))
        androidx.core.view.WindowCompat.getInsetsController(window,view).apply{isAppearanceLightStatusBars=theme=="light";isAppearanceLightNavigationBars=theme=="light"}
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        @Suppress("DEPRECATION") overridePendingTransition(0,0)
        SmoothPlayerHandoff.expanded=true;SmoothPlayerHandoff.showPlayer(handoffOwner);live++
        view.setContent{Player(theme)}
    }
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putString("file_result",fileResult);out.putString("lyrics_target",pendingLyricsTrack);out.putBoolean("editor_playing",editorWasPlaying)}
    // A player reopened quickly must not be hidden by the previous instance being destroyed late.
    override fun onDestroy(){if(::tools.isInitialized)tools.close();live--;if(!isChangingConfigurations&&live<=0){SmoothPlayerHandoff.expanded=false;SmoothPlayerHandoff.hidePlayer(handoffOwner);SmoothPlayerHandoff.source=null};super.onDestroy()}
    override fun finish(){if(SmoothPlayerHandoff.hidePlayer(handoffOwner))SmoothPlayerHandoff.expanded=false;super.finish();@Suppress("DEPRECATION") overridePendingTransition(0,0)}
    private companion object{var live=0}
    @Composable private fun Player(theme:String){
        val playback=observeNativePlayer(this)
        val hub=remember{NativePlayerSession.get(this)}
        LaunchedEffect(playback.snapshot.optString("error")){playback.snapshot.optString("error").takeIf{it.isNotBlank()}?.let{android.widget.Toast.makeText(this@OndaPlayerActivity,it,android.widget.Toast.LENGTH_LONG).show()}}
        val light=theme=="light";val palette=OndaPalette.forTheme(theme);val text=Color(palette.text);val base=Color(palette.background)
        var lyricsOpen by rememberSaveable{mutableStateOf(false)}
        var queueOpen by rememberSaveable{mutableStateOf(intent.getBooleanExtra("queue",false))}
        val queueTransition=remember{androidx.compose.animation.core.MutableTransitionState(false)}
        queueTransition.targetState=queueOpen
        val queueBlocking=queueTransition.currentState||queueTransition.targetState||!queueTransition.isIdle
        var playerShown by rememberSaveable{mutableStateOf(intent.getBooleanExtra("queue",false))}
        val queueOnly=rememberSaveable{intent.getBooleanExtra("queue",false)}
        LaunchedEffect(queueOpen){if(queueOnly&&!queueOpen)SmoothPlayerHandoff.expanded=false}
        LaunchedEffect(queueTransition.currentState,queueTransition.isIdle){if(queueOnly&&!queueTransition.currentState&&!queueTransition.targetState&&queueTransition.isIdle)finish()}
        SideEffect{tools.bind(playback)}
        DisposableEffect(lyricsOpen,queueBlocking,tools.tool){
            val back=object:OnBackPressedCallback(lyricsOpen||queueBlocking||tools.tool.isNotBlank()){override fun handleOnBackPressed(){if(tools.tool.isNotBlank())tools.tool="" else if(queueBlocking)queueOpen=false else lyricsOpen=false}}
            onBackPressedDispatcher.addCallback(this@OndaPlayerActivity,back);onDispose{back.remove()}
        }
        val visual=rememberPlayerVisual(this@OndaPlayerActivity,playback,1024)
        val art=visual.takeIf{it.frame.state.id==playback.state.id}?.frame?.art
        val previous=playback.previousTrack()
        val previousArt=rememberPreparedTrackArt(this@OndaPlayerActivity,previous,768)
        val nextArt=rememberPreparedTrackArt(this@OndaPlayerActivity,playback.next,768)
        // Novo Onda: the blurred "Dinâmico" background is gone; a saved Dinâmico shows as Reduzido.
        val style=(intent.getStringExtra("background")?:"reduced").let{if(it=="off")"off" else "reduced"}
        // Onda Agora: the same player, with the Onda green on play and a wave under the cover.
        val agora=remember{OndaSettings.choice(this@OndaPlayerActivity,OndaSettings.HOME_STYLE)=="agora"}
        // Fundo do player: Dinâmico = capa desfocada; Reduzido = a cor da capa quase sólida; Desligado = a cor do tema.
        val intensity=if(style=="off")0f else if(style=="reduced")(if(light).3f else .62f) else if(light).35f else .75f
        val backdrop=remember(art,style){if(style=="dynamic"&&art!=null)playerBackdrop(art) else null}
        val target=remember(base,visual.accent,intensity){var color=lerp(base,visual.accent?:base,intensity);if(!light)while(color.luminance()>.16f)color=lerp(Color.Black,color,.9f);color}
        var started by remember{mutableStateOf(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))}
        DisposableEffect(Unit){val observer=androidx.lifecycle.LifecycleEventObserver{_,_->started=lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)};lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer)}}
        val motion=smoothMotion(intent.getBooleanExtra("motion",true))
        val background by animateColorAsState(target,tween(if(motion)380 else 0),label="Cover palette")
        // Ícones das barras acompanham o fundo da música; só trocam quando o lado claro/escuro muda (sem piscar).
        val lightBars=PlayerSystemBars.lightIcons(background)
        LaunchedEffect(lightBars){PlayerSystemBars.apply(window,window.decorView,lightBars)}
        CompositionLocalProvider(LocalPlayerMotion provides (motion&&started)){
        // Sem recuo aqui: a superfície vai até as bordas; o conteúdo do player e a fila recuam das barras.
        Box(Modifier.fillMaxSize()){
            if(!queueOnly)ExpandedPlayerScreen(playback.state,art?:SmoothPlayerHandoff.source?.takeIf{it.frame.state.id==playback.state.id}?.frame?.art,nextArt.art?.image,background,base,text,intent.getStringExtra("origin")?:"Onda Player",motion,
                onAction={action->if(!queueBlocking)when(action){
                    "lyrics"->lyricsOpen=!lyricsOpen
                    "close-lyrics"->lyricsOpen=false
                    "more"->tools.open("more")
                    "lyrics-options","share-lyrics","info"->tools.open(action)
                    "queue"->queueOpen=true
                    "favorite"->hub.command("favorite",JSONObject().put("id",playback.state.id).put("favorite",!playback.state.favorite))
                    "shuffle"->hub.command("shuffle_toggle")
                    "repeat"->hub.command("queue",JSONObject().put("repeat",when(playback.state.repeat){"off"->"all";"all"->"one";else->"off"}))
                    else->hub.command(action)
                }},onSeek={if(!queueBlocking)hub.command("seek",JSONObject().put("position",it))},onClose={if(!queueBlocking)finish()},lyrics=if(lyricsOpen)tools.lyrics else null,coverStyle="cover" /* Novo Onda: no vinyl cover */,previous=neighborFrame(previous,previousArt.art?.image,previousArt.ready),next=neighborFrame(playback.next,nextArt.art?.image,nextArt.ready),direction=playback.direction,source=SmoothPlayerHandoff.source,alreadyExpanded=playerShown,visualFrame=visual.frame,foreground=started,active=!queueBlocking,lyricsSpeed=playback.snapshot.optDouble("speed",1.0).toFloat(),lyricsAdvancing=started&&!queueBlocking&&playback.snapshot.optBoolean("playing")&&!playback.snapshot.optBoolean("buffering"),backdrop=backdrop,flat=style!="dynamic",agora=agora)
            if(!queueOnly)SideEffect{playerShown=true}
            SmoothQueueLayer(queueTransition,motion,base){NativeQueueScreen(playback,text,base,intent.getStringExtra("origin")?:"Onda Player",{queueOpen=false},{action->when(action){
                "shuffle"->hub.command("shuffle_toggle")
                "repeat"->hub.command("queue",JSONObject().put("repeat",when(playback.state.repeat){"off"->"all";"all"->"one";else->"off"}))
                else->hub.command(action)
            }},{hub.command("seek",JSONObject().put("position",it))},{track->hub.playTrack(track)},{queue->hub.command("queue",JSONObject().put("queue",org.json.JSONArray(queue)).put("repeat",playback.state.repeat).put("shuffle",playback.state.shuffle).put("order",org.json.JSONArray(queue.map{it.optString("id")})).put("temporary",playback.snapshot.optBoolean("temporary")))})}
            tools.Surface(playback,art,text,base,theme){lyricsOpen=!lyricsOpen}
        }}
    }
}

/** A 12 px copy of the cover: stretched over the screen with bilinear filtering it reads as a strong blur, on any Android and at almost no cost. */
internal fun playerBackdrop(art:androidx.compose.ui.graphics.ImageBitmap):androidx.compose.ui.graphics.ImageBitmap?=runCatching{
    val source=art.asAndroidBitmap()
    val mid=android.graphics.Bitmap.createScaledBitmap(source,48,48,true)
    val tiny=android.graphics.Bitmap.createScaledBitmap(mid,12,12,true)
    if(mid!==source&&mid!==tiny)mid.recycle()
    tiny.asImageBitmap()
}.getOrNull()


/** Barras do sistema do player: cor vem da superfície (transparentes); aqui só o contraste dos ícones. */
internal object PlayerSystemBars {
    /** Ícones escuros sobre fundo claro. Limiar no meio da luminância relativa, como o Material usa. */
    @JvmStatic fun lightIcons(background:Color):Boolean=background.luminance()>.5f
    @JvmStatic fun apply(window:android.view.Window,view:android.view.View,light:Boolean){
        androidx.core.view.WindowCompat.getInsetsController(window,view).apply{isAppearanceLightStatusBars=light;isAppearanceLightNavigationBars=light}
    }
}
