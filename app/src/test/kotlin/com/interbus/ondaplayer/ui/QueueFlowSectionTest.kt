package com.interbus.ondaplayer.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import com.interbus.ondaplayer.playback.NowPlaying
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueEntry
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QueueFlowSectionTest {
    @get:Rule val compose = createComposeRule()

    @After fun clear() { Playback.publishForTests(null) }

    private fun entry(i: Int, auto: Boolean) = QueueEntry("occ_$i", null, "Faixa $i", "Artista $i", 0, onlineId = "v%010d".format(i), auto = auto)

    @Test fun manualChoicesAndFlowSuggestionsLiveInSeparateSections() {
        // Fila real: tocada (0), atual (1), duas escolhas do usuário (2, 3) e três sugestões (4, 5, 6).
        val queue = listOf(entry(0, false), entry(1, false), entry(2, false), entry(3, false), entry(4, true), entry(5, true), entry(6, true))
        Playback.publishForTests(NowPlaying(
            id = null, title = "Faixa 1", artist = "Artista 1", albumId = 0, isPlaying = true, durationMs = 200_000,
            shuffle = false, repeatMode = 0, queue = queue, index = 1, upcoming = listOf(2, 3, 4, 5, 6),
            playOrder = queue.indices.toList(), onlineId = "v0000000001",
        ))
        val nav = OndaNav(open = {}, back = {}, openPlayer = {}, openTab = {}, openQueue = {}, showInfo = {}, manageTrack = { _, _ -> }, manageFolder = {})
        compose.setContent {
            OndaTheme { CompositionLocalProvider(LocalNav provides nav) { QueueScreen(null) {} } }
        }
        // Lista arrastável: histórico, atual e as escolhas — nenhuma sugestão no meio.
        listOf(0, 1, 2, 3).forEach { compose.onNodeWithTag("queue_row_occ_$it", useUnmergedTree = true).assertExists() }
        listOf(4, 5, 6).forEach { compose.onAllNodesWithTag("queue_row_occ_$it", useUnmergedTree = true).assertCountEquals(0) }
        // Seção do Flow, depois, com as três sugestões.
        compose.onNodeWithTag("queue_list").performScrollToNode(hasTestTag("flow_header"))
        compose.onNodeWithText("Onda Flow").assertIsDisplayed()
        compose.onNodeWithText("3 sugestões depois das suas escolhas").assertExists()
        listOf(4, 5, 6).forEach {
            compose.onNodeWithTag("queue_list").performScrollToNode(hasTestTag("flow_row_occ_$it"))
            compose.onNodeWithTag("flow_row_occ_$it", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithText("2 escolhidas a seguir", substring = true).assertExists()
    }
}
