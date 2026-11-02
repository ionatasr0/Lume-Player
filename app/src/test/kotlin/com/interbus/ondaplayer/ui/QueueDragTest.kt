package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.fillMaxSize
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
class QueueDragTest {
    @get:Rule val compose=createComposeRule()
    private val entries=(0..9).map {it to QueueEntry("occ_$it",1L,"Faixa $it","Artista",0)}
    private val moves=mutableListOf<Pair<Int,Int>>()
    private fun show() {
        compose.setContent {OndaTheme {
            QueueUpcomingList(entries,Modifier.fillMaxSize(),{}, {}) {from,to,keys->
                assertEquals(entries.map{it.second.key},keys)
                moves+=from to to
            }
        }}
    }
    private fun holdGrip(index:Int):Offset {
        val point=compose.onNodeWithTag("queue_grip_occ_$index",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput{down(point)}
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
        return point
    }
    private fun moveTo(point:Offset) {
        compose.onRoot().performTouchInput{moveTo(point)}
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }
    @Test fun holdingGripDoesNotSendTrackToTheTopBeforeDropping() {
        show();val start=holdGrip(4)
        assertTrue("Segurar a alça não pode executar Tocar a seguir",moves.isEmpty())
        moveTo(start+Offset(0f,-68f))
        assertTrue(moves.isEmpty())
        compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {assertEquals(listOf(4 to 3),moves)}
    }
    @Test fun draggedRowTracksFingerOneToOneAcrossSeparateFrames() {
        show()
        val row=compose.onNodeWithTag("queue_row_occ_4",useUnmergedTree=true)
        val top=row.fetchSemanticsNode().boundsInRoot.top
        val start=holdGrip(4)
        for(distance in listOf(-12f,-24f,-48f,-68f)) {
            moveTo(start+Offset(0f,distance))
            assertEquals("A linha deve acompanhar o dedo sem amplificar o movimento",top+distance,row.fetchSemanticsNode().boundsInRoot.top,1f)
        }
        moveTo(start+Offset(0f,-68f))
        assertEquals(top-68f,row.fetchSemanticsNode().boundsInRoot.top,1f)
        compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {assertEquals(listOf(4 to 3),moves)}
    }
    @Test fun downwardDragCommitsOnlyTheRowCrossed() {
        show();val start=holdGrip(2)
        moveTo(start+Offset(0f,68f))
        assertTrue(moves.isEmpty())
        compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {assertEquals(listOf(2 to 3),moves)}
    }
    @Test fun shortDragDoesNotMoveToAnotherRow() {
        show();val start=holdGrip(4)
        moveTo(start+Offset(0f,-25f))
        compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {assertTrue(moves.isEmpty())}
    }
    @Test fun returningFingerToItsStartingPointKeepsOriginalOrder() {
        show();val start=holdGrip(4)
        moveTo(start+Offset(0f,-68f));moveTo(start)
        compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {assertTrue(moves.isEmpty())}
    }
    @Test fun cancelledDragNeverChangesQueueOrder() {
        show();val start=holdGrip(4)
        moveTo(start+Offset(0f,-68f))
        compose.onRoot().performTouchInput{cancel()}
        compose.runOnIdle {assertTrue(moves.isEmpty())}
    }
    @Test fun consecutiveDragsUseUpdatedPositionsAndPreserveDuplicateSongs() {
        val state=mutableStateOf(entries)
        compose.setContent {OndaTheme {
            QueueUpcomingList(state.value,Modifier.fillMaxSize(),{}, {}) {from,to,keys->
                assertEquals(state.value.map{it.second.key},keys)
                moves+=from to to
                state.value=state.value.toMutableList().apply {add(to,removeAt(from))}
            }
        }}
        val first=holdGrip(4)
        moveTo(first+Offset(0f,-68f))
        compose.onRoot().performTouchInput{up()}
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle {assertEquals(listOf(0,1,2,4,3,5,6,7,8,9),state.value.map{it.first})}
        val second=holdGrip(4) // Same occurrence, now at row 3.
        moveTo(second+Offset(0f,136f))
        compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {
            assertEquals(listOf(4 to 3,3 to 5),moves)
            assertEquals(listOf(0,1,2,3,5,4,6,7,8,9),state.value.map{it.first})
            assertEquals(entries.map{it.second.key}.toSet(),state.value.map{it.second.key}.toSet())
            assertEquals(entries.size,state.value.size)
        }
    }
    @Test fun longPressOnSongBodyStillOffersPlayNext() {
        show()
        compose.onNodeWithText("Faixa 4").performTouchInput {longClick()}
        compose.runOnIdle {assertEquals(listOf(4 to 0),moves)}
    }
    private fun showLarge() {
        val large=(0 until 2000).map{it to QueueEntry("occ_$it",1L,"Faixa $it","Artista",0)}
        compose.setContent {OndaTheme {QueueUpcomingList(large,Modifier.fillMaxSize(),{}, {}) {from,to,keys->
            assertEquals(large.map{it.second.key},keys);moves+=from to to
        }}}
    }
    @Test fun autoScrollDownKeepsDraggedOccurrenceVisibleAfterItsOldSlotLeavesViewport() {
        showLarge();val start=holdGrip(4)
        compose.mainClock.autoAdvance=false
        moveTo(Offset(start.x,950f));compose.mainClock.advanceTimeBy(3000)
        compose.onNodeWithTag("queue_row_occ_4",useUnmergedTree=true).assertIsDisplayed()
        compose.onNodeWithText("Faixa 0").assertDoesNotExist()
        compose.onRoot().performTouchInput{up()};compose.mainClock.autoAdvance=true
        compose.runOnIdle {assertEquals(1,moves.size);assertEquals(4,moves.single().first);assertTrue(moves.toString(),moves.single().second in 25..40)}
    }
    @Test fun autoScrollUpIsProportionalAndNeverJumpsToBeginningOfLargeQueue() {
        showLarge();compose.onNodeWithTag("queue_rows").performScrollToIndex(100)
        val start=holdGrip(104);compose.mainClock.autoAdvance=false
        moveTo(Offset(start.x,10f));compose.mainClock.advanceTimeBy(3000)
        compose.onNodeWithTag("queue_row_occ_104",useUnmergedTree=true).assertIsDisplayed()
        compose.onRoot().performTouchInput{up()};compose.mainClock.autoAdvance=true
        compose.runOnIdle {assertEquals(1,moves.size);assertEquals(104,moves.single().first);assertTrue(moves.toString(),moves.single().second in 75..95)}
    }
    @Test fun externalMutationCancelsPendingDrag() {
        val state=mutableStateOf(entries)
        compose.setContent {OndaTheme {QueueUpcomingList(state.value,Modifier.fillMaxSize(),{}, {}) {from,to,_->moves+=from to to}}}
        val start=holdGrip(4)
        compose.runOnIdle {state.value=entries.drop(1)}
        moveTo(start+Offset(0f,-68f));compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {assertTrue(moves.isEmpty());assertEquals(9,state.value.size)}
    }
    @Test fun normalVerticalScrollDoesNotMoveAnyQueueItem() {
        showLarge();compose.onNodeWithTag("queue_rows").performTouchInput {swipeUp()}
        compose.onNodeWithText("Faixa 0").assertDoesNotExist()
        compose.runOnIdle {assertTrue(moves.isEmpty())}
    }
    @Test fun reorderedQueueKeepsItsOrderAfterClosingAndReopeningTheView() {
        val order=mutableStateOf(entries);val opened=mutableStateOf(true)
        compose.setContent {OndaTheme {if(opened.value)QueueUpcomingList(order.value,Modifier.fillMaxSize(),{}, {}) {from,to,_->order.value=order.value.toMutableList().apply{add(to,removeAt(from))}}}}
        val start=holdGrip(4);moveTo(start+Offset(0f,-68f));compose.onRoot().performTouchInput{up()}
        compose.runOnIdle {opened.value=false};compose.waitForIdle()
        compose.runOnIdle {opened.value=true};compose.waitForIdle()
        val fourth=compose.onNodeWithTag("queue_row_occ_4",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.top
        val third=compose.onNodeWithTag("queue_row_occ_3",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.top
        assertTrue(fourth<third);compose.runOnIdle {assertEquals(listOf(0,1,2,4,3,5,6,7,8,9),order.value.map{it.first})}
    }
}
