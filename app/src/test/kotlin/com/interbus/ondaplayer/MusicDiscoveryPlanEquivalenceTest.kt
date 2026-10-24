package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class MusicDiscoveryPlanEquivalenceTest {
    @Test fun preservesOrderingNullEntriesDeduplicationAndDoesNotMutateInput() {
        val random = Random(103)
        val names = arrayOf(null, "", "internal", "external", "external_primary", "sd-b", "sd-a", "SD-A", "é", "🌊", " ")
        repeat(500) {
            val input = MutableList(random.nextInt(40)) { names[random.nextInt(names.size)] }
            val snapshot = input.toList()
            assertEquals(MusicDiscoveryPlanTest.original(input), MusicDiscoveryPlan.volumes(input))
            assertEquals(snapshot, input)
        }
    }

    @Test fun resultRemainsMutableIndependentAndNeverInventsPrimaryStorage() {
        val input = arrayListOf<String?>("sd-a", "sd-a", null)
        val result = MusicDiscoveryPlan.volumes(input)
        result.add("extra")
        assertEquals(listOf("sd-a", "extra"), result)
        assertEquals(listOf("sd-a", "sd-a", null), input)
        assertTrue(MusicDiscoveryPlan.volumes(emptyList()).isEmpty())
    }
}
