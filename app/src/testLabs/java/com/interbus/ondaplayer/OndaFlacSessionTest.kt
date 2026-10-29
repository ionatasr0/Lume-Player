package com.interbus.ondaplayer

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer.MediaItemData
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.test.utils.FakePlayer
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** A real local MediaController/MediaSession pair exercises the same transport used by notifications. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class OndaFlacSessionTest {
    private fun pump(done: () -> Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!done() && System.nanoTime() < deadline) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(1) }
        assertTrue("MediaSession command timed out", done())
    }
    @Test fun externalPlayPauseSeekNextPreviousReachOneTransportAndPublishMetadata() {
        val items = listOf("a", "b").map { id ->
            MediaItemData.Builder(id).setMediaItem(MediaItem.Builder().setMediaId(id).setUri("file:///$id.flac").build())
                .setIsSeekable(true).setDurationUs(30_000_000).build()
        }
        val player = FakePlayer(playbackState = Player.STATE_READY, bufferingDelayMs = 0, playlist = items)
        val calls = mutableListOf<String>()
        val transport = SessionTransport(player, object : SessionTransport.Commands {
            override fun play() { calls += "play"; player.play() }
            override fun pause() { calls += "pause"; player.pause() }
            override fun stop() { calls += "stop"; player.stop() }
            override fun next() { calls += "next"; player.seekTo(1, 0) }
            override fun previous() { calls += "previous"; player.seekTo(0, 0) }
            override fun seek(position: Long) { calls += "seek:$position"; player.seekTo(position) }
            override fun select(index: Int, position: Long) { calls += "select:$index"; player.seekTo(index, position) }
            override fun repeat(mode: Int) { player.repeatMode = mode }
            override fun shuffle(enabled: Boolean) { player.shuffleModeEnabled = enabled }
            override fun prepare() { player.prepare() }
        })
        val session = MediaSession.Builder(RuntimeEnvironment.getApplication(), transport).setCallback(object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
                MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS).build()
        }).build()
        var controller: MediaController? = null
        try {
            val future = MediaController.Builder(RuntimeEnvironment.getApplication(), session.token).buildAsync()
            pump { future.isDone }; controller = future.get()
            controller.play(); pump { "play" in calls }
            assertTrue(player.playWhenReady)
            controller.pause(); pump { "pause" in calls }
            assertFalse(player.playWhenReady)
            controller.seekTo(12000); pump { "seek:12000" in calls }
            assertEquals(12000L, player.currentPosition)
            controller.seekToNextMediaItem(); pump { "next" in calls && controller.currentMediaItem?.mediaId == "b" }
            controller.seekToPreviousMediaItem(); pump { "previous" in calls && controller.currentMediaItem?.mediaId == "a" }
        } finally { controller?.release(); session.release(); player.release() }
    }
}
