package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.draw.shadow
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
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
    val motion=LocalPlayerMotion.current
    var queue by remember{mutableStateOf(playback.queue)}
    var draggedId by remember{mutableStateOf<String?>(null)}
    var dragCenter by remember{mutableFloatStateOf(0f)}
    var originalQueue by remember{mutableStateOf(playback.queue)}
    var dragCurrent by remember{mutableStateOf("")}
    var pendingOrder by remember{mutableStateOf<List<String>?>(null)}
    var baseOrder by remember{mutableStateOf(emptyList<String>())}
    val authoritative by rememberUpdatedState(playback.queue)
    val scope=rememberCoroutineScope()
    var releaseOffset by remember{mutableFloatStateOf(0f)}
    var settleJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var settlingId by remember{mutableStateOf<String?>(null)}
    val haptics=androidx.compose.ui.platform.LocalHapticFeedback.current
    val upcoming=remember(queue,playback.state.id){val currentIndex=queue.indexOfFirst{it.optString("id")==playback.state.id};if(currentIndex>=0)queue.drop(currentIndex+1) else queue}
    val upcomingIds by rememberUpdatedState(upcoming.map{it.optString("id")}.toSet())
    val duration=remember(upcoming){upcoming.sumOf{it.optDouble("duration",0.0)}.toLong()}
    var adding by remember{mutableStateOf(false)}
    var rowMenu by remember{mutableStateOf<String?>(null)}
    val list=rememberLazyListState()
    fun ids(value:List<JSONObject>)=value.map{it.optString("id")}
    fun update(value:List<JSONObject>){baseOrder=ids(authoritative);pendingOrder=ids(value);queue=value;replace(value)}
    LaunchedEffect(playback.queue,playback.state.id){
        val live=ids(playback.queue)
        if(draggedId!=null){
            // A song ending mid-drag keeps the drag: only the dragged song leaving (or becoming current) cancels it.
            val dragged=draggedId
            if(dragged==null||dragged !in live||dragged==playback.state.id||live.toSet()!=ids(originalQueue).toSet()){draggedId=null;queue=playback.queue;pendingOrder=null}
            else dragCurrent=playback.state.id
        }else if(pendingOrder==null||live==pendingOrder||(live.toSet()!=baseOrder.toSet()&&live.toSet()!=pendingOrder?.toSet())){
            queue=playback.queue;pendingOrder=null
        }
    }
    LaunchedEffect(pendingOrder){if(pendingOrder!=null){delay(5000);queue=authoritative;pendingOrder=null}}
    fun moveAtFinger(){
        val id=draggedId?:return
        val target=list.layoutInfo.visibleItemsInfo.filter{val key=it.key;key is String&&key in upcomingIds}
            .minByOrNull{abs(it.offset+it.size/2f-dragCenter)}?:return
        if(target.key!=id){queue=NativeQueueEdits.move(queue,id,target.key.toString());haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)}
    }
    val beginDrag by rememberUpdatedState<(String)->Unit>({id->
        list.layoutInfo.visibleItemsInfo.firstOrNull{it.key==id}?.let{row->
            settleJob?.cancel();settlingId=null;originalQueue=queue;dragCurrent=playback.state.id;dragCenter=row.offset+row.size/2f;draggedId=id
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        }
    })
    val moveDrag by rememberUpdatedState<(Float)->Unit>({delta->if(draggedId!=null){dragCenter+=delta;moveAtFinger()}})
    val endDrag by rememberUpdatedState<(Boolean)->Unit>({commit->
        val id=draggedId
        if(id!=null){
            val row=list.layoutInfo.visibleItemsInfo.firstOrNull{it.key==id}
            val offset=if(row!=null)dragCenter-row.offset-row.size/2f else 0f
            releaseOffset=offset;settlingId=id;draggedId=null
            if(commit){if(ids(queue)!=ids(originalQueue))update(queue)}else queue=originalQueue
            settleJob=scope.launch{Animatable(offset).animateTo(0f,tween(if(motion)180 else 0)){releaseOffset=value};settlingId=null}
        }
    })
    val edge=with(androidx.compose.ui.platform.LocalDensity.current){72.dp.toPx()};val maxScroll=with(androidx.compose.ui.platform.LocalDensity.current){520.dp.toPx()}
    LaunchedEffect(draggedId){
        if(draggedId!=null){var last=withInfiniteAnimationFrameNanos{it}
            while(isActive){val now=withInfiniteAnimationFrameNanos{it};val dt=((now-last)/1_000_000_000f).coerceIn(0f,.032f);last=now
                val info=list.layoutInfo
                val direction=when{dragCenter<edge->((dragCenter-edge)/edge).coerceAtLeast(-1f);dragCenter>info.viewportEndOffset-edge->((dragCenter-(info.viewportEndOffset-edge))/edge).coerceAtMost(1f);else->0f}
                if(direction!=0f){list.scrollBy(direction*maxScroll*dt);moveDrag(0f)}
            }
        }
    }
    val handleBounds=remember{mutableMapOf<String,androidx.compose.ui.geometry.Rect>()}
    var listCoordinates by remember{mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null)}
    val liveTrackId=playback.state.id
    val accent=Color(0xffc4f16d)
    val headerPart:@Composable ColumnScope.()->Unit={
        // V2: voltar · Fila · Limpar
        Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=14.dp).height(44.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(text.copy(alpha=.08f)).border(1.dp,text.copy(alpha=.1f),RoundedCornerShape(22.dp)),contentAlignment=Alignment.Center){PlayerIcon("down","Voltar ao player",text,40){close()}}
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center){PlayerText("Fila",text,22,true,Modifier.semantics{heading()})}
            Box(Modifier.height(44.dp).widthIn(min=44.dp).clip(RoundedCornerShape(22.dp)).background(text.copy(alpha=.08f)).border(1.dp,text.copy(alpha=.1f),RoundedCornerShape(22.dp))
                .clickable(enabled=upcoming.isNotEmpty(),role=androidx.compose.ui.semantics.Role.Button,onClickLabel="Tirar da fila as músicas que vêm a seguir"){update(queue.filterNot{it.optString("id") in upcomingIds})}.padding(horizontal=14.dp),contentAlignment=Alignment.Center){
                PlayerText("Limpar",if(upcoming.isNotEmpty())text else text.copy(alpha=.35f),13,true)
            }
        }
    }
    val nowPart:@Composable ColumnScope.()->Unit={
        AnimatedContent(playback,contentKey={it.state.id},transitionSpec={fadeIn(tween(if(motion)220 else 0)) togetherWith fadeOut(tween(if(motion)180 else 0))},label="Queue current track"){playback->
        Row(Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(22.dp)).background(lerp(base,text,.12f)).combinedClickable(enabled=playback.state.id==liveTrackId,onClick={select(playback.track)},onLongClickLabel="Adicionar músicas à fila",onLongClick={adding=true}).padding(start=12.dp,end=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            QueueArtwork(playback.track,56)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){PlayerText("TOCANDO AGORA",text.copy(alpha=.78f),11,true);PlayerText(playback.state.title,text,16,true);PlayerText(playback.state.artist,text.copy(alpha=.78f),13)}
            ToolGlyph(if(playback.state.playing)"wave" else "queue",text,Modifier.size(20.dp))
        }
        }
    }
    val upNextPart:@Composable ColumnScope.()->Unit={
        Row(Modifier.fillMaxWidth().padding(top=16.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(1.dp)){
                PlayerText("A seguir",text,17,true)
                PlayerText(listOf("de $origin","${upcoming.size} ${if(upcoming.size==1)"faixa" else "faixas"}",if(duration>=3600)"${duration/3600} h ${(duration%3600)/60} min" else if(duration>0)"${duration/60} min" else "").filter{it.isNotBlank()}.joinToString(" · "),text.copy(alpha=.6f),12)
            }
            QueueToggle("shuffle","Aleatório",playback.state.shuffle,text,accent){action("shuffle")}
            QueueToggle(if(playback.state.repeat=="one")"repeat-one" else "repeat",if(playback.state.repeat=="one")"Repetir faixa" else "Repetir fila",playback.state.repeat!="off",text,accent){action("repeat")}
        }
    }
    val listPart:@Composable ColumnScope.()->Unit={
        if(upcoming.isEmpty())PlayerText("A fila está vazia. Toque longo numa música para adicionar.",text.copy(alpha=.6f),14,modifier=Modifier.padding(vertical=24.dp))
        LazyColumn(state=list,modifier=Modifier.weight(1f).onGloballyPositioned{listCoordinates=it}.pointerInput(Unit){
            awaitEachGesture{
                val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                val root=listCoordinates?.localToRoot(down.position)
                val id=root?.let{point->handleBounds.entries.firstOrNull{it.key in upcomingIds&&it.value.contains(point)}?.key}
                if(id!=null){
                    var total=0f;var locked=false;var finished=false
                    try{while(true){
                        val p=awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull{it.id==down.id}?:break
                        if(p.isConsumed)break
                        if(!p.pressed){if(locked){p.consume();endDrag(true);finished=true};break}
                        val delta=p.positionChange().y;total+=delta
                        val starting=!locked&&abs(total)>viewConfiguration.touchSlop
                        if(starting){beginDrag(id);locked=true}
                        if(locked){p.consume();moveDrag(if(starting)total else delta)}
                    }}finally{if(locked&&!finished)endDrag(false)}
                }
            }
        }){
            items(upcoming,key={it.optString("id")}){track->
                val id=track.optString("id")
                DisposableEffect(id){onDispose{handleBounds.remove(id)}}
                val lifted=draggedId==id
                Box(Modifier.animateItem(fadeInSpec=tween(if(motion)180 else 0),placementSpec=if(draggedId==id||settlingId==id)null else if(motion)spring(stiffness=Spring.StiffnessMediumLow) else snap(),fadeOutSpec=tween(if(motion)180 else 0)).zIndex(if(draggedId==id||settlingId==id)1f else 0f).fillMaxWidth().height(62.dp)){
                if(lifted)QueueLandingSlot(text)
                Row(Modifier.graphicsLayer{
                    translationY=if(draggedId==id){val row=list.layoutInfo.visibleItemsInfo.firstOrNull{it.key==id};if(row!=null)dragCenter-row.offset-row.size/2f else 0f}else if(settlingId==id)releaseOffset else 0f
                }.shadow(if(draggedId==id)6.dp else 0.dp,RoundedCornerShape(14.dp)).background(if(draggedId==id)lerp(base,text,.08f)else Color.Transparent,RoundedCornerShape(14.dp)).fillMaxWidth().height(62.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    // Alça à esquerda (arrastar), como no desenho V2; o X à direita tira a música da fila.
                    Box(Modifier.size(32.dp,44.dp).semantics{contentDescription="Reordenar ${track.optString("title")}";customActions=listOf(
                        CustomAccessibilityAction("Mover para cima"){val i=upcoming.indexOfFirst{it.optString("id")==id};if(i>0)update(NativeQueueEdits.move(queue,id,upcoming[i-1].optString("id")));true},
                        CustomAccessibilityAction("Mover para baixo"){val i=upcoming.indexOfFirst{it.optString("id")==id};if(i>=0&&i+1<upcoming.size)update(NativeQueueEdits.move(queue,id,upcoming[i+1].optString("id")));true})
                    }.onGloballyPositioned{handleBounds[id]=it.boundsInRoot()}.clickable(onClickLabel="Opções desta faixa"){rowMenu=id},contentAlignment=Alignment.Center){Grip(text.copy(alpha=.5f))}
                    Row(Modifier.weight(1f).fillMaxHeight().combinedClickable(onClickLabel="Reproduzir ${track.optString("title")}",onClick={select(track)},onLongClickLabel="Opções desta faixa",onLongClick={rowMenu=id}),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        QueueArtwork(track,44);Column(Modifier.weight(1f)){PlayerText(track.optString("title"),text,15,true);PlayerText(track.optString("artist"),text.copy(alpha=.6f),13)}
                    }
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(role=androidx.compose.ui.semantics.Role.Button,onClickLabel="Tirar ${track.optString("title")} da fila"){update(NativeQueueEdits.remove(queue,id))}.semantics{contentDescription="Tirar ${track.optString("title")} da fila"},contentAlignment=Alignment.Center){
                        Canvas(Modifier.size(14.dp)){val st=2.dp.toPx();val ink=text.copy(alpha=.6f);drawLine(ink,androidx.compose.ui.geometry.Offset(0f,0f),androidx.compose.ui.geometry.Offset(size.width,size.height),st,StrokeCap.Round);drawLine(ink,androidx.compose.ui.geometry.Offset(size.width,0f),androidx.compose.ui.geometry.Offset(0f,size.height),st,StrokeCap.Round)}
                    }
                }
                }
            }
            item{PlayerToolButton("Adicionar músicas",text){adding=true}}
        }
    }
    val transportPart:@Composable ColumnScope.()->Unit={
        Box(Modifier.fillMaxWidth().height(1.dp).background(text.copy(alpha=.1f)))
        Column(Modifier.fillMaxWidth().padding(top=6.dp,bottom=8.dp)){
            PlayerProgress(playback.state.id,playback.state.position,playback.state.duration,text,seek)
            Row(Modifier.fillMaxWidth().height(64.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(28.dp,Alignment.CenterHorizontally)){
                PlayerIcon("previous","Anterior",text,48){action("previous")};PlayerIcon(if(playback.state.playing)"pause" else "play",if(playback.state.playing)"Pausar" else "Reproduzir",text,56,true){action(if(playback.state.playing)"pause" else "play")};PlayerIcon("next","Próxima",text,48){action("next")}
            }
        }
    }
    // Horizontal V2: what plays now and the controls on the left; the list uses the whole height on the right.
    BoxWithConstraints(Modifier.fillMaxSize().background(base)){
        if(maxWidth>maxHeight&&maxWidth>=560.dp){
            Row(Modifier.fillMaxSize()){
                Column(Modifier.width(340.dp).fillMaxHeight().padding(horizontal=16.dp)){headerPart();nowPart();Spacer(Modifier.weight(1f));transportPart()}
                Box(Modifier.width(1.dp).fillMaxHeight().background(text.copy(alpha=.08f)))
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal=16.dp)){upNextPart();listPart()}
            }
        }else Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){headerPart();nowPart();upNextPart();listPart();transportPart()}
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
/** Where the lifted song will stay when released: a tinted, outlined slot in the list itself. */
@Composable private fun QueueLandingSlot(text:Color){
    val accent=Color(0xffc4f16d)
    Box(Modifier.fillMaxSize().padding(vertical=3.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha=.10f)).border(1.5.dp,accent.copy(alpha=.55f),RoundedCornerShape(14.dp)).semantics{contentDescription="Posição da música na fila"},contentAlignment=Alignment.CenterEnd){
        PlayerText("Fica aqui",accent.copy(alpha=.9f),11,true,Modifier.padding(end=56.dp))
    }
}
@Composable private fun QueueArtwork(track:JSONObject,size:Int){val context=LocalContext.current;val art=rememberTrackArt(context,track,192);Box(Modifier.size(size.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xff222222))){art?.let{Image(it.image,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}}}
/** Shuffle/repeat as round toggles beside "A seguir" (V2). */
@Composable private fun QueueToggle(kind:String,label:String,on:Boolean,text:Color,accent:Color,click:()->Unit){
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(if(on)accent.copy(alpha=.14f) else text.copy(alpha=.06f)).border(1.dp,if(on)accent else text.copy(alpha=.12f),RoundedCornerShape(22.dp)).semantics{stateDescription=if(on)"Ligado" else "Desligado"},contentAlignment=Alignment.Center){
        PlayerIcon(kind,label,if(on)accent else text.copy(alpha=.8f),40,onClick=click)
    }
}
