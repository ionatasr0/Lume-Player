package com.interbus.ondaplayer

import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import org.json.JSONObject
import kotlin.math.roundToInt

/** One stable native view above the web navigation shell; geometry only crosses the bridge. */
class NativeMiniHost(private val activity:MainActivity,root:FrameLayout,private val web:WebView){
    private var theme by mutableStateOf("dark")
    private var presentationActive by mutableStateOf(false)
    private var allowMotion by mutableStateOf(true)
    private var coverBounds=androidx.compose.ui.geometry.Rect.Zero
    private val preferences=activity.getSharedPreferences("onda_native_player_ui",0)
    private var collapsed by mutableStateOf(preferences.getBoolean("miniCollapsed",false))
    private val view=ComposeView(activity).apply{id=R.id.onda_miniplayer_native;visibility=View.GONE;setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)}
    init {root.addView(view,FrameLayout.LayoutParams(1,1));view.setContent{
        val playback=observeNativePlayer(activity,presentationActive&&!SmoothPlayerHandoff.expanded&&!collapsed)
        val visual=rememberPlayerVisual(activity,playback,256)
        val art=visual.frame.art
        val previous=playback.previousTrack()
        val previousArt=rememberPreparedTrackArt(activity,previous,256)
        val nextArt=rememberPreparedTrackArt(activity,playback.next,256)
        val motion=smoothMotion(allowMotion)&&presentationActive&&!SmoothPlayerHandoff.expanded

        val palette=OndaPalette.forTheme(theme)
        if(collapsed)Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterEnd){Box(Modifier.width(32.dp).fillMaxHeight().clip(RoundedCornerShape(topStart=32.dp,bottomStart=32.dp)).background(Color(palette.surface3)).clickable(onClickLabel="Restaurar miniplayer"){collapse(false)},contentAlignment=Alignment.Center){PlayerText("‹",Color(palette.text),24,true)}}
        else NativeMiniplayer(playback.state,art,Color(palette.text),Color(palette.surface3),Color(palette.brand),{action->NativePlayerSession.get(activity).command(action)},{
            prepareHandoff()
            activity.openNativeMusicSurface(false)
        },{activity.openNativeMusicSurface(true)},{collapse(true)},neighborFrame(previous,previousArt.art?.image,previousArt.ready),neighborFrame(playback.next,nextArt.art?.image,nextArt.ready),playback.direction,motion,{coverBounds=it},visual.frame)
    }}
    fun prepareHandoff(){
        val playback=NativePlayerSession.get(activity).state.value
        if(view.visibility!=View.VISIBLE||collapsed||coverBounds.width<=0){SmoothPlayerHandoff.source=null;return}
        val location=IntArray(2);view.getLocationOnScreen(location)
        SmoothPlayerHandoff.source=SmoothPlayerHandoff.Source(androidx.compose.ui.geometry.Rect(location[0].toFloat(),location[1].toFloat(),(location[0]+view.width).toFloat(),(location[1]+view.height).toFloat()),coverBounds,SmoothFrame(playback.state,NativePlayerArt.peek(playback.track)?.image),Color(OndaPalette.forTheme(theme).surface3))
    }
    private fun collapse(value:Boolean){collapsed=value;preferences.edit().putBoolean("miniCollapsed",value).apply();web.evaluateJavascript("window.__ondaNativeMiniCollapsed?.($value)",null)}
    fun update(raw:String){if(raw.length>20000)return;activity.runOnUiThread{runCatching{
        val value=JSONObject(raw);if(!preferences.contains("miniCollapsed"))collapse(value.optBoolean("initialCollapsed"));theme=OndaTheme.clean(value.optString("theme"));allowMotion=value.optJSONObject("options")?.optBoolean("motion",true)?:true;var active=value.optBoolean("active")
        if(active){val rect=value.getJSONObject("rect");val scale=value.getDouble("scale");require(scale.isFinite()&&scale in .5..8.0)
            val x=(rect.getDouble("x")*scale).roundToInt().coerceIn(0,web.width);val y=(rect.getDouble("y")*scale).roundToInt().coerceIn(0,web.height)
            val width=(rect.getDouble("width")*scale).roundToInt().coerceIn(0,web.width-x);val height=(rect.getDouble("height")*scale).roundToInt().coerceIn(0,web.height-y)
            active=width>0&&height>0
            if(active)applyNativeViewport(view,width,height,x,y)
        }
        presentationActive=active
        view.visibility=if(active)View.VISIBLE else View.GONE
    }.onFailure{presentationActive=false;view.visibility=View.GONE}}}
    fun destroy(){view.disposeComposition()}
}

@Composable internal fun NativeMiniplayer(state:ExpandedPlayerState,art:ImageBitmap?,text:Color,background:Color,brand:Color,
    action:(String)->Unit,open:()->Unit,queue:()->Unit,collapse:()->Unit,previous:SmoothFrame?=null,next:SmoothFrame?=null,direction:Int=0,motion:Boolean=true,coverBounds:(androidx.compose.ui.geometry.Rect)->Unit={},visualFrame:SmoothFrame=SmoothFrame(state,art)){
    val density=androidx.compose.ui.platform.LocalDensity.current.density
    val gestures=Modifier.pointerInput(Unit){var distance=0f;detectVerticalDragGestures(onVerticalDrag={p,y->p.consume();distance+=y},onDragEnd={if(distance>40*density)collapse() else if(distance< -40*density)open();distance=0f},onDragCancel={distance=0f})}
    val press=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}
    val pressed by press.collectIsPressedAsState()
    // The miniplayer answers the finger at once while the player surface is being prepared.
    val pressScale by androidx.compose.animation.core.animateFloatAsState(if(pressed&&motion).975f else 1f,androidx.compose.animation.core.tween(90),label="Mini press")
    CompositionLocalProvider(LocalPlayerMotion provides motion){
    Box(Modifier.fillMaxSize().graphicsLayer{alpha=if(SmoothPlayerHandoff.expanded)0f else 1f;scaleX=pressScale;scaleY=pressScale}.clip(RoundedCornerShape(24.dp)).background(background).border(1.dp,text.copy(alpha=.07f),RoundedCornerShape(24.dp)).clickable(interactionSource=press,indication=null,onClickLabel="Abrir player expandido",onClick=open)
.semantics{contentDescription="Miniplayer"}){
        Row(Modifier.fillMaxSize().padding(start=8.dp,end=4.dp,bottom=3.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            SmoothTrackDeck(visualFrame,previous,next,direction,Modifier.weight(1f).fillMaxHeight().then(gestures),motion,{action(if(it>0)"next" else "swipe-previous")}){frame->
            Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Box(Modifier.size(46.dp).onGloballyPositioned{if(frame.state.id==state.id)coverBounds(it.boundsInWindow())}.clip(RoundedCornerShape(12.dp)).background(text.copy(alpha=.04f))){if(frame.art!=null)Image(frame.art,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
            Column(Modifier.weight(1f)){PlayerMarquee(frame.state.title.ifBlank{"Onda Player"},text,15,true);PlayerText(frame.state.artist,text.copy(alpha=.6f),13)}
            }
            }
            PlayerIcon(if(state.playing)"pause" else "play",if(state.playing)"Pausar" else "Reproduzir",text,44,true){action(if(state.playing)"pause" else "play")}
            PlayerIcon("next","Próxima",text,onHold={action(if(it)"hold-next-start" else "hold-next-end")}){action("next")}
            PlayerIcon("queue","Abrir fila",text){queue()}
        }
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)){
            drawLine(text.copy(alpha=.12f),Offset.Zero,Offset(size.width,0f),size.height)
            val fraction=if(state.duration>0)(state.position/state.duration).coerceIn(0f,1f) else 0f
            drawLine(brand,Offset.Zero,Offset(size.width*fraction,0f),size.height)
        }
    }
}

}

