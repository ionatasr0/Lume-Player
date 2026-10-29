package com.interbus.ondaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Queue landing slot and steady drags, miniplayer reveal on close and quick section flicks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class QueueHandoffGesturesTest{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun track(id:String)=JSONObject().put("id",id).put("title","Song $id").put("artist","Artist")

 @Test fun liftedSongShowsWhereItWillStayAndASongChangeDoesNotCancelTheDrag(){
  val queue=listOf("a","b","c","d","e").map(::track)
  var playback by mutableStateOf(NativePlayback(ExpandedPlayerState("a","Song a"),queue[0],queue))
  val commits=mutableListOf<List<String>>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   NativeQueueScreen(playback,Color.White,Color.Black,"Library",{},{},{},{},{value->commits.add(value.map{it.optString("id")})})
  }}
  ui.waitForIdle();ui.onNodeWithContentDescription("Posição da música na fila").assertDoesNotExist()
  ui.mainClock.autoAdvance=false
  val handle=ui.onNodeWithContentDescription("Reordenar Song c")
  handle.performTouchInput{down(center);moveBy(Offset(0f,20f),100)};ui.mainClock.advanceTimeBy(32)
  ui.onNodeWithContentDescription("Posição da música na fila").assertExists()
  // The playing song advances while the finger is still down: the drag continues.
  ui.runOnIdle{playback=NativePlayback(ExpandedPlayerState("b","Song b"),queue[1],queue)};ui.mainClock.advanceTimeBy(32)
  handle.performTouchInput{moveBy(Offset(0f,70f),160)};ui.mainClock.advanceTimeBy(32)
  ui.onNodeWithContentDescription("Posição da música na fila").assertExists()
  handle.performTouchInput{up()};ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle()
  assertEquals(1,commits.size);assertTrue(commits.single().indexOf("c")>commits.single().indexOf("d"))
  ui.onNodeWithContentDescription("Posição da música na fila").assertDoesNotExist()
 }

 @Test fun closingThePlayerRevealsTheMiniplayerBeforeTheSurfaceLeaves(){
  val state=ExpandedPlayerState("one","Shared track","Artist",playing=true);var closed=false
  try{
   SmoothPlayerHandoff.expanded=true
   ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
    ExpandedPlayerScreen(state,null,null,Color(0xff46272a),Color.Black,Color.White,"Library",onAction={},onSeek={},onClose={closed=true},alreadyExpanded=true)
   }}
   ui.waitForIdle();ui.mainClock.autoAdvance=false
   ui.onNodeWithContentDescription("Minimizar").performClick();ui.mainClock.advanceTimeBy(16)
   assertFalse("Miniplayer is visible underneath from the first closing frame",SmoothPlayerHandoff.expanded)
   ui.mainClock.advanceTimeBy(600);ui.mainClock.autoAdvance=true;ui.waitForIdle();assertTrue(closed)
  }finally{SmoothPlayerHandoff.expanded=false}
 }

 @Test fun aQuickShortFlickChangesSectionWhileASlowNudgeDoesNot(){
  val swipes=mutableListOf<Int>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
   Box(Modifier.fillMaxSize().background(Color.Black).testTag("section").sectionSwipe(true){swipes.add(it)})
  }}
  ui.waitForIdle();val node=ui.onNodeWithTag("section")
  node.performTouchInput{swipe(Offset(width*.6f,height*.5f),Offset(width*.6f-64.dp.toPx(),height*.5f),48)};ui.waitForIdle()
  assertEquals(listOf(1),swipes)
  node.performTouchInput{swipe(Offset(width*.4f,height*.5f),Offset(width*.4f+64.dp.toPx(),height*.5f),1200)};ui.waitForIdle()
  assertEquals("A slow, short movement is not a section change",listOf(1),swipes)
  node.performTouchInput{swipe(Offset(width*.2f,height*.5f),Offset(width*.8f,height*.5f),500)};ui.waitForIdle()
  assertEquals(listOf(1,-1),swipes)
 }
}
