package com.interbus.ondaplayer.flow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowProfileTest {
    private val track = FlowTrack.of(onlineTrack(1, "Banda", "Tema", durationMs = 200_000))

    @Test fun earlySkipCountsAndLateSkipDoesNot() {
        val early = FlowProfile().applied(FlowEvent.Skipped(track, 20_000), 0L)
        assertEquals(1, early.skipCount(track.mediaId))
        assertTrue(early.trackAffinity(track.mediaId) < 0)
        val late = FlowProfile().applied(FlowEvent.Skipped(track, 190_000), 0L)
        assertEquals(0, late.skipCount(track.mediaId))
        assertEquals(0.0, late.trackAffinity(track.mediaId), 1e-9)
    }

    @Test fun signalsAreGradualAndBounded() {
        var p = FlowProfile()
        repeat(100) { p = p.applied(FlowEvent.Favorited(track), 0L) }
        assertTrue(p.artistAffinity(track.artistKey) <= 50.0)
        assertTrue(p.trackAffinity(track.mediaId) <= 20.0)
        var n = FlowProfile()
        repeat(100) { n = n.applied(FlowEvent.Skipped(track, 0), 0L) }
        assertTrue(n.trackAffinity(track.mediaId) >= -5.0)
        assertEquals(100, n.skipCount(track.mediaId))
    }

    @Test fun startedRecordsRecencyWithoutJudgingTaste() {
        val p = FlowProfile().applied(FlowEvent.Started(track), 123L)
        assertEquals(123L, p.lastPlayedAt(track.mediaId))
        assertEquals(0.0, p.trackAffinity(track.mediaId), 1e-9)
        assertEquals(0.0, p.artistAffinity(track.artistKey), 1e-9)
    }

    @Test fun completedFavoritedAndManualAddsRaiseArtistAffinity() {
        var p = FlowProfile()
        p = p.applied(FlowEvent.Completed(track, 199_000), 0L)
        p = p.applied(FlowEvent.AddedManually(track), 0L)
        p = p.applied(FlowEvent.Repeated(track), 0L)
        assertTrue(p.artistAffinity("banda") > 2.0)
        assertEquals(listOf("banda"), p.topArtists)
        val less = p.applied(FlowEvent.Unfavorited(track), 0L)
        assertTrue(less.artistAffinity("banda") < p.artistAffinity("banda"))
    }

    @Test fun textKeysIgnoreNoiseAndFeaturedArtists() {
        assertEquals("banda", FlowText.artistKey("Banda - Topic"))
        assertEquals("banda", FlowText.artistKey("Banda feat. Alguém"))
        assertEquals("banda", FlowText.artistKey("Banda, Outra & Terceira"))
        assertEquals(FlowText.recordingKey("Tema (Official Video)", "Banda"), FlowText.recordingKey("Tema", "Banda - Topic"))
        assertEquals("tema|banda", FlowText.recordingKey("Tema (Ao Vivo)", "Banda"))
    }
}
