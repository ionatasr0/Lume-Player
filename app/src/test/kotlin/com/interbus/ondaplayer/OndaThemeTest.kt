package com.interbus.ondaplayer

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class OndaThemeTest {
    @Test fun kotlinCallsJavaOracleAndPreservesFallbackForArbitraryStrings() {
        val random = Random(102)
        val values = mutableListOf<String?>(null, "light", "classic", "dark", "", "LIGHT")
        repeat(1000) {
            values.add(CharArray(random.nextInt(64)) { random.nextInt(65536).toChar() }.concatToString())
        }
        for (value in values) {
            assertEquals(OndaThemeInteropTest.legacyClean(value), OndaTheme.clean(value))
            assertEquals(OndaThemeInteropTest.legacyBackground(value), OndaTheme.background(value))
        }
    }
}
