package com.interbus.ondaplayer.online

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.interbus.ondaplayer.ui.LocalNav
import com.interbus.ondaplayer.ui.OndaNav
import com.interbus.ondaplayer.ui.OndaTheme
import com.interbus.ondaplayer.ui.OnlineSearchScreen
import com.interbus.ondaplayer.ui.Route
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun nativeSearchShowsResultsAndHandsARealTrackToPlayback() {
        val song = CatalogItem("dQw4w9WgXcQ", CatalogKind.SONG, "Faixa de teste", "Banda de teste · Disco", artist = "Banda de teste", durationMs = 213_000)
        val album = CatalogItem("MPREb_fixture", CatalogKind.ALBUM, "Álbum de teste", "Banda de teste")
        var searched = ""
        val opened = ArrayList<Route>()
        var played: Pair<List<OnlineTrack>, Int>? = null
        val source = object : CatalogSource {
            override suspend fun search(query: String, filter: CatalogFilter, continuation: String?): CatalogPage {
                searched = query
                return CatalogPage(listOf(song, album), null)
            }
            override suspend fun browse(id: String, continuation: String?): CatalogPage = CatalogPage(listOf(song), null)
            override fun close() = Unit
        }
        val nav = OndaNav(open = { opened += it }, back = {}, openPlayer = {}, openTab = {}, openQueue = {}, showInfo = {}, manageTrack = { _, _ -> }, manageFolder = {})
        compose.setContent {
            OndaTheme {
                CompositionLocalProvider(LocalNav provides nav) {
                    OnlineSearchScreen(catalog = { source }, onPlaySong = { q, i -> played = q to i })
                }
            }
        }

        compose.onNodeWithText("Pesquise no catálogo online").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("The Cardigans")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("Faixa de teste").assertIsDisplayed()
        compose.onNodeWithText("Álbum de teste").performClick()
        compose.onNodeWithText("Faixa de teste").performClick()
        compose.runOnIdle {
            assertEquals("The Cardigans", searched)
            assertEquals(Route.OnlineBrowse("MPREb_fixture", "ALBUM", "Álbum de teste", "Banda de teste", null), opened.single())
            val (queue, index) = played!!
            assertEquals(0, index)
            assertEquals("dQw4w9WgXcQ", queue.single().videoId)
            assertEquals("yt:dQw4w9WgXcQ", queue.single().mediaId)
            assertEquals("Banda de teste", queue.single().artist)
            assertEquals(213_000L, queue.single().durationMs)
        }
    }
}
