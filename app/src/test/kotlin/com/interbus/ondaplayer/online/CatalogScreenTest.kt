package com.interbus.ondaplayer.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.interbus.ondaplayer.ui.OndaTheme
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

    @Test fun nativeSearchShowsResultsAndHandsARealIdToPlayback() {
        val song = CatalogItem("dQw4w9WgXcQ", CatalogKind.SONG, "Faixa de teste", "Banda de teste")
        val album = CatalogItem("MPREb_fixture", CatalogKind.ALBUM, "Álbum de teste", "")
        var searched = ""
        var opened = ""
        var selected: YouTubeSelection? = null
        val source = object : CatalogSource {
            override suspend fun search(query: String, filter: CatalogFilter, continuation: String?): CatalogPage {
                searched = query
                return CatalogPage(listOf(song, album), null)
            }

            override suspend fun browse(id: String, continuation: String?): CatalogPage {
                opened = id
                return CatalogPage(listOf(song), null)
            }

            override fun close() = Unit
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val state = remember { CatalogState(scope) { source } }
            var input by remember { mutableStateOf("") }
            OndaTheme {
                CatalogScreen(state, input, false, { input = it }, {}, { selected = it })
            }
        }

        compose.onNodeWithText("Onda Online").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("The Cardigans")
        compose.onNodeWithText("Pesquisar").performClick()
        compose.onNodeWithText("Faixa de teste").assertIsDisplayed()
        compose.onNodeWithText("Álbum de teste").performClick()
        compose.onNodeWithText("Voltar à busca").assertIsDisplayed()
        compose.onNodeWithText("Faixa de teste").performClick()
        compose.runOnIdle {
            assertEquals("The Cardigans", searched)
            assertEquals("MPREb_fixture", opened)
            assertEquals("dQw4w9WgXcQ", selected?.videoId)
        }
    }
}
