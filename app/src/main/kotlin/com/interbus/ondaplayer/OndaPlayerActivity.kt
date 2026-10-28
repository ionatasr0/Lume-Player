package com.interbus.ondaplayer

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
                    NativePlayerSession.get(this).command("metadata",JSONObject().put("track",track))
                }
            }
        }
    }
    internal fun editPlayerFile(track:JSONObject,theme:String){fileEditor.launch(Intent(this,OndaMusicFileActivity::class.java).putExtra(OndaMusicFileActivity.EXTRA_TRACK,track.toString()).putExtra(OndaMusicFileActivity.EXTRA_THEME,theme))}
    internal fun navigateFromPlayer(payload:JSONObject){setResult(RESULT_OK,Intent().putExtra("player_navigation",payload.toString()).putExtra("file_result",fileResult));finish()}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        fileResult=savedInstanceState?.getString("file_result");pendingLyricsTrack=savedInstanceState?.getString("lyrics_target")
        intent.getStringExtra("track")?.let{runCatching{NativePlayerSession.get(this).select(JSONObject(it))}}
        tools=NativePlayerTools(this)
        val view=OndaComposeExperiment.createHostView(this,R.id.onda_player_native)
        setContentView(view)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false)
        val theme=OndaTheme.clean(intent.getStringExtra("theme"))
        androidx.core.view.WindowCompat.getInsetsController(window,view).apply{isAppearanceLightStatusBars=theme=="light";isAppearanceLightNavigationBars=theme=="light"}
        view.setContent{Player(theme)}
    }
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putString("file_result",fileResult);out.putString("lyrics_target",pendingLyricsTrack)}
    override fun onDestroy(){if(::tools.isInitialized)tools.close();super.onDestroy()}
    @Composable private fun Player(theme:String){
        val playback=observeNativePlayer(this)
        val hub=remember{NativePlayerSession.get(this)}
        LaunchedEffect(playback.snapshot.optString("error")){playback.snapshot.optString("error").takeIf{it.isNotBlank()}?.let{android.widget.Toast.makeText(this@OndaPlayerActivity,it,android.widget.Toast.LENGTH_LONG).show()}}
        val light=theme=="light";val text=if(light)Color(0xff101820) else Color.White;val base=Color(OndaTheme.background(theme))
        var lyricsOpen by rememberSaveable{mutableStateOf(false)}
        var queueOpen by rememberSaveable{mutableStateOf(intent.getBooleanExtra("queue",false))}
        SideEffect{tools.bind(playback)}
        DisposableEffect(lyricsOpen,queueOpen,tools.tool){
            val back=object:OnBackPressedCallback(lyricsOpen||queueOpen||tools.tool.isNotBlank()){override fun handleOnBackPressed(){if(tools.tool.isNotBlank())tools.tool="" else if(queueOpen)queueOpen=false else lyricsOpen=false}}
            onBackPressedDispatcher.addCallback(this@OndaPlayerActivity,back);onDispose{back.remove()}
        }
        val art by produceState<NativePlayerArt.Art?>(null,playback.state.id,playback.track.optString("lastModified"),playback.track.optString("fileSize")){value=NativePlayerArt.load(this@OndaPlayerActivity,playback.track)}
        val nextArt by produceState<NativePlayerArt.Art?>(null,playback.next?.optString("id"),playback.next?.optString("lastModified")){value=NativePlayerArt.load(this@OndaPlayerActivity,playback.next,192)}
        val style=intent.getStringExtra("background")?:"dynamic"
        val intensity=if(style=="off")0f else if(style=="reduced").3f else if(light).35f else .75f
        val target=remember(base,art?.accent,intensity){var color=lerp(base,art?.accent?:base,intensity);if(!light)while(color.luminance()>.16f)color=lerp(Color.Black,color,.9f);color}
        val motion=intent.getBooleanExtra("motion",true)
        val background by animateColorAsState(target,tween(if(motion)380 else 0),label="Cover palette")
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(background,base))).systemBarsPadding()){
            if(queueOpen)NativeQueueScreen(playback,text,base,intent.getStringExtra("origin")?:"Onda Player",{queueOpen=false},{action->when(action){
                "shuffle"->hub.command("shuffle_toggle")
                "repeat"->hub.command("queue",JSONObject().put("repeat",when(playback.state.repeat){"off"->"all";"all"->"one";else->"off"}))
                else->hub.command(action)
            }},{hub.command("seek",JSONObject().put("position",it))},{track->hub.select(track);hub.command("play")},{queue->hub.command("queue",JSONObject().put("queue",org.json.JSONArray(queue)).put("repeat",playback.state.repeat).put("shuffle",playback.state.shuffle).put("order",org.json.JSONArray(queue.map{it.optString("id")})).put("temporary",playback.snapshot.optBoolean("temporary")))})
            else ExpandedPlayerScreen(playback.state,art?.image,nextArt?.image,background,base,text,intent.getStringExtra("origin")?:"Onda Player",motion,
                onAction={action->when(action){
                    "lyrics"->lyricsOpen=!lyricsOpen
                    "more"->tools.open("more")
                    "lyrics-options","share-lyrics"->tools.open(action)
                    "queue"->queueOpen=true
                    "favorite"->hub.command("favorite",JSONObject().put("id",playback.state.id).put("favorite",!playback.state.favorite))
                    "shuffle"->hub.command("shuffle_toggle")
                    "repeat"->hub.command("queue",JSONObject().put("repeat",when(playback.state.repeat){"off"->"all";"all"->"one";else->"off"}))
                    else->hub.command(action)
                }},onSeek={hub.command("seek",JSONObject().put("position",it))},onClose={finish()},lyrics=if(lyricsOpen)tools.lyrics else null)
            tools.Surface(playback,art?.image,text,base,theme){lyricsOpen=!lyricsOpen}
        }
    }
}
