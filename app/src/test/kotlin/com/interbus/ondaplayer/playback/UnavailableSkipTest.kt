package com.interbus.ondaplayer.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.interbus.ondaplayer.online.OnlineAvailability
import com.interbus.ondaplayer.online.OnlineTrack
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class UnavailableSkipTest {
    private lateinit var player: ExoPlayer
    private val local = MediaItem.Builder().setMediaId("424242").setUri("file:///local.wav").build()
    private val blocked = OnlineTrack("vx2u5uUu3DE", "Bloqueada", "Banda").toMediaItem()
    private val playable = OnlineTrack("dQw4w9WgXcQ", "Tocável", "Banda").toMediaItem()

    @Before fun setUp() {
        OnlineAvailability.reset()
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        player.setMediaItems(listOf(local, blocked, playable), 0, 0L)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After fun tearDown() { player.release(); OnlineAvailability.reset() }

    @Test fun nothingToDoWhileNothingIsKnownUnavailable() {
        assertNull(UnavailableSkip.target(player, stuck = true))
    }

    @Test fun playerStuckWaitingForAnUnavailableNextTrackJumpsOverIt() {
        OnlineAvailability.markUnavailable("vx2u5uUu3DE", "UNAVAILABLE")
        // Ainda no meio da faixa local e sem travamento: não pula antes da hora.
        assertNull(UnavailableSkip.target(player, stuck = false))
        // Travou na fronteira esperando a indisponível: vai direto para a tocável.
        assertEquals(2, UnavailableSkip.target(player, stuck = true))
    }

    @Test fun landingOnAnUnavailableTrackMovesToTheNextPlayable() {
        OnlineAvailability.markUnavailable("vx2u5uUu3DE", "UNAVAILABLE")
        player.seekTo(1, 0L); shadowOf(Looper.getMainLooper()).idle()
        assertTrue(UnavailableSkip.isUnavailable(player, 1))
        assertEquals(2, UnavailableSkip.target(player))
    }

    @Test fun noPlayableTrackLeftMeansNoSkipAndNoLoop() {
        OnlineAvailability.markUnavailable("vx2u5uUu3DE", "UNAVAILABLE")
        OnlineAvailability.markUnavailable("dQw4w9WgXcQ", "UNAVAILABLE")
        assertNull(UnavailableSkip.target(player, stuck = true))
        player.repeatMode = Player.REPEAT_MODE_ALL
        // Repetir a fila volta para a faixa local, que é tocável.
        assertEquals(0, UnavailableSkip.target(player, stuck = true))
    }

    @Test fun networkAndRateLimitAreNotUnavailability() {
        OnlineAvailability.markUnavailable("vx2u5uUu3DE", "NETWORK")
        OnlineAvailability.markUnavailable("vx2u5uUu3DE", "RATE_LIMITED")
        assertFalse(UnavailableSkip.isUnavailable(player, 1))
    }

    @Test fun recognizesTheStuckPlayerError() {
        class StuckPlayerException : RuntimeException()
        assertTrue(UnavailableSkip.isStuck(IllegalStateException("x", StuckPlayerException())))
        assertFalse(UnavailableSkip.isStuck(IllegalStateException("x")))
    }
}
