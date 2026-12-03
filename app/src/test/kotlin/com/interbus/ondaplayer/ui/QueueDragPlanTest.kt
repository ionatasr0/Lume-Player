package com.interbus.ondaplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueDragPlanTest {
    @Test
    fun resolvesBothDirectionsAtRowMidpoints() {
        val plan = QueueDragPlan(List(100) { "track-$it" }, (0..99).toList())
        assertEquals(50, plan.target(50, 33f, 68f))
        assertEquals(51, plan.target(50, 35f, 68f))
        assertEquals(49, plan.target(50, -35f, 68f))
        assertEquals(99, plan.target(50, 5000f, 68f))
        assertEquals(0, plan.target(50, -5000f, 68f))
    }

    @Test
    fun scrollAcceleratesTowardEitherEdgeAndStopsAtQueueLimits() {
        val plan = QueueDragPlan(List(100) { "$it" }, (3..96).toList())
        fun scroll(from: Int, travel: Float, finger: Float) = plan.scrollDelta(from, travel, finger, 400, 68f, 0.016f)
        assertEquals(0f, scroll(50, 0f, 200f), 0.001f)
        assertTrue(scroll(50, 0f, 397f) > scroll(50, 0f, 365f))
        assertTrue(scroll(50, 0f, 3f) < scroll(50, 0f, 35f))
        assertEquals(0f, scroll(3, 0f, 1f), 0.001f)
        assertEquals(0f, scroll(96, 0f, 399f), 0.001f)
    }

    @Test
    fun previewAndCommitKeepEachOccurrenceAndFixedRows() {
        val keys = listOf("history", "same-song:1", "same-song:2", "different")
        val plan = QueueDragPlan(keys, listOf(1, 2, 3))
        assertNull(plan.moved(2, 0))
        assertNull(plan.moved(2, 2))
        val moved = listOf("history", "same-song:2", "different", "same-song:1")
        assertEquals(moved, plan.moved(1, 3))
        assertEquals(moved, keys.indices.sortedBy { plan.previewPosition(it, 1, 3) }.map(keys::get))
        assertEquals(1, plan.target(2, -999f, 68f))
    }
}
