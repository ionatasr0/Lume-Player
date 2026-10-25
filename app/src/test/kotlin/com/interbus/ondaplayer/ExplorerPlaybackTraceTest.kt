package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExplorerPlaybackTraceTest {
    @Test fun measurementsUseOneMonotonicClockAndFirstEventPerStage() {
        var time = 1000L
        val r = ExplorerLatencyRecorder { time }
        r.begin("xp-1"); time += 3; r.mark("xp-1", "previewStart")
        time += 7; r.mark("xp-1", "previewReady"); r.command("xp-1", 12.5)
        time += 4; r.select("xp-1", "private-track-id")
        time += 26; r.current("private-track-id", "audioAdvancing", time)
        time += 50; r.current("private-track-id", "audioAdvancing", time)
        val all = r.snapshot(); val row = all.getJSONArray("samples").getJSONObject(0)
        assertEquals(12.5, row.getDouble("webTapToCommandMs"), 0.0)
        assertEquals(40, row.getJSONObject("nativeMs").getLong("audioAdvancing"))
        assertEquals(7, row.getJSONObject("nativeMs").getLong("previewReady") - row.getJSONObject("nativeMs").getLong("previewStart"))
        assertFalse(all.toString().contains("private-track-id"))
    }
    @Test fun delayedEventsAndOtherTracksCannotCompleteNewAttempt() {
        var time = 100L; val r = ExplorerLatencyRecorder { time }
        r.begin("xp-a"); time = 200; r.select("xp-a", "a")
        r.current("a", "audioAdvancing", 150); r.current("b", "audioAdvancing", 210)
        assertFalse(r.snapshot().getJSONArray("samples").getJSONObject(0).getJSONObject("nativeMs").has("audioAdvancing"))
        r.select("", "a"); time = 300; r.current("a", "audioAdvancing", 300)
        assertFalse(r.snapshot().getJSONArray("samples").getJSONObject(0).getJSONObject("nativeMs").has("audioAdvancing"))
    }
    @Test fun boundedInMemoryAndNoFabricatedTimingForAbsentEvents() {
        val r = ExplorerLatencyRecorder { 20L }
        r.begin("content://files/private"); assertEquals(0, r.snapshot().getJSONArray("samples").length())
        for (i in 0..39) r.begin("xp-$i")
        r.command("xp-39", Double.NaN); r.mark("xp-39", "untrusted-stage")
        val rows = r.snapshot().getJSONArray("samples")
        assertEquals(30, rows.length()); assertEquals("xp-10", rows.getJSONObject(0).getString("token"))
        val last = rows.getJSONObject(29)
        assertFalse(last.has("webTapToCommandMs")); assertFalse(last.getJSONObject("nativeMs").has("audioAdvancing"))
        assertFalse(last.getJSONObject("nativeMs").has("untrusted-stage"))
    }
}
