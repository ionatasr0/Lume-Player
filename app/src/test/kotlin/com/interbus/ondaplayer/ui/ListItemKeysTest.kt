package com.interbus.ondaplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ListItemKeysTest {
    @Test
    fun preservesKeysWhenOtherItemsAreInsertedOrMoved() {
        val before = listOf("one", "two", "two", "three").keysById { it }
        val after = listOf("three", "new", "one", "two", "two").keysById { it }
        assertEquals(listOf(before[3], "new:0", before[0], before[1], before[2]), after)
    }

    @Test
    fun keepsEveryOccurrenceDistinct() {
        val keys = listOf("song", "song", "song:0").keysById { it }
        assertEquals(keys.size, keys.toSet().size)
    }
}
