package com.interbus.ondaplayer.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class CatalogLiveTest {
    @Test fun publicSearchReturnsPlayableVideoIds() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        runBlocking {
            MusicCatalog().use { catalog ->
                val page = catalog.search("The Cardigans", CatalogFilter.SONGS)
                assertTrue("The public catalog returned no usable video IDs",
                    page.items.any { it.playerSelection()?.videoId != null })
            }
        }
    }
}
