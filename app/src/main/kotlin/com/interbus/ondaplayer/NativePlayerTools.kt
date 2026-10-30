package com.interbus.ondaplayer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Native tool orchestration only; transport and DSP remain in the existing service. */
internal class NativePlayerTools(private val activity:OndaPlayerActivity):AutoCloseable {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val hub=NativePlayerSession.get(activity)
    var tool by mutableStateOf("")
    var lyrics by mutableStateOf(PlayerLyricText());private set
    private var lyricId=""
    private var lyricRequest=0L
    private var lyricData=JSONObject()
    private val lyricPrefs=activity.getSharedPreferences("onda_native_lyrics_ui",0)
    private fun refreshLyrics(){lyrics=PlayerLyricText.read(lyricData,lyricPrefs.getString("source:"+lyricId,"").orEmpty(),lyricPrefs.getFloat("shift:"+lyricId,0f))}
    private fun preferSource(source:String){lyricPrefs.edit().putString("source:"+lyricId,source).apply();refreshLyrics()}
    private fun changeShift(delta:Float?){val shift=if(delta==null)0f else (kotlin.math.round((lyrics.shift+delta).coerceIn(-10f,10f)*10)/10);lyricPrefs.edit().putFloat("shift:"+lyricId,shift).apply();refreshLyrics()}
    private var current=NativePlayback()
    private var status by mutableStateOf("")
    private var progress by mutableFloatStateOf(0f)
    private var preview:Job?=null
    private val repository=NativeLyricsStore(activity){value->activity.runOnUiThread{
        if(value.optString("id")==lyricId)when(value.optString("type")){
            "saved"->repositoryRead(true)
            "error"->{lyrics=lyrics.copy(loading=false,error=value.optString("message"));message(value.optString("message"))}
            "done"->if(value.optString("requestId")=="player-lyrics-$lyricRequest"){lyricData=value;refreshLyrics()}
        }
    }}
    private val share=NativeShare(activity){event->activity.runOnUiThread{status=event.optString("message").ifBlank{if(event.optString("type")=="saved")"Imagem salva na galeria." else ""}}}
    private val trimmer=NativeTrimmer(activity){event->activity.runOnUiThread{
        progress=event.optInt("progress").toFloat();status=when(event.optString("type")){"done"->"Trecho salvo: ${event.optString("name")}";"progress"->"Salvando trecho: ${progress.toInt()}%";else->event.optString("message")}
    }}
    private val picker=activity.registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->val target=activity.pendingLyricsTrack?:lyricId;activity.pendingLyricsTrack=null;if(uri!=null&&MainActivity.validId(target))repository.selected("player-lyrics",target,uri)}
    fun bind(value:NativePlayback){current=value;if(lyricId!=value.state.id){lyricId=value.state.id;lyricData=JSONObject();lyrics=PlayerLyricText();if(MainActivity.validId(lyricId))repositoryRead()}}
    private fun repositoryRead(force:Boolean=false){repository.read("player-lyrics-${++lyricRequest}",lyricId,force)}
    fun open(value:String){status="";tool=value;if(value=="folder")folder()}
    private fun message(value:String){Toast.makeText(activity,value,Toast.LENGTH_SHORT).show()}
    private fun folder(){
        val track=current.track;val source=track.optJSONObject("nativeSource")?:NativeMusicFiles.record(activity,current.state.id)?.optJSONObject("nativeSource")
        val item=when(source?.optString("provider")){
            "document-tree"->{val id=source.optString("documentId");val parent=id.substringBeforeLast('/',id.substringBefore(':')+":");JSONObject().put("name",parent.substringAfterLast('/').substringAfter(':').ifBlank{"Pasta"}).put("location",JSONObject().put("kind","tree").put("treeUri",source.optString("treeUri")).put("documentId",parent))}
            "mediastore"->{val path=source.optString("relativePath");JSONObject().put("name",path.trimEnd('/').substringAfterLast('/').ifBlank{"Pasta"}).put("location",JSONObject().put("kind","media").put("volume",source.optString("volume")).put("path",path))}
            else->null
        }
        tool=""
        if(item==null){message("Não há acesso à pasta de origem. Reconecte a pasta em Pastas.");return}
        activity.navigateFromPlayer(JSONObject().put("type","folder").put("folder",item))
    }
    @Composable fun Surface(playback:NativePlayback,art:ImageBitmap?,text:Color,base:Color,theme:String,onLyrics:()->Unit){
        val close={tool="";if(preview!=null)hub.command("pause");preview?.cancel();preview=null;Unit}
        when(tool){
            "more"->PlayerOptionsSheet(playback.track,art,playback.snapshot.optDouble("speed",PlaybackService.speed(activity).toDouble()).toFloat(),text,base,close,{action->tool="";open(action)},{hub.command("speed",JSONObject().put("value",it))})
            "sleep"->NativeToolDialog("Timer de sono",text,base,close){
                val remaining=playback.snapshot.optJSONObject("sleep")?.optInt("remaining")?:0
                if(remaining>0)PlayerText("Restam ${remaining/60} min",text,15)
                for(minutes in listOf(0,15,30,45,60,90))PlayerToolButton(if(minutes==0)"Desligado" else "$minutes minutos",text){hub.command("sleep",JSONObject().put("mode",if(minutes==0)"off" else "time").put("minutes",minutes));close()}
                var custom by remember{mutableStateOf("120")};ToolInput(custom,"Minutos personalizados",text){custom=it.filter(Char::isDigit).take(4)}
                PlayerToolButton("Aplicar tempo",text){val minutes=custom.toIntOrNull();if(minutes!=null&&minutes in 1..1440){hub.command("sleep",JSONObject().put("mode","time").put("minutes",minutes));close()}}
                PlayerToolButton("Ao terminar a faixa",text){hub.command("sleep",JSONObject().put("mode","track"));close()}
            }
            "playlist"->NativeToolDialog("Adicionar à playlist",text,base,close){
                var records by remember{mutableStateOf<List<JSONObject>>(emptyList())};var ready by remember{mutableStateOf(false)};var name by remember{mutableStateOf("")}
                LaunchedEffect(Unit){while(isActive){val result=withContext(Dispatchers.IO){val store=PlayerLibraryStore.get(activity);store.ready() to store.playlists()};ready=result.first;records=result.second;if(ready)break;delay(300)}}
                if(!ready)PlayerText("Aguarde a importação das playlists da biblioteca.",text,14)
                Box(Modifier.heightIn(max=300.dp)){LazyColumn{items(records,key={it.optString("id")}){p->PlayerToolButton("${p.optString("name")} · ${p.optJSONArray("trackIds")?.length()?:0}",text){savePlaylist(JSONObject().put("id",p.optString("id")).put("trackId",playback.state.id),close)}}}}
                ToolInput(name,"Nova playlist",text){name=it.take(80)}
                PlayerToolButton("Criar e adicionar",text){if(name.isNotBlank()&&ready)savePlaylist(JSONObject().put("name",name).put("trackId",playback.state.id),close)}
            }
            "artist"->NativeToolDialog(playback.state.artist.ifBlank{"Artista"},text,base,close){
                val tracks by produceState<List<JSONObject>>(emptyList(),playback.state.artist){value=withContext(Dispatchers.IO){PlayerLibraryStore.get(activity).catalog().filter{it.optString("artist").equals(current.state.artist,true)}}}
                Box(Modifier.height(400.dp)){LazyColumn{items(tracks,key={it.optString("id")}){track->PlayerToolButton(track.optString("title"),text){hub.playTrack(track);close()}}}}
                if(tracks.isEmpty())PlayerText("Nenhuma outra faixa deste artista na biblioteca.",text,14)
            }
            "info"->NativeToolDialog("Informações da faixa",text,base,close){
                for((label,data)in listOf("Faixa" to playback.state.title,"Artista" to playback.state.artist,"Álbum" to playback.track.optString("album"),"Formato" to playback.track.optString("format"),"Qualidade" to playback.state.quality,"Duração" to "${playback.state.duration.toInt()/60}:${(playback.state.duration.toInt()%60).toString().padStart(2,'0')}","Bits" to playback.track.optString("bitDepth"),"Canais" to playback.track.optString("channels"),"Arquivo" to playback.track.optString("fileName"),"Tamanho" to playback.track.optString("fileSize"),"Local" to playback.track.optString("path"))){if(data.isNotBlank())Column(Modifier.padding(vertical=8.dp)){PlayerText(label,text.copy(alpha=.6f),12);BasicText(data,style=TextStyle(color=text,fontSize=16.sp))}}
                PlayerToolButton("Editar informações do arquivo",text){activity.editPlayerFile(playback.track,theme)}
            }
            "eq"->NativeToolDialog("Equalizador",text,base,close){
                var eq by remember{mutableStateOf(NativeEqualizer.read(activity))};var gains by remember{mutableStateOf((0..9).map{eq.optJSONArray("gains").optDouble(it).toFloat()})}
                val lab=runCatching{JSONObject(PlaybackService.audioLabSnapshot(activity))}.getOrDefault(JSONObject()).optBoolean("enabled")
                if(lab){PlayerText("O Audio Lab está controlando o processamento.",text,14);PlayerToolButton("Abrir Audio Lab",text){activity.navigateFromPlayer(JSONObject().put("type","labs").put("experiment",if(JSONObject(PlaybackService.audioLabSnapshot(activity)).optBoolean("pro"))"audio-lab-pro" else "audio-lab"))}}
                PlayerToolButton(if(eq.optBoolean("enabled"))"Desativar equalizador" else "Ativar equalizador",text){eq=JSONObject(eq.toString()).put("enabled",!eq.optBoolean("enabled"));NativeEqualizer.save(activity,eq);hub.command("equalizer",JSONObject().put("settings",eq))}
                val frequencies=listOf("31 Hz","62 Hz","125 Hz","250 Hz","500 Hz","1 kHz","2 kHz","4 kHz","8 kHz","16 kHz")
                for(i in 0..9){PlayerText("${frequencies[i]} · ${gains[i].toInt()} dB",text,13);ToolSlider((gains[i]+12)/24,text,"Banda ${frequencies[i]}",{fraction->gains=gains.toMutableList().also{it[i]=fraction*24-12}},{fraction->gains=gains.toMutableList().also{it[i]=fraction*24-12};eq=JSONObject(eq.toString()).put("gains",JSONArray(gains));NativeEqualizer.save(activity,eq);hub.command("equalizer",JSONObject().put("settings",eq))})}
                PlayerToolButton("Restaurar bandas",text){gains=List(10){0f};eq=JSONObject(eq.toString()).put("gains",JSONArray(gains));NativeEqualizer.save(activity,eq);hub.command("equalizer",JSONObject().put("settings",eq))}
            }
            "boost"->NativeToolDialog("Forçar volume",text,base,close){for(boost in listOf(1f,1.5f,2f,2.5f,3f))PlayerToolButton("${(boost*100).toInt()}%",text){hub.command("boost",JSONObject().put("value",boost));close()}}
            "lyrics-options"->NativeToolDialog("Letras da música",text,base,close){
                var draft by remember(playback.state.id){mutableStateOf(lyrics.text)}
                var edited by remember(playback.state.id){mutableStateOf(false)}
                LaunchedEffect(lyrics.text){if(!edited)draft=lyrics.text}
                PlayerToolButton("Escolher arquivo LRC ou TXT",text){preferSource("user");activity.pendingLyricsTrack=playback.state.id;picker.launch(arrayOf("text/*","application/octet-stream"))}
                ToolInput(draft,"Letra local (texto ou LRC sincronizado)",text){draft=it.take(128000);edited=true}
                PlayerToolButton("Salvar letra",text){preferSource("user");repository.save("player-lyrics",playback.state.id,draft,"Letra adicionada");close()}
                PlayerToolButton("Usar letra do arquivo novamente",text){preferSource("");repository.save("player-lyrics",playback.state.id,"","Letra adicionada");close()}
                PlayerToolButton("Recarregar letras",text){repositoryRead(true);close()}
                if(!lyricData.optBoolean("canReadSibling"))PlayerText("Para buscar o LRC ao lado da música, autorize a pasta em Pastas. Você também pode escolher o arquivo acima.",text.copy(alpha=.65f),13)
                for((key,label)in listOf("sidecar" to "LRC da pasta","synced" to "Letra embutida sincronizada","plain" to "Letra embutida","user" to "Letra adicionada")){
                    val available=if(key=="user")lyricData.optJSONObject("user")?.optString("text").orEmpty() else lyricData.optString(key)
                    if(available.isNotBlank())PlayerToolButton(label,text){preferSource(key);close()}
                }
                PlayerText(if(lyrics.shift==0f)"No tempo do arquivo" else "Ajuste: ${lyrics.shift} s",text,14)
                Row{PlayerToolButton("−0,5 s",text){changeShift(-.5f)};PlayerToolButton("Restaurar",text){changeShift(null)};PlayerToolButton("+0,5 s",text){changeShift(.5f)}}
                PlayerToolButton("Alternar capa e letras",text){onLyrics();close()}
            }
            "share","share-lyrics"->NativeToolDialog(if(tool=="share")"Ouvindo agora" else "Compartilhar trecho",text,base,close){
                val lyricMode=tool=="share-lyrics";val lines=remember(lyrics.text){PlayerLyrics.parse(lyrics.text)}
                var first by remember(playback.state.id,lyrics.text){mutableIntStateOf(-1)};var last by remember(playback.state.id,lyrics.text){mutableIntStateOf(-1)}
                if(lyricMode){PlayerText("Selecione até quatro versos consecutivos.",text,14);Box(Modifier.height(280.dp)){LazyColumn{itemsIndexed(lines){i,line->PlayerToolButton((if(first>=0&&i in first..last)"✓ " else "")+line.text,text){if(first<0||i<first||i>first+3){first=i;last=i}else last=i}}}}}
                PlayerToolButton("Compartilhar imagem",text){if(!lyricMode||first>=0)card(art,if(lyricMode)lines.subList(first,last+1).map{it.text} else emptyList(),false)}
                if(!lyricMode)PlayerToolButton("Salvar na galeria",text){card(art,emptyList(),true)}
                BasicText(status,style=TextStyle(color=text.copy(alpha=.65f),fontSize=14.sp))
            }
            "trim"->NativeToolDialog("Cortar áudio",text,base,close){
                var start by remember(playback.state.id){mutableStateOf("0")};var end by remember(playback.state.id){mutableStateOf(minOf(30,playback.state.duration.toInt()).toString())};var ringtone by remember{mutableStateOf(false)}
                PlayerText(playback.state.title,text,18,true);ToolInput(start,"Início em segundos",text){start=it};ToolInput(end,"Fim em segundos",text){end=it}
                val from=((start.replace(',','.').toDoubleOrNull()?:-1.0)*1000).toLong();val to=((end.replace(',','.').toDoubleOrNull()?:-1.0)*1000).toLong()
                PlayerToolButton(if(ringtone)"✓ Também usar como toque" else "Também usar como toque",text){ringtone=!ringtone}
                PlayerToolButton("Ouvir trecho",text){if(NativeTrimmer.validRange(from,to,(playback.state.duration*1000).toLong())){hub.command("play",JSONObject().put("position",from));hub.command("seek",JSONObject().put("position",from));preview?.cancel();preview=scope.launch{val ownJob=currentCoroutineContext()[Job];try{delay(300);while(isActive){val real=runCatching{JSONObject(PlaybackService.snapshot)}.getOrDefault(JSONObject());if(real.optString("id")!=playback.state.id)break;if(real.optDouble("position")*1000>=to){hub.command("pause");break};delay(100)}}finally{if(preview==ownJob)preview=null}}}else status="Escolha um trecho válido."}
                PlayerToolButton("Salvar trecho",text){trimmer.start("player-trim",playback.track,from,to,ringtone,playback.state.title+" - trecho")}
                PlayerToolButton("Definir último trecho como toque",text){trimmer.applyPendingRingtone("player-trim")}
                BasicText(status,style=TextStyle(color=text.copy(alpha=.65f),fontSize=14.sp))
            }
        }
    }
    private fun savePlaylist(data:JSONObject,close:()->Unit){scope.launch{val result=withContext(Dispatchers.IO){JSONObject(PlayerLibraryStore.get(activity).command("add",data.toString()))};if(result.optBoolean("ok")){message("Música adicionada à playlist.");close()}else message(result.optString("message"))}}
    private fun card(art:ImageBitmap?,verses:List<String>,save:Boolean){val track=current.track;scope.launch{
        try{status="Preparando imagem…";val data=withContext(Dispatchers.IO){
            val lyric=verses.isNotEmpty();val width=1080;val height=if(lyric)1080 else 1920;val freshArt=NativePlayerArt.load(activity,track)?.image;val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap);canvas.drawColor(android.graphics.Color.rgb(17,24,25));val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            freshArt?.let{canvas.drawBitmap(it.asAndroidBitmap(),null,RectF(if(lyric)350f else 70f,80f,if(lyric)730f else 1010f,if(lyric)460f else 1020f),paint)}
            paint.color=android.graphics.Color.WHITE;paint.typeface=activity.resources.getFont(R.font.inter_tight);paint.textSize=52f
            val y=if(lyric)height*.58f else height*.64f
            val words=if(lyric)verses.joinToString("\n") else track.optString("title")+"\n"+track.optString("artist")
            val textPaint=android.text.TextPaint(paint);val layout=android.text.StaticLayout.Builder.obtain(words,0,words.length,textPaint,940).setMaxLines(if(lyric)8 else 6).setEllipsize(android.text.TextUtils.TruncateAt.END).build();canvas.save();canvas.translate(70f,y);layout.draw(canvas);canvas.restore()
            paint.textSize=28f;canvas.drawText("onda. · "+track.optString("artist"),70f,height-64f,paint)
            val out=ByteArrayOutputStream();bitmap.compress(if(lyric)Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,92,out);bitmap.recycle();"data:image/${if(lyric)"png" else "jpeg"};base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
        };if(verses.isNotEmpty())share.share("player-share",data)else share.story("player-share",data,save,track.optString("title"))}catch(_:Exception){status="Não foi possível preparar a imagem."}
    }}
    override fun close(){if(preview!=null)hub.command("pause");preview?.cancel();scope.cancel();repository.close();share.close();trimmer.cancel()}
}

@Composable internal fun ToolSlider(fraction:Float,text:Color,label:String,change:(Float)->Unit,finished:(Float)->Unit){
    val currentChange by rememberUpdatedState(change);val currentFinished by rememberUpdatedState(finished)
    var pending by remember(label){mutableFloatStateOf(fraction)}
    Canvas(Modifier.fillMaxWidth().height(38.dp).semantics{contentDescription=label;progressBarRangeInfo=ProgressBarRangeInfo(fraction,0f..1f);setProgress{currentChange(it.coerceIn(0f,1f));currentFinished(it.coerceIn(0f,1f));true}}
        .pointerInput(label){detectHorizontalDragGestures(onHorizontalDrag={p,_->p.consume();pending=(p.position.x/size.width).coerceIn(0f,1f);currentChange(pending)},onDragEnd={currentFinished(pending)})}
        .pointerInput(label){detectTapGestures{pending=(it.x/size.width).coerceIn(0f,1f);currentChange(pending);currentFinished(pending)}}){
        drawLine(text.copy(alpha=.2f),androidx.compose.ui.geometry.Offset(0f,size.height/2),androidx.compose.ui.geometry.Offset(size.width,size.height/2),4.dp.toPx());drawCircle(text,7.dp.toPx(),androidx.compose.ui.geometry.Offset(size.width*fraction,size.height/2))
    }
}

