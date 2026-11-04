package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.interbus.ondaplayer.playback.QueueEntry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],qualifiers="w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QueueStabilityTest {
    @get:Rule val compose=createComposeRule()
    private val entries=(0..39).map{it to QueueEntry("occ_$it",1L,"Faixa $it","Artista",0)}
    @Test fun selectingAnotherSongOnlyChangesHighlightWithoutVerticalMovement() {
        val current=mutableStateOf("occ_0")
        compose.setContent { OndaTheme {
            QueueUpcomingList(entries,Modifier.fillMaxSize(),{current.value="occ_$it"},{},currentKey=current.value,onReorder={_,_,_->})
        } }
        val before=(0..8).associateWith { compose.onNodeWithTag("queue_row_occ_$it",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot }
        compose.mainClock.autoAdvance=false
        compose.onNodeWithText("Faixa 4").performClick()
        for(step in listOf(16L,32L,64L,160L)) {
            compose.mainClock.advanceTimeBy(step)
            before.forEach{(index,bounds)->assertEquals(bounds,compose.onNodeWithTag("queue_row_occ_$index",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot)}
        }
        compose.onNodeWithTag("queue_row_occ_4",useUnmergedTree=true).assertIsSelected()
        compose.onNodeWithTag("queue_row_occ_0",useUnmergedTree=true).assertIsNotSelected()
    }
    @Test fun changingCurrentAndReopeningListPreserveScrollPosition() {
        val current=mutableStateOf("occ_0");val visible=mutableStateOf(true)
        lateinit var state:LazyListState
        compose.setContent { OndaTheme {
            state=rememberLazyListState()
            if(visible.value) QueueUpcomingList(entries,Modifier.fillMaxSize(),{}, {},currentKey=current.value,listState=state,onReorder={_,_,_->})
        } }
        compose.onNodeWithTag("queue_list").performScrollToIndex(25)
        val before=state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset
        compose.runOnIdle { current.value="occ_30" };compose.waitForIdle()
        assertEquals(before,state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset)
        compose.runOnIdle {visible.value=false};compose.waitForIdle()
        compose.runOnIdle {visible.value=true};compose.waitForIdle()
        assertEquals(before,state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset)
    }
    @Test fun dragUsesTheCurrentCallbackAfterPlaybackRecomposition() {
        val generation=mutableStateOf(0)
        val calls=mutableListOf<Int>()
        compose.setContent { OndaTheme {
            val current=generation.value
            QueueUpcomingList(entries,Modifier.fillMaxSize(),{}, {},currentKey="occ_$current",onReorder={_,_,_->calls+=current})
        } }
        compose.runOnIdle {generation.value=1};compose.waitForIdle()
        val point=compose.onNodeWithTag("queue_grip_occ_4",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(point) }
        compose.mainClock.advanceTimeBy(700);compose.waitForIdle()
        compose.onRoot().performTouchInput { moveTo(point+Offset(0f,-68f)) }
        compose.mainClock.advanceTimeByFrame()
        compose.onRoot().performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(1),calls) }
    }
    @Test fun edgeDragScrollsALongListWithoutDroppingOrDuplicatingOccurrences() {
        val state=mutableStateOf(entries)
        lateinit var scroll:LazyListState
        val moves=mutableListOf<Pair<Int,Int>>()
        compose.setContent { OndaTheme {
            scroll=rememberLazyListState()
            QueueUpcomingList(state.value,Modifier.fillMaxSize(),{}, {},listState=scroll,onReorder={from,to,_->
                moves+=from to to
                state.value=state.value.toMutableList().apply{add(to,removeAt(from))}
            })
        } }
        val point=compose.onNodeWithTag("queue_grip_occ_10",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(point) }
        compose.mainClock.advanceTimeBy(700);compose.waitForIdle()
        val bottom=compose.onNodeWithTag("queue_list").fetchSemanticsNode().boundsInRoot.bottom-8f
        compose.onRoot().performTouchInput { moveTo(Offset(point.x,bottom)) }
        repeat(20) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            compose.mainClock.advanceTimeByFrame();compose.waitForIdle()
        }
        assertTrue(scroll.firstVisibleItemIndex>0 || scroll.firstVisibleItemScrollOffset>0)
        compose.onRoot().performTouchInput { up() };compose.waitForIdle()
        assertEquals(1,moves.size);assertTrue(moves.first().second>moves.first().first)
        assertEquals(entries.size,state.value.size);assertEquals(entries.map{it.second.key}.toSet(),state.value.map{it.second.key}.toSet())
    }
}
