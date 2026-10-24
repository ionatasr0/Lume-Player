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
    @Test fun allPaletteValuesMatchTheOfficialCss() {
        val css = File(System.getProperty("onda.projectDir"), "app/src/main/assets/www/design-tokens.css").readText()
        for (theme in listOf("dark", "classic", "light")) {
            val block = Regex(":root\\[data-theme=$theme\\]\\{([^}]+)").find(css)!!.groupValues[1]
            fun token(name: String): Int = (0xFF000000L or Regex("--color-$name:#([0-9a-fA-F]{6});").find(block)!!.groupValues[1].toLong(16)).toInt()
            val palette = DeviceInfoPalette.forTheme(theme)
            assertEquals(listOf(token("bg"), token("surface"), token("text"), token("text-2"), token("border")),
                listOf(palette.background, palette.surface, palette.text, palette.secondary, palette.border))
        }
    }
}
