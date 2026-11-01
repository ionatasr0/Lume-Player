package com.interbus.ondaplayer.playback

/** A drag is valid only for the exact occurrences and order it started with. */
internal object QueueOrder {
    fun moved(indices: List<Int>, keys: List<String>, expected: List<String>?, from: Int, to: Int): List<Int>? {
        if (expected != null && keys != expected) return null
        if (indices.size != keys.size || from !in indices.indices || to !in indices.indices || from == to) return null
        return indices.toMutableList().apply { add(to,removeAt(from)) }
    }
}
