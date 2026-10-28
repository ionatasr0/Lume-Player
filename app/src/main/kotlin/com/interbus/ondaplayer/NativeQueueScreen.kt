package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object NativeQueueEdits {
    fun move(queue:List<JSONObject>,id:String,target:String):List<JSONObject>{
        val from=queue.indexOfFirst{it.optString("id")==id};val to=queue.indexOfFirst{it.optString("id")==target}
        if(from<0||to<0||from==to)return queue
        return queue.toMutableList().apply{add(to,removeAt(from))}
    }
    fun remove(queue:List<JSONObject>,id:String)=queue.filterNot{it.optString("id")==id}
    fun add(queue:List<JSONObject>,track:JSONObject)=if(queue.any{it.optString("id")==track.optString("id")})queue else queue+track
}

@Composable internal fun NativeQueueScreen(playback:NativePlayback,text:Color,base:Color,origin:String,close:()->Unit,
    action:(String)->Unit,seek:(Long)->Unit,select:(JSONObject)->Unit,replace:(List<JSONObject>)->Unit){
    val context=LocalContext.current
    var queue by remember(playback.queue){mutableStateOf(playback.queue)}
    val currentIndex=queue.indexOfFirst{it.optString("id")==playback.state.id}
    val upcoming=if(currentIndex>=0)queue.drop(currentIndex+1) else queue
    val duration=upcoming.sumOf{it.optDouble("duration",0.0)}.toLong()
    var adding by remember{mutableStateOf(false)}
    var rowMenu by remember{mutableStateOf<String?>(null)}
    val list=rememberLazyListState()
    fun update(value:List<JSONObject>){queue=value;replace(value)}
    val motion=LocalPlayerMotion.current
    val liveTrackId=playback.state.id
    Column(Modifier.fillMaxSize().background(base).padding(horizontal=16.dp)){
        Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){PlayerText("Fila",text,28,true);PlayerText("$origin · ${upcoming.size} restantes",text.copy(alpha=.6f),13);PlayerText("${duration/3600} h ${(duration%3600)/60} min",text.copy(alpha=.6f),13)}
            PlayerIcon("down","Voltar ao player",text){close()}
        }
        AnimatedContent(playback,contentKey={it.state.id},transitionSpec={fadeIn(tween(if(motion)220 else 0)) togetherWith fadeOut(tween(if(motion)180 else 0))},label="Queue current track"){playback->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(text.copy(alpha=.08f)).combinedClickable(enabled=playback.state.id==liveTrackId,onClick={select(playback.track)},onLongClickLabel="Adicionar músicas à fila",onLongClick={adding=true}).padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            QueueArtwork(playback.track,52)
            Column(Modifier.weight(1f)){PlayerText("TOCANDO AGORA",Color(0xffc4f16d),10,true);PlayerText(playback.state.title,text,17,true);PlayerText(playback.state.artist,text.copy(alpha=.6f),14)}
            ToolGlyph(if(playback.state.playing)"wave" else "queue",Color(0xffc4f16d),Modifier.size(18.dp))
        }
        }
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            QueuePill("⤨  Aleatório",text,playback.state.shuffle){action("shuffle")}
            QueuePill(if(playback.state.repeat=="one")"↻  Repetir faixa" else "↻  Repetir fila",text,playback.state.repeat!="off"){action("repeat")}
        }
        PlayerText("A SEGUIR DE ${origin.uppercase()}",text.copy(alpha=.6f),12,true,Modifier.padding(top=12.dp,bottom=14.dp))
        LazyColumn(state=list,modifier=Modifier.weight(1f)){
            items(upcoming,key={it.optString("id")}){track->
                val id=track.optString("id")
                Row(Modifier.animateItem(fadeInSpec=tween(if(motion)180 else 0),placementSpec=if(motion)spring(stiffness=Spring.StiffnessMediumLow) else snap(),fadeOutSpec=tween(if(motion)180 else 0)).fillMaxWidth().height(62.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Row(Modifier.weight(1f).clickable(onClickLabel="Reproduzir ${track.optString("title")}"){select(track)},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        QueueArtwork(track,44);Column(Modifier.weight(1f)){PlayerText(track.optString("title"),text,15,true);PlayerText(track.optString("artist"),text.copy(alpha=.6f),13)}
                    }
                    Box(Modifier.size(44.dp).semantics{contentDescription="Reordenar ${track.optString("title")}";customActions=listOf(
                        CustomAccessibilityAction("Mover para cima"){val i=upcoming.indexOfFirst{it.optString("id")==id};if(i>0)update(NativeQueueEdits.move(queue,id,upcoming[i-1].optString("id")));true},
                        CustomAccessibilityAction("Mover para baixo"){val i=upcoming.indexOfFirst{it.optString("id")==id};if(i>=0&&i+1<upcoming.size)update(NativeQueueEdits.move(queue,id,upcoming[i+1].optString("id")));true},
                        CustomAccessibilityAction("Remover da fila"){update(NativeQueueEdits.remove(queue,id));true})
                    }.clickable(onClickLabel="Opções desta faixa"){rowMenu=id}.pointerInput(id){var distance=0f;detectDragGesturesAfterLongPress(onDrag={change,drag->change.consume();distance+=drag.y;val row=list.layoutInfo.visibleItemsInfo.firstOrNull{it.key==id};val target=list.layoutInfo.visibleItemsInfo.firstOrNull{row!=null&&row.offset+row.size/2+distance in it.offset.toFloat()..(it.offset+it.size).toFloat()};if(target!=null&&target.key!=id){update(NativeQueueEdits.move(queue,id,target.key.toString()));distance=0f}},onDragEnd={distance=0f})},contentAlignment=Alignment.Center){ToolGlyph("drag",text.copy(alpha=.6f),Modifier.size(18.dp))}
                }
            }
            item{PlayerToolButton("Adicionar músicas",text){adding=true}}
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(text.copy(alpha=.1f)))
        Row(Modifier.fillMaxWidth().height(76.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            Box(Modifier.weight(1f)){PlayerProgress(playback.state.id,playback.state.position,playback.state.duration,text,seek)}
            PlayerIcon("previous","Anterior",text){action("previous")};PlayerIcon(if(playback.state.playing)"pause" else "play",if(playback.state.playing)"Pausar" else "Reproduzir",text,56,true){action(if(playback.state.playing)"pause" else "play")};PlayerIcon("next","Próxima",text){action("next")}
        }
    }
    rowMenu?.let{id->NativeToolDialog("Opções da fila",text,base,{rowMenu=null}){
        PlayerToolButton("Mover para cima",text){val i=upcoming.indexOfFirst{it.optString("id")==id};if(i>0)update(NativeQueueEdits.move(queue,id,upcoming[i-1].optString("id")));rowMenu=null}
        PlayerToolButton("Mover para baixo",text){val i=upcoming.indexOfFirst{it.optString("id")==id};if(i>=0&&i+1<upcoming.size)update(NativeQueueEdits.move(queue,id,upcoming[i+1].optString("id")));rowMenu=null}
        PlayerToolButton("Remover da fila",text){update(NativeQueueEdits.remove(queue,id));rowMenu=null}
        PlayerToolButton("Adicionar músicas",text){rowMenu=null;adding=true}
    }}
    if(adding)NativeToolDialog("Adicionar à fila",text,base,{adding=false}){
        val catalog by produceState<List<JSONObject>>(emptyList()){value=withContext(Dispatchers.IO){PlayerLibraryStore.get(context).catalog()}}
        var query by remember{mutableStateOf("")};ToolInput(query,"Buscar música",text){query=it}
        val matching=remember(catalog,query){catalog.filter{(it.optString("title")+" "+it.optString("artist")).contains(query,true)}}
        Box(Modifier.height(380.dp)){LazyColumn{items(matching,key={it.optString("id")}){track->PlayerToolButton(track.optString("title"),text){update(NativeQueueEdits.add(queue,track));adding=false}}}}
    }
}
@Composable private fun QueueArtwork(track:JSONObject,size:Int){val context=LocalContext.current;val art=rememberTrackArt(context,track,192);Box(Modifier.size(size.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xff222222))){art?.let{Image(it.image,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}}}
@Composable private fun QueuePill(label:String,text:Color,selected:Boolean,click:()->Unit){Box(Modifier.clip(RoundedCornerShape(40.dp)).border(1.dp,text.copy(alpha=if(selected).5f else .15f),RoundedCornerShape(40.dp)).clickable(onClick=click).padding(horizontal=15.dp,vertical=12.dp)){PlayerText(label,if(selected)Color(0xffc4f16d) else text,14,true)}}
