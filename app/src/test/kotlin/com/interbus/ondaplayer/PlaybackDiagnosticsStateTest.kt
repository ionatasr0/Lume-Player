package com.interbus.ondaplayer

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Objetivo 2: a tela Compose mostra as mesmas linhas da interface web (fixture gerado do audio-fidelity.js). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PlaybackDiagnosticsStateTest {
    @Test fun rowsMatchTheWebInterface() {
        val samples = JSONArray(File(System.getProperty("onda.projectDir"), "tests/fixtures/playback-diagnostics-parity.json").readText())
        for (i in 0 until samples.length()) {
            val sample = samples.getJSONObject(i)
            val expected = sample.getJSONArray("rows").let { rows -> (0 until rows.length()).map { rows.getJSONArray(it).let { r -> DiagnosticsRow(r.getString(0), r.getString(1)) } } }
            assertEquals("amostra $i", expected, PlaybackDiagnosticsState.fromJson(sample.getJSONObject("input").toString()).rows)
        }
    }

    @Test fun brokenJsonShowsTheIdleHintAndReportHasEveryRow() {
        assertEquals(listOf(DiagnosticsRow("Reprodução", "Toque uma música para ver o diagnóstico")), PlaybackDiagnosticsState.fromJson("{quebrado").rows)
        assertEquals(PlaybackDiagnosticsState.fromJson(null), PlaybackDiagnosticsState.fromJson("{}"))
        val state = PlaybackDiagnosticsState(listOf(DiagnosticsRow("Arquivo", "FLAC"), DiagnosticsRow("Resultado", "ok")))
        assertEquals("Onda — diagnóstico da reprodução\nArquivo: FLAC\nResultado: ok", state.report())
    }
}
