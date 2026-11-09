package com.interbus.ondaplayer.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Locale

class CatalogLiveTest {
    @Test fun publicSearchReturnsPlayableVideoIds() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("en"))
            runBlocking {
                MusicCatalog().use { catalog ->
                    val general = catalog.search("The Cardigans", CatalogFilter.ALL)
                    assertTrue("The unfiltered search returned no entries", general.items.isNotEmpty())
                    val songs = catalog.search("The Cardigans", CatalogFilter.SONGS)
                    assertTrue("The song search returned no usable video IDs",
                        songs.items.any { it.playerSelection()?.videoId != null })
                }
            }
        } finally {
            Locale.setDefault(previous)
        }
    }
}
