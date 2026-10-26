package com.interbus.ondaplayer

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DeviceInfoStateTest {
    @Test fun nativeRowsAndReportMatchTheSharedWebFixtures() {
        val samples = JSONArray(File(System.getProperty("onda.projectDir"), "tests/fixtures/device-info-parity.json").readText())
        for (i in 0 until samples.length()) {
            val sample = samples.getJSONObject(i)
            val state = DeviceInfoState.fromJson(sample.getJSONObject("info").toString(), sample.getInt("trackCount"))
            val expected = sample.getJSONArray("values")
            assertEquals((0 until expected.length()).map { expected.getString(it) }, state.rows.map { it.value })
            assertEquals(listOf("Aparelho", "Android", "Versão do Onda", "Músicas na biblioteca", "Saída de áudio"), state.rows.map { it.label })
            assertEquals("Onda — informações do aparelho\n" + state.rows.joinToString("\n") { "${it.label}: ${it.value}" }, state.report())
        }
    }
    @Test fun malformedSnapshotDoesNotInventInformation() {
        assertEquals(DeviceInfoState.fromJson("{}", 0), DeviceInfoState.fromJson("{broken", -5))
        assertEquals(DeviceInfoState.fromJson("{}", 0), DeviceInfoState.fromJson(null, 0))
    }
    @Test fun informationScreenKeepsTheNativePaletteDuringWebViewOnlyV2() {
        // V2 styles the WebView only. Native constants are independently locked by OndaPaletteTest.
        for (theme in listOf("dark", "classic", "light")) {
            val native = OndaPalette.forTheme(theme)
            val palette = DeviceInfoPalette.forTheme(theme)
            assertEquals(listOf(native.background, native.surface, native.text, native.text2, native.border),
                listOf(palette.background, palette.surface, palette.text, palette.secondary, palette.border))
        }
    }
}
