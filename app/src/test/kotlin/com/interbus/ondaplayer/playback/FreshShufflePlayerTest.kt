package com.interbus.ondaplayer.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class FreshShufflePlayerTest {
    private fun order(player:ExoPlayer):List<Int> {
        val result=mutableListOf<Int>()
        var index=player.currentTimeline.getFirstWindowIndex(true)
        while(index!=C.INDEX_UNSET && result.size<player.mediaItemCount) {
            result+=index;index=player.currentTimeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,true)
        }
        return result
    }
    @Test fun repeatedTogglesKeepCurrentPositionSequentialOrderAndPreviousTrack() {
        val player=ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        val controller=FreshShuffleController(player,Random(59))
        try {
            val items=(0..9).map { QueueIdentity.withKey(MediaItem.Builder().setMediaId("${it%3}").setUri("file:///track-$it.flac").build(),"occ_$it") }
            player.setMediaItems(items,4,1234L)
            player.shuffleModeEnabled=true
            assertEquals(4,order(player).first())
            val first=player.currentMediaItemIndex
            player.seekToNextMediaItem()
            val current=player.currentMediaItemIndex
            player.seekTo(4321L)
            var previous=order(player)
            repeat(30) {
                player.shuffleModeEnabled=false
                assertEquals(current,player.currentMediaItemIndex);assertEquals(4321L,player.currentPosition)
                assertEquals((0..9).toList(),List(player.mediaItemCount) { i -> QueueIdentity.key(player.getMediaItemAt(i))!!.removePrefix("occ_").toInt() })
                player.shuffleModeEnabled=true
                val next=order(player)
                assertEquals(listOf(first,current),next.take(2));assertNotEquals(previous.drop(2),next.drop(2))
                assertEquals(first,player.currentTimeline.getPreviousWindowIndex(current,Player.REPEAT_MODE_OFF,true))
                assertEquals(current,player.currentMediaItemIndex);assertEquals(4321L,player.currentPosition)
                assertEquals(Player.STATE_IDLE,player.playbackState)
                previous=next
            }
        } finally { controller.release();player.release() }
    }
    @Test fun repeatedSongsHaveIndependentStableOccurrenceKeys() {
        val item=MediaItem.Builder().setMediaId("1").build()
        val first=QueueIdentity.withKey(item,"existing")
        val items=QueueIdentity.unique(listOf(first,first,item,item),setOf("existing"))
        val keys=items.map { QueueIdentity.key(it)!! }
        assertEquals(4,keys.toSet().size);assertFalse("existing" in keys)
        assertEquals(listOf("1","1","1","1"),items.map { it.mediaId })
        assertEquals(keys,QueueIdentity.unique(items).map { QueueIdentity.key(it) })
    }
}
