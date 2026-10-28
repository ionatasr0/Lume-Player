package com.interbus.ondaplayer

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.Lifecycle
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONArray

/** Presentation only. The existing foreground service remains the sole audio owner. */
class OndaPlayerActivity : ComponentActivity() {
    companion object {
        private val artwork = object:android.util.LruCache<String,Pair<ImageBitmap,Color>>(12*1024*1024) {
            override fun sizeOf(key:String,value:Pair<ImageBitmap,Color>)=value.first.width*value.first.height*4
        }
    }
    private fun command(action: String, extra: JSONObject = JSONObject()) {
        extra.put("action", action)
        startService(PlaybackIntents.command(this, action).putExtra("payload", extra.toString()))
    }
    private fun route(action: String, id: String) {
        setResult(RESULT_OK, Intent().putExtra("player_action", action).putExtra("track_id", id)); finish()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = OndaComposeExperiment.createHostView(this, R.id.onda_player_native)
        setContentView(view)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window,false)
        androidx.core.view.WindowCompat.getInsetsController(window,view).apply {
            isAppearanceLightStatusBars=OndaTheme.clean(intent.getStringExtra("theme"))=="light"
            isAppearanceLightNavigationBars=isAppearanceLightStatusBars
        }
        view.setContent { Player() }
    }
    @Composable private fun Player() {
        var snapshotRaw by remember { mutableStateOf(PlaybackService.snapshot) }
        var queueRaw by remember { mutableStateOf(PlaybackService.queueSnapshot) }
        // The service may not exist when reopening a paused, persisted session.
        // Read the bookmark once on I/O, rather than doing preferences I/O on each tick.
        val bookmark by produceState<NativeSessionStore.State?>(null) {
            value=withContext(Dispatchers.IO){NativeSessionStore.read(this@OndaPlayerActivity)}
        }
        val live=remember(snapshotRaw){runCatching{JSONObject(snapshotRaw)}.getOrDefault(JSONObject())}
        val queue=remember(queueRaw){runCatching{JSONArray(queueRaw)}.getOrDefault(JSONArray())}
        val identity=remember(live.optString("id"),queueRaw,bookmark){
            val saved=bookmark
            PlayerPresentation.read(live,queue,saved?.track,saved?.queue?:JSONArray(),
                saved?.position?:0,saved?.duration?:0)
        }
        val snapshot=remember(snapshotRaw,identity){
            if(live.optString("id").isBlank())identity.snapshot else JSONObject(live.toString()).also {
                if(it.optDouble("duration",0.0)<=0.0)it.put("duration",identity.snapshot.optDouble("duration",0.0))
            }
        }
        var menu by remember { mutableStateOf(false) }
        var lyrics by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        var lyricText by remember { mutableStateOf(PlayerLyricText()) }
        var timer by remember { mutableStateOf(false) }
        DisposableEffect(lyrics) {
            val callback=object:OnBackPressedCallback(lyrics){override fun handleOnBackPressed(){lyrics=false}}
            onBackPressedDispatcher.addCallback(this@OndaPlayerActivity,callback)
            onDispose{callback.remove()}
        }
        val theme = OndaTheme.clean(intent.getStringExtra("theme"))
        val light = theme == "light"
        val text = if(light) Color(0xff101820) else Color.White
        val base = Color(OndaTheme.background(theme))
        LaunchedEffect(Unit) {
            while(isActive) {
                if(!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)){delay(250);continue}
                snapshotRaw = PlaybackService.snapshot
                queueRaw = PlaybackService.queueSnapshot
                delay(500)
            }
        }
        val id = snapshot.optString("id")
        DisposableEffect(id) {
            lyricText=PlayerLyricText()
            val repository=NativeLyrics(this@OndaPlayerActivity){value->runOnUiThread {if(value.optString("id")==id)lyricText=PlayerLyricText.read(value)}}
            if(MainActivity.validId(id))repository.read("compose-lyrics",id)
            onDispose{repository.close()}
        }
        val all = remember(identity) { (0 until identity.queue.length()).mapNotNull { identity.queue.optJSONObject(it) } }
        val track = identity.track
        var art by remember { mutableStateOf<ImageBitmap?>(null) }
        var accent by remember { mutableStateOf(base) }
        LaunchedEffect(id,track.optString("lastModified"),track.optString("fileSize")) {
            if(MainActivity.validId(id)) {
                val result = withContext(Dispatchers.IO) {
                    val key="$id|${track.optString("lastModified")}|${track.optString("fileSize")}"
                    artwork.get(key)?.let{return@withContext it}
                    try { AudioArt.open(this@OndaPlayerActivity,id,"1024",track.optString("lastModified")).data?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.let { bitmap ->
                            val sample = android.graphics.Bitmap.createScaledBitmap(bitmap,32,32,true)
                            val pixels=IntArray(1024);sample.getPixels(pixels,0,32,0,0,32,32)
                            val color=Color(PlayerArtworkPalette.average(pixels));if(sample!==bitmap)sample.recycle()
                            (bitmap.asImageBitmap() to color).also{artwork.put(key,it)}
                        }
                    } } catch (_: Exception) { null }
                }
                art = result?.first
                accent = result?.second ?: base
            }
        }
        val backgroundStyle=intent.getStringExtra("background")?:"dynamic"
        val intensity=if(backgroundStyle=="off")0f else if(backgroundStyle=="reduced") .3f else if(light).35f else .75f
        val paletteTarget=remember(base,accent,intensity,light){
            var value=androidx.compose.ui.graphics.lerp(base,accent,intensity)
            if(!light)while(value.luminance()>.16f)value=androidx.compose.ui.graphics.lerp(Color.Black,value,.9f)
            value
        }
        val background by animateColorAsState(paletteTarget,tween(if(intent.getBooleanExtra("motion",true))380 else 0),label="art palette")
        val position = snapshot.optDouble("position",0.0).toFloat()
        val duration = snapshot.optDouble("duration",0.0).toFloat().coerceAtLeast(0f)
        val index = remember(all,id){all.indexOfFirst { it.optString("id") == id }}
        val next = when { snapshot.optString("repeat")=="one" -> track; index+1 < all.size -> all.getOrNull(index+1); snapshot.optString("repeat")=="all" -> all.firstOrNull(); else -> null }
        val nextArt by produceState<ImageBitmap?>(null,next?.optString("id"),next?.optString("lastModified")) {
            val nextId=next?.optString("id").orEmpty()
            value=withContext(Dispatchers.IO){
                if(!MainActivity.validId(nextId))null else try {
                    AudioArt.open(this@OndaPlayerActivity,nextId,"192",next?.optString("lastModified")).data?.use{BitmapFactory.decodeStream(it)?.asImageBitmap()}
                }catch(_:Exception){null}
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(background,base))).systemBarsPadding()) {
            ExpandedPlayerScreen(
                ExpandedPlayerState.read(snapshot,track,next),art,nextArt,background,base,text,
                intent.getStringExtra("origin")?:"Onda Player",intent.getBooleanExtra("motion",true),
                onAction={ action -> when(action) {
                    "lyrics"->lyrics=!lyrics
                    "lyrics-options","share-lyrics"->android.widget.Toast.makeText(this@OndaPlayerActivity,"Ferramenta de letras em preparação nesta etapa",android.widget.Toast.LENGTH_SHORT).show()
                    "more"->menu=true
                    "eq","queue"->route(action,id)
                    "favorite"->command("favorite_toggle")
                    "shuffle"->command("shuffle_toggle")
                    "repeat"->command("queue",JSONObject().put("repeat",when(snapshot.optString("repeat")){"off"->"all";"all"->"one";else->"off"}))
                    else->command(action)
                } },onSeek={command("seek",JSONObject().put("position",it))},onClose={finish()},lyrics=if(lyrics)lyricText else null)
            if(timer) Dialog(onDismissRequest={timer=false}) {
                Column(Modifier.fillMaxWidth().background(base,RoundedCornerShape(24.dp)).padding(20.dp)) {
                    Label("Timer de sono",text,20,true)
                    listOf(0,15,30,45,60).forEach {minutes->Box(Modifier.fillMaxWidth().clickable{command("sleep",JSONObject().put("mode",if(minutes==0)"off" else "time").put("minutes",minutes));timer=false}.padding(15.dp)){Label(if(minutes==0)"Desligado" else "$minutes minutos",text,17)}}
                    Box(Modifier.fillMaxWidth().clickable{command("sleep",JSONObject().put("mode","track"));timer=false}.padding(15.dp)){Label("Ao terminar a faixa",text,17)}
                }
            }
            if(menu) Dialog(onDismissRequest={menu=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter) {
                    val scope=rememberCoroutineScope()
                    val density=LocalDensity.current.density
                    var sheetOffset by remember { mutableStateOf(600f) }
                    val sheetY by animateFloatAsState(sheetOffset,tween(180),label="options sheet")
                    LaunchedEffect(Unit){sheetOffset=0f}
                    val dismiss:()->Unit={scope.launch{sheetOffset=900f;delay(180);menu=false};Unit}
                    Column(Modifier.offset{IntOffset(0,(sheetY*density).toInt())}.fillMaxWidth().verticalScroll(rememberScrollState()).clip(RoundedCornerShape(topStart=28.dp,topEnd=28.dp)).background(if(light)Color.White else Color(0xff161618)).pointerInput(Unit){detectVerticalDragGestures(onVerticalDrag={_,dy->sheetOffset=(sheetOffset+dy/density).coerceAtLeast(0f)},onDragEnd={if(sheetOffset>90)dismiss() else sheetOffset=0f})}.padding(20.dp)) {
                        Row(Modifier.fillMaxWidth().padding(bottom=14.dp),verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(background)){if(art!=null)Image(art!!,"Capa atual",Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)}
                            Spacer(Modifier.width(12.dp));Column{Label(track.optString("title"),text,20,true);Label(track.optString("artist"),text.copy(alpha=.7f),15)}
                        }
                        listOf("eq" to "Equalizador","sleep" to "Timer de sono","playlist" to "Adicionar à playlist","folder" to "Abrir pasta de origem","artist" to "Ver artista","info" to "Detalhes do arquivo","legacy" to "Mais ferramentas").forEach { (action,title) ->
                            Box(Modifier.fillMaxWidth().clickable {menu=false;if(action=="lyrics")lyrics=true else if(action=="sleep")timer=true else route(action,id)}.padding(vertical=15.dp)){Label(title,text,16)}
                        }
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(text.copy(alpha=.08f)).clickable{dismiss()}.padding(18.dp),contentAlignment=Alignment.Center){Label("Fechar",text,16,true)}
                    }
                }
            }
        }
    }
    @Composable private fun Lyrics(id:String,position:Float,text:Color,background:Color,close:()->Unit) {
        var content by remember(id) { mutableStateOf<String?>(null) }
        DisposableEffect(id) {
            val repository = NativeLyrics(this@OndaPlayerActivity) { value -> runOnUiThread {
                if(value.optString("id")==id)content = value.optJSONObject("user")?.optString("text").orEmpty().ifBlank{value.optString("sidecar")}.ifBlank{value.optString("synced")}.ifBlank{value.optString("plain")}
            } }
            repository.read("native-player",id)
            onDispose { repository.close() }
        }
        val lines=remember(content){PlayerLyrics.parse(content.orEmpty())}
        val active=PlayerLyrics.active(lines,(position*1000).toLong())
        var follow by remember(id) { mutableStateOf(true) }
        val list=rememberLazyListState()
        val dragging by list.interactionSource.collectIsDraggedAsState()
        LaunchedEffect(dragging){if(dragging)follow=false}
        LaunchedEffect(active,follow){if(follow&&active>=0)list.animateScrollToItem(active)}
        Box(Modifier.fillMaxSize().background(background)) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Button("⌄","Voltar",text){close()};Button("◎","Acompanhar",text,follow){follow=true}}
                if(content==null) Label("Carregando letras…",text,18)
                else if(lines.isEmpty()) Label("Nenhuma letra disponível para esta música.",text,18)
                else LazyColumn(state=list,modifier=Modifier.fillMaxSize()) {
                    itemsIndexed(lines){i,line-> Box(Modifier.padding(vertical=12.dp)){Label(line.text,if(i==active)text else text.copy(alpha=.6f),23,i==active)} }
                }
            }
        }
    }
    @Composable private fun Label(value:String,color:Color,size:Int,bold:Boolean=false){BasicText(value,style=TextStyle(color=color,fontSize=size.sp,fontWeight=if(bold)FontWeight.Bold else FontWeight.Normal))}
    @Composable private fun Button(value:String,description:String,color:Color,selected:Boolean=false,size:Int=44,onClick:()->Unit){
        Box(Modifier.size(size.dp).clip(RoundedCornerShape(100.dp)).background(if(size>60)color else if(selected)color.copy(alpha=.2f) else Color.Transparent).clickable(onClickLabel=description,onClick=onClick),contentAlignment=Alignment.Center){
            if(value=="EQ"||value=="◎")Label(value,color,if(size>60)32 else 16,true)
            else Canvas(Modifier.size(if(size>60)30.dp else 22.dp)) {
                val color=if(size>60)Color(0xff102330) else color
                val w=this.size.width;val h=this.size.height;val stroke=2.dp.toPx()
                fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(color,Offset(x*w,y*h),Offset(a*w,b*h),stroke,StrokeCap.Round)
                fun triangle(left:Float,right:Float){drawPath(Path().apply{moveTo(left*w,.15f*h);lineTo(right*w,.5f*h);lineTo(left*w,.85f*h);close()},color)}
                when(value){
                    "▶"->triangle(.2f,.85f)
                    "Ⅱ"->{line(.35f,.2f,.35f,.8f);line(.65f,.2f,.65f,.8f)}
                    "⌄"->{line(.2f,.35f,.5f,.65f);line(.5f,.65f,.8f,.35f)}
                    "•••"->{listOf(.15f,.5f,.85f).forEach{drawCircle(color,stroke,Offset(it*w,.5f*h))}}
                    "|▶"->{triangle(.1f,.75f);line(.85f,.15f,.85f,.85f)}
                    "◀|"->{drawPath(Path().apply{moveTo(.8f*w,.15f*h);lineTo(.2f*w,.5f*h);lineTo(.8f*w,.85f*h);close()},color);line(.1f,.15f,.1f,.85f)}
                    "♡","♥"->{val path=Path().apply{moveTo(.5f*w,.9f*h);cubicTo(-.4f*w,.25f*h,.25f*w,-.1f*h,.5f*w,.25f*h);cubicTo(.75f*w,-.1f*h,1.4f*w,.25f*h,.5f*w,.9f*h)};if(value=="♥")drawPath(path,color)else drawPath(path,color,style=Stroke(stroke))}
                    "⤨"->{line(.1f,.2f,.85f,.8f);line(.1f,.8f,.85f,.2f);line(.65f,.2f,.85f,.2f);line(.85f,.2f,.85f,.4f);line(.65f,.8f,.85f,.8f);line(.85f,.8f,.85f,.6f)}
                    else->{line(.15f,.3f,.85f,.3f);line(.85f,.3f,.7f,.15f);line(.15f,.7f,.85f,.7f);line(.15f,.7f,.3f,.85f);line(.85f,.3f,.85f,.55f);line(.15f,.7f,.15f,.45f)}
                }
            }
        }
    }
    private fun clock(seconds:Float):String {val s=seconds.toInt().coerceAtLeast(0);return "%d:%02d".format(s/60,s%60)}
}
