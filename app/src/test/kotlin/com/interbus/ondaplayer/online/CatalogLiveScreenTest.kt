package com.interbus.ondaplayer.online

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.interbus.ondaplayer.ui.LocalNav
import com.interbus.ondaplayer.ui.OndaNav
import com.interbus.ondaplayer.ui.OndaTheme
import com.interbus.ondaplayer.ui.OnlineSearchScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    /** Uma linha de música: clicável e com a duração ("3:45") no texto. */
    private val songRow = SemanticsMatcher("linha de música online") { node ->
        node.config.contains(SemanticsActions.OnClick) &&
            node.config.getOrNull(SemanticsProperties.Text)?.any { Regex("\\d+:\\d{2}").containsMatchIn(it.text) } == true
    }

    @Test fun realSearchRendersASelectableSongInCompose() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        var played: Pair<List<OnlineTrack>, Int>? = null
        val nav = OndaNav(open = {}, back = {}, openPlayer = {}, openTab = {}, openQueue = {}, showInfo = {}, manageTrack = { _, _ -> }, manageFolder = {})
        compose.setContent {
            OndaTheme {
                CompositionLocalProvider(LocalNav provides nav) {
                    OnlineSearchScreen(onPlaySong = { q, i -> played = q to i })
                }
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("The Cardigans")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.waitUntil(timeoutMillis = 40_000) {
            compose.onAllNodes(songRow).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Tentar de novo").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("A busca real falhou", compose.onAllNodesWithText("Tentar de novo").fetchSemanticsNodes().isEmpty())
        compose.onAllNodes(songRow)[0].performClick()
        compose.runOnIdle {
            val (queue, index) = played ?: error("Nenhuma música foi entregue ao player")
            assertTrue(index in queue.indices)
            assertTrue(OnlineIds.isValidVideoId(queue[index].videoId))
            assertEquals("yt:${queue[index].videoId}", queue[index].mediaId)
            assertTrue("Sem artista na faixa", queue[index].artist.isNotBlank())
            println("ONDA_LIVE_SCREEN songs=${queue.size} first=${queue[index].videoId}")
        }
    }
}
