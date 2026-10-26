package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileNotFoundException
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LibraryDiagnosticsTest {
    @Test fun boundedEventsKeepSessionCountsWithoutPrivateInputs() {
        val logs = mutableListOf<String>()
        val recorder = LibraryDiagnosticsRecorder({ 0 }) { logs.add(it) }
        repeat(100) { recorder.record(LibraryDiagnostics.Operation.METADATA, LibraryDiagnostics.Outcome.OK, 4) }
        val snapshot = recorder.snapshot()
        assertEquals(48, snapshot.getJSONArray("recent").length())
        assertEquals(100L, snapshot.getJSONArray("counts").getJSONObject(0).getLong("count"))
        assertTrue(logs.isEmpty())
        val secret = "content://private/Secret/Music.flac"
        val error = IOException(secret)
        assertEquals(LibraryDiagnostics.Outcome.IO_ERROR, LibraryDiagnostics.failure(error))
        assertFalse(LibraryDiagnostics.publicError(error).contains(secret))
        assertFalse(snapshot.toString().contains(secret))
    }
    @Test fun absenceAndCancellationAreNotReportedAsFailures() {
        val logs = mutableListOf<String>()
        val recorder = LibraryDiagnosticsRecorder({ 0 }) { logs.add(it) }
        for (outcome in listOf(LibraryDiagnostics.Outcome.NO_ART, LibraryDiagnostics.Outcome.NOT_AVAILABLE, LibraryDiagnostics.Outcome.CANCELLED, LibraryDiagnostics.Outcome.SKIPPED))
            recorder.record(LibraryDiagnostics.Operation.ART_EMBEDDED, outcome, 5_000)
        assertTrue(logs.isEmpty())
        assertEquals(LibraryDiagnostics.Outcome.NOT_AVAILABLE, LibraryDiagnostics.thumbnailFailure(FileNotFoundException("private")))
        assertEquals(LibraryDiagnostics.Outcome.PERMISSION, LibraryDiagnostics.thumbnailFailure(SecurityException("private")))
    }
    @Test fun warningsAreRateLimitedWhileCountersRemainAccurate() {
        var now = 0L
        val logs = mutableListOf<String>()
        val recorder = LibraryDiagnosticsRecorder({ now }) { logs.add(it) }
        repeat(20) { recorder.record(LibraryDiagnostics.Operation.MEDIASTORE, LibraryDiagnostics.Outcome.PERMISSION, 5) }
        assertEquals(1, logs.size)
        now = 10_000
        recorder.record(LibraryDiagnostics.Operation.MEDIASTORE, LibraryDiagnostics.Outcome.PERMISSION, 5)
        assertEquals(2, logs.size)
        assertEquals(21L, recorder.snapshot().getJSONArray("counts").getJSONObject(0).getLong("count"))
        assertTrue(logs.all { it == "operation=MEDIASTORE outcome=PERMISSION durationMs=5 slow=false" })
    }
    @Test fun slowSuccessfulOperationsAndInvalidDurationsHaveBoundedMeasurements() {
        val logs = mutableListOf<String>()
        val recorder = LibraryDiagnosticsRecorder({ 0 }) { logs.add(it) }
        recorder.record(LibraryDiagnostics.Operation.SYNC, LibraryDiagnostics.Outcome.OK, -7)
        recorder.record(LibraryDiagnostics.Operation.SYNC, LibraryDiagnostics.Outcome.OK, 500)
        assertEquals(1, logs.size)
        assertTrue(logs.single().endsWith("slow=true"))
        assertEquals(0L, recorder.snapshot().getJSONArray("recent").getJSONObject(0).getLong("durationMs"))
    }
}
