package com.interbus.ondaplayer.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Locale

class CatalogLiveTest {
    @Test fun searchesEveryCategoryAndOpensPublicCatalogResults() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("en"))
            runBlocking {
                MusicCatalog().use { catalog ->
                    val general = catalog.search("The Cardigans", CatalogFilter.ALL)
                    assertTrue("The unfiltered search returned no entries", general.items.isNotEmpty())
                    val songs = catalog.search("The Cardigans", CatalogFilter.SONGS)
                    val playable = songs.items.count { it.playerSelection()?.videoId != null }
                    assertTrue("The song search returned no usable video IDs", playable > 0)

                    val artists = catalog.search("The Cardigans", CatalogFilter.ARTISTS).items
                    val albums = catalog.search("The Cardigans", CatalogFilter.ALBUMS).items
                    val playlists = catalog.search("The Cardigans", CatalogFilter.PLAYLISTS).items
                    assertTrue("The artist search was empty", artists.isNotEmpty())
                    assertTrue("The album search was empty", albums.isNotEmpty())
                    assertTrue("The playlist search was empty", playlists.isNotEmpty())

                    for (item in listOf(artists.first(), albums.first(), playlists.first())) {
                        val details = catalog.browse(item.id)
                        assertTrue("No entries in ${item.kind} detail", details.items.isNotEmpty())
                    }
                    println("ONDA_LIVE general=${general.items.size} songs=${songs.items.size} playable=$playable " +
                        "artists=${artists.size} albums=${albums.size} playlists=${playlists.size} browsed=3")
                }
            }
        } finally {
            Locale.setDefault(previous)
        }
    }
}
