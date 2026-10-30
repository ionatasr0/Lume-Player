package com.interbus.ondaplayer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/** V2 sheet colors derived from the player palette: same panel as "Mais opções", one accent. */
internal class SheetColors(text:Color,base:Color){
    val ink=text
    val panel=if(base==Color(OndaPalette.CLASSIC.background))Color(OndaPalette.CLASSIC.surface) else if(text.luminance()>.5f)Color(0xff161618) else Color(0xfff2f2f2)
    val card=if(text.luminance()>.5f)Color(0xff0f0f11) else Color(0xffe8e8ea)
    val tile=text.copy(alpha=.08f)
    val line=text.copy(alpha=.09f)
    val muted=text.copy(alpha=.62f)
    val accent=Color(0xffc4f16d)
    val onAccent=Color(0xff0b0b0c)
}

/** Bottom sheet over the player: handle, rounded top, rises in, closes with the scrim or the X. */
@Composable internal fun PlayerSheet(title:String,text:Color,base:Color,close:()->Unit,content:@Composable ColumnScope.(SheetColors)->Unit){
    val motion=LocalPlayerMotion.current;val scope=rememberCoroutineScope()
    val entry=remember{Animatable(if(motion)0f else 1f)};var closing by remember{mutableStateOf(false)}
    val latestClose by rememberUpdatedState(close)
    val dismiss:()->Unit={if(!closing){closing=true;scope.launch{entry.animateTo(0f,tween(if(motion)220 else 0));latestClose()}}}
    LaunchedEffect(Unit){entry.animateTo(1f,tween(if(motion)280 else 0,easing=FastOutSlowInEasing))}
    val c=remember(text,base){SheetColors(text,base)}
    Dialog(onDismissRequest=dismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        val view=androidx.compose.ui.platform.LocalView.current
        SideEffect{(view.parent as? DialogWindowProvider)?.window?.apply{setDimAmount(0f);setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))}}
        BoxWithConstraints(Modifier.fillMaxSize().drawBehind{drawRect(Color.Black.copy(alpha=.55f*entry.value))}.clickable(indication=null,interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}){dismiss()}.systemBarsPadding(),contentAlignment=Alignment.BottomCenter){
            Column(Modifier.widthIn(max=640.dp).fillMaxWidth().heightIn(max=maxHeight*.94f).graphicsLayer{translationY=(1-entry.value)*size.height}
                .clickable(indication=null,interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}){}
                .clip(RoundedCornerShape(topStart=28.dp,topEnd=28.dp)).background(c.panel).semantics{paneTitle=title}.padding(start=20.dp,end=20.dp,bottom=20.dp)){
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top=10.dp,bottom=14.dp).size(36.dp,4.dp).background(text.copy(alpha=.18f),RoundedCornerShape(2.dp)))
                content(c)
            }
        }
    }
}

@Composable internal fun SheetHeader(title:String,c:SheetColors,close:()->Unit,lead:(@Composable ()->Unit)?=null,sub:String=""){
    Row(Modifier.fillMaxWidth().padding(bottom=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        lead?.invoke()
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
            PlayerText(title,c.ink,if(lead!=null)24 else 26,true,Modifier.semantics{heading()})
            if(sub.isNotBlank())PlayerText(sub,c.muted,14)
        }
        Box(Modifier.size(44.dp).clip(CircleShape).background(c.tile).clickable(role=Role.Button,onClickLabel="Fechar",onClick=close).semantics{contentDescription="Fechar"},contentAlignment=Alignment.Center){
            Canvas(Modifier.size(16.dp)){val st=2.dp.toPx();drawLine(c.ink,Offset(0f,0f),Offset(size.width,size.height),st,StrokeCap.Round);drawLine(c.ink,Offset(size.width,0f),Offset(0f,size.height),st,StrokeCap.Round)}
        }
    }
}
@Composable internal fun SheetButton(label:String,c:SheetColors,primary:Boolean=false,modifier:Modifier=Modifier,click:()->Unit){
    Box(modifier.heightIn(min=52.dp).clip(RoundedCornerShape(18.dp)).background(if(primary)c.ink else c.tile).clickable(role=Role.Button,onClick=click).padding(horizontal=16.dp),contentAlignment=Alignment.Center){
        PlayerText(label,if(primary)c.panel else c.ink,15,true)
    }
}
@Composable private fun SheetRow(label:String,c:SheetColors,click:()->Unit,icon:@Composable ()->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=54.dp).clip(RoundedCornerShape(14.dp)).clickable(role=Role.Button,onClickLabel=label,onClick=click).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Box(Modifier.size(22.dp),contentAlignment=Alignment.Center){icon()};BasicText(label,style=TextStyle(color=c.ink,fontSize=15.sp,fontFamily=PlFont,fontWeight=FontWeight.SemiBold))
    }
}

// ───────────────────────── Informações da faixa ─────────────────────────

/** What the info sheet shows, computed once from the track JSON (tested). */
internal data class TrackFacts(val format:String,val spec:String,val lossless:Boolean,val duration:String,val size:String,val bytes:String,val bitrate:String,val folder:String,val file:String,val path:String){
    companion object{
        private val PT=Locale.forLanguageTag("pt-BR")
        private val LOSSLESS=setOf("FLAC","WAV","ALAC","AIFF","AIF","APE","WV","DSF","DFF")
        fun from(track:JSONObject,durationSeconds:Float,quality:String):TrackFacts{
            val name=track.optString("fileName")
            val format=track.optString("format").ifBlank{name.substringAfterLast('.',"")}.uppercase(PT).ifBlank{quality.substringBefore(' ').uppercase(PT)}
            val rate=track.optInt("sampleRate",0);val bits=track.optInt("bitDepth",0);val channels=track.optInt("channels",0)
            val spec=listOfNotNull(AudioText.khz(rate).takeIf{it.isNotEmpty()},if(bits>0)"$bits bits" else null,when{channels==1->"Mono";channels==2->"Estéreo";channels>2->"$channels canais";else->null}).joinToString(" · ")
                .ifBlank{quality.split('•','·').drop(1).joinToString(" · "){it.trim()}}
            val seconds=durationSeconds.takeIf{it.isFinite()&&it>0}?:(track.optDouble("duration",0.0).toFloat())
            val bytes=track.optString("fileSize").toLongOrNull()?:track.optLong("fileSize",0)
            val size=if(bytes<=0)"" else if(bytes>=1024*1024)String.format(PT,"%.1f MB",bytes/1048576.0) else String.format(PT,"%d KB",(bytes/1024.0).toLong().coerceAtLeast(1))
            val bitrate=if(bytes>0&&seconds>1)"${Math.round(bytes*8/seconds/1000.0)} kbps" else ""
            val path=track.optString("path").trim('/')
            val folder=path.substringBeforeLast('/',"").split('/').filter{it.isNotBlank()}.joinToString(" › ")
            return TrackFacts(format,spec,format in LOSSLESS,if(seconds>0)AudioText.clock((seconds*1000).toLong()) else "",size,
                if(bytes>0)String.format(PT,"%,d bytes",bytes) else "",bitrate,folder,name.ifBlank{path.substringAfterLast('/')},path)
        }
    }
}

@Composable internal fun TrackInfoSheet(track:JSONObject,state:ExpandedPlayerState,art:ImageBitmap?,text:Color,base:Color,close:()->Unit,openFolder:()->Unit,edit:()->Unit,share:()->Unit){
    val facts=remember(track,state.duration,state.quality){TrackFacts.from(track,state.duration,state.quality)}
    var more by remember{mutableStateOf(false)}
    PlayerSheet("Informações da faixa",text,base,close){c->
        Column(Modifier.weight(1f,false).verticalScroll(rememberScrollState())){
            SheetHeader(state.title.ifBlank{track.optString("title")},c,close,lead={
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(c.tile)){art?.let{Image(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}}
            },sub=listOf(state.artist.ifBlank{track.optString("artist")},track.optString("album")).filter{it.isNotBlank()}.joinToString(" · "))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.card).border(1.dp,c.line,RoundedCornerShape(22.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        BasicText(facts.format.ifBlank{"Áudio"},style=TextStyle(color=c.ink,fontSize=40.sp,lineHeight=42.sp,fontFamily=PlTitle,fontWeight=FontWeight.ExtraBold,letterSpacing=(-1.5).sp))
                        if(facts.spec.isNotBlank())PlayerText(facts.spec,c.ink.copy(alpha=.85f),14)
                    }
                    if(facts.lossless)Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent).padding(horizontal=12.dp,vertical=7.dp)){PlayerText("Sem perdas",c.onAccent,12,true)}
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    for((label,value) in listOf("Duração" to facts.duration,"Tamanho" to facts.size,"Taxa média" to facts.bitrate))if(value.isNotBlank())
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.tile).padding(horizontal=12.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){PlayerText(label,c.muted,12);PlayerText(value,c.ink,16,true)}
                }
            }
            Spacer(Modifier.height(10.dp))
            if(facts.folder.isNotBlank())Row(Modifier.fillMaxWidth().heightIn(min=58.dp).drawBehind{drawLine(c.line,Offset(0f,size.height),Offset(size.width,size.height),1.dp.toPx())},verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){PlayerText("Pasta",c.muted,12);PlayerText(facts.folder,c.ink,15,true)}
                Box(Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(c.tile).clickable(role=Role.Button,onClickLabel="Abrir a pasta",onClick=openFolder).padding(horizontal=14.dp),contentAlignment=Alignment.Center){PlayerText("Abrir",c.ink,13,true)}
            }
            for((label,value) in buildList{if(facts.file.isNotBlank())add("Arquivo" to facts.file);if(more){if(facts.bytes.isNotBlank())add("Tamanho exato" to facts.bytes);if(facts.path.isNotBlank())add("Local" to facts.path)}})
                Column(Modifier.fillMaxWidth().heightIn(min=58.dp).drawBehind{drawLine(c.line,Offset(0f,size.height),Offset(size.width,size.height),1.dp.toPx())}.padding(vertical=8.dp),verticalArrangement=Arrangement.Center){
                    PlayerText(label,c.muted,12);BasicText(value,style=TextStyle(color=c.ink,fontSize=15.sp,lineHeight=20.sp,fontFamily=PlFont,fontWeight=FontWeight.SemiBold))
                }
            Box(Modifier.heightIn(min=44.dp).clickable(role=Role.Button,onClickLabel=if(more)"Menos detalhes" else "Mais detalhes"){more=!more}.padding(vertical=10.dp),contentAlignment=Alignment.CenterStart){PlayerText(if(more)"Menos detalhes" else "Mais detalhes",c.accent.takeIf{c.ink.luminance()>.5f}?:c.ink,14,true)}
        }
        Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            SheetButton("Editar informações",c,true,Modifier.weight(1f),edit)
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(c.tile).clickable(role=Role.Button,onClickLabel="Compartilhar arquivo",onClick=share).semantics{contentDescription="Compartilhar arquivo"},contentAlignment=Alignment.Center){ToolGlyph("share",c.ink,Modifier.size(20.dp))}
        }
    }
}

// ───────────────────────── Letras ─────────────────────────

/** Lyric sheet actions, implemented by NativePlayerTools. */
internal interface LyricsSheetActions{
    fun chooseFile();fun save(text:String);fun useFile();fun prefer(source:String);fun shift(delta:Float?);fun authorize();fun reload()
}
internal fun lyricShift(value:Float):String{val r=Math.round(value*10)/10f;return (if(r>0)"+" else if(r<0)"−" else "")+String.format(Locale.forLanguageTag("pt-BR"),"%.1f s",kotlin.math.abs(r))}

@Composable internal fun LyricsSheet(lyrics:PlayerLyricText,data:JSONObject,title:String,text:Color,base:Color,close:()->Unit,actions:LyricsSheetActions){
    var editing by remember{mutableStateOf(false)};var draft by remember{mutableStateOf(lyrics.text)}
    LaunchedEffect(Unit){actions.reload()}
    val lines=remember(lyrics.text){PlayerLyrics.parse(lyrics.text)}
    val synced=lines.any{it.time!=null}
    PlayerSheet("Letras",text,base,close){c->
        Column(Modifier.weight(1f,false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp)){
            SheetHeader("Letras",c,close)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card).border(1.dp,c.line,RoundedCornerShape(20.dp)).padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.tile),contentAlignment=Alignment.Center){ToolGlyph("playlist",if(lines.isNotEmpty())c.accent else c.muted,Modifier.size(20.dp))}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    PlayerText(if(lyrics.loading)"Procurando letras…" else lyrics.source.ifBlank{"Sem letra para $title"},c.ink,15,true)
                    PlayerText(if(lines.isEmpty())lyrics.error.ifBlank{"Escolha um arquivo ou escreva a letra."} else "${lines.size} linhas · ${if(synced)"sincronizada" else "sem tempo"}",c.muted,13)
                }
                if(lines.isNotEmpty())Box(Modifier.clip(RoundedCornerShape(50)).background(c.tile).padding(horizontal=10.dp,vertical=6.dp)){PlayerText(if(synced)"LRC" else "TXT",c.ink,12,true)}
            }
            val sources=listOf("sidecar" to "LRC da pasta","synced" to "Embutida sincronizada","plain" to "Embutida","user" to "Adicionada").filter{(key,_)->(if(key=="user")data.optJSONObject("user")?.optString("text").orEmpty() else data.optString(key)).isNotBlank()}
            if(sources.size>1)Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                for((key,label) in sources){val on=lyrics.source.startsWith(when(key){"sidecar"->"Arquivo LRC";"synced"->"Letra embutida sincronizada";"plain"->"Letra embutida";else->"Letra adicionada"})&&(key!="plain"||!lyrics.source.contains("sincronizada"))
                    Box(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(if(on)c.ink else Color.Transparent).border(1.dp,if(on)c.ink else c.line,RoundedCornerShape(19.dp)).clickable(role=Role.RadioButton){actions.prefer(key)}.padding(horizontal=14.dp),contentAlignment=Alignment.Center){PlayerText(label,if(on)c.panel else c.ink,13,true)}
                }
            }
            if(synced)Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom){PlayerText("Sincronia",c.ink,15,true,Modifier.weight(1f));PlayerText(if(lyrics.shift==0f)"No tempo do arquivo" else if(lyrics.shift>0)"Letra adiantada" else "Letra atrasada",c.muted,13)}
                Row(Modifier.semantics{contentDescription="Ajustar sincronia"},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Box(Modifier.size(56.dp,52.dp).clip(RoundedCornerShape(16.dp)).background(c.tile).clickable(role=Role.Button,onClickLabel="Letra 0,5 segundo antes"){actions.shift(-.5f)},contentAlignment=Alignment.Center){PlayerText("−",c.ink,22,true)}
                    Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp)).background(c.card).border(1.dp,c.line,RoundedCornerShape(16.dp)).semantics{liveRegion=LiveRegionMode.Polite},contentAlignment=Alignment.Center){PlayerText(lyricShift(lyrics.shift),c.ink,22,true)}
                    Box(Modifier.size(56.dp,52.dp).clip(RoundedCornerShape(16.dp)).background(c.tile).clickable(role=Role.Button,onClickLabel="Letra 0,5 segundo depois"){actions.shift(.5f)},contentAlignment=Alignment.Center){PlayerText("+",c.ink,22,true)}
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).clickable(role=Role.Button,onClickLabel="Restaurar o tempo do arquivo"){actions.shift(null)}.semantics{contentDescription="Restaurar o tempo do arquivo"},contentAlignment=Alignment.Center){
                        Canvas(Modifier.size(20.dp)){val st=2.dp.toPx();drawArc(c.ink,200f,280f,false,style=Stroke(st,cap=StrokeCap.Round));drawLine(c.ink,Offset(size.width*.08f,size.height*.12f),Offset(size.width*.08f,size.height*.42f),st,StrokeCap.Round);drawLine(c.ink,Offset(size.width*.08f,size.height*.42f),Offset(size.width*.38f,size.height*.42f),st,StrokeCap.Round)}
                    }
                }
            }
            if(editing)Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                PlayerText("Texto ou LRC ([mm:ss.xx] no começo da linha)",c.muted,13)
                BasicTextField(draft,{draft=it.take(128000)},Modifier.fillMaxWidth().heightIn(min=110.dp,max=260.dp).clip(RoundedCornerShape(16.dp)).background(c.card).border(1.dp,c.line,RoundedCornerShape(16.dp)).padding(14.dp).semantics{contentDescription="Letra"},
                    textStyle=TextStyle(color=c.ink,fontSize=15.sp,fontFamily=PlFont),cursorBrush=SolidColor(c.ink))
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    SheetButton("Cancelar",c,modifier=Modifier.weight(1f)){editing=false;draft=lyrics.text}
                    Box(Modifier.weight(1f).heightIn(min=52.dp).clip(RoundedCornerShape(18.dp)).background(c.accent).clickable(role=Role.Button){actions.save(draft);editing=false},contentAlignment=Alignment.Center){PlayerText("Salvar letra",c.onAccent,15,true)}
                }
            } else Column{
                SheetRow("Escolher arquivo LRC ou TXT",c,{actions.chooseFile()}){ToolGlyph("folder",c.ink,Modifier.size(20.dp))}
                SheetRow("Escrever ou colar a letra",c,{draft=lyrics.text;editing=true}){ToolGlyph("trim",c.ink,Modifier.size(20.dp))}
                if(data.optJSONObject("user")?.optString("text").orEmpty().isNotBlank())SheetRow("Voltar à letra do arquivo",c,{actions.useFile()}){ToolGlyph("info",c.ink,Modifier.size(20.dp))}
            }
            if(!data.optBoolean("canReadSibling",true)&&!lyrics.loading){
                val folder=data.optString("folderHint").substringAfterLast('/').ifBlank{"da música"}
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).drawBehind{drawRoundRect(c.ink.copy(alpha=.3f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()),style=Stroke(1.5.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),4.dp.toPx()))))}.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    BasicText("Para achar o .lrc ao lado da música, autorize a pasta $folder.",Modifier.weight(1f),style=TextStyle(color=c.ink.copy(alpha=.85f),fontSize=13.sp,lineHeight=18.sp,fontFamily=PlFont))
                    Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(c.ink).clickable(role=Role.Button,onClickLabel="Autorizar pasta"){actions.authorize()}.padding(horizontal=14.dp),contentAlignment=Alignment.Center){PlayerText("Autorizar",c.panel,13,true)}
                }
            }
        }
    }
}
