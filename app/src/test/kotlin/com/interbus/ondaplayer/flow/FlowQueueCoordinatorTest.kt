package com.interbus.ondaplayer.flow

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OnlineData
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.playback.QueueIdentity
import com.interbus.ondaplayer.playback.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.random.Random

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FlowQueueCoordinatorTest {
    private lateinit var player: ExoPlayer
    private lateinit var sources: FakeSources
    private lateinit var flow: FlowQueueCoordinator
    private val events = ArrayList<FlowEvent>()
    private var settings = FlowSettings(enabled = true, windowSize = 5)
    private var profile = FlowProfile()
    private val shuffleOrders = ArrayList<List<Int>>()

    @Before fun setUp() {
        player = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()
        sources = FakeSources(related = (10..30).map { onlineTrack(it, artist = "Artista ${it % 7}") })
        flow = FlowQueueCoordinator(
            player = player,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            provider = FlowCandidateProvider(sources),
            settings = { settings },
            profile = { profile },
            favorites = { emptySet() },
            record = { events += it },
            shuffleOrder = { shuffleOrders += it },
            worker = Dispatchers.Unconfined,
            now = { 1_000_000_000_000L },
            random = { Random(5) },
        )
        flow.attach()
    }

    @After fun tearDown() { flow.release(); player.release() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun ids() = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
    private fun autos() = List(player.mediaItemCount) { FlowQueueTag.isAuto(player.getMediaItemAt(it)) }
    private fun online(n: Int) = onlineTrack(n).toMediaItem()
    private fun play(vararg items: MediaItem, start: Int = 0) { player.setMediaItems(items.toList(), start, 0L); idle() }
    private fun playOrder(): List<Int> {
        val out = ArrayList<Int>()
        var i = player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < player.mediaItemCount) { out += i; i = player.currentTimeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled) }
        return out
    }

    @Test fun continuesAfterASingleSongWithASmallWindowOfRealCandidates() {
        play(online(1))
        assertEquals(6, player.mediaItemCount)
        assertEquals(listOf(false) + List(5) { true }, autos())
        assertEquals(5, flow.state.value.pendingAuto)
        assertFalse(flow.state.value.exhausted)
        assertEquals(1, sources.relatedCalls)
        // Tudo veio das relacionadas da semente, sem repetir ids.
        assertEquals(ids().size, ids().toSet().size)
        assertTrue(ids().drop(1).all { OnlineIds.isOnline(it) && it in sources.related.map { t -> t.mediaId } })
    }

    @Test fun manualQueueAlwaysPlaysBeforeRecommendations() {
        play(online(1))
        flow.enqueueManual(listOf(online(2), online(3)), next = false)
        // Manuais entram logo depois da atual (antes de qualquer recomendação).
        assertEquals(listOf("yt:v0000000001", "yt:v0000000002", "yt:v0000000003"), ids().take(3))
        assertEquals(listOf(false, false, false), autos().take(3))
        assertTrue(autos().drop(3).all { it })
        flow.enqueueManual(listOf(online(4)), next = true)
        assertEquals(listOf("yt:v0000000001", "yt:v0000000004", "yt:v0000000002", "yt:v0000000003"), ids().take(4))
        assertEquals(3, flow.state.value.pendingManual)
        assertEquals(3, events.count { it is FlowEvent.AddedManually })
    }

    @Test fun albumSequenceIsNeverInterleavedAndFlowStartsOnlyNearTheEnd() {
        play(online(1), online(2), online(3), online(4), online(5))
        // Com mais de uma manual pendente, nada de recomendação ainda.
        assertEquals(5, player.mediaItemCount)
        assertEquals(0, sources.relatedCalls)
        player.seekTo(3, 0L); idle()
        // Penúltima: prepara a janela depois da última faixa do álbum, nunca no meio.
        assertEquals(10, player.mediaItemCount)
        assertEquals(List(5) { false } + List(5) { true }, autos())
        assertEquals(listOf("yt:v0000000001", "yt:v0000000002", "yt:v0000000003", "yt:v0000000004", "yt:v0000000005"), ids().take(5))
        // A semente foi a última manual, não a atual.
        assertEquals("Música 5", flow.state.value.seedTitle)
    }

    @Test fun topsUpProgressivelyAsRecommendationsAreConsumed() {
        play(online(1))
        assertEquals(6, player.mediaItemCount)
        player.seekToNextMediaItem(); idle()
        player.seekToNextMediaItem(); idle()
        assertEquals(3, flow.state.value.pendingAuto)
        assertEquals(6, player.mediaItemCount) // ainda acima da metade da janela
        player.seekToNextMediaItem(); idle()
        // Ficou abaixo da metade: completa a janela de novo, sem apagar o que já tocou.
        assertTrue(player.mediaItemCount > 6)
        assertEquals(5, flow.state.value.pendingAuto)
        assertEquals(ids().size, ids().toSet().size)
    }

    @Test fun disablingRemovesPendingRecommendationsAndKeepsHistoryAndManual() {
        play(online(1))
        flow.enqueueManual(listOf(online(2)), next = false)
        player.seekToNextMediaItem(); idle() // agora na manual 2
        assertTrue(player.mediaItemCount > 2)
        flow.setEnabled(false)
        assertEquals(listOf("yt:v0000000001", "yt:v0000000002"), ids())
        assertEquals(1, player.currentMediaItemIndex)
        player.seekToNextMediaItem(); idle()
        assertEquals(2, player.mediaItemCount)
        flow.setEnabled(true)
        assertTrue(player.mediaItemCount > 2)
        assertTrue(autos().drop(2).all { it })
    }

    @Test fun explicitRepeatWinsOverAutomaticContinuation() {
        player.repeatMode = Player.REPEAT_MODE_ALL
        play(online(1))
        assertEquals(1, player.mediaItemCount)
        player.repeatMode = Player.REPEAT_MODE_ONE; idle()
        assertEquals(1, player.mediaItemCount)
        player.repeatMode = Player.REPEAT_MODE_OFF; idle()
        assertEquals(6, player.mediaItemCount)
    }

    @Test fun goingBackUsesTheTimelineAndNeverGeneratesNewRecommendations() {
        play(online(1))
        player.seekToNextMediaItem(); idle()
        val before = ids()
        val calls = sources.relatedCalls
        player.seekToPreviousMediaItem(); idle()
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals(before, ids())
        assertEquals(calls, sources.relatedCalls)
        // Voltar não é rejeição: nenhum "pulou" registrado para a música de onde voltamos.
        assertTrue(events.none { it is FlowEvent.Skipped && it.track.mediaId == before[1] })
    }

    @Test fun networkFailureEndsContinuityQuietlyAndRecoversOnRefresh() {
        sources.failRelated = true; sources.failArtist = true
        play(online(1))
        assertEquals(1, player.mediaItemCount)
        assertTrue(flow.state.value.exhausted)
        assertEquals(setOf(FlowSource.RELATED, FlowSource.ARTIST), flow.state.value.failedSources)
        // Não fica martelando o catálogo a cada evento.
        player.seekTo(0, 5_000L); idle()
        assertEquals(1, sources.relatedCalls)
        sources.failRelated = false; sources.failArtist = false
        flow.refreshSuggestions()
        assertFalse(flow.state.value.exhausted)
        assertEquals(6, player.mediaItemCount)
    }

    @Test fun noReliableCandidatesMeansNoRecommendations() {
        sources.related = emptyList()
        play(online(1))
        assertEquals(1, player.mediaItemCount)
        assertTrue(flow.state.value.exhausted)
        assertTrue(flow.state.value.failedSources.isEmpty())
    }

    @Test fun neverDuplicatesWhatIsAlreadyQueued() {
        sources.related = listOf(onlineTrack(1), onlineTrack(2), onlineTrack(2), onlineTrack(3, title = "Música 1 (Official Audio)", artist = "Artista 1"), onlineTrack(4))
        play(online(1))
        assertEquals(listOf("yt:v0000000001", "yt:v0000000002", "yt:v0000000004"), ids())
    }

    @Test fun localSeedContinuesWithTheLibraryAndMixesSourcesSafely() {
        val tracks = (1L..6L).map { localTrack(it, artist = if (it <= 3) "Mesma Banda" else "Outra", albumId = if (it <= 3) 7L else 8L) }
        sources.library = Library(tracks)
        sources.online = OnlineData(tracks = mapOf(onlineTrack(99).videoId to onlineTrack(99)), favorites = listOf(onlineTrack(99).videoId))
        play(tracks[0].toMediaItem())
        assertEquals(0, sources.relatedCalls) // semente local não consulta o catálogo
        val queued = ids()
        assertTrue(queued.size > 1)
        assertTrue("Esperava faixas locais do mesmo artista", queued.drop(1).any { it.toLongOrNull() in 2L..3L })
        // Ids locais e online convivem sem se confundir.
        assertTrue(queued.all { it.toLongOrNull() != null || OnlineIds.isOnline(it) })
        assertEquals(queued.size, queued.toSet().size)
    }

    @Test fun shuffleKeepsRecommendationsAfterTheManualOnes() {
        play(online(1))
        player.shuffleModeEnabled = true; idle()
        flow.enqueueManual(listOf(online(2), online(3)), next = false)
        val last = shuffleOrders.last()
        val manualPositions = last.map { FlowQueueTag.isAuto(player.getMediaItemAt(it)) }
        // Na ordem de reprodução pedida, todas as manuais vêm antes de qualquer automática.
        val firstAuto = manualPositions.indexOf(true)
        assertTrue(firstAuto < 0 || manualPositions.drop(firstAuto).all { it })
        // A ordem relativa das manuais é a escolhida pelo usuário.
        val manualIds = last.filter { !FlowQueueTag.isAuto(player.getMediaItemAt(it)) }.map { player.getMediaItemAt(it).mediaId }
        assertEquals(listOf("yt:v0000000002", "yt:v0000000003"), manualIds)
    }

    @Test fun removingAndKeepingASuggestionRespectsTheUser() {
        play(online(1))
        val suggestion = player.getMediaItemAt(2)
        val key = QueueIdentity.key(suggestion)!!
        flow.removeAuto(key)
        assertFalse(ids().contains(suggestion.mediaId) && autos()[ids().indexOf(suggestion.mediaId)])
        val keep = player.getMediaItemAt(1)
        flow.promote(QueueIdentity.key(keep)!!)
        assertEquals(keep.mediaId, ids()[1])
        assertFalse(autos()[1])
        assertEquals(1, flow.state.value.pendingManual)
        assertTrue(events.any { it is FlowEvent.AddedManually && it.track.mediaId == keep.mediaId })
    }

    @Test fun learnsFromRealTransitionsOnly() {
        play(online(1))
        assertTrue(events.any { it is FlowEvent.Started && it.track.mediaId == "yt:v0000000001" })
        player.seekToNextMediaItem(); idle()
        // Pulou para frente logo no início: registrado como pulada.
        assertTrue(events.any { it is FlowEvent.Skipped && it.track.mediaId == "yt:v0000000001" })
        val skippedBefore = events.count { it is FlowEvent.Skipped }
        // Remover um item da fila não é opinião sobre música.
        player.removeMediaItem(player.mediaItemCount - 1); idle()
        assertEquals(skippedBefore, events.count { it is FlowEvent.Skipped })
    }

    @Test fun manualOrderSurvivesGenerationAndPromotionAcrossTheWholeQueue() {
        play(online(1), online(2), online(3))
        player.seekTo(1, 0L); idle()
        flow.enqueueManual(listOf(online(4)), next = false)
        assertEquals(listOf("yt:v0000000001", "yt:v0000000002", "yt:v0000000003", "yt:v0000000004"), ids().take(4))
        player.seekTo(3, 0L); idle()
        assertTrue(player.mediaItemCount > 4)
        assertEquals(listOf("yt:v0000000001", "yt:v0000000002", "yt:v0000000003", "yt:v0000000004"), ids().take(4))
        assertEquals(List(4) { false }, autos().take(4))
    }
}
