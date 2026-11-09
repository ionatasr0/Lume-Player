package com.interbus.ondaplayer.online

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.interbus.ondaplayer.ui.OndaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CatalogLiveScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun realSearchRendersASelectableSongInCompose() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        lateinit var catalog: CatalogState
        var selection: YouTubeSelection? = null
        compose.setContent {
            val scope = rememberCoroutineScope()
            val state = remember { CatalogState(scope) }
            catalog = state
            var input by remember { mutableStateOf("") }
            DisposableEffect(state) {
                onDispose { state.close() }
            }
            OndaTheme {
                CatalogScreen(state, input, false, { input = it }, {}, { selection = it })
            }
        }

        compose.onNodeWithText("Músicas").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("The Cardigans")
        compose.onNodeWithText("Pesquisar").performClick()
        compose.waitUntil(timeoutMillis = 40_000) { catalog.searched && !catalog.loading }

        val song = compose.runOnIdle {
            assertNull(catalog.error, catalog.error)
            catalog.page.items.first { it.kind == CatalogKind.SONG }
        }
        compose.onAllNodesWithText(song.title)[0].assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(song.id, selection?.videoId) }
    }
}
