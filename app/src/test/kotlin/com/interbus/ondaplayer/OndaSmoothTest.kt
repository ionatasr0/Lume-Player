package com.interbus.ondaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class OndaSmoothTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    @Test fun swipeThresholdIncludesDistanceVelocityDirectionAndCancellation(){
        assertEquals(0,smoothSwipeDirection(10f,300f,4000f,1f))
        assertEquals(0,smoothSwipeDirection(30f,300f,-2000f,1f))
        assertEquals(-1,smoothSwipeDirection(30f,300f,1200f,1f))
        assertEquals(1,smoothSwipeDirection(-90f,300f,0f,1f))
        assertEquals(0,smoothSwipeDirection(Float.NaN,300f,0f,1f))
    }
    @Test fun automaticNextHasDirectionButDirectSelectionAndQueueEditsRemainNeutral(){
        val q=listOf("a","b","c").map{JSONObject().put("id",it)}
        val old=NativePlayback(ExpandedPlayerState(id="a"),q[0],q,q[1])
        assertEquals(1,smoothDirection(old,"b",q))
        assertEquals(0,smoothDirection(old,"c",q))
        assertEquals(0,smoothDirection(old,"b",q.reversed()))
        assertEquals(-1,smoothDirection(old,"c",q,-1))
    }
    @Test fun deckFollowsFingerCancelsAndCommitsOnlyOnceWithoutOpeningOrClosing(){
        val steps=mutableListOf<Int>();var state by mutableStateOf(SmoothFrame(ExpandedPlayerState("b","Current")))
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            SmoothTrackDeck(state,SmoothFrame(ExpandedPlayerState("a","Previous")),SmoothFrame(ExpandedPlayerState("c","Next")),1,Modifier.width(300.dp).height(240.dp),true,{steps.add(it)}){PlayerText(it.state.title,Color.White,24,modifier=Modifier.fillMaxSize().background(Color.Black))}
        }}
        val deck=ui.onNodeWithTag("smooth-deck")
        deck.performTouchInput{down(center);moveBy(Offset(-45f,0f),100);cancel()}
        ui.waitForIdle();assertTrue(steps.isEmpty())
        deck.performTouchInput{swipe(Offset(width*.8f,height*.5f),Offset(width*.15f,height*.5f),450)}
        ui.waitForIdle();assertEquals(listOf(1),steps)
        ui.runOnIdle{state=SmoothFrame(ExpandedPlayerState("c","Actual service track"))}
        ui.waitForIdle();ui.onNodeWithText("Actual service track").assertIsDisplayed()
        assertEquals(1,steps.size)
        deck.performTouchInput{swipe(Offset(width*.5f,height*.8f),Offset(width*.5f,height*.2f),450)}
        ui.waitForIdle();assertEquals(1,steps.size)
    }
    @Test fun rapidRealTrackChangesSettleToLatestMetadata(){
        var state by mutableStateOf(SmoothFrame(ExpandedPlayerState("a","First")))
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            SmoothTrackDeck(state,null,null,1,Modifier.size(280.dp),true,{}){PlayerText(it.state.title,Color.White,20)}
        }}
        ui.mainClock.autoAdvance=false
        ui.runOnIdle{state=SmoothFrame(ExpandedPlayerState("b","Second"))};ui.mainClock.advanceTimeBy(80)
        ui.runOnIdle{state=SmoothFrame(ExpandedPlayerState("c","Final"))};ui.mainClock.advanceTimeBy(400)
        ui.mainClock.autoAdvance=true;ui.waitForIdle();ui.onNodeWithText("Final").assertIsDisplayed();ui.onNodeWithText("First").assertDoesNotExist()
    }
    @Test fun coverScaleReversesAndLyricsKeepTheTransportAnchored(){
        var state by mutableStateOf(ExpandedPlayerState("one","Song","Artist",playing=true,duration=200f))
        var lyrics by mutableStateOf(false)
        val art=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.RED)}.asImageBitmap()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            ExpandedPlayerScreen(state,art,null,Color(0xff33191b),Color.Black,Color.White,"Library",onAction={if(it=="lyrics")lyrics=true else if(it=="close-lyrics")lyrics=false},onSeek={},onClose={},lyrics=if(lyrics)PlayerLyricText("[00:00]Current line\n[00:05]Next line","Embedded",false) else null)
        }}
        val rail=ui.onNodeWithContentDescription("Progresso").getUnclippedBoundsInRoot()
        val full=redPixels()
        ui.runOnIdle{state=state.copy(playing=false)};ui.waitForIdle()
        val paused=redPixels()
        assertTrue("Paused artwork must visibly shrink: $paused < $full",paused<full)
        assertEquals(rail,ui.onNodeWithContentDescription("Progresso").getUnclippedBoundsInRoot())
        ui.mainClock.autoAdvance=false
        ui.runOnIdle{state=state.copy(playing=true)};ui.mainClock.advanceTimeBy(100)
        ui.runOnIdle{state=state.copy(playing=false)};ui.mainClock.advanceTimeBy(100)
        ui.runOnIdle{state=state.copy(playing=true)};ui.mainClock.advanceTimeBy(400)
        ui.mainClock.autoAdvance=true;ui.waitForIdle()
        ui.onNodeWithContentDescription("Letras").performClick();ui.waitForIdle()
        ui.onNodeWithText("Current line").assertIsDisplayed()
        assertEquals(rail,ui.onNodeWithContentDescription("Progresso").getUnclippedBoundsInRoot())
        ui.onNodeWithContentDescription("Letras").assertDoesNotExist();ui.onNodeWithContentDescription("Voltar à capa").performClick();ui.waitForIdle();ui.onNodeWithText("Song").assertIsDisplayed()
    }
    @Test fun horizontalArtworkCannotDismissAndVerticalArtworkCannotSkip(){
        val actions=mutableListOf<String>();var closed=false
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            ExpandedPlayerScreen(ExpandedPlayerState("one","Song","Artist",playing=true),null,null,Color.Black,Color.Black,Color.White,"Library",onAction={actions.add(it)},onSeek={},onClose={closed=true},next=SmoothFrame(ExpandedPlayerState("two","Next")))
        }}
        ui.onNodeWithTag("smooth-deck").performTouchInput{swipeLeft(durationMillis=450)};ui.waitForIdle()
        assertEquals(listOf("next"),actions);assertFalse(closed)
        ui.onNodeWithTag("compose-expanded").performTouchInput{swipe(Offset(100f,90f),Offset(100f,500f),600)}
        ui.mainClock.advanceTimeBy(500);ui.waitForIdle();assertTrue(closed);assertEquals(1,actions.size)
    }

    @Test fun optionsCloseAnimatesBeforeCallbackAndIgnoresDuplicateRequests(){
        var closed=0
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            PlayerOptionsSheet(JSONObject().put("id","one").put("title","Real track").put("artist","Artist"),null,1f,Color.White,Color.Black,{closed++},{},{})
        }}
        ui.waitForIdle();ui.mainClock.autoAdvance=false
        ui.onNodeWithText("×").performClick();ui.onNodeWithText("×").performClick()
        assertEquals(0,closed);ui.mainClock.advanceTimeBy(100);assertEquals(0,closed)
        ui.mainClock.advanceTimeBy(400);ui.mainClock.autoAdvance=true;ui.waitForIdle();assertEquals(1,closed)
    }
    @Test fun sharedCoverHandoffRendersMiddleAndEndWithoutRecreatingTransport(){
        val bitmap=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.RED)}
        val image=bitmap.asImageBitmap();val state=ExpandedPlayerState("one","Shared track","Artist",playing=true)
        val source=SmoothPlayerHandoff.Source(androidx.compose.ui.geometry.Rect(12f,700f,378f,764f),androidx.compose.ui.geometry.Rect(20f,708f,66f,754f),SmoothFrame(state,image))
        var generation by mutableIntStateOf(0)
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            Box(Modifier.fillMaxSize().background(Color(0xff253343))){key(generation){ExpandedPlayerScreen(state,image,null,Color(0xff46272a),Color.Black,Color.White,"Library",onAction={},onSeek={},onClose={},source=source)}}
        }}
        ui.waitForIdle();ui.mainClock.autoAdvance=false;ui.runOnIdle{generation++}
        ui.mainClock.advanceTimeBy(176);capture("handoff-middle")
        ui.mainClock.advanceTimeBy(400);capture("handoff-end")
        ui.mainClock.autoAdvance=true;ui.waitForIdle();ui.onNodeWithContentDescription("Pausar").assertIsDisplayed()
    }
    private fun redPixels():Int {var count=0;ui.runOnIdle{
        val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
        val bitmap=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888);view.draw(android.graphics.Canvas(bitmap))
        val pixels=IntArray(view.width*view.height);bitmap.getPixels(pixels,0,view.width,0,0,view.width,view.height);count=pixels.count{it==android.graphics.Color.RED};bitmap.recycle()
    };return count}
    private fun capture(name:String){ui.runOnIdle{
        val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
        val bitmap=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap));val file=java.io.File(System.getProperty("onda.projectDir"),"app/build/reports/onda-smooth/$name.png");file.parentFile!!.mkdirs();file.outputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
    }}

    @Test fun aFingerCanInterruptAnAutomaticSlideWithoutCompetingAnimations(){
        var frame by mutableStateOf(SmoothFrame(ExpandedPlayerState("a","First")))
        val controller=SmoothDeckState(frame);val steps=mutableListOf<Int>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            SmoothTrackDeck(frame,SmoothFrame(ExpandedPlayerState("a","First")),SmoothFrame(ExpandedPlayerState("c","Next")),1,Modifier.size(280.dp),true,{steps.add(it)},controller){PlayerText(it.state.title,Color.White,20)}
        }}
        ui.mainClock.autoAdvance=false
        ui.runOnIdle{frame=SmoothFrame(ExpandedPlayerState("b","Real current"))};ui.mainClock.advanceTimeBy(80)
        ui.onNodeWithTag("smooth-deck").performTouchInput{down(center);moveBy(Offset(-45f,0f),100);cancel()}
        ui.mainClock.advanceTimeBy(500);ui.mainClock.autoAdvance=true;ui.waitForIdle()
        assertTrue(steps.isEmpty());assertEquals(0f,controller.offset.floatValue,.1f)
        ui.onNodeWithText("Real current").assertIsDisplayed()
    }

}
