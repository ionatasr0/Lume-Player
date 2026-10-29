@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.interbus.ondaplayer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/*
 * Nova playlist (V2) — três etapas numa tela nativa:
 *  1. escolher faixas por Pastas (o mesmo índice da aba Pastas) ou pela Biblioteca;
 *  2. dentro de uma pasta: marcar faixas ou a pasta inteira (com subpastas);
 *  3. revisar: arrastar para ordenar, tirar faixas, embaralhar; criar e tocar.
 * O WebView continua dono do banco de playlists: esta tela só monta a seleção e pede para salvar.
 */

/** One library track as the WebView sends it. [uri] links it to the same file seen in Pastas. */
internal data class PlaylistLibraryTrack(val id:String,val title:String,val artist:String,val album:String,val duration:Double,val uri:String)

/**
 * One chosen song. Library songs carry [trackId]. Files from Pastas that are not in the library yet
 * carry the explorer [entry]: the WebView adds them to the library when the playlist is saved.
 */
internal data class PlaylistSong(val key:String,val title:String,val artist:String,val duration:Double,val trackId:String?,val entry:JSONObject?,val folder:String){
    val pending get()=trackId==null
}

/** Pure selection rules (unit tested). Order is the order of choice; keys never repeat. */
internal object PlaylistSelection{
    fun toggle(list:List<PlaylistSong>,song:PlaylistSong):List<PlaylistSong> =if(list.any{it.key==song.key})list.filterNot{it.key==song.key}else list+song
    /** Adds every missing song, in folder order; when all are already chosen, removes them all. */
    fun toggleAll(list:List<PlaylistSong>,songs:List<PlaylistSong>):List<PlaylistSong>{
        val keys=songs.mapTo(HashSet()){it.key}
        if(keys.isEmpty())return list
        val chosen=list.mapTo(HashSet()){it.key}
        return if(chosen.containsAll(keys))list.filterNot{it.key in keys}else list+songs.filterNot{it.key in chosen}.distinctBy{it.key}
    }
    fun full(list:List<PlaylistSong>,songs:List<PlaylistSong>):Boolean{if(songs.isEmpty())return false;val chosen=list.mapTo(HashSet()){it.key};return songs.all{it.key in chosen}}
    fun move(list:List<PlaylistSong>,from:Int,to:Int):List<PlaylistSong>{
        if(from !in list.indices||to !in list.indices||from==to)return list
        val out=list.toMutableList();out.add(to,out.removeAt(from));return out
    }
    fun minutes(list:List<PlaylistSong>):Int{val seconds=list.sumOf{it.duration.coerceAtLeast(0.0)};return if(list.isEmpty())0 else maxOf(1,Math.round(seconds/60).toInt())}
    fun summary(list:List<PlaylistSong>):String=if(list.isEmpty())"Nenhuma faixa ainda" else "${plural(list.size,"faixa","faixas")} · ${minutes(list)} min"
    fun origin(list:List<PlaylistSong>):String{
        if(list.isEmpty())return "Marque músicas ou uma pasta inteira"
        val folders=list.filter{it.folder.isNotEmpty()}.map{it.folder}.distinct().size;val library=list.count{it.folder.isEmpty()}
        return listOfNotNull(if(folders>0)"de ${plural(folders,"pasta","pastas")}" else null,if(library>0)"$library da biblioteca" else null).joinToString(" · ")
    }
    fun plural(n:Int,one:String,many:String)="$n ${if(n==1)one else many}"
    fun time(seconds:Double):String{val s=seconds.coerceAtLeast(0.0).toInt();return "${s/60}:${(s%60).toString().padStart(2,'0')}"}
    /** Payload items for the WebView: library ids, or explorer entries to add first. */
    fun items(list:List<PlaylistSong>)=JSONArray(list.map{s->if(s.trackId!=null)JSONObject().put("trackId",s.trackId)else JSONObject().put("entry",s.entry)})
}

/** What the WebView sends to open the editor. */
internal class PlaylistOpen(raw:JSONObject){
    val id:String=raw.optString("id")
    val editing=raw.optBoolean("editing")
    val name:String=raw.optString("name")
    val coverTemplate:String=raw.optString("coverTemplate")
    val hasPhoto=raw.optBoolean("hasPhoto")
    val keepColors=raw.optJSONObject("coverColors")
    val colors:List<Color> =raw.optJSONArray("colors")?.let{a->(0 until a.length()).map{playlistColor(a.optString(it))}}.orEmpty()
    val tracks:List<PlaylistLibraryTrack> =raw.optJSONArray("tracks")?.let{a->(0 until a.length()).mapNotNull{i->a.optJSONObject(i)?.let{o->
        val id=o.optString("id");if(id.isEmpty())null else PlaylistLibraryTrack(id,o.optString("title").ifBlank{"Sem título"},o.optString("artist"),o.optString("album"),o.optDouble("duration",0.0).takeIf{d->d.isFinite()}?:0.0,o.optString("uri"))}}}.orEmpty()
    val trackIds:List<String> =raw.optJSONArray("trackIds")?.let{a->(0 until a.length()).map{a.optString(it)}.filter{it.isNotEmpty()}}.orEmpty()
}
internal fun keepColor(o:JSONObject?,key:String):Color?=o?.optString(key)?.takeIf{it.isNotBlank()}?.let(::playlistColor)
internal fun playlistColor(raw:String):Color{
    val parts=Regex("[\\d.]+").findAll(raw).map{it.value.toFloat()}.toList()
    return if(raw.startsWith("rgb")&&parts.size>=3)Color(parts[0]/255f,parts[1]/255f,parts[2]/255f,parts.getOrElse(3){1f}) else runCatching{Color(android.graphics.Color.parseColor(raw.trim()))}.getOrDefault(Color.Black)
}

/** Shared colors: the app theme as the Home sees it, with the V2 defaults as fallback. */
internal class PlaylistColors(private val c:List<Color>){
    private fun at(i:Int,f:Long)=c.getOrNull(i)?:Color(f)
    val bg=at(0,0xff0b0b0c);val text=at(1,0xfff4f4f5);val surface=at(2,0xff161618);val surface2=at(3,0xff1c1c1f);val border=at(4,0xff26262a)
    val brand=at(5,0xffc5f06a);val onBrand=at(6,0xff0b0b0c);val chip=at(7,0xff232327);val muted=at(9,0xffa1a1aa);val dashed=at(10,0xff3a3a40)
}

/** All editor state. Lives in the host for the whole session of one playlist. */
internal class PlaylistEditorState(val open:PlaylistOpen){
    val library=open.tracks
    private val byUri=library.filter{it.uri.isNotEmpty()}.associateBy{it.uri}
    private val byId=library.associateBy{it.id}
    var step by mutableStateOf("pick")
    var source by mutableStateOf("folders")
    var name by mutableStateOf(open.name)
    /** "onda-destaque", "onda-escura", "onda-clara", "photo", "keep" (current cover) or "" (none). */
    var cover by mutableStateOf(when{open.editing&&(open.hasPhoto||open.coverTemplate.isNotEmpty()&&open.coverTemplate !in OWN)->"keep";open.coverTemplate in OWN->open.coverTemplate;open.editing->"";else->"onda-destaque"})
    var photo by mutableStateOf<ImageBitmap?>(null)
    var photoData:String?=null
    var selected by mutableStateOf(open.trackIds.mapNotNull{id->byId[id]?.let{song(it)}})
    var trail by mutableStateOf(listOf<String>())
    var query by mutableStateOf("")
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var savedId by mutableStateOf("")
    var confirmDelete by mutableStateOf(false)
    val keys by derivedStateOf{selected.mapTo(HashSet()){it.key}}
    val canSave get()=name.trim().isNotEmpty()&&!busy
    fun song(t:PlaylistLibraryTrack)=PlaylistSong("t:"+t.id,t.title,t.artist,t.duration,t.id,null,"")
    /** A file from Pastas. When it is already in the library the playlist uses that track. */
    fun song(node:PastasNode,folder:String):PlaylistSong{
        val known=byUri[node.uri]
        return if(known!=null)PlaylistSong("t:"+known.id,known.title,known.artist.ifBlank{node.artist},known.duration.takeIf{it>0}?:node.duration,known.id,null,folder)
        else PlaylistSong("f:"+node.key,node.title,node.artist,node.duration,null,node.json(),folder)
    }
    companion object{val OWN=listOf("onda-destaque","onda-escura","onda-clara")}
}

private val PlFont=FontFamily(Font(R.font.inter,weight=FontWeight.Normal,variationSettings=FontVariation.Settings(FontVariation.weight(400))),Font(R.font.inter,weight=FontWeight.SemiBold,variationSettings=FontVariation.Settings(FontVariation.weight(600))),Font(R.font.inter,weight=FontWeight.Bold,variationSettings=FontVariation.Settings(FontVariation.weight(700))))
private val PlTitle=FontFamily(Font(R.font.inter_tight,weight=FontWeight.ExtraBold,variationSettings=FontVariation.Settings(FontVariation.weight(800))))
@Composable private fun PlText(value:String,color:Color,size:Int=15,weight:FontWeight=FontWeight.SemiBold,title:Boolean=false,lines:Int=1,modifier:Modifier=Modifier){
    BasicText(value,modifier,style=TextStyle(color=color,fontSize=size.sp,fontFamily=if(title)PlTitle else PlFont,fontWeight=if(title)FontWeight.ExtraBold else weight,letterSpacing=if(title)(-size*.03).sp else 0.sp,lineHeight=(size*1.25).sp),maxLines=lines,overflow=TextOverflow.Ellipsis)
}

private val glyphs=HashMap<String,Path>()
private fun glyph(d:String)=glyphs.getOrPut(d){PathParser().parsePathString(d).toPath()}
internal object PlIcons{
    const val CLOSE="M6 6l12 12M18 6 6 18";const val BACK="M15 6l-6 6 6 6";const val CHEVRON="M9 6l6 6-6 6";const val PLUS="M12 5v14M5 12h14"
    const val CHECK="M5 12.5l4.5 4.5L19 7";const val FOLDER="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
    const val LIBRARY="M5 4v16M9.5 4v16M14 5l5 15";const val SEARCH="M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14M20 20l-4-4"
    const val SHUFFLE="M16 3h5v5M4 20 21 3M21 16v5h-5M15 15l6 6M4 4l5 5";const val TRASH="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13"
    const val IMAGE="M6 4h12a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3zM4 18l5-5 4 4 3-3 4 4M9 8.2a1.8 1.8 0 1 0 0 3.6a1.8 1.8 0 1 0 0-3.6"
    const val ARROW="M5 12h14M13 6l6 6-6 6";const val PLAY="M7 4.5v15l12-7.5z";const val WAVE="M3 13 C6 3 9 3 11 13 S15 23 18 13 S23 3 27 7"
    const val STAR="M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z"
}
@Composable internal fun PlGlyph(d:String,color:Color,size:Dp=20.dp,stroke:Float=2f,fill:Boolean=false,viewport:Float=24f,modifier:Modifier=Modifier){
    Canvas(modifier.size(size)){val s=this.size.width/viewport;scale(s,pivot=Offset.Zero){drawPath(glyph(d),color,style=if(fill)Fill else Stroke(stroke,cap=StrokeCap.Round,join=StrokeJoin.Round))}}
}
@Composable private fun Grip(color:Color){Canvas(Modifier.size(18.dp)){val r=1.6.dp.toPx();for(x in listOf(9f,15f))for(y in listOf(6f,12f,18f))drawCircle(color,r,Offset(x/24f*size.width,y/24f*size.height))}}

@Composable private fun RoundButton(label:String,c:PlaylistColors,size:Dp=44.dp,enabled:Boolean=true,click:()->Unit,content:@Composable ()->Unit){
    Box(Modifier.size(size).clip(CircleShape).background(c.surface).border(1.dp,c.border,CircleShape).clickable(enabled=enabled,role=Role.Button,onClickLabel=label,onClick=click).semantics{contentDescription=label},contentAlignment=Alignment.Center){content()}
}
@Composable private fun Pill(text:String,background:Color,ink:Color,height:Dp=44.dp,enabled:Boolean=true,modifier:Modifier=Modifier,border:Color?=null,click:()->Unit,lead:(@Composable ()->Unit)?=null){
    Row(modifier.height(height).clip(RoundedCornerShape(height/2)).background(background).then(if(border!=null)Modifier.border(1.dp,border,RoundedCornerShape(height/2))else Modifier).clickable(enabled=enabled,role=Role.Button,onClick=click).padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally)){lead?.invoke();PlText(text,ink,15,FontWeight.Bold)}
}

/** Cover art for one choice; the name is written on it like the saved "Capas do Onda". */
@Composable private fun Cover(state:PlaylistEditorState,c:PlaylistColors,size:Dp,radius:Dp,showName:Boolean=true){
    val name=state.name.trim().ifEmpty{"Sua playlist"}
    val keep=state.open.keepColors
    val (bg,ink,text)=when(state.cover){
        "onda-destaque"->Triple(c.brand,c.onBrand,c.onBrand)
        "onda-escura"->Triple(c.surface2,c.brand,c.text)
        "onda-clara"->Triple(Color(0xfff4f4f5),Color(0xff0b0b0c),Color(0xff0b0b0c))
        "keep"->{val ink=keepColor(keep,"ink")?:c.text;Triple(keepColor(keep,"bg")?:c.surface2,ink,ink)}
        else->Triple(c.surface2,c.muted,c.text)
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(bg).semantics{contentDescription="Capa de $name"}){
        val photo=state.photo
        if(state.cover=="photo"&&photo!=null)Image(photo,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else if(state.cover=="photo"||state.cover=="keep"&&state.open.hasPhoto)Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){PlGlyph(PlIcons.IMAGE,c.muted,size*.26f,1.8f);if(size>80.dp)PlText(if(state.cover=="keep")"Foto atual" else "Sua foto",c.muted,11)}
        else Column(Modifier.fillMaxSize().padding(size*.11f),verticalArrangement=Arrangement.SpaceBetween){
            PlGlyph(PlIcons.WAVE,ink,size*.4f,3.2f,viewport=30f)
            if(showName)BasicText(name,style=TextStyle(color=text,fontFamily=PlTitle,fontWeight=FontWeight.ExtraBold,fontSize=(size.value*.13f).sp,lineHeight=(size.value*.14f).sp,letterSpacing=(-.3).sp),maxLines=2,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable internal fun PlaylistCreatorScreen(state:PlaylistEditorState,folders:PastasState,action:(String)->Unit){
    val c=remember(state.open){PlaylistColors(state.open.colors)}
    Box(Modifier.fillMaxSize().background(c.bg).pointerInput(Unit){detectTapGestures{}}.windowInsetsPadding(WindowInsets.safeDrawing)){
        when(state.step){
            "review"->ReviewStep(state,c,action)
            "done"->DoneStep(state,c,action)
            else->PickStep(state,folders,c,action)
        }
        if(state.confirmDelete)Dialog(onDismissRequest={state.confirmDelete=false}){
            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(24.dp)).padding(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                PlText("Excluir playlist?",c.text,22,title=true)
                PlText("“${state.open.name}” sai deste aparelho. As faixas continuam na biblioteca.",c.muted,14,FontWeight.Normal,lines=4)
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Pill("Cancelar",c.surface2,c.text,modifier=Modifier.weight(1f),click={state.confirmDelete=false})
                    Pill("Excluir",Color(0xffffb4ab),Color(0xff2a0a08),modifier=Modifier.weight(1f),enabled=!state.busy,click={state.confirmDelete=false;action("delete")})
                }
            }
        }
    }
}

@Composable private fun PickStep(state:PlaylistEditorState,folders:PastasState,c:PlaylistColors,action:(String)->Unit){
    val fromLibrary=state.source=="library"
    Column(Modifier.fillMaxSize()){
        Column(Modifier.padding(start=20.dp,end=20.dp,top=16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                RoundButton("Fechar",c,click={action("close")}){PlGlyph(PlIcons.CLOSE,c.text,18.dp,2.2f)}
                PlText(if(state.open.editing)"Editar playlist" else "Nova playlist",c.text,26,title=true,modifier=Modifier.weight(1f))
                if(state.open.editing)RoundButton("Excluir playlist",c,click={state.confirmDelete=true}){PlGlyph(PlIcons.TRASH,c.muted,18.dp)}
                val ready=state.canSave&&state.selected.isNotEmpty()
                Pill(if(state.busy)"Salvando…" else if(state.open.editing)"Salvar" else "Criar",if(ready)c.brand else c.surface2,if(ready)c.onBrand else c.muted,enabled=ready,click={action("save")})
            }
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Cover(state,c,108.dp,20.dp)
                Column(Modifier.weight(1f).height(108.dp),verticalArrangement=Arrangement.SpaceBetween){
                    Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                        PlText("Nome",c.muted,13)
                        BasicTextField(state.name,{state.name=it.take(80)},Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(14.dp)).semantics{contentDescription="Nome da playlist"},singleLine=true,
                            textStyle=TextStyle(color=c.text,fontSize=15.sp,fontFamily=PlFont,fontWeight=FontWeight.SemiBold),cursorBrush=SolidColor(c.brand),keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.Sentences,imeAction=ImeAction.Done),
                            decorationBox={inner->Box(Modifier.padding(horizontal=14.dp),contentAlignment=Alignment.CenterStart){if(state.name.isEmpty())PlText("Meu forró pé de serra",c.muted.copy(alpha=.8f),15,FontWeight.Normal);inner()}})
                    }
                    Row(Modifier.semantics{contentDescription="Capa"},horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        val choices=buildList{if(state.open.editing&&(state.open.hasPhoto||state.open.coverTemplate.isNotEmpty()&&state.open.coverTemplate !in PlaylistEditorState.OWN))add("keep");addAll(PlaylistEditorState.OWN);add("photo")}
                        for(choice in choices.take(5)){
                            val on=state.cover==choice
                            val (bg,ink)=when(choice){"onda-destaque"->c.brand to c.onBrand;"onda-escura"->c.surface2 to c.brand;"onda-clara"->Color(0xfff4f4f5) to Color(0xff0b0b0c);"keep"->(keepColor(state.open.keepColors,"bg")?:c.surface2) to c.text;else->c.surface2 to c.muted}
                            val label=when(choice){"onda-destaque"->"Capa Onda";"onda-escura"->"Capa escura";"onda-clara"->"Capa clara";"keep"->"Capa atual";else->"Escolher foto"}
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(2.dp,if(on)(if(choice=="onda-destaque")c.text else c.brand)else c.border,RoundedCornerShape(12.dp))
                                .selectable(on,role=Role.RadioButton){if(choice=="photo")action("photo") else state.cover=choice}.semantics{contentDescription=label},contentAlignment=Alignment.Center){
                                if(choice=="photo")PlGlyph(PlIcons.IMAGE,ink,18.dp) else if(choice=="keep")PlText("Atual",ink,9,FontWeight.Bold) else PlGlyph(PlIcons.WAVE,ink,20.dp,3.4f,viewport=30f)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface).padding(4.dp).semantics{contentDescription="Adicionar músicas de"},horizontalArrangement=Arrangement.spacedBy(6.dp)){
                for((key,label,icon) in listOf(Triple("folders","Pastas",PlIcons.FOLDER),Triple("library","Biblioteca",PlIcons.LIBRARY))){
                    val on=state.source==key
                    Row(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(if(on)c.chip else Color.Transparent).selectable(on,role=Role.Tab){state.source=key},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally)){
                        PlGlyph(icon,if(on)c.text else c.muted,17.dp);PlText(label,if(on)c.text else c.muted,14)
                    }
                }
            }
        }
        Box(Modifier.weight(1f)){
            if(fromLibrary)LibraryList(state,c) else FolderList(state,folders,c,action)
            BottomSummary(state,c,Modifier.align(Alignment.BottomCenter)){if(state.selected.isNotEmpty())state.step="review"}
        }
    }
}

@Composable private fun BottomSummary(state:PlaylistEditorState,c:PlaylistColors,modifier:Modifier,review:()->Unit){
    Row(modifier.padding(start=12.dp,end=12.dp,bottom=12.dp).fillMaxWidth().height(76.dp).clip(RoundedCornerShape(24.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(24.dp)).padding(start=18.dp,end=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(Modifier.weight(1f).semantics(mergeDescendants=true){liveRegion=LiveRegionMode.Polite},verticalArrangement=Arrangement.spacedBy(3.dp)){
            PlText(PlaylistSelection.summary(state.selected),c.text,16,FontWeight.Bold)
            PlText(state.error.ifEmpty{PlaylistSelection.origin(state.selected)},if(state.error.isNotEmpty())Color(0xffffb4ab)else c.muted,13,FontWeight.Normal)
        }
        val ready=state.selected.isNotEmpty()
        Row(Modifier.height(52.dp).clip(RoundedCornerShape(18.dp)).background(if(ready)c.text else c.surface2).clickable(enabled=ready,role=Role.Button,onClick=review).padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            PlText("Revisar",if(ready)c.bg else c.muted,15,FontWeight.Bold);if(ready)PlGlyph(PlIcons.ARROW,c.bg,16.dp,2.4f)
        }
    }
}

@Composable private fun SongRow(song:PlaylistSong,on:Boolean,sub:String,c:PlaylistColors,toggle:()->Unit){
    Row(Modifier.fillMaxWidth().height(62.dp).toggleable(on,role=Role.Checkbox){toggle()}.semantics(mergeDescendants=true){},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Box(Modifier.padding(horizontal=10.dp).size(24.dp).clip(CircleShape).background(if(on)c.brand else Color.Transparent).border(2.dp,if(on)c.brand else c.dashed,CircleShape),contentAlignment=Alignment.Center){if(on)PlGlyph(PlIcons.CHECK,c.onBrand,14.dp,3.4f)}
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){PlText(song.title,c.text,15);if(sub.isNotEmpty())PlText(sub,c.muted,13,FontWeight.Normal)}
        if(song.duration>0)PlText(PlaylistSelection.time(song.duration),c.muted,13,FontWeight.Normal,modifier=Modifier.padding(end=4.dp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.surface2))
}

@Composable private fun LibraryList(state:PlaylistEditorState,c:PlaylistColors){
    val songs=remember(state.library){state.library.map{state.song(it)}}
    val visible=remember(songs,state.query){val q=state.query.trim().lowercase(Locale.ROOT);if(q.isEmpty())songs else songs.filter{(it.title+" "+it.artist).lowercase(Locale.ROOT).contains(q)}}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=112.dp)){
        item("search"){
            Row(Modifier.fillMaxWidth().padding(vertical=6.dp).height(46.dp).clip(RoundedCornerShape(14.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(14.dp)).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                PlGlyph(PlIcons.SEARCH,c.muted,18.dp)
                BasicTextField(state.query,{state.query=it.take(200)},Modifier.weight(1f).semantics{contentDescription="Buscar na biblioteca"},singleLine=true,textStyle=TextStyle(color=c.text,fontSize=15.sp,fontFamily=PlFont),cursorBrush=SolidColor(c.brand),
                    decorationBox={inner->Box(contentAlignment=Alignment.CenterStart){if(state.query.isEmpty())PlText("Buscar na biblioteca",c.muted,15,FontWeight.Normal);inner()}})
            }
        }
        if(visible.isEmpty())item("empty"){PlText(if(songs.isEmpty())"Sua biblioteca ainda está vazia. Escolha faixas pelas Pastas." else "Nenhuma faixa com esse nome.",c.muted,14,FontWeight.Normal,lines=3,modifier=Modifier.padding(vertical=24.dp))}
        items(visible,key={it.key}){s->SongRow(s,s.key in state.keys,s.artist,c){state.selected=PlaylistSelection.toggle(state.selected,s)}}
    }
}

@Composable private fun FolderList(state:PlaylistEditorState,folders:PastasState,c:PlaylistColors,action:(String)->Unit){
    val index=folders.index
    val current=state.trail.lastOrNull()?.let(index.nodes::get)
    // Root: every top-level folder of Interno and Cartão SD; favorited (starred) folders first.
    val dirs=remember(index,state.trail,folders.included){
        val rows=if(current==null)(index.entries(null,false)+index.entries(null,true)).filter{it.directory} else index.entries(current.key,false).filter{it.directory}
        rows.distinctBy{it.key}.sortedWith(compareBy<PastasNode>{it.key !in folders.included}.thenBy(String.CASE_INSENSITIVE_ORDER){it.name})
    }
    val files=remember(index,current){if(current==null)emptyList() else pastasOrder(index.entries(current.key,false).filter{!it.directory&&it.audio},"name").map{state.song(it,current.name)}}
    val all=remember(index,current){current?.let{node->pastasOrder(index.descendants(node.key),"name").map{state.song(it,index.nodes[index.parents[it.key]?:""]?.name?:node.name)}}.orEmpty()}
    val folderSongs=remember(index){HashMap<String,List<PlaylistSong>>()}
    fun songsOf(node:PastasNode)=folderSongs.getOrPut(node.key){pastasOrder(index.descendants(node.key),"name").map{state.song(it,index.nodes[index.parents[it.key]?:""]?.name?:node.name)}}
    val list=rememberLazyListState()
    LaunchedEffect(state.trail){list.scrollToItem(0)}
    LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=112.dp)){
        if(current==null)item("hint"){
            Box(Modifier.height(40.dp),contentAlignment=Alignment.CenterStart){PlText(if(index.nodes.isEmpty())"" else "Toque numa pasta para escolher faixas",c.muted,13)}
        } else item("crumb"){
            Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                val up=state.trail.dropLast(1).lastOrNull()?.let{index.nodes[it]?.name}?:"Pastas"
                RoundButton("Voltar para $up",c,40.dp,click={state.trail=state.trail.dropLast(1)}){PlGlyph(PlIcons.BACK,c.text,18.dp,2.2f)}
                Column(Modifier.weight(1f)){
                    PlText((listOf("Pastas")+state.trail.dropLast(1).mapNotNull{index.nodes[it]?.name}).joinToString(" › "),c.muted,12,FontWeight.Normal)
                    PlText(current.name,c.text,19,title=true)
                }
                val full=PlaylistSelection.full(state.selected,all)
                Pill(if(full)"Todas" else "Todas (${all.size})",if(full)c.brand else Color.Transparent,if(full)c.onBrand else c.text,40.dp,all.isNotEmpty(),border=if(full)null else c.dashed,click={state.selected=PlaylistSelection.toggleAll(state.selected,all)},
                    lead={PlGlyph(if(full)PlIcons.CHECK else PlIcons.PLUS,if(full)c.onBrand else c.text,15.dp,2.6f)})
            }
        }
        if(index.nodes.isEmpty())item("state"){
            Column(Modifier.fillMaxWidth().padding(vertical=24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                if(folders.loading)PlText("Lendo as pastas do aparelho…",c.muted,14,FontWeight.Normal)
                else if(!folders.permitted){
                    PlText("Permita o acesso às músicas para montar a playlist pelas pastas.",c.text,15,lines=3)
                    Pill("Permitir acesso",c.brand,c.onBrand,click={action("permission")})
                } else PlText(folders.error.ifEmpty{"Nenhuma pasta com músicas encontrada."},c.muted,14,FontWeight.Normal,lines=4)
            }
        }
        items(dirs,key={"d:"+it.key}){node->
            val songs=songsOf(node)
            val chosen=songs.count{it.key in state.keys}
            val full=chosen>0&&chosen==songs.size
            val total=songs.size
            val subfolders=index.summaries[node.key]?.subfolders?:0
            Row(Modifier.fillMaxWidth().height(66.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                Row(Modifier.weight(1f).fillMaxHeight().clickable(role=Role.Button,onClickLabel="Abrir ${node.name}"){state.trail=state.trail+node.key},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.surface2),contentAlignment=Alignment.Center){PlGlyph(PlIcons.FOLDER,if(chosen>0)c.brand else c.muted,22.dp)}
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            PlText(node.name,c.text,15,modifier=Modifier.weight(1f,fill=false))
                            if(node.key in folders.included)PlGlyph(PlIcons.STAR,c.brand,14.dp,fill=true)
                        }
                        val meta=(if(chosen>0)"$chosen de ${PlaylistSelection.plural(total,"faixa","faixas")}" else PlaylistSelection.plural(total,"faixa","faixas"))+if(subfolders>0)" · "+PlaylistSelection.plural(subfolders,"subpasta","subpastas") else ""
                        PlText(meta,if(chosen>0)c.brand else c.muted,13,FontWeight.Normal)
                    }
                    PlGlyph(PlIcons.CHEVRON,c.muted,18.dp)
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(if(full)c.brand else Color.Transparent).border(1.5.dp,if(full)c.brand else c.dashed,CircleShape)
                    .toggleable(full,enabled=total>0,role=Role.Checkbox){state.selected=PlaylistSelection.toggleAll(state.selected,songs)}
                    .semantics{contentDescription=if(full)"Tirar todas de ${node.name}" else "Adicionar todas de ${node.name}"},contentAlignment=Alignment.Center){
                    PlGlyph(if(full)PlIcons.CHECK else PlIcons.PLUS,if(full)c.onBrand else c.text,18.dp,2.5f)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.surface2))
        }
        items(files,key={"s:"+it.key}){s->SongRow(s,s.key in state.keys,s.artist,c){state.selected=PlaylistSelection.toggle(state.selected,s)}}
        if(current!=null&&dirs.isEmpty()&&files.isEmpty())item("none"){PlText("Esta pasta não tem músicas.",c.muted,14,FontWeight.Normal,modifier=Modifier.padding(vertical=24.dp))}
    }
}

@Composable private fun ReviewStep(state:PlaylistEditorState,c:PlaylistColors,action:(String)->Unit){
    val haptic=LocalHapticFeedback.current
    val rowHeight=64.dp;val rowPx=with(LocalDensity.current){rowHeight.toPx()}
    var dragging by remember{mutableStateOf<String?>(null)};var offset by remember{mutableFloatStateOf(0f)}
    val pending=state.selected.count{it.pending}
    Column(Modifier.fillMaxSize()){
        Column(Modifier.padding(start=20.dp,end=20.dp,top=16.dp),verticalArrangement=Arrangement.spacedBy(18.dp)){
            Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                RoundButton("Voltar para escolher faixas",c,click={state.step="pick"}){PlGlyph(PlIcons.BACK,c.text,20.dp,2.2f)}
                PlText("Revisar",c.text,26,title=true,modifier=Modifier.weight(1f))
                RoundButton("Embaralhar a ordem",c,enabled=state.selected.size>1,click={state.selected=state.selected.shuffled()}){PlGlyph(PlIcons.SHUFFLE,c.text,19.dp)}
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Cover(state,c,64.dp,14.dp,showName=false)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){PlText(state.name.trim().ifEmpty{"Sua playlist"},c.text,20,title=true);PlText(PlaylistSelection.summary(state.selected),c.muted,13,FontWeight.Normal)}
            }
            PlText(if(pending>0)"Segure a alça e arraste para mudar a ordem. ${PlaylistSelection.plural(pending,"faixa das pastas vai","faixas das pastas vão")} entrar na sua biblioteca." else "Segure a alça e arraste para mudar a ordem.",c.muted,13,FontWeight.Normal,lines=3)
        }
        LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=4.dp,bottom=100.dp)){
            items(state.selected,key={it.key}){s->
                val i=state.selected.indexOfFirst{it.key==s.key}
                val lifted=dragging==s.key
                Row(Modifier.fillMaxWidth().height(rowHeight).zIndex(if(lifted)1f else 0f).graphicsLayer{translationY=if(lifted)offset else 0f;shadowElevation=if(lifted)12f else 0f}.background(if(lifted)c.surface else c.bg)
                    .semantics(mergeDescendants=true){customActions=listOf(CustomAccessibilityAction("Mover para cima"){val k=state.selected.indexOfFirst{it.key==s.key};state.selected=PlaylistSelection.move(state.selected,k,k-1);true},CustomAccessibilityAction("Mover para baixo"){val k=state.selected.indexOfFirst{it.key==s.key};state.selected=PlaylistSelection.move(state.selected,k,k+1);true})},
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    PlText("${i+1}",c.muted,13,modifier=Modifier.width(24.dp))
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){PlText(s.title,c.text,15);PlText(listOf(s.artist,s.folder).filter{it.isNotBlank()}.joinToString(" · "),c.muted,13,FontWeight.Normal)}
                    Box(Modifier.size(40.dp,44.dp).clickable(role=Role.Button,onClickLabel="Tirar ${s.title}"){state.selected=state.selected.filterNot{it.key==s.key}},contentAlignment=Alignment.Center){PlGlyph(PlIcons.CLOSE,c.muted,17.dp,2.2f)}
                    Box(Modifier.size(40.dp,44.dp).pointerInput(s.key){
                        detectDragGestures(onDragStart={dragging=s.key;offset=0f;haptic.performHapticFeedback(HapticFeedbackType.LongPress)},onDragEnd={dragging=null;offset=0f},onDragCancel={dragging=null;offset=0f}){change,amount->
                            change.consume();offset+=amount.y
                            val k=state.selected.indexOfFirst{it.key==s.key}
                            if(offset>rowPx/2&&k<state.selected.lastIndex){state.selected=PlaylistSelection.move(state.selected,k,k+1);offset-=rowPx;haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)}
                            else if(offset< -rowPx/2&&k>0){state.selected=PlaylistSelection.move(state.selected,k,k-1);offset+=rowPx;haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)}
                        }
                    }.semantics{contentDescription="Arrastar ${s.title}"},contentAlignment=Alignment.Center){Grip(c.text.copy(alpha=.8f))}
                }
            }
        }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.BottomCenter){
        Column(Modifier.padding(horizontal=12.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(state.error.isNotEmpty())PlText(state.error,Color(0xffffb4ab),13,lines=3,modifier=Modifier.background(c.bg).padding(horizontal=8.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Row(Modifier.height(60.dp).clip(RoundedCornerShape(20.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(20.dp)).clickable(role=Role.Button){state.step="pick"}.padding(horizontal=18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){PlGlyph(PlIcons.PLUS,c.text,16.dp,2.4f);PlText("Mais",c.text,15,FontWeight.Bold)}
                val named=state.name.trim().isNotEmpty()
                val ready=named&&state.selected.isNotEmpty()&&!state.busy
                Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(20.dp)).background(if(named)c.brand else c.surface).then(if(named)Modifier else Modifier.border(1.dp,c.border,RoundedCornerShape(20.dp)))
                    .clickable(enabled=!state.busy,role=Role.Button){if(named){if(ready)action("save")}else state.step="pick"},contentAlignment=Alignment.Center){
                    PlText(when{state.busy->"Salvando…";!named->"Dê um nome à playlist";state.open.editing->"Salvar playlist";else->"Criar playlist"},if(named)c.onBrand else c.text,16,FontWeight.Bold)
                }
            }
        }
    }
}

@Composable private fun DoneStep(state:PlaylistEditorState,c:PlaylistColors,action:(String)->Unit){
    Column(Modifier.fillMaxSize().padding(horizontal=32.dp),verticalArrangement=Arrangement.spacedBy(18.dp,Alignment.CenterVertically),horizontalAlignment=Alignment.CenterHorizontally){
        Cover(state,c,168.dp,32.dp)
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
            PlText(if(state.open.editing)"Playlist salva" else "Playlist criada",c.text,28,title=true,modifier=Modifier.semantics{heading()})
            PlText(PlaylistSelection.summary(state.selected)+" · em Biblioteca › Playlists",c.muted,15,FontWeight.Normal,lines=2)
        }
        Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Pill("Abrir",c.surface,c.text,56.dp,modifier=Modifier.weight(1f),border=c.border,click={action("open")})
            Pill("Tocar",c.brand,c.onBrand,56.dp,modifier=Modifier.weight(1f),click={action("play")},lead={PlGlyph(PlIcons.PLAY,c.onBrand,16.dp,fill=true)})
        }
        Pill("Fechar",Color.Transparent,c.muted,48.dp,click={action("close")})
    }
}

/** Entry animation for the overlay: a short rise with fade, skipped when motion is off. */
@Composable internal fun PlaylistEnter(motion:Boolean,content:@Composable ()->Unit){
    val rise=remember{Animatable(if(motion)1f else 0f)}
    LaunchedEffect(Unit){rise.animateTo(0f,tween(if(motion)240 else 0,easing=FastOutSlowInEasing))}
    Box(Modifier.fillMaxSize().graphicsLayer{translationY=rise.value*48.dp.toPx();alpha=1f-rise.value}){content()}
}
