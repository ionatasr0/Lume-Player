package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class FluidityContinuityTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    @Test fun rapidSkipsKeepTheAlreadyVisibleIncomingCoverUntilItsSlideFinishes(){
        var frame by mutableStateOf(SmoothFrame(ExpandedPlayerState("a","A")))
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            SmoothTrackDeck(frame,null,null,1,Modifier.size(300.dp),true,{}){f->
                Box(Modifier.fillMaxSize().background(when(f.state.id){"a"->Color.Red;"b"->Color.Blue;else->Color.Green}))
            }
        }}
        ui.waitForIdle();ui.mainClock.autoAdvance=false
        ui.runOnIdle{frame=SmoothFrame(ExpandedPlayerState("b","B"));androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()}
        ui.mainClock.advanceTimeBy(80)
        ui.runOnIdle{frame=SmoothFrame(ExpandedPlayerState("c","C"));androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()}
        ui.mainClock.advanceTimeBy(32)
        ui.runOnIdle{
            val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap))
            for(x in listOf(30,150,270)){val pixel=bitmap.getPixel(x,120);assertTrue("The in-flight A/B tuple must not be replaced by C",pixel==android.graphics.Color.RED||pixel==android.graphics.Color.BLUE)}
            bitmap.recycle()
        }
        ui.mainClock.autoAdvance=true;ui.waitForIdle()
    }
    @Test fun nextVerseChangesEmphasisDirectlyWithoutAFade(){
        var state by mutableStateOf(ExpandedPlayerState(id="lyric",title="Faixa",position=0f,duration=30f,playing=false))
        val lyrics=PlayerLyricText("[00:00]Primeiro verso\n[00:02]Segundo verso\n[00:04]Terceiro verso","LRC",false)
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            PlayerLyricsPanel(state,null,lyrics,Color.White,Modifier.fillMaxSize(),{}, {})
        }}
        ui.waitForIdle();ui.mainClock.autoAdvance=false
        ui.runOnIdle{state=state.copy(position=2.1f);androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()}
        ui.mainClock.advanceTimeBy(48)
        val result=mutableListOf<TextLayoutResult>()
        ui.onNodeWithText("Segundo verso").performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(result)}
        assertEquals(Color.White,result.single().layoutInput.style.color)
        ui.mainClock.autoAdvance=true;ui.waitForIdle()
    }
}
