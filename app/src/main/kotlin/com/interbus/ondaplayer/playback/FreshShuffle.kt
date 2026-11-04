package com.interbus.ondaplayer.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/** Navigation history only; the Media3 timeline remains the sole playback queue. */
internal class ShuffleHistory {
    private var known = emptySet<String>()
    private val history = mutableListOf<String>()
    private val heard = mutableSetOf<String>()
    private var cursor = -1

    fun observe(keys: List<String>, current: String?): Boolean {
        val available = keys.toSet()
        val newQueue = keys.isNotEmpty() && (known.isEmpty() || known.none { it in available })
        if (newQueue || keys.isEmpty()) { history.clear(); heard.clear(); cursor = -1 }
        known = available
        history.removeAll { it !in available }; heard.retainAll(available)
        if (current == null || current !in available) return newQueue
        val existing = history.indexOf(current)
        if(existing==0 && cursor==history.lastIndex && history.size>1 && heard.containsAll(available)) heard.clear()
        if (existing >= 0) cursor = existing else {
            while (history.size > cursor + 1) history.removeAt(history.lastIndex)
            history += current; cursor = history.lastIndex
        }
        heard += current
        return newQueue
    }

    fun beginCycle() { heard.clear() }
    fun completed(keys: List<String>) = keys.isNotEmpty() && heard.containsAll(keys)

    fun permutation(keys: List<String>, current: String, previous: List<String>, random: Random): List<String> {
        require(keys.distinct().size == keys.size && current in keys)
        val before = history.take(cursor.coerceAtLeast(0)).filter { it in keys && it != current }
        val remaining = keys.filter { it != current && it !in before }
        val fresh = remaining.filter { it !in heard }.shuffled(random).toMutableList()
        // Random can draw the previous permutation again. Guarantee a change
        // whenever two unplayed occurrences can still be permuted.
        if (fresh.size > 1 && fresh == previous.filter { it in fresh }) fresh.add(fresh.removeAt(0))
        val alreadyHeard = previous.filter { it in remaining && it !in fresh }.distinct()
        return before + current + fresh + alreadyHeard + remaining.filter { it !in fresh && it !in alreadyHeard }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class FreshShuffleController(private val player: ExoPlayer, private val random: Random = Random.Default) : Player.Listener {
    private val history = ShuffleHistory()
    private var applying = false
    init { player.addListener(this); synchronize() }

    private fun keys(): List<String> = List(player.mediaItemCount) { i ->
        QueueIdentity.key(player.getMediaItemAt(i)) ?: player.currentTimeline.getWindow(i, Timeline.Window()).uid.toString()
    }
    private fun order(keys: List<String>): List<String> {
        val result = ArrayList<String>()
        val timeline = player.currentTimeline
        var i = timeline.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET && result.size < keys.size) {
            result += keys[i]; i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        }
        return result
    }
    private fun synchronize(): Boolean {
        val keys = keys()
        val current = keys.getOrNull(player.currentMediaItemIndex)
        val newQueue = history.observe(keys, current)
        return newQueue
    }
    private fun reshuffle() {
        if (applying || player.mediaItemCount == 0) return
        synchronize()
        val keys = keys()
        val current = keys.getOrNull(player.currentMediaItemIndex) ?: return
        val permutation = history.permutation(keys, current, order(keys), random)
        val indices = keys.withIndex().associate { it.value to it.index }
        applying = true
        try { player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(permutation.map { indices.getValue(it) }.toIntArray(), random.nextLong())) }
        finally { applying = false }
    }
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { if (shuffleModeEnabled) reshuffle() }
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (!applying && synchronize() && player.shuffleModeEnabled) reshuffle()
    }
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        synchronize()
    }
    fun release() { player.removeListener(this) }
}
