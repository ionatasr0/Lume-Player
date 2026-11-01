package com.interbus.ondaplayer

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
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
internal data class SmoothFrame(val state:ExpandedPlayerState,val art:ImageBitmap?=null,val artReady:Boolean=true)
@Stable internal class SmoothDeckState(frame:SmoothFrame) {
    val shown=mutableStateOf(frame)
    val incoming=mutableStateOf<SmoothFrame?>(null)
    val incomingDirection=mutableIntStateOf(0)
    val offset=mutableFloatStateOf(0f)
    val width=mutableFloatStateOf(1f)
    val neutral=mutableFloatStateOf(1f)
    val neutralOld=mutableStateOf<SmoothFrame?>(null)
    val left=mutableStateOf<SmoothFrame?>(null)
    val right=mutableStateOf<SmoothFrame?>(null)
}

/** Freeze outgoing/neighbor slots through the acknowledgement; promote only at the same position. */
@Composable internal fun SmoothTrackDeck(frame:SmoothFrame,previous:SmoothFrame?,next:SmoothFrame?,direction:Int,
    modifier:Modifier=Modifier,motion:Boolean=LocalPlayerMotion.current,onStep:(Int)->Unit,controller:SmoothDeckState?=null,content:@Composable (SmoothFrame)->Unit) {
    val density=LocalDensity.current.density;val scope=rememberCoroutineScope()
    val deck=controller?:remember{SmoothDeckState(frame)}
    var width by deck.width;var shown by deck.shown;var incoming by deck.incoming
    var incomingDirection by deck.incomingDirection;var offset by deck.offset;var neutral by deck.neutral
    var pending by remember{mutableIntStateOf(0)};var expected by remember{mutableStateOf("")}
    var dragging by remember{mutableStateOf(false)}
    var frozenPrevious by remember{mutableStateOf(previous)};var frozenNext by remember{mutableStateOf(next)}
    var job by remember{mutableStateOf<Job?>(null)}
    val latestStep by rememberUpdatedState(onStep);val latestFrame by rememberUpdatedState(frame)
    val latestPrevious by rememberUpdatedState(previous);val latestNext by rememberUpdatedState(next)
    suspend fun settle(target:Float){if(!motion){offset=target;return};Animatable(offset).animateTo(target,tween(230,easing=FastOutSlowInEasing)){offset=value}}
    SideEffect{
        if(shown.state.id==frame.state.id)shown=frame
        if(incoming?.state?.id==frame.state.id)incoming=frame
        if(frozenPrevious?.state?.id==previous?.state?.id&&previous?.artReady==true)frozenPrevious=previous
        if(frozenNext?.state?.id==next?.state?.id&&next?.artReady==true)frozenNext=next
    }
    LaunchedEffect(frame.state.id){
        job?.cancel()
        job=scope.launch{
            // Finish the tuple already on screen before accepting another rapid skip. Replacing its
            // incoming slot halfway through a slide swapped visible covers/metadata under the same pixels.
            incoming?.let{interrupted->
                val side=incomingDirection
                settle(-side*width);ensureActive()
                shown=incoming?:interrupted;offset=0f;incoming=null
            }
            if(deck.neutralOld.value!=null&&neutral<1f){
                if(motion)Animatable(neutral).animateTo(1f,tween(160)){neutral=value} else neutral=1f
                ensureActive();deck.neutralOld.value=null
            }
            val target=latestFrame
            if(shown.state.id!=target.state.id){
                val d=if(pending!=0&&expected==target.state.id)pending else direction
                pending=0;expected=""
                if(d!=0&&motion){
                    incoming=target;incomingDirection=d;neutral=1f;deck.neutralOld.value=null
                    settle(-d*width)
                    ensureActive();shown=incoming?:target;offset=0f;incoming=null
                }else{
                    val old=shown;shown=target;incoming=null;offset=0f
                    if(motion){deck.neutralOld.value=old;neutral=0f;Animatable(0f).animateTo(1f,tween(200)){neutral=value};deck.neutralOld.value=null}
                }
            }
            // The track changed: the swipe that asked for it is answered. This used to run only when the deck still
            // had to move; after a swipe the deck is already on the new cover, so "pending" stayed set, the 1.5 s
            // fallback had just been cancelled above, and every later swipe was ignored (only the first one worked).
            pending=0;expected="";dragging=false
        }
    }
    Box(modifier.clipToBounds().onSizeChanged{width=it.width.toFloat().coerceAtLeast(1f)}.testTag("smooth-deck").pointerInput(motion){
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false)
            if(pending!=0)return@awaitEachGesture
            val tracker=VelocityTracker();tracker.addPosition(down.uptimeMillis,down.position)
            var total=androidx.compose.ui.geometry.Offset.Zero;var locked=false;var cancelled=false;var initialOffset=0f
            try{
                while(true){val event=awaitPointerEvent();val p=event.changes.firstOrNull{it.id==down.id}?:break
                    if(p.isConsumed){cancelled=true;break};tracker.addPosition(p.uptimeMillis,p.position);if(!p.pressed)break
                    total+=p.positionChange()
                    if(!locked){
                        if(abs(total.y)>viewConfiguration.touchSlop&&abs(total.y)>abs(total.x)){cancelled=true;break}
                        if(abs(total.x)>viewConfiguration.touchSlop&&abs(total.x)>abs(total.y)*1.2f){
                            job?.cancel()
                            // Rebase an interrupted transition without changing the pixels under the finger.
                            if(incoming!=null){shown=incoming!!;offset+=incomingDirection*width;incoming=null}
                            frozenPrevious=latestPrevious;frozenNext=latestNext;dragging=true
                            neutral=1f;deck.neutralOld.value=null;initialOffset=offset;locked=true
                        }
                    }
                    if(locked){val neighbor=if(total.x<0)frozenNext else frozenPrevious
                        offset=((initialOffset+total.x)*(if(neighbor==null||!neighbor.artReady).18f else 1f)).coerceIn(-width,width);p.consume()}
                }
                if(locked){dragging=false
                    val d=if(cancelled)0 else smoothSwipeDirection(total.x,width,tracker.calculateVelocity().x,density)
                    val neighbor=if(d>0)frozenNext else frozenPrevious
                    if(d!=0&&neighbor!=null&&neighbor.state.id!=shown.state.id){
                        pending=d;expected=neighbor.state.id
                        if(neighbor.artReady){incoming=neighbor;incomingDirection=d}
                        latestStep(d)
                        job=scope.launch{settle(if(neighbor.artReady)-d*width else 0f);delay(1500);if(pending!=0){pending=0;expected="";incoming=null;settle(0f)}}
                    }else job=scope.launch{settle(0f);incoming=null}
                }
            }catch(cancel:CancellationException){if(locked){dragging=false;pending=0;job=scope.launch{settle(0f);incoming=null}};throw cancel}
        }
    }){
        val frozen=dragging||pending!=0||incoming!=null||offset!=0f
        val left=if(incomingDirection<0&&incoming!=null)incoming else if(frozen)frozenPrevious else previous
        val right=if(incomingDirection>0&&incoming!=null)incoming else if(frozen)frozenNext else next
        SideEffect{deck.left.value=left;deck.right.value=right}
        if(offset>0&&left?.artReady==true)Box(Modifier.fillMaxSize().graphicsLayer{translationX=offset-width}){content(left)}
        if(offset<0&&right?.artReady==true)Box(Modifier.fillMaxSize().graphicsLayer{translationX=offset+width}){content(right)}
        deck.neutralOld.value?.let{old->Box(Modifier.fillMaxSize().graphicsLayer{alpha=1f}){content(old)}}
        Box(Modifier.fillMaxSize().graphicsLayer{translationX=offset;alpha=neutral}){content(shown)}
    }
}
internal object SmoothPlayerHandoff {
    data class Source(val rect:androidx.compose.ui.geometry.Rect,val cover:androidx.compose.ui.geometry.Rect,val frame:SmoothFrame,val background:Color=Color.Unspecified)
    var source:Source?=null
    var expanded by mutableStateOf(false)
    var playerVisible by mutableStateOf(false); private set
    private var playerOwner:Any?=null
    fun showPlayer(owner:Any){playerOwner=owner;playerVisible=true}
    fun hidePlayer(owner:Any):Boolean{
        if(playerOwner!==owner)return false
        playerOwner=null;playerVisible=false;return true
    }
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
    val left=deck.left.value?:previous
    val right=deck.right.value?:next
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
            .pointerInput(transition.targetState){if(!transition.targetState)awaitPointerEventScope{while(true)awaitPointerEvent(PointerEventPass.Initial).changes.forEach{it.consume()}}}){
            // O fundo da fila vai até as bordas (debaixo das barras); a lista recua delas.
            Box(Modifier.fillMaxSize().systemBarsPadding()){content()}}
    }
}

/**
 * Section swipe (Início ⇄ Biblioteca ⇄ Pastas…): commits on distance like before, and also on a short,
 * quick flick, using the same rule as the player cards. [onSwipe] receives 1 for a leftward swipe
 * (next screen) and -1 for a rightward one. Vertical scrolling keeps priority over sideways movement.
 */
internal fun Modifier.sectionSwipe(enabled:Boolean,onSwipe:(Int)->Unit):Modifier=if(!enabled)this else composed{
    val latest by rememberUpdatedState(onSwipe)
    pointerInput(Unit){
        awaitEachGesture{
            // Velocity is measured from the very first contact, so a short flick is recognised too.
            val down=awaitFirstDown(requireUnconsumed=false)
            val tracker=VelocityTracker();tracker.addPosition(down.uptimeMillis,down.position)
            var total=androidx.compose.ui.geometry.Offset.Zero;var locked=false
            while(true){
                val p=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                tracker.addPosition(p.uptimeMillis,p.position)
                if(!p.pressed)break
                if(p.isConsumed&&!locked)return@awaitEachGesture
                total+=p.positionChange()
                if(!locked){
                    if(abs(total.y)>viewConfiguration.touchSlop&&abs(total.y)>abs(total.x))return@awaitEachGesture
                    if(abs(total.x)>viewConfiguration.touchSlop&&abs(total.x)>abs(total.y)*1.2f)locked=true
                }
                if(locked)p.consume()
            }
            if(locked){val d=smoothSwipeDirection(total.x,size.width.toFloat(),tracker.calculateVelocity().x,density);if(d!=0)latest(d)}
        }
    }
}

