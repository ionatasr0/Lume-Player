package com.interbus.ondaplayer

import androidx.compose.animation.Crossfade
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.isActive
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToLong

/** Presentation snapshot only: transport remains in PlaybackService. All times are seconds. */
internal data class ExpandedPlayerState(
    val id:String="",val title:String="",val artist:String="",val quality:String="",
    val playing:Boolean=false,val favorite:Boolean=false,val shuffle:Boolean=false,val repeat:String="off",
    val position:Float=0f,val duration:Float=0f,val nextTitle:String="Fim da fila",val nextArtist:String="",val sampledAtMs:Long=0
) {
    companion object {
        fun read(snapshot:JSONObject,track:JSONObject,next:JSONObject?)=ExpandedPlayerState(
            snapshot.optString("id"),track.optString("title"),track.optString("artist"),PlayerAudioQuality.label(track),
            (snapshot.optBoolean("playing")||snapshot.optBoolean("buffering")),snapshot.optBoolean("favorite"),snapshot.optBoolean("shuffle"),snapshot.optString("repeat","off"),
            snapshot.optDouble("position",0.0).toFloat().takeIf{it.isFinite()}?.coerceAtLeast(0f)?:0f,
            snapshot.optDouble("duration",0.0).toFloat().takeIf{it.isFinite()}?.coerceAtLeast(0f)?:0f,
            next?.optString("title")?:"Fim da fila",next?.optString("artist").orEmpty(),snapshot.optLong("sampledAtMs"))
    }
}
internal fun playerSeekMillis(fraction:Float,duration:Float):Long =
    if(!fraction.isFinite()||!duration.isFinite()||duration<=0f)0 else (fraction.coerceIn(0f,1f)*duration*1000.0).roundToLong()
internal fun playerShouldDismiss(distance:Float,height:Float,velocity:Float,minDistance:Float):Boolean =
    velocity>=-1000f*maxOf(1f,minDistance/96f) &&
        (distance>=maxOf(minDistance,height*.18f)||(distance>=minDistance/3f&&velocity>1000f*maxOf(1f,minDistance/96f)))

private val PlayerFont=FontFamily(Font(R.font.inter))
private val PlayerTitleFont=FontFamily(Font(R.font.inter_tight))

/** Fixed viewport: only explicit overlays such as lyrics and queue may scroll. */
@Composable internal fun ExpandedPlayerScreen(
    state:ExpandedPlayerState,art:ImageBitmap?,nextArt:ImageBitmap?,background:Color,base:Color,text:Color,
    origin:String,motion:Boolean=true,onAction:(String)->Unit,onSeek:(Long)->Unit,onClose:()->Unit,
    lyrics:PlayerLyricText?=null,coverStyle:String="cover",previous:SmoothFrame?=null,next:SmoothFrame?=null,direction:Int=0,
    source:SmoothPlayerHandoff.Source?=null,alreadyExpanded:Boolean=false,active:Boolean=true,lyricsSpeed:Float=1f,lyricsAdvancing:Boolean=state.playing,visualFrame:SmoothFrame=SmoothFrame(state,art),foreground:Boolean=true,
    backdrop:ImageBitmap?=null,flat:Boolean=false,agora:Boolean=false
) {
    // Onda Agora: the Onda green (the light theme's darker green when the text is dark).
    val accent=if(!agora)null else if(text.luminance()>.5f)Color(0xffC5F06A) else Color(0xff47651B)
    val enabled=smoothMotion(motion)&&active;val density=LocalDensity.current;val scope=rememberCoroutineScope()
    val trackDeck=remember{SmoothDeckState(visualFrame)}
    SideEffect{if(lyrics!=null){trackDeck.shown.value=SmoothFrame(state,art);trackDeck.offset.floatValue=0f;trackDeck.incoming.value=null}}
    val expansion=remember{androidx.compose.animation.core.Animatable(if(enabled&&!alreadyExpanded)0f else 1f)}
    var drag by remember{mutableFloatStateOf(0f)};var dragging by remember{mutableStateOf(false)}
    var closing by remember{mutableStateOf(false)}
    var movementJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var seekBounds by remember{mutableStateOf(Rect.Zero)};var lyricsBounds by remember{mutableStateOf(Rect.Zero)}
    var artworkBounds by remember{mutableStateOf(Rect.Zero)};var rootPosition by remember{mutableStateOf(Offset.Zero)}
    var rootInRoot by remember{mutableStateOf(Offset.Zero)}
    var height by remember{mutableFloatStateOf(1f)}
    val currentClose by rememberUpdatedState(onClose)
    LaunchedEffect(Unit){expansion.animateTo(1f,tween(if(enabled)340 else 0,easing=androidx.compose.animation.core.FastOutSlowInEasing))}
    val progress=(expansion.value-drag/height).coerceIn(0f,1f)
    val latestProgress by rememberUpdatedState(progress)
    val heroScale by animateFloatAsState(if(state.playing)1f else .94f,tween(if(enabled)280 else 0),label="Shared cover scale")
    // Closing reveals the real miniplayer underneath from the first frame (it stays covered by the
    // opaque shrinking surface) and the surface fades out over its last stretch: when the transparent
    // Activity disappears the miniplayer is already drawn, so nothing blinks or pops in.
    val close:()->Unit={if(!closing){if(lyrics!=null)onAction("close-lyrics");closing=true;dragging=false;movementJob?.cancel();SmoothPlayerHandoff.expanded=false;movementJob=scope.launch{
        expansion.stop();expansion.snapTo(progress);drag=0f;expansion.animateTo(0f,tween(if(enabled)280 else 0,easing=androidx.compose.animation.core.FastOutSlowInEasing));currentClose()
    }}}
    val gestureClose by rememberUpdatedState(close)
    if(active&&lyrics==null)SmoothCloseHandler(close)
    CompositionLocalProvider(LocalPlayerMotion provides (enabled&&foreground)) {
    BoxWithConstraints(Modifier.fillMaxSize().testTag("compose-expanded").onGloballyPositioned {height=it.size.height.toFloat();rootPosition=it.localToWindow(Offset.Zero);rootInRoot=it.positionInRoot()}
        .then(if(!active)Modifier.clearAndSetSemantics{} else Modifier)
        .pointerInput(active){if(!active)awaitPointerEventScope{while(true)awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach{it.consume()}}}
        .pointerInput(enabled,lyrics!=null,active){
            if(!active)return@pointerInput
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                if(seekBounds.contains(down.position)||(lyrics!=null&&lyricsBounds.contains(down.position)))return@awaitEachGesture
                val velocity=VelocityTracker();velocity.addPosition(down.uptimeMillis,down.position)
                var total=Offset.Zero;var locked=false;var cancelled=false
                // Interrupt a return animation immediately. The live drag always owns its value.
                while(true){
                    val event=awaitPointerEvent();val p=event.changes.firstOrNull{it.id==down.id}?:break
                    if(p.isConsumed){cancelled=true;break};velocity.addPosition(p.uptimeMillis,p.position);if(!p.pressed)break
                    total+=p.positionChange()
                    if(!locked){
                        if(kotlin.math.abs(total.x)>viewConfiguration.touchSlop&&kotlin.math.abs(total.x)>kotlin.math.abs(total.y)){cancelled=true;break}
                        if(kotlin.math.abs(total.y)>viewConfiguration.touchSlop&&kotlin.math.abs(total.y)>kotlin.math.abs(total.x)*1.2f){locked=true;dragging=true;if(closing)SmoothPlayerHandoff.expanded=true;closing=false;movementJob?.cancel();scope.launch(start=kotlinx.coroutines.CoroutineStart.UNDISPATCHED){expansion.stop()}}
                    }
                    if(locked){drag=total.y.coerceIn(-height*(1f-expansion.value),height*expansion.value);p.consume()}
                }
                if(locked){dragging=false
                    if(!cancelled&&playerShouldDismiss(drag,height,velocity.calculateVelocity().y,96*density.density))gestureClose()
                    else {movementJob?.cancel();movementJob=scope.launch{val from=latestProgress;drag=0f;expansion.snapTo(from);expansion.animateTo(1f,tween(if(enabled)220 else 0))}}
                }
            }
        }) {
        val availableWidth=maxWidth;val availableHeight=maxHeight;val landscape=availableWidth>availableHeight;val compact=availableHeight<400.dp
        val handoff=source?.takeIf{it.rect.width>0&&it.cover.width>0&&it.rect.right<=constraints.maxWidth+80&&it.rect.bottom<=constraints.maxHeight+rootPosition.y+80}
        val from=handoff?.rect?.translate(-rootPosition)?:Rect(0f,height, constraints.maxWidth.toFloat(),height+1f)
        val full=Rect(0f,0f,constraints.maxWidth.toFloat(),height)
        val bounds=androidx.compose.ui.geometry.lerp(from,full,progress)
        val reveal=if(closing&&enabled)(progress/.22f).coerceIn(0f,1f) else 1f
        Canvas(Modifier.fillMaxSize().graphicsLayer{alpha=reveal}){
            val startColor=handoff?.background?.takeIf{it!=Color.Unspecified}?:base
            val corner=androidx.compose.ui.geometry.CornerRadius(24.dp.toPx()*(1-progress))
            val top=lerp(startColor,background,progress);val bottom=lerp(startColor,if(flat)background else base,progress)
            drawRoundRect(Brush.verticalGradient(listOf(top,bottom)),topLeft=bounds.topLeft,size=bounds.size,cornerRadius=corner)
            // Fundo do player › Dinâmico: the cover, blurred (a tiny copy stretched with bilinear filtering), under a scrim.
            if(backdrop!=null){
                val clip=Path().apply{addRoundRect(androidx.compose.ui.geometry.RoundRect(bounds,corner))}
                clipPath(clip){
                    val side=maxOf(bounds.width,bounds.height)
                    drawImage(backdrop,dstOffset=androidx.compose.ui.unit.IntOffset((bounds.center.x-side/2).toInt(),(bounds.center.y-side/2).toInt()),dstSize=androidx.compose.ui.unit.IntSize(side.toInt(),side.toInt()),alpha=progress,filterQuality=FilterQuality.High)
                    drawRect(Brush.verticalGradient(listOf(top.copy(alpha=.42f),bottom.copy(alpha=.82f))),topLeft=bounds.topLeft,size=bounds.size)
                }
            }
        }
        val hero=handoff!=null&&lyrics==null&&progress<.999f
        Column(Modifier.fillMaxSize().drawWithContent{clipRect(bounds.left,bounds.top,bounds.right,bounds.bottom){this@drawWithContent.drawContent()}}.graphicsLayer{alpha=((progress-.2f)/.8f).coerceIn(0f,1f)}.systemBarsPadding().padding(horizontal=20.dp)) {
            PlayerHeader(origin,text,onAction,close,compact,lyrics==null)
            val artwork:@Composable (Modifier,Dp)->Unit={modifier,side->
                Crossfade(lyrics!=null,modifier=modifier,animationSpec=tween(if(enabled)240 else 0),label="Cover lyrics") {showLyrics->
                    if(showLyrics)PlayerLyricsPanel(state,art,lyrics?:PlayerLyricText(),text,Modifier.fillMaxSize(),onSeek,onAction,bounds={lyricsBounds=it.translate(-rootInRoot)},speed=lyricsSpeed,advancing=lyricsAdvancing)
                    else SmoothTrackDeck(visualFrame,previous,next,direction,Modifier.fillMaxSize(),enabled,{onAction(if(it>0)"next" else "swipe-previous")},trackDeck){frame->
                        key(frame.state.id){PlayerArtwork(frame.art,frame.state.title,Modifier.fillMaxSize().graphicsLayer{alpha=if(hero)0f else 1f}.clickable(interactionSource=remember{MutableInteractionSource()},indication=null,onClickLabel="Informações da faixa"){onAction("info")},side,text,coverStyle=="vinyl",state.playing, dynamic=true){if(frame.state.id==state.id)artworkBounds=it.translate(-rootPosition)}}
                    }
                }
            }
            if(landscape){
                // Horizontal V2: cover on the left, controls on the right. With lyrics the controls move left and the
                // lyrics take the right side, under the Letras/X button that opened them.
                Crossfade(lyrics!=null,Modifier.weight(1f).fillMaxWidth(),animationSpec=tween(if(enabled)240 else 0),label="Landscape lyrics"){showLyrics->
                    Row(Modifier.fillMaxSize().padding(start=4.dp,end=4.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(32.dp)){
                        if(showLyrics){
                            // The cover stays visible next to the title while the lyrics use the right side.
                            PlayerDetails(state,nextArt,text,background,true,Modifier.weight(1f),onAction,onSeek,true,trackDeck,previous,next,cover=art,accent=accent){seekBounds=it.translate(-rootInRoot)}
                            PlayerLyricsPanel(state,art,lyrics?:PlayerLyricText(),text,Modifier.weight(1.15f).fillMaxHeight(),onSeek,onAction,bounds={lyricsBounds=it.translate(-rootInRoot)},speed=lyricsSpeed,advancing=lyricsAdvancing,header=false)
                        }else{
                            // The cover takes the full height it has (a square), so there is no empty margin on its left.
                            val side=(availableHeight-88.dp).coerceIn(160.dp,360.dp).coerceAtMost(availableWidth*.42f)
                            artwork(Modifier.size(side),side)
                            PlayerDetails(state,nextArt,text,background,compact,Modifier.weight(1f),onAction,onSeek,true,trackDeck,previous,next,accent=accent){seekBounds=it.translate(-rootInRoot)}
                        }
                    }
                }
            }else{
                artwork(Modifier.weight(1f).fillMaxWidth(),minOf(300.dp,availableWidth-40.dp,(availableHeight-340.dp).coerceAtLeast(64.dp)))
                // The wave stands still while paused, so it costs nothing then.
                if(accent!=null&&lyrics==null)AgoraWave(accent,state.playing&&enabled&&foreground,Modifier.padding(horizontal=0.dp),height=26.dp,periodMs=9000)
                PlayerDetails(state,nextArt,text,background,false,Modifier.fillMaxWidth().padding(bottom=16.dp),onAction,onSeek,lyrics==null,trackDeck,previous,next,accent=accent){seekBounds=it.translate(-rootInRoot)}
            }
        }
        if(hero){
            // One cover is drawn during the handoff, in the transparent Activity above the shell.
            val targetCover=if(artworkBounds.width>0)Rect(artworkBounds.center.x-artworkBounds.width*heroScale/2,artworkBounds.center.y-artworkBounds.height*heroScale/2,artworkBounds.center.x+artworkBounds.width*heroScale/2,artworkBounds.center.y+artworkBounds.height*heroScale/2) else handoff!!.cover.translate(-rootPosition)
            val cover=androidx.compose.ui.geometry.lerp(handoff!!.cover.translate(-rootPosition),targetCover,progress)
            Box(Modifier.offset{IntOffset(cover.left.toInt(),cover.top.toInt())}.size(with(density){cover.width.toDp()},with(density){cover.height.toDp()}).graphicsLayer{alpha=reveal}.clip(RoundedCornerShape((12+12*progress).dp)).background(text.copy(alpha=.04f))){
                val image=art?:handoff.frame.art?.takeIf{handoff.frame.state.id==state.id};if(image!=null)Image(image,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            }
        }
    }
    }
}

@Composable private fun PlayerHeader(origin:String,text:Color,action:(String)->Unit,close:()->Unit,compact:Boolean=false,showLyrics:Boolean=true) {
    Column(horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.padding(top=8.dp).size(36.dp,4.dp).background(text.copy(alpha=.3f),RoundedCornerShape(2.dp)))
        Row(Modifier.fillMaxWidth().height(if(compact)44.dp else 52.dp),verticalAlignment=Alignment.CenterVertically){
            PlayerIcon("down","Minimizar",text,onClick=close)
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                PlayerText("TOCANDO DE",text.copy(alpha=.65f),10)
                PlayerText(origin,text,13)
            }
            // Letras e o X de voltar à capa ocupam o mesmo lugar: o dedo que abriu as letras fecha no mesmo ponto.
            Box(Modifier.size(48.dp,44.dp).clip(RoundedCornerShape(22.dp)).background(text.copy(alpha=.12f)).clickable(interactionSource=remember{MutableInteractionSource()},indication=null,role=Role.Button,onClickLabel=if(showLyrics)"Letras" else "Voltar à capa"){action(if(showLyrics)"lyrics" else "close-lyrics")}.semantics{contentDescription=if(showLyrics)"Letras" else "Voltar à capa"},contentAlignment=Alignment.Center){
                Crossfade(showLyrics,animationSpec=tween(if(LocalPlayerMotion.current)160 else 0),label="Lyrics toggle"){letters->if(letters)PlayerText("Letras",text,10,true) else Canvas(Modifier.size(16.dp)){val st=2.dp.toPx();drawLine(text,Offset(0f,0f),Offset(size.width,size.height),st,StrokeCap.Round);drawLine(text,Offset(size.width,0f),Offset(0f,size.height),st,StrokeCap.Round)}}
            }
        }
    }
}
@Composable internal fun PlayerArtwork(art:ImageBitmap?,title:String,modifier:Modifier=Modifier,side:Dp=300.dp,tint:Color=Color.White,vinyl:Boolean=false,playing:Boolean=false,dynamic:Boolean=false,bounds:(Rect)->Unit={}) {
    var angle by remember{mutableFloatStateOf(0f)}
    val motion=LocalPlayerMotion.current
    LaunchedEffect(vinyl,playing,motion){if(vinyl&&playing&&motion){var last=withFrameNanos{it};while(true){withFrameNanos{now->angle=(angle+(now-last)/1000000000f*12f)%360f;last=now}}}}
    val coverScale by animateFloatAsState(if(dynamic&&!playing).94f else 1f,tween(if(motion)280 else 0),label="Playback cover scale")
    Box(modifier,contentAlignment=Alignment.Center){
        Box(Modifier.size(side).testTag("smooth-cover").onGloballyPositioned{bounds(it.boundsInWindow())}.graphicsLayer{scaleX=coverScale;scaleY=coverScale;rotationZ=if(vinyl)angle else 0f}.clip(if(vinyl)androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(24.dp)).background(if(vinyl)Color(0xff101010) else tint.copy(alpha=.04f)),contentAlignment=Alignment.Center){
            if(vinyl)Canvas(Modifier.fillMaxSize()){for(i in 2..18)drawCircle(Color.White.copy(alpha=.06f),size.minDimension*(.48f-i*.015f),style=Stroke(1.dp.toPx()))}
            val motion=LocalPlayerMotion.current
            Box(Modifier.fillMaxSize()){val image=art
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
            if(image!=null)Image(image,"Capa de $title",Modifier.fillMaxSize(if(vinyl).46f else 1f).clip(if(vinyl)androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(0.dp)),contentScale=ContentScale.Crop)
            else Canvas(Modifier.size(80.dp)){val p=Path().apply{moveTo(0f,size.height*.5f);cubicTo(size.width*.25f,-size.height*.4f,size.width*.25f,size.height*1.4f,size.width*.5f,size.height*.5f);cubicTo(size.width*.7f,-size.height*.3f,size.width*.8f,size.height*.2f,size.width,size.height*.3f)};drawPath(p,tint.copy(alpha=.5f),style=Stroke(6.dp.toPx(),cap=StrokeCap.Round))}
            }
            }
        }
    }
}
@Composable private fun PlayerDetails(s:ExpandedPlayerState,nextArt:ImageBitmap?,text:Color,background:Color,compact:Boolean,modifier:Modifier,action:(String)->Unit,seek:(Long)->Unit,showTrackInfo:Boolean=true,deck:SmoothDeckState,previous:SmoothFrame?,next:SmoothFrame?,cover:ImageBitmap?=null,accent:Color?=null,bounds:(Rect)->Unit) {
    Column(modifier) {
        if(showTrackInfo)SmoothDeckMetadata(deck,previous,next){s->Column{
        Row(Modifier.fillMaxWidth().height(if(cover!=null)72.dp else if(compact)52.dp else 44.dp),verticalAlignment=Alignment.CenterVertically){
            if(cover!=null){Image(cover,"Capa de ${s.title}",Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel="Informações da faixa"){action("info")},contentScale=ContentScale.Crop);Spacer(Modifier.width(14.dp))}
            Column(Modifier.weight(1f)) {
                PlayerMarquee(s.title,text,if(compact)22 else 27,true)
                if(compact)PlayerText(listOf(s.artist,s.quality).filter{it.isNotBlank()}.joinToString(" · "),text.copy(alpha=.75f),13)
            }
            PlayerIcon(if(s.favorite)"heart-filled" else "heart","Favorito",if(s.favorite&&accent!=null)accent else text){action("favorite")}
            PlayerIcon("more","Mais opções",text){action("more")}
        }
        if(!compact)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            PlayerText(s.artist,text.copy(alpha=.75f),15,modifier=Modifier.weight(1f,false))
            if(s.quality.isNotBlank())Box(Modifier.clickable(interactionSource=remember{MutableInteractionSource()},indication=null,onClickLabel="Informações da faixa"){action("info")}.background(text.copy(alpha=.1f),RoundedCornerShape(20.dp)).padding(horizontal=8.dp,vertical=3.dp)){PlayerText(s.quality,text.copy(alpha=.8f),10)}
        }
        }}
        Spacer(Modifier.height(if(compact)4.dp else 12.dp))
        PlayerProgress(s.id,s.position,s.duration,text,seek,bounds)
        Row(Modifier.fillMaxWidth().height(if(compact)54.dp else 86.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            PlayerIcon("shuffle","Aleatório",if(s.shuffle)text else text.copy(alpha=.55f)){action("shuffle")}
            PlayerIcon("previous","Anterior",text,onHold={if(it)action("hold-previous-start")}){action("previous")}
            PlayerIcon(if(s.playing)"pause" else "play",if(s.playing)"Pausar" else "Reproduzir",accent?:text,if(compact)54 else 66,true){action(if(s.playing)"pause" else "play")}
            PlayerIcon("next","Próxima",text,onHold={action(if(it)"hold-next-start" else "hold-next-end")}){action("next")}
            PlayerIcon(if(s.repeat=="one")"repeat-one" else "repeat","Repetir",if(s.repeat!="off")text else text.copy(alpha=.55f)){action("repeat")}
        }
        PlayerNext(s,nextArt,text,background,if(compact)44 else 66){action("queue")}
    }
}
@Composable internal fun PlayerProgress(id:String,position:Float,duration:Float,text:Color,onSeek:(Long)->Unit,bounds:(Rect)->Unit={}) {
    var scrubbing by remember(id){mutableStateOf(false)}
    var fraction by remember(id){mutableFloatStateOf(0f)}
    val progress=if(scrubbing)fraction else if(duration>0)(position/duration).coerceIn(0f,1f) else 0f
    Column {
        Box(Modifier.fillMaxWidth().height(28.dp).onGloballyPositioned{bounds(it.boundsInRoot())}
            .semantics {contentDescription="Progresso";progressBarRangeInfo=ProgressBarRangeInfo(progress,0f..1f);setProgress{onSeek(playerSeekMillis(it,duration));true}}
            .pointerInput(id,duration){detectHorizontalDragGestures(onDragStart={fraction=(it.x/size.width).coerceIn(0f,1f);scrubbing=true},onHorizontalDrag={change,_->fraction=(change.position.x/size.width).coerceIn(0f,1f)},onDragCancel={scrubbing=false},onDragEnd={onSeek(playerSeekMillis(fraction,duration));scrubbing=false})}
            .pointerInput(id,duration){detectTapGestures{onSeek(playerSeekMillis(it.x/size.width,duration))}},contentAlignment=Alignment.CenterStart){
            Box(Modifier.fillMaxWidth().height(4.dp).background(text.copy(alpha=.25f),RoundedCornerShape(2.dp)))
            Box(Modifier.fillMaxWidth(progress).height(4.dp).background(text,RoundedCornerShape(2.dp)))
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){PlayerText(clock(if(scrubbing)fraction*duration else position),text.copy(alpha=.65f),11);PlayerText(clock(duration),text.copy(alpha=.65f),11)}
    }
}
@Composable internal fun PlayerNext(s:ExpandedPlayerState,art:ImageBitmap?,text:Color,bg:Color,height:Int,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(22.dp)).background(text.copy(alpha=.08f)).clickable(interactionSource=remember{MutableInteractionSource()},indication=null,role=Role.Button,onClickLabel="Próximas músicas",onClick=onClick).semantics{contentDescription="Abrir fila"}.padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.size(if(height==44)28.dp else 44.dp).clip(RoundedCornerShape(10.dp)).background(bg)){if(art!=null)Image(art,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
        Column(Modifier.weight(1f)){PlayerText("PRÓXIMA FAIXA",text.copy(alpha=.6f),10);PlayerText(s.nextTitle,text,13,true);if(s.nextArtist.isNotBlank())PlayerText(s.nextArtist,text.copy(alpha=.6f),12)}
        ToolGlyph("queue",text,Modifier.size(22.dp))
    }
}
@Composable internal fun PlayerText(value:String,color:Color,size:Int,bold:Boolean=false,modifier:Modifier=Modifier) {
    BasicText(value,modifier,style=TextStyle(color=color,fontSize=size.sp,fontFamily=if(bold)PlayerTitleFont else PlayerFont,fontWeight=if(bold)FontWeight.ExtraBold else FontWeight.Normal,lineHeight=(size+4).sp),maxLines=1,overflow=TextOverflow.Ellipsis)
}
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun PlayerIcon(kind:String,label:String,color:Color,size:Int=44,filled:Boolean=false,onHold:((Boolean)->Unit)?=null,onClick:()->Unit) {
    val interaction=remember{MutableInteractionSource()}
    val clickPressed by interaction.collectIsPressedAsState()
    var holdPressed by remember{mutableStateOf(false)}
    val pressed=clickPressed
    val motion=LocalPlayerMotion.current
    val scale by animateFloatAsState(if(pressed&&motion).92f else 1f,tween(if(motion)140 else 0),label="Control press")
    val click by rememberUpdatedState(onClick);val hold by rememberUpdatedState(onHold)
    // Configurações 2.0: a long press reaches onHold(true) and the release onHold(false); a tap stays a click.
    // The release is only observed (Initial pass, nothing consumed), so parents keep their own gestures.
    val input=if(onHold==null)Modifier.clickable(interactionSource=interaction,indication=null,role=Role.Button,onClickLabel=label,onClick=onClick)
        else Modifier.pointerInput(Unit){awaitEachGesture{
                awaitFirstDown(requireUnconsumed=false)
                do{val event=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)}while(event.changes.any{it.pressed})
                if(holdPressed){holdPressed=false;hold?.invoke(false)}
            }}.combinedClickable(interactionSource=interaction,indication=null,role=Role.Button,onClickLabel=label,onLongClickLabel="Segurar",onLongClick={holdPressed=true;hold?.invoke(true)},onClick={click()})
    Box(Modifier.size(size.dp).graphicsLayer{scaleX=scale;scaleY=scale}.clip(RoundedCornerShape(100.dp)).background(if(filled)color else Color.Transparent).then(input).semantics{contentDescription=label},contentAlignment=Alignment.Center){
        val ink=if(filled){if(color.luminance()>.5f)Color.Black else Color.White}else color
        Crossfade(kind,animationSpec=tween(if(motion)140 else 0),label="Control state"){symbol->
        Canvas(Modifier.size(if(filled)26.dp else 22.dp)){
            val w=this.size.width;val h=this.size.height;val stroke=2.dp.toPx()
            fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(ink,Offset(x*w,y*h),Offset(a*w,b*h),stroke,StrokeCap.Round)
            fun triangle(left:Float,right:Float){drawPath(Path().apply{moveTo(left*w,.15f*h);lineTo(right*w,.5f*h);lineTo(left*w,.85f*h);close()},ink)}
            when(symbol){
                "play"->triangle(.2f,.85f)
                "pause"->{line(.35f,.2f,.35f,.8f);line(.65f,.2f,.65f,.8f)}
                "down"->{line(.2f,.35f,.5f,.65f);line(.5f,.65f,.8f,.35f)}
                "close"->{line(.2f,.2f,.8f,.8f);line(.8f,.2f,.2f,.8f)}
                "more"->listOf(.15f,.5f,.85f).forEach{drawCircle(ink,stroke,Offset(it*w,.5f*h))}
                "next"->{triangle(.1f,.75f);line(.85f,.15f,.85f,.85f)}
                "previous"->{triangle(.8f,.2f);line(.1f,.15f,.1f,.85f)}
                "heart","heart-filled"->{val p=Path().apply{moveTo(.5f*w,.9f*h);cubicTo(-.4f*w,.25f*h,.25f*w,-.1f*h,.5f*w,.25f*h);cubicTo(.75f*w,-.1f*h,1.4f*w,.25f*h,.5f*w,.9f*h)};if(symbol=="heart-filled")drawPath(p,ink)else drawPath(p,ink,style=Stroke(stroke))}
                "shuffle"->{line(.1f,.2f,.85f,.8f);line(.1f,.8f,.85f,.2f);line(.65f,.2f,.85f,.2f);line(.85f,.2f,.85f,.4f);line(.65f,.8f,.85f,.8f);line(.85f,.8f,.85f,.6f)}
                "queue"->{line(.1f,.2f,.9f,.2f);line(.1f,.5f,.9f,.5f);line(.1f,.8f,.6f,.8f)}
                else->{line(.15f,.3f,.85f,.3f);line(.85f,.3f,.7f,.15f);line(.15f,.7f,.85f,.7f);line(.15f,.7f,.3f,.85f);line(.85f,.3f,.85f,.55f);line(.15f,.7f,.15f,.45f);if(symbol=="repeat-one")drawCircle(ink,2.dp.toPx(),Offset(w*.5f,h*.5f))}
            }
        }
    }
    }
}
private fun clock(seconds:Float):String {val s=seconds.toInt().coerceAtLeast(0);return "%d:%02d".format(s/60,s%60)}

/** A frame-clock translation: progress/metadata snapshots cannot restart the title animation. */
@Composable internal fun PlayerMarquee(value:String,color:Color,size:Int,bold:Boolean=false,modifier:Modifier=Modifier){
    val motion=LocalPlayerMotion.current
    val density=LocalDensity.current.density
    var viewport by remember{mutableIntStateOf(0)}
    var textWidth by remember(value,size,bold){mutableIntStateOf(0)}
    var offset by remember(value){mutableFloatStateOf(0f)}
    val gap=36*density
    val overflow=textWidth>viewport&&viewport>0
    LaunchedEffect(value,overflow,viewport,textWidth,motion,density){
        offset=0f
        if(motion&&overflow){
            // Bateria: one pass, then a pause with no frames at all (before, the title redrew every frame forever).
            val cycle=textWidth+gap;var pause=650L
            while(kotlinx.coroutines.currentCoroutineContext().isActive){
                offset=0f;delay(pause);pause=2600L
                var last=withInfiniteAnimationFrameNanos{it};var moved=0f
                while(moved<cycle&&kotlinx.coroutines.currentCoroutineContext().isActive){withInfiniteAnimationFrameNanos{now->
                    val elapsed=((now-last)/1_000_000_000f).coerceIn(0f,.05f);last=now
                    moved+=elapsed*42*density;offset=moved.coerceAtMost(cycle)
                }}
            }
        }
    }
    val style=TextStyle(color=color,fontSize=size.sp,fontFamily=if(bold)PlayerTitleFont else PlayerFont,fontWeight=if(bold)FontWeight.ExtraBold else FontWeight.Normal,lineHeight=(size+4).sp)
    Box(modifier.fillMaxWidth().clipToBounds().onSizeChanged{viewport=it.width}){
        BasicText(value,Modifier.graphicsLayer{translationX=if(motion&&overflow)-offset else 0f}.then(if(motion)Modifier.wrapContentWidth(Alignment.Start,unbounded=true)else Modifier.fillMaxWidth()),style=style,maxLines=1,softWrap=false,overflow=if(motion)TextOverflow.Clip else TextOverflow.Ellipsis,onTextLayout={textWidth=it.size.width})
        if(motion&&overflow)BasicText(value,Modifier.graphicsLayer{translationX=textWidth+gap-offset}.wrapContentWidth(Alignment.Start,unbounded=true).clearAndSetSemantics{},style=style,maxLines=1,softWrap=false)
    }
}
