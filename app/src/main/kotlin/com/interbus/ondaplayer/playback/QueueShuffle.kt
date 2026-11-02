package com.interbus.ondaplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

@OptIn(UnstableApi::class)
internal object QueueShuffle {
    fun apply(player:ExoPlayer,upcoming:List<Int>) {
        val timeline=player.currentTimeline;if(timeline.isEmpty)return
        val count=player.mediaItemCount;val current=player.currentMediaItemIndex
        val before=ArrayList<Int>();var index=timeline.getFirstWindowIndex(true)
        while(index!=C.INDEX_UNSET && index!=current && before.size<count){before+=index;index=timeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,true)}
        val used=(before+current+upcoming).toSet()
        val order=(before+current+upcoming+(0 until count).filter{it !in used}).distinct()
        if(order.size!=count || order.any{it !in 0 until count})return
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(),Random.nextLong()))
    }
}
