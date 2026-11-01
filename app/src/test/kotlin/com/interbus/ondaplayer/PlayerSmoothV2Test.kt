package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.*
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlayerSmoothV2Test{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun track(id:String)=JSONObject().put("id",id).put("title","Song $id").put("artist","Artist")
 @Test fun dragFollowsTheFingerBeforeCrossingAndCommitsOnlyOnceOnDrop(){
  var queue by mutableStateOf(listOf("a","b","c","d").map(::track));val commits=mutableListOf<List<String>>();var selected=0
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   NativeQueueScreen(NativePlayback(ExpandedPlayerState("a","Song a"),queue.first(),queue),Color.White,Color.Black,"Library",{},{},{},{selected++},{value->commits.add(value.map{it.optString("id")});queue=value})
  }}
  ui.waitForIdle();val handle=ui.onNodeWithContentDescription("Reordenar Song b");val before=handle.getUnclippedBoundsInRoot().top.value
  ui.mainClock.autoAdvance=false
  handle.performTouchInput{down(center);moveBy(Offset(0f,20f),100)};ui.mainClock.advanceTimeBy(32)
  val after=ui.onNodeWithContentDescription("Reordenar Song b").getUnclippedBoundsInRoot().top.value
  assertEquals("The lifted row must follow each pixel, before swapping",20f,after-before,3f);assertTrue(commits.isEmpty())
  handle.performTouchInput{moveBy(Offset(0f,85f),160)};ui.mainClock.advanceTimeBy(32)
  handle.performTouchInput{up()};ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle()
  assertEquals(listOf(listOf("a","c","d","b")),commits);assertEquals(0,selected)
  ui.onNodeWithContentDescription("Reordenar Song b").performTouchInput{down(center);moveBy(Offset(0f,-90f),160);cancel()}
  ui.waitForIdle();assertEquals(1,commits.size);assertEquals(listOf("a","c","d","b"),queue.map{it.optString("id")})
 }
 @Test fun upwardDragKeepsTouchAcrossRowsAndCanImmediatelyReverse(){
  var queue by mutableStateOf(listOf("a","b","c","d","e").map(::track));val commits=mutableListOf<List<String>>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   NativeQueueScreen(NativePlayback(ExpandedPlayerState("a","Song a",position=42f),queue.first(),queue),Color.White,Color.Black,"Library",{},{},{},{},{value->commits.add(value.map{it.optString("id")});queue=value})
  }}
  ui.waitForIdle();ui.mainClock.autoAdvance=false
  val handle=ui.onNodeWithContentDescription("Reordenar Song e")
  handle.performTouchInput{down(center);moveBy(Offset(0f,-35f),100)};ui.mainClock.advanceTimeBy(32)
  repeat(4){handle.performTouchInput{moveBy(Offset(0f,-35f),80)};ui.mainClock.advanceTimeBy(32)}
  assertTrue(commits.isEmpty());handle.performTouchInput{up()};ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle()
  assertEquals(listOf("a","e","b","c","d"),queue.map{it.optString("id")})
  ui.onNodeWithContentDescription("Reordenar Song e").performTouchInput{down(center);moveBy(Offset(0f,130f),200);up()}
  ui.waitForIdle();assertEquals(2,commits.size);assertEquals("a",queue.first().optString("id"));assertTrue(queue.indexOfFirst{it.optString("id")=="e"}>1)
 }
 @Test fun queueAutoScrollsWhileTheFingerWaitsAtTheEdge(){
  val queue=(0..80).map{track("$it")};val commits=mutableListOf<List<JSONObject>>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   NativeQueueScreen(NativePlayback(ExpandedPlayerState("0","Song 0"),queue.first(),queue),Color.White,Color.Black,"Library",{},{},{},{},{commits.add(it)})
  }}
  ui.waitForIdle();ui.mainClock.autoAdvance=false
  val handle=ui.onNodeWithContentDescription("Reordenar Song 4")
  handle.performTouchInput{down(center);moveBy(Offset(0f,260f),300)};ui.mainClock.advanceTimeBy(800)
  handle.performTouchInput{up()};ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle()
  assertEquals(1,commits.size);assertTrue(commits.single().indexOfFirst{it.optString("id")=="4"}>8)
 }
 @Test fun queueAutoScrollsUpWithoutLosingTheCapturedHandle(){
  val queue=(0..80).map{track("$it")};val commits=mutableListOf<List<JSONObject>>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   NativeQueueScreen(NativePlayback(ExpandedPlayerState("0","Song 0"),queue.first(),queue),Color.White,Color.Black,"Library",{},{},{},{},{commits.add(it)})
  }}
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(40);ui.waitForIdle();ui.mainClock.autoAdvance=false
  val handle=ui.onNodeWithContentDescription("Reordenar Song 43")
  handle.performTouchInput{down(center);moveBy(Offset(0f,-175f),300)};ui.mainClock.advanceTimeBy(800)
  handle.performTouchInput{up()};ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle()
  assertEquals(1,commits.size);assertTrue(commits.single().indexOfFirst{it.optString("id")=="43"}<39);assertEquals("0",commits.single().first().optString("id"))
 }
 @Test fun acknowledgementWithChangedNeighborsNeverExposesAnEmptyCoverFrame(){
  var frame by mutableStateOf(SmoothFrame(ExpandedPlayerState("b","B")))
  var previous by mutableStateOf<SmoothFrame?>(SmoothFrame(ExpandedPlayerState("a","A")))
  var next by mutableStateOf<SmoothFrame?>(SmoothFrame(ExpandedPlayerState("c","C")))
  val steps=mutableListOf<Int>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Box(Modifier.size(300.dp).background(Color.Magenta)){
    SmoothTrackDeck(frame,previous,next,1,Modifier.fillMaxSize(),true,{steps.add(it)}){f->Box(Modifier.fillMaxSize().background(if(f.state.id=="b")Color.Red else Color.Blue))}
   }
  }}
  ui.waitForIdle();ui.mainClock.autoAdvance=false
  ui.onNodeWithTag("smooth-deck").performTouchInput{swipe(Offset(260f,120f),Offset(140f,120f),350)}
  ui.mainClock.advanceTimeBy(48)
  ui.runOnIdle{frame=SmoothFrame(ExpandedPlayerState("c","C confirmed"));previous=null;next=null;androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()}
  repeat(18){ui.mainClock.advanceTimeBy(16);ui.runOnIdle{
   val v=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b))
   for(x in listOf(30,150,270)){val pixel=b.getPixel(x,120);assertTrue("No transparent/black flash on frame $it at $x",pixel==android.graphics.Color.RED||pixel==android.graphics.Color.BLUE)};b.recycle()
  }}
  assertEquals(listOf(1),steps);ui.mainClock.autoAdvance=true
 }
 @Test fun everySwipeWorksNotOnlyTheFirst(){
  // Bug: after the first swipe the deck already showed the new cover when the service confirmed it, so its
  // "pending" step was never cleared and every later swipe was ignored.
  val ids=listOf("a","b","c","d","e")
  var index by mutableStateOf(1)
  val steps=mutableListOf<Int>()
  fun at(i:Int)=ids.getOrNull(i)?.let{SmoothFrame(ExpandedPlayerState(it,it.uppercase()))}
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Box(Modifier.size(300.dp)){
    SmoothTrackDeck(at(index)!!,at(index-1),at(index+1),0,Modifier.fillMaxSize(),true,{steps.add(it);index+=it}){f->Box(Modifier.fillMaxSize().background(Color.Red))}
   }
  }}
  ui.waitForIdle()
  ui.onNodeWithTag("smooth-deck").performTouchInput{swipe(Offset(260f,120f),Offset(40f,120f),250)};ui.waitForIdle()
  ui.onNodeWithTag("smooth-deck").performTouchInput{swipe(Offset(260f,120f),Offset(40f,120f),250)};ui.waitForIdle()
  ui.onNodeWithTag("smooth-deck").performTouchInput{swipe(Offset(40f,120f),Offset(260f,120f),250)};ui.waitForIdle()
  assertEquals(listOf(1,1,-1),steps)
  ui.runOnIdle{assertEquals(2,index)}
 }
 @Test fun aFailedResolutionUpgradeKeepsTheKnownCoverOfTheSameFile(){
  val image=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.RED)}.asImageBitmap()
  val art=NativePlayerArt.Art(image,Color.Red);var visual:PlayerVisual?=null
  val playback=NativePlayback(ExpandedPlayerState("cached","Cached"),track("cached"))
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   val v=rememberPlayerVisual(LocalContext.current,playback,1024,cached={art}){_,_->null};SideEffect{visual=v};PlayerText(v.frame.state.title,Color.White,16)
  }}
  ui.waitForIdle();assertSame(image,visual!!.frame.art);assertEquals(Color.Red,visual!!.accent)
 }
 @Test fun marqueeKeepsMovingAcrossPlaybackRecompositions(){
  var tick by mutableIntStateOf(0);val title="A very long uninterrupted track title that needs a continuous scroll across the player"
  ui.mainClock.autoAdvance=false
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Column(Modifier.width(130.dp).background(Color.Black)){PlayerMarquee(title,Color.White,20,true);PlayerText("$tick",Color.Black,10)}
  }}
  ui.mainClock.advanceTimeBy(64);ui.waitForIdle();ui.mainClock.advanceTimeBy(1200);var previous=pixels()
  repeat(5){ui.runOnIdle{tick++};ui.mainClock.advanceTimeBy(200);val current=pixels();assertFalse("Position snapshots must not restart or freeze the marquee (tick $it)",previous.contentEquals(current));previous=current}
  ui.mainClock.autoAdvance=true
 }
 @Test fun lyricsHaveAnExplicitCloseActionWithoutSeekingOrPausing(){
  val actions=mutableListOf<String>();val seeks=mutableListOf<Long>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   PlayerLyricsPanel(ExpandedPlayerState("a","Song","Artist"),null,PlayerLyricText("[00:00]Verse","LRC",false),Color.White,seek={seeks.add(it)},action={actions.add(it)})
  }}
  // V2: o X de voltar à capa mora no topo do player (no lugar de Letras); aqui ficam .LRC e Mais opções.
  ui.onNodeWithContentDescription("Mais opções").performClick();ui.onNodeWithText(".LRC").performClick();ui.onNodeWithContentDescription("Voltar à capa").assertDoesNotExist();assertEquals(listOf("more","lyrics-options"),actions);assertTrue(seeks.isEmpty())
 }
 @Test fun nativeTabMotionDoesNotChangeTheViewportAndHonorsDisabledMotion(){
  ui.runOnIdle{
   val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val left=view.left;val width=view.width;val motion=NativeTabMotion()
   motion.update(view,false,null);motion.update(view,true,JSONObject().put("id","one").put("motion",true).put("direction",1).put("duration",220))
   assertTrue(view.translationX>0);assertEquals(left,view.left);assertEquals(width,view.width)
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
   assertEquals(0f,view.translationX,.1f);assertEquals(1f,view.alpha,.01f)
   motion.update(view,false,null);motion.update(view,true,JSONObject().put("id","two").put("motion",false).put("direction",-1))
   assertEquals(0f,view.translationX,0f);assertEquals(1f,view.alpha,0f)
  }
 }
 @Test fun enteringALibraryCategoryAnimatesContentWithoutChangingItsFinalMargin(){
  val model=LibraryPresentationModel();model.submit(LibraryFixture.hub())
  var data by mutableStateOf(model.state.value!!.copy(motion=true))
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(data,{null},{_,_->},{})}}
  ui.waitForIdle();ui.mainClock.autoAdvance=false
  ui.runOnIdle{data=data.copy(hub=false,title="Seu acervo",filter="all",items=emptyMap(),total=0);androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()}
  ui.mainClock.advanceTimeBy(32);ui.onNodeWithText("Seu acervo").assertExists()
  val entering=pixels()
  ui.mainClock.advanceTimeBy(300);ui.waitForIdle()
  val settled=pixels();val width=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).width
  fun leftInk(pixels:IntArray):Int=(0 until width).firstOrNull{x->(0 until 85).any{y->val c=pixels[y*width+x];android.graphics.Color.red(c)>210&&android.graphics.Color.green(c)>210&&android.graphics.Color.blue(c)>210}}?:width
  assertTrue("Rendered content must slide while the layout margin stays fixed: ${leftInk(entering)} -> ${leftInk(settled)}",leftInk(entering)>leftInk(settled)+3)
  assertEquals(20f,ui.onNodeWithText("Seu acervo").getUnclippedBoundsInRoot().left.value,1f);ui.mainClock.autoAdvance=true
 }
 @Test fun lyricClockAccountsForSampleAgeSpeedBufferingSeekAndStaleSamples(){
  assertEquals(10750L,PlayerLyricClock.position(10000,1000,1500,1.5f,true))
  assertEquals(10000L,PlayerLyricClock.position(10000,1000,1500,1.5f,false))
  assertEquals(300L,PlayerLyricClock.position(100,2000,2200,1f,true))
  assertEquals(11500L,PlayerLyricClock.position(10000,1000,100000,1f,true))
  assertEquals(10000L,PlayerLyricClock.position(10000,2000,1000,1f,true))
 }
 @Test fun lyricClockIgnoresSmallStepsBackWhilePlayingButFollowsSeeks(){
  assertEquals("snapshot atrasado não faz o verso voltar",12000L,PlayerLyricClock.steady(12000,11600,true))
  assertEquals("busca para trás é seguida",5000L,PlayerLyricClock.steady(12000,5000,true))
  assertEquals("avançar sempre segue",12500L,PlayerLyricClock.steady(12000,12500,true))
  assertEquals("pausado segue o serviço",11600L,PlayerLyricClock.steady(12000,11600,false))
 }
 @Test fun qualityComesFromRealFileHeadersAndNeverInventsDepth(){
  for((file,label)in listOf("flac-16-44100.flac" to "FLAC • 44.1 kHz • 16 bits","flac-24-96000.flac" to "FLAC • 96 kHz • 24 bits")){
   val info=File(System.getProperty("onda.projectDir"),"tests/fixtures/flac/$file").inputStream().use{AudioFileProbe.inspect(it)}!!
   val track=JSONObject().put("format",info.format).put("sampleRate",info.sampleRate).put("bitDepth",info.bitDepth)
   assertEquals(label,PlayerAudioQuality.label(track));assertEquals(label,neighborFrame(track,null)!!.state.quality)
  }
  assertEquals("MP3 • 44.1 kHz",PlayerAudioQuality.label(JSONObject().put("format","mp3").put("sampleRate",44100)))
  assertEquals("FLAC",PlayerAudioQuality.label(JSONObject().put("format","flac")))
 }
 private fun pixels():IntArray{var result=IntArray(0);ui.runOnUiThread{val v=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b));result=IntArray(v.width*v.height);b.getPixels(result,0,v.width,0,0,v.width,v.height);b.recycle()};return result}
}
