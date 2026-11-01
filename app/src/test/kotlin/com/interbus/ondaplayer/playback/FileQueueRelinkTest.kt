package com.interbus.ondaplayer.playback

import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class FileQueueRelinkTest {
    private lateinit var player:ExoPlayer
    @Before fun setup() {
        player=ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        PlaybackService::class.java.getDeclaredField("exo").apply{isAccessible=true}.set(null,player)
        player.setMediaItems((1L..4L).map{MediaItem.Builder().setMediaId(it.toString()).setUri("content://media/external/audio/media/$it").build()},1,9000)
        player.shuffleModeEnabled=true
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(intArrayOf(2,1,3,0),10L))
    }
    @After fun finish() {
        PlaybackService::class.java.getDeclaredField("exo").apply{isAccessible=true}.set(null,null)
        player.release()
    }
    private fun order():List<String> {
        val result=ArrayList<String>();var i=player.currentTimeline.getFirstWindowIndex(true)
        while(i!=C.INDEX_UNSET && result.size<player.mediaItemCount){result+=player.getMediaItemAt(i).mediaId;i=player.currentTimeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,true)}
        return result
    }
    @Test fun remappingQueuedFilesPreservesCurrentPositionAndCompleteShuffleOrder() {
        var sawBatch=false
        player.addListener(object:Player.Listener {
            override fun onTimelineChanged(timeline:Timeline,reason:Int){sawBatch=sawBatch || PlaybackService.updatingReferences}
        })
        Playback.relinkFiles(mapOf(1L to 11L,3L to 33L),emptySet())
        assertEquals(listOf("33","2","4","11"),order())
        assertEquals("2",player.currentMediaItem?.mediaId);assertEquals(9000,player.currentPosition)
        assertEquals("content://media/external/audio/media/11",player.getMediaItemAt(0).localConfiguration?.uri.toString())
        assertTrue(sawBatch);assertFalse(PlaybackService.updatingReferences)
    }
    @Test fun deletingAQueuedFilePreservesTheOrderOfSurvivingOccurrences() {
        Playback.relinkFiles(emptyMap(),setOf(1L,3L))
        assertEquals(listOf("2","4"),order());assertEquals(2,player.mediaItemCount)
        assertEquals("2",player.currentMediaItem?.mediaId);assertEquals(9000,player.currentPosition)
    }
    @Test fun remappingTheCurrentFileKeepsItsSeekPositionAndPauseState() {
        Playback.relinkFiles(mapOf(2L to 22L),emptySet())
        assertEquals("22",player.currentMediaItem?.mediaId);assertEquals(9000,player.currentPosition)
        assertFalse(player.playWhenReady);assertEquals(listOf("3","22","4","1"),order())
    }
    private fun queuedTrack()=com.interbus.ondaplayer.data.Track(5,"Nova","Artista","Álbum",0,30000,1,0,"/Music","Music","audio/flac",0)
    private fun upcoming():List<String> {
        val result=ArrayList<String>();var i=player.currentMediaItemIndex
        while(result.size<player.mediaItemCount){i=player.currentTimeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,true);if(i==C.INDEX_UNSET)break;result+=player.getMediaItemAt(i).mediaId}
        return result
    }
    @Test fun playNextActuallyPlaysNextInShuffleEvenIfRandomInsertionWasBeforeCurrent() {
        Playback.queueAll(listOf(queuedTrack()),true)
        assertEquals(listOf("5","4","1"),upcoming());assertEquals(5,player.mediaItemCount)
    }
    @Test fun appendActuallyStaysAtTheEndOfTheUpcomingShuffleQueue() {
        Playback.queueAll(listOf(queuedTrack()),false)
        assertEquals(listOf("4","1","5"),upcoming());assertEquals(5,player.mediaItemCount)
    }

}
