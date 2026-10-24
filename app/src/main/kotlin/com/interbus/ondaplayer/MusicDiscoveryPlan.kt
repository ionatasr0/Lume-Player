package com.interbus.ondaplayer

/** Orders concrete mounted volume names only; never invents storage or touches Android APIs. */
internal class MusicDiscoveryPlan private constructor() {
    companion object {
        @JvmStatic
        fun volumes(mounted: Collection<String?>): MutableList<String> {
            val unique = HashSet(mounted)
            unique.removeAll(setOf(null, "", "internal", "external"))
            val result = ArrayList(unique.filterNotNull())
            result.sortWith(Comparator { a, b ->
                when {
                    a == b -> 0
                    a == "external_primary" -> -1
                    b == "external_primary" -> 1
                    else -> a.compareTo(b)
                }
            })
            return result
        }
    }
}
