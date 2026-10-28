package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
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
            val selected=candidates.firstOrNull{it.first.isNotBlank()}
            return PlayerLyricText(selected?.first.orEmpty(),selected?.second.orEmpty(),false,value.optString("message"),shift)
        }
    }
}

@Composable internal fun PlayerLyricsPanel(state:ExpandedPlayerState,art:ImageBitmap?,lyrics:PlayerLyricText,text:Color,
    modifier:Modifier=Modifier,seek:(Long)->Unit,action:(String)->Unit,bounds:(Rect)->Unit={}) {
    val lines=remember(lyrics.text){PlayerLyrics.parse(lyrics.text)}
    val lyricPosition=((state.position+lyrics.shift)*1000).toLong()
    val active=PlayerLyrics.active(lines,lyricPosition)
    val list=rememberLazyListState()
    var follow by remember(state.id){mutableStateOf(true)}
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging){if(dragging)follow=false}
    val motion=LocalPlayerMotion.current
    LaunchedEffect(state.id,active,follow,motion){if(follow&&active>=0){if(motion)list.animateScrollToItem((active-1).coerceAtLeast(0)) else list.scrollToItem((active-1).coerceAtLeast(0))}}
    BoxWithConstraints(modifier.fillMaxSize()) {
    val compact=maxHeight<350.dp||maxWidth<280.dp
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top=if(compact)4.dp else 24.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
            PlayerArtwork(art,state.title,Modifier.size(if(compact)56.dp else 112.dp),if(compact)56.dp else 112.dp,text)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                PlayerText(state.title,text,if(compact)18 else 28,true)
                PlayerText(state.artist,text.copy(alpha=.65f),if(compact)12 else 16)
                if(!compact&&state.quality.isNotBlank())Box(Modifier.clickable(onClickLabel="Informações da faixa"){action("info")}.clip(RoundedCornerShape(20.dp)).background(text.copy(alpha=.1f)).padding(horizontal=9.dp,vertical=5.dp)){PlayerText(state.quality,text.copy(alpha=.7f),10)}
            }
            if(!compact)PlayerIcon(if(state.favorite)"heart-filled" else "heart","Favorito",text){action("favorite")}
        }
        if(!compact)PlayerIcon("more","Mais opções",text){action("more")}
        Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically) {
            if(compact){PlayerIcon("more","Mais opções",text){action("more")};PlayerIcon(if(state.favorite)"heart-filled" else "heart","Favorito",text){action("favorite")}}
            else {ToolGlyph("wave",text.copy(alpha=.65f),Modifier.size(18.dp));Spacer(Modifier.width(8.dp))}
            PlayerText("LETRAS",text.copy(alpha=.65f),if(compact)9 else 13,true,Modifier.weight(1f))
            PlayerIcon("more","Opções das letras",text){action("lyrics-options")}
        }
        Box(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned{bounds(it.boundsInRoot())}) {
            when {
                lyrics.loading->PlayerText("Carregando letras…",text.copy(alpha=.6f),16)
                lines.isEmpty()->Column {PlayerText(lyrics.error.ifBlank{"Nenhuma letra disponível para esta música."},text.copy(alpha=.65f),16);PlayerToolButton("Adicionar letra",text){action("lyrics-options")}}
                else->LazyColumn(state=list,modifier=Modifier.fillMaxSize().graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}.drawWithContent{drawContent();drawRect(Brush.verticalGradient(0f to Color.Transparent,.08f to Color.Black,.84f to Color.Black,1f to Color.Transparent),blendMode=BlendMode.DstIn)},contentPadding=PaddingValues(bottom=80.dp)) {
                    itemsIndexed(lines){i,line->
                        val color by animateColorAsState(if((i==active&&(line.rest==null||lyricPosition<line.rest))||line.time==null)text else text.copy(alpha=.3f),tween(if(motion)180 else 0),label="Verse emphasis")
                        BasicText(line.text,style=TextStyle(color=color,fontFamily=FontFamily(Font(R.font.inter_tight)),fontSize=28.sp,fontWeight=FontWeight.Bold,lineHeight=36.sp),modifier=Modifier.fillMaxWidth().clickable(enabled=line.time!=null,onClickLabel="Ir para este verso"){line.time?.let{seek((it-lyrics.shift*1000).toLong().coerceAtLeast(0))};follow=true}.padding(vertical=9.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){PlayerToolButton(if(!follow)"Acompanhar" else "Compartilhar trecho",text){if(!follow)follow=true else action("share-lyrics")}}
        PlayerText(lyrics.source,text.copy(alpha=.55f),9,modifier=Modifier.padding(bottom=4.dp))
    }
    }
}

@Composable internal fun PlayerToolButton(label:String,color:Color,click:()->Unit) {
    Box(Modifier.heightIn(min=44.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel=label,onClick=click).padding(10.dp),contentAlignment=Alignment.Center){PlayerText(label,color,13)}
}
