package com.interbus.ondaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

/** V2 changes only the WebView. Preserve every native color until native UI migration is authorized. */
class OndaPaletteTest {
    @Test fun nativeColorsKeepTheirLegacyContractWhileWebViewUsesV2() {
        val css = File(System.getProperty("onda.projectDir"), "app/src/main/assets/www/design-tokens.css").readText()
        val legacy = mapOf(
            "dark" to listOf(0x000000,0x141414,0x161616,0x1C1C1C,0x262626,0xFFFFFF,0xA3A3A3,0x8F8F8F,0xC8E77A,0xFFFFFF,0x0A0A0A,0xFFB4AB,0xB8DCAB,0xF1D48A),
            "classic" to listOf(0x101B16,0x16291E,0x1A2F23,0x20382A,0x365340,0xF3F7EF,0xB7C7B5,0xA5B8A3,0xC8E77A,0xF3F7EF,0x101B16,0xFFB4AB,0xB8DCAB,0xF1D48A),
            "light" to listOf(0xFFFFFF,0xF7F7F7,0xF2F2F2,0xECECEC,0xCECECE,0x111111,0x525252,0x626262,0x47651B,0x111111,0xFFFFFF,0xA52622,0x2E6127,0x715400)
        )
        for (theme in listOf("dark", "classic", "light")) {
            val block = Regex(":root\\[data-theme=$theme\\]\\{([^}]+)").find(css)!!.groupValues[1]
            fun token(name: String): Int = (0xFF000000L or Regex("--color-$name:#([0-9a-fA-F]{6});").find(block)!!.groupValues[1].toLong(16)).toInt()
            val p = OndaPalette.forTheme(theme)
            val native = mapOf("bg" to p.background, "surface" to p.surface, "surface-2" to p.surface2, "surface-3" to p.surface3, "border" to p.border,
                "text" to p.text, "text-2" to p.text2, "text-3" to p.text3, "brand" to p.brand, "action" to p.action, "on-action" to p.onAction,
                "danger" to p.danger, "success" to p.success, "warning" to p.warning)
            val expected = legacy.getValue(theme).map { (0xFF000000L or it.toLong()).toInt() }
            assertEquals("$theme native palette stays unchanged", expected, native.values.toList())
            assertEquals("$theme launch background still agrees", token("bg"), p.background)
            assertEquals(theme == "light", p.lightSystemBars)
        }
    }

    @Test fun unknownThemesFallBackToDarkAndOldHelpersKeepTheirValues() {
        for (value in listOf(null, "", "amoled", "LIGHT", "dark")) assertSame(OndaPalette.DARK, OndaPalette.forTheme(value))
        assertSame(OndaPalette.CLASSIC, OndaPalette.forTheme("classic"))
        assertEquals(0xFF000000.toInt(), OndaTheme.background("dark")); assertEquals(0xFF101B16.toInt(), OndaTheme.background("classic")); assertEquals(-1, OndaTheme.background("light"))
        assertEquals(DeviceInfoPalette(-1, 0xFFF7F7F7.toInt(), 0xFF111111.toInt(), 0xFF525252.toInt(), 0xFFCECECE.toInt()), DeviceInfoPalette.forTheme("light"))
    }
}
