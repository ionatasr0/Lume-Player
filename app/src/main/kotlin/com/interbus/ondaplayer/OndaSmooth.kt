package com.interbus.ondaplayer

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.*
import kotlin.math.abs

internal val LocalPlayerMotion=staticCompositionLocalOf{true}
@Composable internal fun smoothMotion(requested:Boolean=true):Boolean {
    return requested&&ValueAnimator.areAnimatorsEnabled()
}
internal fun smoothSwipeDirection(distance:Float,width:Float,velocity:Float,density:Float):Int {
    if(!distance.isFinite()||!velocity.isFinite()||width<=0)return 0
    val committed=abs(distance)>=minOf(width*.28f,88*density)||(abs(distance)>=24*density&&abs(velocity)>=850*density&&distance*velocity>0)
    return if(!committed)0 else if(distance<0)1 else -1
}
internal fun smoothDirection(old:NativePlayback,id:String,queue:List<org.json.JSONObject>,hint:Int=0):Int {
    if(old.state.id.isBlank()||id==old.state.id)return 0
    if(hint!=0)return hint
    if(old.queue.map{it.optString("id")}!=queue.map{it.optString("id")})return 0
    return if(old.next?.optString("id")==id)1 else 0
}
internal data class SmoothFrame(val state:ExpandedPlayerState,val art:ImageBitmap?=null)
@Stable internal class SmoothDeckState(frame:SmoothFrame) {
    val shown=mutableStateOf(frame)
    val incoming=mutableStateOf<SmoothFrame?>(null)
    val incomingDirection=mutableIntStateOf(0)
    val offset=mutableFloatStateOf(0f)
    val width=mutableFloatStateOf(1f)
    val neutral=mutableFloatStateOf(1f)
    val neutralOld=mutableStateOf<SmoothFrame?>(null)
}

/** Presentation only. Each committed gesture sends one command; the service ID wins. */
@Composable internal fun SmoothTrackDeck(frame:SmoothFrame,previous:SmoothFrame?,next:SmoothFrame?,direction:Int,
    modifier:Modifier=Modifier,motion:Boolean=LocalPlayerMotion.current,onStep:(Int)->Unit,controller:SmoothDeckState?=null,content:@Composable (SmoothFrame)->Unit) {
    val density=LocalDensity.current.density;val scope=rememberCoroutineScope()
    val deck=controller?:remember{SmoothDeckState(frame)}
    var width by deck.width;var shown by deck.shown;var incoming by deck.incoming
    var incomingDirection by deck.incomingDirection;var offset by deck.offset;var neutral by deck.neutral
    var pending by remember{mutableIntStateOf(0)};var expected by remember{mutableStateOf("")}
    var job by remember{mutableStateOf<Job?>(null)}
    val latestStep by rememberUpdatedState(onStep);val latestFrame by rememberUpdatedState(frame)
    val latestPrevious by rememberUpdatedState(previous);val latestNext by rememberUpdatedState(next)
    suspend fun settle(target:Float){if(!motion){offset=target;return};Animatable(offset).animateTo(target,tween(240,easing=FastOutSlowInEasing)){offset=value}}
    SideEffect{if(shown.state.id==frame.state.id)shown=frame;if(incoming?.state?.id==frame.state.id)incoming=frame}
    LaunchedEffect(frame.state.id){
        job?.cancel()
        job=scope.launch{
            neutral=1f;deck.neutralOld.value=null
            if(shown.state.id!=frame.state.id){
                if(pending!=0&&expected==frame.state.id){val d=pending;shown=frame;offset+=d*width;pending=0;incoming=null;settle(0f)}
                else {pending=0;val d=direction
                    if(d!=0&&motion){incoming=frame;incomingDirection=d;settle(-d*width);shown=latestFrame;offset=0f;incoming=null}
                    else {val old=shown;shown=frame;incoming=null;offset=0f;if(motion){deck.neutralOld.value=old;neutral=0f;Animatable(0f).animateTo(1f,tween(200)){neutral=value};deck.neutralOld.value=null}}
                }
            }else if(incoming!=null){incoming=null;settle(0f)}
        }
    }
    Box(modifier.clipToBounds().onSizeChanged{width=it.width.toFloat().coerceAtLeast(1f)}.testTag("smooth-deck").pointerInput(motion){
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false)
            if(pending!=0)return@awaitEachGesture
            val tracker=VelocityTracker();tracker.addPosition(down.uptimeMillis,down.position)
            var total=androidx.compose.ui.geometry.Offset.Zero;var locked=false;var cancelled=false;var initialOffset=0f
            try {
            while(true){val event=awaitPointerEvent();val p=event.changes.firstOrNull{it.id==down.id}?:break
                if(p.isConsumed){cancelled=true;break};tracker.addPosition(p.uptimeMillis,p.position);if(!p.pressed)break
                total+=p.positionChange()
                if(!locked){if(abs(total.y)>viewConfiguration.touchSlop&&abs(total.y)>abs(total.x)){cancelled=true;break}
                    if(abs(total.x)>viewConfiguration.touchSlop&&abs(total.x)>abs(total.y)*1.2f){job?.cancel()
                        if(incoming!=null){shown=latestFrame;offset+=incomingDirection*width;incoming=null}
                        neutral=1f;deck.neutralOld.value=null;initialOffset=offset;locked=true}}
                if(locked){val neighbor=if(total.x<0)latestNext else latestPrevious;offset=((initialOffset+total.x)*(if(neighbor==null).18f else 1f)).coerceIn(-width,width);p.consume()}
            }
            if(locked){val d=if(cancelled)0 else smoothSwipeDirection(offset,width,tracker.calculateVelocity().x,density);val neighbor=if(d>0)latestNext else latestPrevious
                if(d!=0&&neighbor!=null&&neighbor.state.id!=shown.state.id){pending=d;expected=neighbor.state.id;latestStep(d);job=scope.launch{settle(-d*width);delay(1500);if(pending!=0){pending=0;settle(0f)}}}
                else job=scope.launch{settle(0f)}
            }
            } catch(cancel:CancellationException){if(locked){pending=0;job=scope.launch{settle(0f)}};throw cancel}
        }
    }){
        val left=if(incomingDirection<0&&incoming!=null)incoming else previous;val right=if(incomingDirection>0&&incoming!=null)incoming else next
        if(offset>0&&left!=null)Box(Modifier.fillMaxSize().graphicsLayer{translationX=offset-width}){content(left)}
        if(offset<0&&right!=null)Box(Modifier.fillMaxSize().graphicsLayer{translationX=offset+width}){content(right)}
        deck.neutralOld.value?.let{old->Box(Modifier.fillMaxSize().graphicsLayer{alpha=if(shown.art==null)1f-neutral else 1f}){content(old)}}
        Box(Modifier.fillMaxSize().graphicsLayer{translationX=offset;alpha=neutral}){content(shown)}
    }
}
internal object SmoothPlayerHandoff {
    data class Source(val rect:androidx.compose.ui.geometry.Rect,val cover:androidx.compose.ui.geometry.Rect,val frame:SmoothFrame,val background:Color=Color.Unspecified)
    var source:Source?=null
    var expanded by mutableStateOf(false)
    var lyricsOpen=false
}

@Composable internal fun SmoothCloseHandler(close:()->Unit){
    val activity=androidx.compose.ui.platform.LocalContext.current as? androidx.activity.ComponentActivity
    val current by rememberUpdatedState(close)
    DisposableEffect(activity){
        val callback=object:androidx.activity.OnBackPressedCallback(true){override fun handleOnBackPressed(){current()}}
        activity?.onBackPressedDispatcher?.addCallback(activity,callback)
        onDispose{callback.remove()}
    }
}

/** Metadata follows the very same fraction and frozen tuple as the artwork deck. */
@Composable internal fun SmoothDeckMetadata(deck:SmoothDeckState,previous:SmoothFrame?,next:SmoothFrame?,content:@Composable (ExpandedPlayerState)->Unit){
    val incoming=deck.incoming.value
    val left=if(deck.incomingDirection.intValue<0&&incoming!=null)incoming else previous
    val right=if(deck.incomingDirection.intValue>0&&incoming!=null)incoming else next
    val fraction=deck.offset.floatValue/deck.width.floatValue
    Box(Modifier.fillMaxWidth().clipToBounds()){
        if(fraction>0&&left!=null)Box(Modifier.fillMaxWidth().graphicsLayer{translationX=(fraction-1)*size.width}){content(left.state)}
        if(fraction<0&&right!=null)Box(Modifier.fillMaxWidth().graphicsLayer{translationX=(fraction+1)*size.width}){content(right.state)}
        deck.neutralOld.value?.let{old->Box(Modifier.fillMaxWidth().graphicsLayer{alpha=1f-deck.neutral.floatValue}){content(old.state)}}
        Box(Modifier.fillMaxWidth().graphicsLayer{translationX=fraction*size.width;alpha=deck.neutral.floatValue}){content(deck.shown.value.state)}
    }
}

/** Keep the queue mounted through its exit; the player underneath keeps its composition/state. */
@Composable internal fun SmoothQueueLayer(transition:MutableTransitionState<Boolean>,motion:Boolean,base:Color,content:@Composable ()->Unit){
    androidx.compose.animation.AnimatedVisibility(visibleState=transition,
        enter=androidx.compose.animation.slideInVertically(tween(if(motion)340 else 0,easing=LinearOutSlowInEasing)){it}+androidx.compose.animation.fadeIn(tween(if(motion)220 else 0)),
        exit=androidx.compose.animation.slideOutVertically(tween(if(motion)280 else 0,easing=FastOutSlowInEasing)){it}+androidx.compose.animation.fadeOut(tween(if(motion)240 else 0))){
        Box(Modifier.fillMaxSize().background(base).clickable(interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()},indication=null){}
            .pointerInput(transition.targetState){if(!transition.targetState)awaitPointerEventScope{while(true)awaitPointerEvent(PointerEventPass.Initial).changes.forEach{it.consume()}}}){content()}
    }
}
