package com.interbus.ondaplayer.playback
import org.junit.Assert.*
import org.junit.Test
class QueueOrderTest {
    @Test fun folderInsertionRespectsNextAndEndEvenInShuffle() {
        assertEquals(listOf(3,4,8,0,5),QueueOrder.afterInsertion(listOf(6,0,3),3,2,true))
        assertEquals(listOf(6,0,3,9,10),QueueOrder.afterInsertion(listOf(6,0,3),9,2,false))
        assertEquals(listOf(1,2,3),QueueOrder.afterInsertion(emptyList(),1,3,true))
    }
    @Test fun everyMovePreservesAllOccurrencesIncludingDuplicateTracks() {
        val indices=listOf(4,1,8,0)
        val keys=listOf("same-track-occurrence-1","other","same-track-occurrence-2","last")
        for(from in indices.indices) for(to in indices.indices) {
            val result=QueueOrder.moved(indices,keys,keys,from,to)
            if(from == to) assertNull(result) else {
                assertEquals(indices.sorted(),result!!.sorted()); assertEquals(indices[from],result[to])
            }
        }
    }
    @Test fun dragRejectsPlaybackAdvanceRemovalOrReplacement() {
        val start=listOf("a","b","c")
        assertNull(QueueOrder.moved(listOf(1,2),listOf("b","c"),start,0,1))
        assertNull(QueueOrder.moved(listOf(1,2,3),listOf("x","b","c"),start,0,1))
        assertNull(QueueOrder.moved(listOf(1,2,3),listOf("b","a","c"),start,0,1))
        assertNull(QueueOrder.moved(emptyList(),emptyList(),start,0,1))
    }
}
