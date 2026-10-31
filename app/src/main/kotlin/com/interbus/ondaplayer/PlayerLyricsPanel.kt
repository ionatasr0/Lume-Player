package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*

internal data class PlayerLyricText(val text:String="",val source:String="",val loading:Boolean=true,val error:String="",val shift:Float=0f) {
    companion object {
        fun read(value:org.json.JSONObject,preferred:String="",shift:Float=0f):PlayerLyricText {
            val user=value.optJSONObject("user")?.optString("text").orEmpty()
            val candidates=listOf("sidecar" to (value.optString("sidecar") to "Arquivo LRC da pasta"),"synced" to (value.optString("synced") to "Letra embutida sincronizada"),"plain" to (value.optString("plain") to "Letra embutida"),"user" to (user to "Letra adicionada")).sortedBy{if(it.first==preferred)-1 else 0}.map{it.second}
            val selected=candidates.firstOrNull{entry->PlayerLyrics.parse(entry.first).any{it.text.isNotBlank()}}
            val warning=value.optString("message").ifBlank{value.optJSONArray("warnings")?.let{a->(0 until a.length()).map{a.optString(it)}.filter{it.isNotBlank()}.joinToString(" ")}.orEmpty()}
            return PlayerLyricText(selected?.first.orEmpty(),selected?.second.orEmpty(),false,warning,shift)
        }
    }
}

@Composable internal fun PlayerLyricsPanel(state:ExpandedPlayerState,art:ImageBitmap?,lyrics:PlayerLyricText,text:Color,
    modifier:Modifier=Modifier,seek:(Long)->Unit,action:(String)->Unit,bounds:(Rect)->Unit={},speed:Float=1f,advancing:Boolean=state.playing,header:Boolean=true) {
    val lines=remember(lyrics.text){PlayerLyrics.parse(lyrics.text)}
    // Interpolate only the presentation clock between real service snapshots. Never seek audio here.
    val clock=remember(state.id){mutableLongStateOf((state.position*1000).toLong())}
    LaunchedEffect(state.id,state.position,state.sampledAtMs,advancing,speed,state.duration,lines){
        val anchor=state.sampledAtMs.takeIf{it>0}?:SystemClock.elapsedRealtime();val start=(state.position*1000).toLong()
        if(lines.firstOrNull()?.time==null){clock.longValue=start;return@LaunchedEffect}
        do{
            val next=PlayerLyricClock.position(start,anchor,SystemClock.elapsedRealtime(),speed,advancing,(state.duration*1000).toLong())
            // A fresh service snapshot can land a few hundred ms behind the interpolated clock. Going back made the
            // highlight jump to the previous verse and return (the "piscadinha"); while playing, small steps back are ignored.
            clock.longValue=PlayerLyricClock.steady(clock.longValue,next,advancing)
            // Bateria: acorda só perto do próximo verso (ou do fim dele), não 30 vezes por segundo.
            if(!advancing)break;delay(PlayerLyricClock.wait(lines,clock.longValue+(lyrics.shift*1000).toLong(),speed))
        }while(isActive)
    }
    val cue by remember(lines,lyrics.shift){derivedStateOf{
        val position=clock.longValue+(lyrics.shift*1000).toLong();val index=PlayerLyrics.active(lines,position)
        index to (lines.getOrNull(index)?.rest?.let{position<it}?:true)
    }}
    val active=cue.first
    val list=key(state.id,lyrics.text){rememberLazyListState()}
    var positioned by remember(state.id,lyrics.text){mutableStateOf(active<0)}
    var follow by remember(state.id){mutableStateOf(true)}
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging,state.id){
        if(dragging)follow=false
        else if(!follow){delay(4000);snapshotFlow{list.isScrollInProgress}.first{!it};follow=true}
    }
    val motion=LocalPlayerMotion.current
    LaunchedEffect(state.id,lyrics.text,active,follow,motion){
        if(follow&&active>=0){
            snapshotFlow{list.layoutInfo.viewportSize.height}.first{it>0}
            val item=list.layoutInfo.visibleItemsInfo.firstOrNull{it.index==active}
            if(!positioned||!motion){list.scrollToItem(active);positioned=true}
            else if(item!=null)list.animateScrollBy(item.offset.toFloat(),tween(320,easing=LinearOutSlowInEasing))
            else list.animateScrollToItem(active)
        }
    }
    val linesAlpha by animateFloatAsState(if(active<0||positioned)1f else 0f,tween(if(motion)160 else 0),label="Lyrics ready")
    BoxWithConstraints(modifier.fillMaxSize()) {
    val compact=maxHeight<350.dp||maxWidth<280.dp
    // Horizontal (sem cabeçalho) ou tela baixa: verso menor, mesmo peso 800, para caberem mais linhas sem cortar.
    val tight=!header||maxHeight<420.dp
    val verseSize=if(tight)24 else 30;val verseLine=if(tight)31 else 38;val versePad=if(tight)6.dp else 9.dp
    Column(Modifier.fillMaxSize()) {
        // Horizontal: the title and cover are already on the other side, so the lyrics start right away.
        if(header)Row(Modifier.fillMaxWidth().padding(top=if(compact)4.dp else 24.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
            PlayerArtwork(art,state.title,Modifier.size(if(compact)56.dp else 112.dp),if(compact)56.dp else 112.dp,text)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                PlayerMarquee(state.title,text,if(compact)18 else 28,true)
                PlayerText(state.artist,text.copy(alpha=.65f),if(compact)12 else 16)
                if(!compact&&state.quality.isNotBlank())Box(Modifier.clickable(onClickLabel="Informações da faixa"){action("info")}.clip(RoundedCornerShape(20.dp)).background(text.copy(alpha=.1f)).padding(horizontal=9.dp,vertical=5.dp)){PlayerText(state.quality,text.copy(alpha=.7f),10)}
            }
            if(!compact)PlayerIcon(if(state.favorite)"heart-filled" else "heart","Favorito",text){action("favorite")}
        }
        // V2: o X de voltar à capa fica no topo, no lugar do botão Letras; aqui ficam .LRC e Mais opções lado a lado.
        Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically) {
            if(compact&&header)PlayerIcon(if(state.favorite)"heart-filled" else "heart","Favorito",text){action("favorite")}
            else {ToolGlyph("wave",text.copy(alpha=.65f),Modifier.size(18.dp));Spacer(Modifier.width(8.dp))}
            PlayerText("LETRAS",text.copy(alpha=.65f),if(compact)9 else 13,true,Modifier.weight(1f))
            // Horizontal: Acompanhar/Compartilhar sobe para esta linha e devolve a altura às letras.
            if(!header)PlayerToolButton(if(!follow)"Acompanhar" else "Compartilhar",text){if(!follow)follow=true else action("share-lyrics")}
            Box(Modifier.size(48.dp,44.dp).clickable(role=androidx.compose.ui.semantics.Role.Button,onClickLabel="Letras da música"){action("lyrics-options")}.semantics{contentDescription="Letras da música: arquivo, sincronia e fonte"},contentAlignment=Alignment.Center){PlayerText(".LRC",text,13,true)}
            PlayerIcon("more","Mais opções",text){action("more")}
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned{bounds(it.boundsInRoot())}) {
            // O verso ativo fica abaixo do esmaecido do topo, mesmo em alturas pequenas.
            val anchor=if(tight)maxHeight*.3f else maxHeight*.25f
            when {
                lyrics.loading->PlayerText("Carregando letras…",text.copy(alpha=.6f),16)
                lines.isEmpty()->Column {PlayerText(lyrics.error.ifBlank{"Nenhuma letra disponível para esta música."},text.copy(alpha=.65f),16);PlayerToolButton("Adicionar letra",text){action("lyrics-options")}}
                else->LazyColumn(state=list,modifier=Modifier.fillMaxSize().graphicsLayer{alpha=linesAlpha;compositingStrategy=CompositingStrategy.Offscreen}.drawWithContent{drawContent();drawRect(Brush.verticalGradient(0f to Color.Transparent,.08f to Color.Black,.84f to Color.Black,1f to Color.Transparent),blendMode=BlendMode.DstIn)},contentPadding=PaddingValues(top=anchor,bottom=maxHeight*.75f)) {
                    itemsIndexed(lines){i,line->
                        val color by animateColorAsState(if((i==active&&cue.second)||line.time==null)text else text.copy(alpha=.32f),tween(if(motion)260 else 0,easing=androidx.compose.animation.core.FastOutSlowInEasing),label="Verse emphasis")
                        // Inter Tight is a variable font: the weight must be set as a variation (800), or it stays thin.
                        BasicText(line.text,style=TextStyle(color=color,fontFamily=PlTitle,fontSize=verseSize.sp,fontWeight=FontWeight.ExtraBold,lineHeight=verseLine.sp,letterSpacing=(-0.4).sp),modifier=Modifier.fillMaxWidth().clickable(interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()},indication=null,enabled=line.time!=null,onClickLabel="Ir para este verso"){line.time?.let{seek((it-lyrics.shift*1000).toLong().coerceAtLeast(0))};follow=true}.padding(vertical=versePad))
                    }
                }
            }
        }
        if(header)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){PlayerToolButton(if(!follow)"Acompanhar" else "Compartilhar trecho",text){if(!follow)follow=true else action("share-lyrics")}}
        PlayerText(lyrics.source,text.copy(alpha=.55f),9,modifier=Modifier.padding(bottom=4.dp))
    }
    }
}

@Composable internal fun PlayerToolButton(label:String,color:Color,click:()->Unit) {
    Box(Modifier.heightIn(min=44.dp).clip(RoundedCornerShape(14.dp)).clickable(interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()},indication=null,onClickLabel=label,onClick=click).padding(10.dp),contentAlignment=Alignment.Center){PlayerText(label,color,13)}
}

