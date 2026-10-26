package com.interbus.ondaplayer

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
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
        view.setContent { Player() }
    }
    @Composable private fun Player() {
        var snapshot by remember { mutableStateOf(JSONObject(PlaybackService.snapshot)) }
        var queue by remember { mutableStateOf(JSONArray(PlaybackService.queueSnapshot)) }
        var menu by remember { mutableStateOf(false) }
        var lyrics by remember { mutableStateOf(false) }
        val theme = OndaTheme.clean(intent.getStringExtra("theme"))
        val light = theme == "light"
        val text = if(light) Color(0xff101820) else Color.White
        val base = Color(OndaTheme.background(theme))
        LaunchedEffect(Unit) {
            while(isActive) {
                snapshot = JSONObject(PlaybackService.snapshot)
                val raw = PlaybackService.queueSnapshot
                if(raw != queue.toString()) queue = JSONArray(raw)
                delay(250)
            }
        }
        val id = snapshot.optString("id")
        val track = (0 until queue.length()).mapNotNull { queue.optJSONObject(it) }.find { it.optString("id") == id }
            ?: remember(id) { NativeSessionStore.read(this).track ?: JSONObject() }
        var art by remember(id) { mutableStateOf<ImageBitmap?>(null) }
        var accent by remember(id) { mutableStateOf(base) }
        LaunchedEffect(id) {
            if(MainActivity.validId(id)) {
                val result = withContext(Dispatchers.IO) {
                    AudioArt.open(this@OndaPlayerActivity,id,"1024",track.optString("lastModified")).data?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.let { bitmap ->
                            val sample = android.graphics.Bitmap.createScaledBitmap(bitmap,1,1,true)
                            val color = Color(sample.getPixel(0,0)); sample.recycle()
                            bitmap.asImageBitmap() to color
                        }
                    }
                }
                art = result?.first
                accent = result?.second ?: base
            }
        }
        val background by animateColorAsState(if(light) base else Color(android.graphics.Color.rgb(
            (accent.red*90).toInt(),(accent.green*90).toInt(),(accent.blue*90).toInt())),label="art palette")
        val position = snapshot.optDouble("position").toFloat()
        val duration = snapshot.optDouble("duration").toFloat().coerceAtLeast(0f)
        val all = (0 until queue.length()).mapNotNull { queue.optJSONObject(it) }
        val index = all.indexOfFirst { it.optString("id") == id }
        val next = when { snapshot.optString("repeat")=="one" -> track; index+1 < all.size -> all.getOrNull(index+1); snapshot.optString("repeat")=="all" -> all.firstOrNull(); else -> null }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(background,base))).systemBarsPadding()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.padding(top=10.dp,bottom=14.dp).size(36.dp,4.dp).background(text.copy(alpha=.3f),RoundedCornerShape(4.dp)))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Button("⌄","Minimizar",text){ finish() }
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                        Label("TOCANDO DE",text.copy(alpha=.7f),11)
                        Label(intent.getStringExtra("origin") ?: "Onda Player",text,16,true)
                    }
                    Button("EQ","Audio Lab",text){route("eq",id)}
                }
                Spacer(Modifier.height(30.dp))
                Box(Modifier.widthIn(max=420.dp).fillMaxWidth(.89f).aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(background),contentAlignment=Alignment.Center) {
                    if(art!=null) Image(art!!,"Capa de "+track.optString("title"),Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                    else Label("∿",text.copy(alpha=.6f),90)
                }
                Spacer(Modifier.height(30.dp))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).basicMarquee()) { Label(track.optString("title"),text,27,true) }
                    Button(if(snapshot.optBoolean("favorite")) "♥" else "♡","Favorito",text){command("favorite_toggle")}
                    Button("•••","Mais opções",text){menu=true}
                }
                Label(listOf(track.optString("artist"),track.optString("format"),track.optInt("sampleRate").takeIf{it>0}?.let{ "%.1f kHz".format(java.util.Locale.forLanguageTag("pt-BR"),it/1000.0) }.orEmpty()).filter{it.isNotBlank()}.joinToString(" · "),text.copy(alpha=.75f),16)
                Spacer(Modifier.height(24.dp))
                Box(Modifier.fillMaxWidth().height(30.dp).pointerInput(duration) { detectTapGestures { command("seek",JSONObject().put("position",(it.x/size.width*duration*1000).toLong())) } },contentAlignment=Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().height(4.dp).background(text.copy(alpha=.25f),RoundedCornerShape(4.dp)))
                    Box(Modifier.fillMaxWidth(if(duration>0)(position/duration).coerceIn(0f,1f) else 0f).height(4.dp).background(text,RoundedCornerShape(4.dp)))
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Label(clock(position),text,12);Label(clock(duration),text,12)}
                Row(Modifier.fillMaxWidth().padding(vertical=18.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Button("⤨","Aleatório",text, snapshot.optBoolean("shuffle")){command("shuffle_toggle")}
                    Button("◀|","Anterior",text){command("previous")}
                    Button(if(snapshot.optBoolean("playing")) "Ⅱ" else "▶","Reproduzir ou pausar",text,true,76){command(if(snapshot.optBoolean("playing"))"pause" else "play")}
                    Button("|▶","Próxima",text){command("next")}
                    Button(if(snapshot.optString("repeat")=="one") "↻1" else "↻","Repetir",text,snapshot.optString("repeat")!="off") { command("queue",JSONObject().put("repeat",when(snapshot.optString("repeat")){"off"->"all";"all"->"one";else->"off"})) }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(text.copy(alpha=.07f)).clickable {route("queue",id)}.padding(16.dp)) {
                    Label("A SEGUIR",text.copy(alpha=.7f),11,true)
                    Label(next?.optString("title") ?: "Fim da fila",text,17,true)
                    Label(next?.optString("artist").orEmpty(),text.copy(alpha=.7f),14)
                }
                Spacer(Modifier.height(26.dp))
            }
            if(menu) Dialog(onDismissRequest={menu=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter) {
                    var drag by remember { mutableStateOf(0f) }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart=28.dp,topEnd=28.dp)).background(if(light)Color.White else Color(0xff161618)).pointerInput(Unit){detectVerticalDragGestures(onVerticalDrag={_,dy->drag+=dy},onDragEnd={if(drag>100)menu=false;drag=0f})}.padding(20.dp)) {
                        Label(track.optString("title"),text,20,true);Label(track.optString("artist"),text.copy(alpha=.7f),15)
                        listOf("lyrics" to "Letras da música","sleep" to "Timer de sono","playlist" to "Adicionar à playlist","folder" to "Abrir pasta de origem","artist" to "Ver artista","info" to "Detalhes do arquivo","legacy" to "Mais ferramentas").forEach { (action,title) ->
                            Box(Modifier.fillMaxWidth().clickable {menu=false;if(action=="lyrics")lyrics=true else route(action,id)}.padding(vertical=15.dp)){Label(title,text,16)}
                        }
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(text.copy(alpha=.08f)).clickable{menu=false}.padding(18.dp),contentAlignment=Alignment.Center){Label("Fechar",text,16,true)}
                    }
                }
            }
            if(lyrics) Lyrics(id,position,text,base){lyrics=false}
        }
    }
    @Composable private fun Lyrics(id:String,position:Float,text:Color,background:Color,close:()->Unit) {
        var content by remember(id) { mutableStateOf<String?>(null) }
        DisposableEffect(id) {
            val repository = LyricsRepository(this@OndaPlayerActivity)
            repository.read(id,false) { value -> runOnUiThread { content = value.optString("sidecar").ifBlank{value.optString("synced")}.ifBlank{value.optString("plain")} } }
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
        Box(Modifier.size(size.dp).clip(RoundedCornerShape(100.dp)).background(if(selected)color.copy(alpha=.2f) else Color.Transparent).clickable(onClickLabel=description,onClick=onClick),contentAlignment=Alignment.Center){Label(value,color,if(size>60)32 else 22,true)}
    }
    private fun clock(seconds:Float):String {val s=seconds.toInt().coerceAtLeast(0);return "%d:%02d".format(s/60,s%60)}
}
