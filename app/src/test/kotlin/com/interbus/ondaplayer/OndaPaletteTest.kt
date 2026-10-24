package com.interbus.ondaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

/** Objetivo 2: cada cor da OndaPalette é a do design-tokens.css (visual aprovado), nos três temas. */
class OndaPaletteTest {
    @Test fun everyColorMatchesTheOfficialTokens() {
        val css = File(System.getProperty("onda.projectDir"), "app/src/main/assets/www/design-tokens.css").readText()
        for (theme in listOf("dark", "classic", "light")) {
            val block = Regex(":root\\[data-theme=$theme\\]\\{([^}]+)").find(css)!!.groupValues[1]
            fun token(name: String): Int = (0xFF000000L or Regex("--color-$name:#([0-9a-fA-F]{6});").find(block)!!.groupValues[1].toLong(16)).toInt()
            val p = OndaPalette.forTheme(theme)
            val expected = mapOf("bg" to p.background, "surface" to p.surface, "surface-2" to p.surface2, "surface-3" to p.surface3, "border" to p.border,
                "text" to p.text, "text-2" to p.text2, "text-3" to p.text3, "brand" to p.brand, "action" to p.action, "on-action" to p.onAction,
                "danger" to p.danger, "success" to p.success, "warning" to p.warning)
            for ((name, value) in expected) assertEquals("$theme --color-$name", token(name), value)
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
