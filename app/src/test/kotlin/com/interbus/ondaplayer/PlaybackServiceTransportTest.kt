package com.interbus.ondaplayer

import android.os.Looper
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer.MediaItemData
import androidx.media3.common.FlagSet
import androidx.media3.session.MediaSession
import androidx.media3.test.utils.FakePlayer
import java.time.Duration
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

/** Service protocol regressions with a deterministic Media3 player; no physical audio latency claim. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class PlaybackServiceTransportTest {
    private lateinit var life: ServiceController<PlaybackService>
    private lateinit var service: PlaybackService
    private lateinit var engine: FakePlayer
    private lateinit var events: Player.Listener
    private val tracks = listOf(track("a"), track("b"))
    private val items = tracks.map { MediaItem.Builder().setMediaId(it.getString("id"))
        .setUri("onda-track:///" + it.getString("id"))
        .setMediaMetadata(OndaAudioController.metadata(it)).build() }
    private var seeks = 0
    private var resolutions = 0

    @Before fun setup() {
        life = Robolectric.buildService(PlaybackService::class.java).create()
        service = life.get()
        events = ReflectionHelpers.getField(service, "events")
        val oldController = ReflectionHelpers.getField<OndaAudioController>(service, "controller")
        oldController.player().removeListener(events)
        val oldSession = ReflectionHelpers.getField<MediaSession>(service, "session")
        service.removeSession(oldSession)
        oldSession.release()
        oldController.close()
        engine = FakePlayer(playbackState = Player.STATE_READY, bufferingDelayMs = 0,
            playlist = items.map { MediaItemData.Builder(it.mediaId).setMediaItem(it)
                .setIsSeekable(true).setDurationUs(30_000_000).build() })
        val player = object : ForwardingPlayer(engine) {
            override fun seekTo(index: Int, positionMs: Long) { seeks++; super.seekTo(index, positionMs) }
            override fun seekTo(positionMs: Long) { seeks++; super.seekTo(positionMs) }
        }
        val controller = OndaAudioController(player, OndaAudioController.Resolver { track ->
            resolutions++; items.first { it.mediaId == track.getString("id") }
        })
        ReflectionHelpers.setField(service, "player", player)
        ReflectionHelpers.setField(service, "controller", controller)
        val session = MediaSession.Builder(service, player).build()
        ReflectionHelpers.setField(service, "session", session)
        service.addSession(session)
        ReflectionHelpers.setField(service, "current", tracks[0])
        ReflectionHelpers.setField(service, "queue", JSONArray(tracks))
        PlaybackService.queueSnapshot = JSONArray(tracks).toString()
        ReflectionHelpers.setField(service, "timelineKey", PlaybackService.queueSnapshot + "|off|false|a")
        player.addListener(events)
    }

    @After fun teardown() { life.destroy() }

    @Test fun readyPauseResumePublishesAndRestartsPositionUpdates() {
        engine.play()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(snapshot().getBoolean("playing"))
        service.handle(JSONObject().put("action", "pause"))
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(engine.isPlaying)
        assertFalse(snapshot().getBoolean("playing"))
        service.handle(JSONObject().put("action", "play"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Player.STATE_READY, engine.playbackState)
        assertTrue(snapshot().getBoolean("playing"))
        engine.setPosition(1234)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertEquals(1.734, snapshot().getDouble("position"), 0.001)
        service.handle(JSONObject().put("action", "pause"))
        assertFalse(engine.playWhenReady)
    }

    @Test fun automaticTransitionPublishesIdentityWithoutReadyOrTicker() {
        // Exercise the exact AUTO callback and batched event used by gapless playback.
        events.onMediaItemTransition(items[1], Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        events.onEvents(engine, Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_ITEM_TRANSITION).build()))
        assertEquals("b", snapshot().getString("id"))
        assertEquals(Player.STATE_READY, engine.playbackState)
    }

    @Test fun newSelectionResolvesQueueOnceAndDoesNotSeekAgainOnReady() {
        service.handle(JSONObject().put("action", "play").put("track", tracks[1])
            .put("queue", JSONArray(tracks)).put("repeat", "all").put("position", 9000))
        assertEquals("one queue projection per selection", 2, resolutions)
        assertEquals(1, seeks)
        events.onPlaybackStateChanged(Player.STATE_READY)
        assertEquals("READY must not repeat the initial seek", 1, seeks)
        service.handle(JSONObject().put("action", "seek").put("position", 12000))
        events.onPlaybackStateChanged(Player.STATE_READY)
        assertEquals("READY must not undo the user's seek", 12000L, engine.currentPosition)
    }

    @Test fun seekPublishesImmediatelyAndCoalescesBookmarkWork() {
        for (position in listOf(2000, 4000, 8000)) {
            service.handle(JSONObject().put("action", "seek").put("position", position))
        }
        assertEquals(3, seeks)
        assertEquals(8.0, snapshot().getDouble("position"), 0.001)
        assertEquals(-1L, ReflectionHelpers.getField<Long>(service, "lastWidgetSync").toLong())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertFalse(ReflectionHelpers.getField<Boolean>(service, "widgetSyncScheduled"))
        assertEquals(8000L, NativeSessionStore.read(service).position)
    }

    @Test fun shufflePreviousAtStartRestartsAndTogglingNeverDropsTracks() {
        // Operação Labs 29/10: no começo da ordem aleatória, Anterior recomeça a faixa (antes saltava para o fim).
        ReflectionHelpers.setField(service, "shuffle", true)
        service.handle(JSONObject().put("action", "previous"))
        assertEquals("a", snapshot().getString("id"))
        assertEquals(1, seeks)
        assertEquals(listOf("a", "b"), ids())
        service.handle(JSONObject().put("action", "shuffle_toggle"))
        assertFalse(snapshot().getBoolean("shuffle"))
        assertEquals(listOf("a", "b"), ids())
        service.handle(JSONObject().put("action", "shuffle_toggle"))
        assertTrue(snapshot().getBoolean("shuffle"))
        assertEquals("a", ids().first())
        assertEquals(setOf("a", "b"), ids().toSet())
        service.handle(JSONObject().put("action", "shuffle_toggle"))
        assertEquals("desligar restaura a ordem original", listOf("a", "b"), ids())
    }

    private fun ids(): List<String> { val q = JSONArray(PlaybackService.queueSnapshot); return (0 until q.length()).map { q.getJSONObject(it).getString("id") } }
    private fun snapshot() = JSONObject(PlaybackService.snapshot)
    companion object {
        private fun track(id: String) = JSONObject().put("id", id).put("title", id).put("duration", 30)
    }
}
