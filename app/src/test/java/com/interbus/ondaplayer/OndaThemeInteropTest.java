package com.interbus.ondaplayer;

import org.junit.Test;
import static org.junit.Assert.*;

/** Frozen Java 1.0.1 behavior as an independent migration oracle. */
public class OndaThemeInteropTest {
    static String legacyClean(String value) {
        return "light".equals(value) ? "light" : "classic".equals(value) ? "classic" : "dark";
    }
    static int legacyBackground(String value) {
        switch (legacyClean(value)) {
            case "light": return 0xFFFFFFFF;
            case "classic": return 0xFF101B16;
            default: return 0xFF000000;
        }
    }
    @Test public void nativeBackgroundsStillMatchProductionCss() throws Exception {
        String css = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
            System.getProperty("onda.projectDir"), "app/src/main/assets/www/design-tokens.css")),
            java.nio.charset.StandardCharsets.UTF_8);
        for (String theme : new String[]{"dark", "classic", "light"}) {
            java.util.regex.Matcher match = java.util.regex.Pattern.compile(
                ":root\\[data-theme=" + theme + "\\]\\{[^}]*?--color-bg:#([0-9a-fA-F]{6});")
                .matcher(css);
            assertTrue("CSS palette exists for " + theme, match.find());
            assertEquals((int)(0xFF000000L | Long.parseLong(match.group(1),16)), OndaTheme.background(theme));
        }
    }
    @Test public void javaCallsKotlinWithTheSameStaticSignaturesAndNullBehavior() {
        String[] values = {null, "", "dark", "classic", "light", "amoled", "auto",
            "unknown", "Light", " light", "classic ", "\n", "é", "🌊"};
        for (String value : values) {
            assertEquals(legacyClean(value), OndaTheme.clean(value));
            assertEquals(legacyBackground(value), OndaTheme.background(value));
        }
        assertEquals(0xFF000000, OndaTheme.background("dark"));
        assertEquals(0xFF101B16, OndaTheme.background("classic"));
        assertEquals(0xFFFFFFFF, OndaTheme.background("light"));
    }
}
