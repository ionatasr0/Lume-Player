package com.interbus.ondaplayer.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.NoSampleRenderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.SessionResult
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Timeline/controller tests use a renderer that cannot output audio. Production factory is untouched. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class QueueCommandsTest {
    private fun player():ExoPlayer {
        val factory=RenderersFactory {_,_,_,_,_->arrayOf(object:NoSampleRenderer(){override fun getName()="no-audio-test";override fun render(positionUs:Long,elapsedRealtimeUs:Long){}})}
        val p=ExoPlayer.Builder(RuntimeEnvironment.getApplication(),factory).build()
        p.setMediaItems(QueueIdentity.ensure(List(15){i->MediaItem.Builder().setMediaId("7").setUri("file:///never-read.flac").setMediaMetadata(MediaMetadata.Builder().setTitle("Occurrence $i").build()).build()}),2,1350)
        return p
    }
    private fun keys(p:ExoPlayer)=(0 until p.mediaItemCount).map{QueueIdentity.key(p.getMediaItemAt(it))!!}
    @Test fun realTimelineMovePreservesCurrentHistoryDuplicatesAndMetadata() {
        val p=player()
        try {
            val before=keys(p);val current=before[2];val future=QueueOrder.upcoming(p).map{before[it]}
            assertEquals(SessionResult.RESULT_SUCCESS,QueueCommands.execute(p,QueueCommands.args(5,2,future)))
            val after=keys(p)
            assertEquals(before.size,after.size);assertEquals(before.toSet(),after.toSet());assertEquals(before.take(3),after.take(3))
            assertEquals(current,QueueIdentity.key(p.currentMediaItem!!));assertEquals(1350L,p.currentPosition)
            assertEquals(future[5],QueueOrder.upcoming(p).map{after[it]}[2])
            val titles=(0 until p.mediaItemCount).map{p.getMediaItemAt(it).mediaMetadata.title.toString()}.toSet()
            assertEquals((0..14).map{"Occurrence $it"}.toSet(),titles)
        } finally {p.release()}
    }
    @Test fun shuffledMoveOnlyChangesTheFuturePermutation() {
        val p=player()
        try {
            p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(IntArray(15){it},42));p.shuffleModeEnabled=true
            val before=keys(p);val future=QueueOrder.upcoming(p).map{before[it]}
            assertEquals(SessionResult.RESULT_SUCCESS,QueueCommands.execute(p,QueueCommands.args(5,2,future)))
            assertEquals(before,keys(p));assertTrue(p.shuffleModeEnabled);assertEquals(2,p.currentMediaItemIndex);assertEquals(1350L,p.currentPosition)
            assertEquals(future.toMutableList().apply{add(2,removeAt(5))},QueueOrder.upcoming(p).map{before[it]})
            NotificationActions.execute(p,NotificationActions.ACTION_SHUFFLE);NotificationActions.execute(p,NotificationActions.ACTION_SHUFFLE)
            assertEquals(before,keys(p));assertEquals(2,p.currentMediaItemIndex);assertEquals(1350L,p.currentPosition)
        } finally {p.release()}
    }
    @Test fun concurrentQueueChangeMakesOldGestureFailWithoutAnotherMutation() {
        val p=player()
        try {
            val before=keys(p);val args=QueueCommands.args(5,2,QueueOrder.upcoming(p).map{before[it]})
            p.removeMediaItem(14);val changed=keys(p)
            assertEquals(SessionResult.RESULT_ERROR_INVALID_STATE,QueueCommands.execute(p,args))
            assertEquals(changed,keys(p))
        } finally {p.release()}
    }
}
