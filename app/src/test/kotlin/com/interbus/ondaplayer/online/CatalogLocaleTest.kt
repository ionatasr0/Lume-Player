package com.interbus.ondaplayer.online

import com.metrolist.innertubex.models.YouTubeLocale
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogLocaleTest {
    @Test fun fillsMissingRegionWithoutChangingLanguage() {
        assertEquals(
            YouTubeLocale(gl = "US", hl = "en"),
            YouTubeLocale(gl = "", hl = "en").withCatalogRegion(),
        )
        assertEquals(
            YouTubeLocale(gl = "US", hl = "pt-BR"),
            YouTubeLocale(gl = " ", hl = "pt-BR").withCatalogRegion(),
        )
    }

    @Test fun keepsTheSystemsRegionAndLanguage() {
        val locale = YouTubeLocale(gl = "BR", hl = "pt-BR")
        assertEquals(locale, locale.withCatalogRegion())
    }
}
