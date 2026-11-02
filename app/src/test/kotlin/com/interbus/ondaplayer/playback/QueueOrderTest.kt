package com.interbus.ondaplayer.playback

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class QueueOrderTest {
    @Test fun everyMovePreservesQuantityIdentityAndExactDestination() {
        val random=Random(6)
        for(count in listOf(2,3,20,10000)) {
            var indices=(0 until count).toList()
            repeat(50) {
                val keys=indices.map{"occurrence-$it"};val from=random.nextInt(count);val to=random.nextInt(count)
                if(from!=to) {
                    val moved=QueueOrder.moved(indices,keys,QueueOrder.signature(keys),from,to)!!
                    assertEquals(indices.size,moved.size);assertEquals(indices.toSet(),moved.toSet());assertEquals(indices[from],moved[to])
                    indices=moved
                }
            }
        }
    }
    @Test fun staleSnapshotAndDuplicateKeysAreRejected() {
        val keys=listOf("a","b","c");val indices=listOf(3,4,5)
        assertNull(QueueOrder.moved(indices,keys,QueueOrder.signature(keys.reversed()),0,1))
        assertNull(QueueOrder.moved(indices,listOf("a","a","b"),QueueOrder.signature(listOf("a","a","b")),0,1))
        assertNull(QueueOrder.moved(indices,keys,QueueOrder.signature(keys),-1,2))
    }
    @Test fun noOpsAndEmptyQueuesNeverRemoveAnything() {
        assertNull(QueueOrder.moved(emptyList(),emptyList(),QueueOrder.signature(emptyList()),0,0))
        assertNull(QueueOrder.moved(listOf(2),listOf("a"),QueueOrder.signature(listOf("a")),0,0))
    }
}
