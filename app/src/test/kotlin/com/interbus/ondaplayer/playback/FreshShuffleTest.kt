package com.interbus.ondaplayer.playback

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class FreshShuffleTest {
    @Test fun reactivationChangesOnlyUnplayedSuffixAndPreservesPreviousHistory() {
        val keys=(0..11).map { "occ_$it" }
        val history=ShuffleHistory()
        history.observe(keys,keys[0]); history.observe(keys,keys[3]); history.observe(keys,keys[5])
        val random=Random(59)
        var previous=keys
        repeat(100) {
            val order=history.permutation(keys,keys[5],previous,random)
            assertEquals(listOf(keys[0],keys[3],keys[5]),order.take(3))
            assertEquals(keys.toSet(),order.toSet());assertEquals(keys.size,order.size)
            assertNotEquals(previous.drop(3),order.drop(3))
            previous=order
        }
        assertEquals((0..11).map { "occ_$it" },keys)
    }
    @Test fun alreadyHeardForwardHistoryDoesNotRepeatBeforeUnplayedSongs() {
        val keys=listOf("a","b","c","d","e","f")
        val history=ShuffleHistory()
        for(current in listOf("a","b","c","b","d")) history.observe(keys,current)
        val order=history.permutation(keys,"d",keys,Random(1))
        assertEquals(listOf("a","b","d"),order.take(3))
        assertEquals(setOf("e","f"),order.subList(3,5).toSet())
        assertEquals("c",order.last())
    }
    @Test fun insertedAndRemovedOccurrencesPreserveACompletePermutation() {
        val history=ShuffleHistory()
        history.observe(listOf("a","b","c"),"a");history.observe(listOf("a","b","c"),"b")
        val keys=listOf("b","c","d","e")
        assertFalse(history.observe(keys,"b"))
        val order=history.permutation(keys,"b",keys,Random(3))
        assertEquals("b",order.first());assertEquals(keys.toSet(),order.toSet());assertEquals(4,order.size)
        assertTrue(history.observe(listOf("new_a","new_b"),"new_b"))
        assertEquals("new_b",history.permutation(listOf("new_a","new_b"),"new_b",emptyList(),Random(1)).first())
    }
    @Test fun aNewCycleMakesPreviouslyHeardSongsEligibleAgain() {
        val keys=listOf("a","b","c","d")
        val history=ShuffleHistory()
        keys.forEach { history.observe(keys,it) };assertTrue(history.completed(keys))
        history.beginCycle();history.observe(keys,"a")
        val order=history.permutation(keys,"a",keys,Random(2))
        assertEquals("a",order.first());assertNotEquals(keys,order);assertFalse(history.completed(keys))
    }
    @Test fun wrappingFromTheLastHeardOccurrenceStartsANewCycleOnce() {
        val keys=listOf("a","b","c","d")
        val history=ShuffleHistory();keys.forEach { history.observe(keys,it) }
        history.observe(keys,"a");assertFalse(history.completed(keys))
        history.observe(keys,"a")
        val order=history.permutation(keys,"a",keys,Random(4))
        assertNotEquals(keys,order);assertEquals(keys.toSet(),order.toSet())
    }
}
