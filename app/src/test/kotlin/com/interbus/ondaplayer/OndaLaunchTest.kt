package com.interbus.ondaplayer

import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
class OndaLaunchTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    @Test fun coldLaunchWaitsForActualHomeDrawAndDataEvenAfterTimeline() {
        val gate=LaunchGate(false)
        gate.timelineDone=true
        assertFalse(gate.canReveal())
        gate.contentReady=true
        assertFalse(gate.canReveal())
        gate.homeDrawn=true
        assertTrue(gate.canReveal())
        gate.finished=true
        assertFalse(gate.canReveal())
    }
    @Test fun readyHomeDoesNotTruncateColdTimeline() {
        val gate=LaunchGate(false)
        gate.contentReady=true;gate.homeDrawn=true
        assertFalse(gate.canReveal())
        gate.timelineDone=true
        assertTrue(gate.canReveal())
    }
    @Test fun quickLaunchAndReducedMotionWaitForReadinessWithoutMinimumDuration() {
        for(needsHome in listOf(false,true)){
            val gate=LaunchGate(true)
            gate.needsHome=needsHome
            assertFalse(gate.canReveal())
            gate.homeDrawn=true;gate.contentReady=true
            assertTrue(gate.canReveal())
        }
    }
    @Test fun backgroundAndResumeDoNotReplayAndFinishExactlyOnce() {
        lateinit var host: OndaLaunchHost
        lateinit var root: FrameLayout
        var finished=0
        ui.runOnIdle {
            root=FrameLayout(ui.activity)
            ui.activity.setContentView(root)
            host=OndaLaunchHost(ui.activity,root,"dark",false,Runnable{finished++},Runnable{})
            host.pause();host.resume()
        }
        ui.waitForIdle()
        assertEquals(0,finished)
        ui.runOnIdle {host.contentReady(false)}
        ui.waitForIdle()
        assertEquals(1,finished)
        ui.runOnIdle {host.pause();host.resume();host.contentReady(false);host.homeDrawn()}
        ui.waitForIdle()
        assertEquals(1,finished)
        assertEquals(0,root.childCount)
        ui.runOnIdle {host.destroy()}
    }
    @Test fun coldNativeHostCompletesTimelineAndFadeOnlyOnce() {
        ui.mainClock.autoAdvance=false
        lateinit var host: OndaLaunchHost
        var finished=0
        ui.runOnIdle {
            ui.activity.getSharedPreferences("onda-launch",0).edit().clear().commit()
            val root=FrameLayout(ui.activity)
            ui.activity.setContentView(root)
            host=OndaLaunchHost(ui.activity,root,"dark",false,Runnable{finished++},Runnable{})
            host.configure(true,true,false)
            host.contentReady(true)
        }
        ui.mainClock.advanceTimeBy(2600)
        ui.waitForIdle()
        assertEquals(0,finished)
        ui.runOnIdle {host.homeDrawn()}
        ui.mainClock.advanceTimeBy(500)
        ui.waitForIdle()
        assertEquals(1,finished)
        ui.runOnIdle {host.destroy()}
        ui.mainClock.autoAdvance=true
    }
    @Test fun nativeQuickLaunchRequiresBothWebFrameAndHomeFrame() {
        lateinit var host: OndaLaunchHost
        var finished=0
        ui.runOnIdle {
            val root=FrameLayout(ui.activity)
            ui.activity.setContentView(root)
            host=OndaLaunchHost(ui.activity,root,"light",true,Runnable{finished++},Runnable{})
            host.configure(false,true,true)
            host.contentReady(true)
        }
        ui.waitForIdle()
        assertEquals(0,finished)
        ui.runOnIdle {host.homeDrawn()}
        ui.waitForIdle()
        assertEquals(1,finished)
        ui.runOnIdle {host.destroy()}
    }
    @Test fun reducedSceneRendersSignaturePhraseAndSkipWithoutWaiting() {
        var done=0;var skipped=0
        ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {
            LaunchScene("classic",true,false,{skipped++},{}){done++}
        }}
        ui.onNodeWithText("onda.").assertExists()
        ui.onNodeWithText("Aperte o play. Desligue o resto.").assertExists()
        ui.onNodeWithText("JoojDevs").assertExists()
        ui.onNodeWithText("onda.").performClick()
        assertEquals(1,done);assertEquals(1,skipped)
    }
}
