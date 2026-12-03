package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.interbus.ondaplayer.playback.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QueueDragGestureTest {
    @get:Rule val compose = createComposeRule()
    private val order = mutableStateOf((0 until 50).map { "item-$it" })
    private val suggestion = mutableStateOf("flow-original")
    private val commits = mutableListOf<Pair<Int, Int>>()

    private fun showQueue() {
        compose.setContent {
            Box(Modifier.fillMaxWidth().height(275.dp)) {
                QueueDragList(
                    entries = order.value.mapIndexed { i, key ->
                        i to QueueEntry(key = key, id = 7L, title = "Faixa repetida", artist = "Onda", albumId = 0L)
                    },
                    modifier = Modifier.matchParentSize(),
                    onJump = {}, onRemove = {}, currentKey = "item-0",
                    reorderableKeys = order.value.filterNot { it == "item-0" }.toSet(),
                    listState = rememberLazyListState(), showRemove = false, playable = true,
                    footer = { item(key = suggestion.value) { Box(Modifier.height(50.dp).testTag(suggestion.value)) } },
                    onReorder = { from, to, expected ->
                        assertEquals(order.value, expected)
                        commits += from to to
                        order.value = order.value.toMutableList().apply { add(to, removeAt(from)) }
                    },
                )
            }
        }
        compose.mainClock.autoAdvance = false
    }

    private fun list(): SemanticsNodeInteraction = compose.onNodeWithTag("queue_list")
    private fun grip(key: String) = compose.onNodeWithTag("queue_grip_$key", useUnmergedTree = true)

    private fun start(key: String): Offset {
        val point = grip(key).fetchSemanticsNode().boundsInRoot.center - list().fetchSemanticsNode().boundsInRoot.topLeft
        list().performTouchInput { down(point) }
        // Let Android's long-press timeout elapse while the pointer stays down.
        Thread.sleep(650)
        compose.mainClock.advanceTimeBy(650)
        return point
    }

    private fun lift(cancelled: Boolean = false) {
        list().performTouchInput {
            if (cancelled) cancel() else up()
        }
        compose.mainClock.advanceTimeBy(320)
    }

    @Test
    fun shortDragBothWaysDoesNotTriggerPlayNext() {
        showQueue()
        val dy = grip("item-2").fetchSemanticsNode().boundsInRoot.center.y - grip("item-1").fetchSemanticsNode().boundsInRoot.center.y
        val down = start("item-1")
        list().performTouchInput { moveTo(down + Offset(0f, dy * 0.8f)) }
        compose.runOnIdle { assertTrue(commits.isEmpty()) }
        lift()
        val up = start("item-1")
        list().performTouchInput { moveTo(up - Offset(0f, dy * 0.8f)) }
        lift()
        compose.runOnIdle {
            assertEquals(listOf(1 to 2, 2 to 1), commits)
            assertEquals((0 until 50).map { "item-$it" }, order.value)
        }
    }

    @Test
    fun autoScrollsManyRowsDownAndUpAroundFlowUpdates() {
        showQueue()
        val initial = start("item-2")
        val height = list().fetchSemanticsNode().boundsInRoot.height
        list().performTouchInput { moveTo(Offset(initial.x, height - 2f)) }
        compose.mainClock.advanceTimeBy(950)
        compose.runOnIdle { suggestion.value = "flow-replaced" }
        compose.mainClock.advanceTimeBy(3000)
        lift()
        grip("item-2").assertExists()

        val returnPoint = start("item-2")
        list().performTouchInput { moveTo(Offset(returnPoint.x, 2f)) }
        compose.mainClock.advanceTimeBy(4200)
        lift()
        compose.runOnIdle {
            assertEquals(2, commits.size)
            assertTrue(commits.first().second > 15)
            assertEquals(1, commits.last().second)
            assertEquals("item-0", order.value.first())
            assertEquals("item-2", order.value[1])
            assertEquals(50, order.value.toSet().size)
        }
    }

    @Test
    fun cancelAndManualQueueUpdateNeverCommitStaleIndices() {
        showQueue()
        val point = start("item-2")
        list().performTouchInput { moveTo(point - Offset(0f, 65f)) }
        lift(cancelled = true)

        val again = start("item-2")
        list().performTouchInput { moveTo(again - Offset(0f, 65f)) }
        compose.runOnIdle { order.value = listOf("item-0", "new") + order.value.drop(1) }
        compose.mainClock.advanceTimeBy(32)
        lift()
        compose.runOnIdle {
            assertTrue(commits.isEmpty())
            assertEquals("new", order.value[1])
            assertEquals(51, order.value.toSet().size)
        }
    }
}
