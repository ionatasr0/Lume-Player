package com.interbus.ondaplayer

import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.*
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import org.json.JSONObject
import kotlin.math.roundToInt

/** One stable native view above the web navigation shell; geometry only crosses the bridge. */
class NativeMiniHost(private val activity:MainActivity,root:FrameLayout,private val web:WebView){
    private var theme by mutableStateOf("dark")
    private val preferences=activity.getSharedPreferences("onda_native_player_ui",0)
    private var collapsed by mutableStateOf(preferences.getBoolean("miniCollapsed",false))
    private val view=ComposeView(activity).apply{id=R.id.onda_miniplayer_native;visibility=View.GONE;setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)}
    init {root.addView(view,FrameLayout.LayoutParams(1,1));view.setContent{
        val playback=observeNativePlayer(activity)
        val art by produceState<NativePlayerArt.Art?>(null,playback.state.id,playback.track.optString("lastModified")){value=NativePlayerArt.load(activity,playback.track,256)}
        val palette=OndaPalette.forTheme(theme)
        if(collapsed)Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterEnd){Box(Modifier.width(32.dp).fillMaxHeight().clip(RoundedCornerShape(topStart=32.dp,bottomStart=32.dp)).background(Color(palette.surface3)).clickable(onClickLabel="Restaurar miniplayer"){collapse(false)},contentAlignment=Alignment.Center){PlayerText("‹",Color(palette.text),24,true)}}
        else NativeMiniplayer(playback.state,art?.image,Color(palette.text),Color(palette.surface3),Color(palette.brand),{action->NativePlayerSession.get(activity).command(action)},{activity.openNativeMusicSurface(false)},{activity.openNativeMusicSurface(true)},{collapse(true)})
    }}
    private fun collapse(value:Boolean){collapsed=value;preferences.edit().putBoolean("miniCollapsed",value).apply();web.evaluateJavascript("window.__ondaNativeMiniCollapsed?.($value)",null)}
    fun update(raw:String){if(raw.length>20000)return;activity.runOnUiThread{runCatching{
        val value=JSONObject(raw);if(!preferences.contains("miniCollapsed"))collapse(value.optBoolean("initialCollapsed"));theme=OndaTheme.clean(value.optString("theme"));var active=value.optBoolean("active")
        if(active){val rect=value.getJSONObject("rect");val scale=value.getDouble("scale");require(scale.isFinite()&&scale in .5..8.0)
            val x=(rect.getDouble("x")*scale).roundToInt().coerceIn(0,web.width);val y=(rect.getDouble("y")*scale).roundToInt().coerceIn(0,web.height)
            val width=(rect.getDouble("width")*scale).roundToInt().coerceIn(0,web.width-x);val height=(rect.getDouble("height")*scale).roundToInt().coerceIn(0,web.height-y)
            active=width>0&&height>0
            if(active)view.layoutParams=FrameLayout.LayoutParams(width,height).apply{leftMargin=x;topMargin=y}
        }
        view.visibility=if(active)View.VISIBLE else View.GONE
    }.onFailure{view.visibility=View.GONE}}}
    fun destroy(){view.disposeComposition()}
}

@Composable internal fun NativeMiniplayer(state:ExpandedPlayerState,art:ImageBitmap?,text:Color,background:Color,brand:Color,
    action:(String)->Unit,open:()->Unit,queue:()->Unit,collapse:()->Unit){
    val density=androidx.compose.ui.platform.LocalDensity.current.density
    val gestures=Modifier.pointerInput(Unit){var distance=0f;detectVerticalDragGestures(onVerticalDrag={p,y->p.consume();distance+=y},onDragEnd={if(distance>40*density)collapse();distance=0f},onDragCancel={distance=0f})}.pointerInput(Unit){var distance=0f;detectHorizontalDragGestures(onHorizontalDrag={p,x->p.consume();distance+=x},onDragEnd={if(distance< -64*density)action("next")else if(distance>64*density)action("swipe-previous");distance=0f},onDragCancel={distance=0f})}
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(background).border(1.dp,text.copy(alpha=.07f),RoundedCornerShape(24.dp)).clickable(onClickLabel="Abrir player expandido",onClick=open)
.semantics{contentDescription="Miniplayer"}){
        Row(Modifier.fillMaxSize().padding(start=8.dp,end=4.dp,bottom=3.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.weight(1f).then(gestures),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(text.copy(alpha=.04f))){if(art!=null)Image(art,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
            Column(Modifier.weight(1f)){PlayerText(state.title.ifBlank{"Onda Player"},text,15,true);PlayerText(state.artist,text.copy(alpha=.6f),13)}
            }
            PlayerIcon(if(state.playing)"pause" else "play",if(state.playing)"Pausar" else "Reproduzir",text,44,true){action(if(state.playing)"pause" else "play")}
            PlayerIcon("next","Próxima",text){action("next")}
            PlayerIcon("queue","Abrir fila",text){queue()}
        }
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)){
            drawLine(text.copy(alpha=.12f),Offset.Zero,Offset(size.width,0f),size.height)
            val fraction=if(state.duration>0)(state.position/state.duration).coerceIn(0f,1f) else 0f
            drawLine(brand,Offset.Zero,Offset(size.width*fraction,0f),size.height)
        }
    }
}
