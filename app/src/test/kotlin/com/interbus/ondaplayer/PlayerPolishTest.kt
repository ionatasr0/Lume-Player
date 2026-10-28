package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlayerPolishTest {
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun playback(id:String)=NativePlayback(ExpandedPlayerState(id,"Title $id",playing=true),JSONObject().put("id",id))
 private fun artwork(color:Int)=NativePlayerArt.Art(Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply{eraseColor(color)}.asImageBitmap(),Color(color))
 @Test fun delayedArtworkKeepsAnAtomicVisualAndLateCancelledLoadsCannotReplaceIt(){
  val red=artwork(android.graphics.Color.RED);val blue=artwork(android.graphics.Color.BLUE)
  val initial=CompletableDeferred<NativePlayerArt.Art?>();val slow=CompletableDeferred<NativePlayerArt.Art?>();val latest=CompletableDeferred<NativePlayerArt.Art?>()
  var state by mutableStateOf(playback("polish-a"));var visual:PlayerVisual?=null
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   val v=rememberPlayerVisual(LocalContext.current,state,32){track,_->when(track.optString("id")){"polish-a"->initial.await();"polish-b"->slow.await();else->latest.await()}}
   SideEffect{visual=v};PlayerText(v.frame.state.title,Color.White,18)
  }}
  ui.runOnIdle{initial.complete(red)};ui.waitForIdle();assertEquals("polish-a",visual!!.frame.state.id);assertSame(red.image,visual!!.frame.art)
  ui.runOnIdle{state=playback("polish-b")};ui.waitForIdle();assertEquals("polish-a",visual!!.frame.state.id);assertEquals(Color.Red,visual!!.accent)
  ui.runOnIdle{state=playback("polish-c");latest.complete(blue)};ui.waitForIdle();assertEquals("polish-c",visual!!.frame.state.id);assertSame(blue.image,visual!!.frame.art);assertEquals(Color.Blue,visual!!.accent)
  ui.runOnIdle{slow.complete(red)};ui.waitForIdle();assertEquals("polish-c",visual!!.frame.state.id);assertSame(blue.image,visual!!.frame.art)
 }
 @Test fun aResolvedMissingCoverMustNotKeepThePreviousTracksArtwork(){
  val red=artwork(android.graphics.Color.RED);var state by mutableStateOf(playback("missing-a"));var visual:PlayerVisual?=null
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   val v=rememberPlayerVisual(LocalContext.current,state,32){track,_->if(track.optString("id")=="missing-a")red else null};SideEffect{visual=v};PlayerText(v.frame.state.title,Color.White,18)
  }}
  ui.waitForIdle();ui.runOnIdle{state=playback("missing-b")};ui.waitForIdle();assertEquals("missing-b",visual!!.frame.state.id);assertNull(visual!!.frame.art);assertNull(visual!!.accent)
 }
 @Test fun hidingTheMiniHidesItsBackgroundAsWellAsTheControls(){
  try{
   SmoothPlayerHandoff.expanded=true
   ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
    Box(Modifier.fillMaxWidth().height(64.dp).background(Color.Blue)){NativeMiniplayer(ExpandedPlayerState("test","Title",playing=true),null,Color.White,Color.Black,Color.Green,{},{},{},{})}
   }}
   ui.waitForIdle();ui.runOnIdle{
    val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(image))
    assertEquals("No dark dock may remain behind the shared transition",android.graphics.Color.BLUE,image.getPixel(view.width/2,20));image.recycle()
   }
  }finally{SmoothPlayerHandoff.expanded=false}
 }
 @Test fun reversingTheVerticalFlingCancelsClosing(){
  assertFalse(playerShouldDismiss(260f,800f,-1800f,96f));assertTrue(playerShouldDismiss(260f,800f,0f,96f))
  assertFalse(playerShouldDismiss(50f,2400f,2200f,288f));assertTrue(playerShouldDismiss(180f,2400f,4000f,288f))
 }
 @Test fun queueRowsKeepTheirRealOrderAfterAnimatedReorderRemoveAndSelection(){
  var tracks by mutableStateOf(listOf("a","b","c").map{JSONObject().put("id",it).put("title","Song $it")});val selected=mutableListOf<String>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   NativeQueueScreen(NativePlayback(ExpandedPlayerState("a","Song a"),tracks.first(),tracks),Color.White,Color.Black,"Library",{},{},{},{selected.add(it.optString("id"))},{tracks=it})
  }}
  ui.onNodeWithContentDescription("Reordenar Song c").performClick();ui.onNodeWithText("Mover para cima").performClick();ui.waitForIdle();assertEquals(listOf("a","c","b"),tracks.map{it.optString("id")})
  ui.onNodeWithText("Song c").performClick();assertEquals(listOf("c"),selected)
  ui.onNodeWithContentDescription("Reordenar Song b").performClick();ui.onNodeWithText("Remover da fila").performClick();ui.waitForIdle();assertEquals(listOf("a","c"),tracks.map{it.optString("id")});ui.onNodeWithText("Song b").assertDoesNotExist()
 }
 @Test fun marqueeMovesOverflowingTitlesAndLeavesShortTitlesStill(){
  var title by mutableStateOf("Short")
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Box(Modifier.width(120.dp).height(44.dp).background(Color.Black)){PlayerMarquee(title,Color.White,20,true)}
  }}
  ui.waitForIdle();ui.onNodeWithText("Short").assertIsDisplayed();ui.mainClock.autoAdvance=false
  val longTitle="A complete and very long song title that must scroll automatically"
  ui.runOnIdle{title=longTitle;androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()};ui.mainClock.advanceTimeBy(64)
  ui.waitForIdle();ui.onNodeWithText(longTitle,useUnmergedTree=true).assertExists();val first=pixels()
  ui.mainClock.advanceTimeBy(2200);val moving=pixels();assertFalse("Overflow title must move after its reading delay",first.contentEquals(moving))
  ui.runOnIdle{title="Short";androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()};ui.mainClock.advanceTimeBy(64);val still=pixels()
  ui.mainClock.advanceTimeBy(2200);assertArrayEquals("Short titles must remain still",still,pixels())
  ui.mainClock.autoAdvance=true
 }
 private fun pixels():IntArray {var result=IntArray(0);ui.runOnIdle{
  val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));result=IntArray(view.width*view.height);bitmap.getPixels(result,0,view.width,0,0,view.width,view.height);bitmap.recycle()
 };return result}
 @Test fun selectingTheNextTrackDoesNotPublishAnArtificialPause(){
  val hub=NativePlayerSession.get(ui.activity)
  val old=playback("real-old").copy(queue=listOf(JSONObject().put("id","real-old"),JSONObject().put("id","real-next")))
  hub.state.value=old;hub.playTrack(old.queue[1],1)
  assertSame("The live projection must stay authoritative until the service acknowledges",old,hub.state.value)
  assertTrue(hub.state.value.state.playing);assertEquals("real-old",hub.state.value.state.id)
 }

}
