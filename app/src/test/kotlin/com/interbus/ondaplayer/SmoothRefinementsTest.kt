package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SmoothRefinementsTest {
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 @Test fun upwardMiniSwipeOpensOnceAndHorizontalSwipeDoesNotLeaveAPress(){
  val actions=mutableListOf<String>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Box(Modifier.height(64.dp)){NativeMiniplayer(ExpandedPlayerState("one","Real song","Artist",playing=true),null,Color.White,Color.Black,Color.Green,{actions.add(it)},{actions.add("open")},{actions.add("queue")},{actions.add("collapse")},next=SmoothFrame(ExpandedPlayerState("two","Next")))}
  }}
  ui.onNodeWithTag("smooth-deck",useUnmergedTree=true).performTouchInput{swipe(Offset(width*.5f,height*.8f),Offset(width*.5f,-90f),450)}
  ui.waitForIdle();assertEquals(listOf("open"),actions)
  ui.onNodeWithTag("smooth-deck",useUnmergedTree=true).performTouchInput{swipeLeft(durationMillis=450)}
  ui.waitForIdle();assertEquals(listOf("open","next"),actions)
  ui.onNodeWithContentDescription("Pausar").performClick();assertEquals("pause",actions.last())
 }
 @Test fun queueRemainsMountedDuringExitAndDoesNotRecreateUnderlyingPlayer(){
  val transition=MutableTransitionState(false);var entered=0;var disposed=0
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Box(Modifier.fillMaxSize()){
    DisposableEffect(Unit){entered++;onDispose{disposed++}}
    PlayerText("Underlying player",Color.White,20)
    SmoothQueueLayer(transition,true,Color.Black){PlayerText("Real queue",Color.White,24)}
   }
  }}
  ui.waitForIdle();ui.runOnIdle{transition.targetState=true};ui.waitForIdle()
  ui.onNodeWithText("Real queue").assertIsDisplayed();assertEquals(1,entered)
  ui.mainClock.autoAdvance=false;ui.runOnIdle{transition.targetState=false};ui.mainClock.advanceTimeBy(64)
  ui.onNodeWithText("Real queue").assertExists();assertEquals(0,disposed)
  ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle()
  ui.onNodeWithText("Real queue").assertDoesNotExist();ui.onNodeWithText("Underlying player").assertIsDisplayed();assertEquals(1,entered);assertEquals(0,disposed)
 }
 @Test fun nativeHomePaintsBehindMiniButLeavesNavigationVisibleAndTouchable(){
  ui.runOnIdle{
   val viewport=HomeContentViewport(ui.activity).apply{chrome=RectF(10f,520f,290f,585f);radius=24f}
   var taps=0;viewport.addView(View(ui.activity).apply{setBackgroundColor(android.graphics.Color.RED);setOnTouchListener{_,event->if(event.actionMasked==MotionEvent.ACTION_UP)taps++;true}},android.widget.FrameLayout.LayoutParams(-1,-1))
   viewport.measure(View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY));viewport.layout(0,0,300,600)
   val bitmap=Bitmap.createBitmap(300,600,Bitmap.Config.ARGB_8888);viewport.draw(Canvas(bitmap))
   assertEquals("Content behind the mini must remain painted",android.graphics.Color.RED,bitmap.getPixel(150,470))
   assertEquals("Navigation cutout must stay transparent",0,bitmap.getPixel(150,550))
   val down=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,150f,550f,0);assertFalse(viewport.dispatchTouchEvent(down));down.recycle()
   val contentDown=MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,150f,470f,0);assertTrue(viewport.dispatchTouchEvent(contentDown));contentDown.recycle()
   val up=MotionEvent.obtain(0,20,MotionEvent.ACTION_UP,150f,470f,0);viewport.dispatchTouchEvent(up);up.recycle();assertEquals(1,taps);bitmap.recycle()
  }
 }
 @Test fun lyricsFollowCurrentVerseAtAStableAnchorAndSeekingKeepsRealCallbacks(){
  var position by mutableFloatStateOf(2f);val seeks=mutableListOf<Long>()
  val lyrics=PlayerLyricText((0..25).joinToString("\n"){"[00:${it.toString().padStart(2,'0')}]Verse $it"},"Real embedded",false)
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   PlayerLyricsPanel(ExpandedPlayerState("song","Song","Artist",position=position,duration=40f),null,lyrics,Color.White,Modifier.fillMaxSize(),{seeks.add(it)},{},advancing=false)
  }}
  ui.waitForIdle();val first=ui.onNodeWithText("Verse 2").getUnclippedBoundsInRoot().top
  ui.runOnIdle{position=18f};ui.waitForIdle()
  val second=ui.onNodeWithText("Verse 18").getUnclippedBoundsInRoot().top
  assertTrue("Active verse anchor must not drift: $first / $second",kotlin.math.abs((first-second).value)<3f)
  ui.onNodeWithText("Verse 18").performClick();assertEquals(18000L,seeks.last())
  val list=ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
  list.performTouchInput{swipeUp(durationMillis=450)};ui.waitForIdle();ui.onNodeWithText("Acompanhar").assertIsDisplayed()
  ui.onNodeWithText("Acompanhar").performClick();ui.waitForIdle();ui.onNodeWithText("Verse 18").assertIsDisplayed()
 }
}
