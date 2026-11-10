package com.interbus.ondaplayer.flow

import android.content.Context
import com.interbus.ondaplayer.data.OnlineCollection
import com.interbus.ondaplayer.data.OnlineData
import com.interbus.ondaplayer.data.OnlineStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineForYouTest {
    private val now = 1_000_000_000_000L

    private fun data(vararg played: Pair<Int, Int>, favorites: List<Int> = emptyList(), recent: List<Int> = played.map { it.first }): OnlineData {
        val ids = (played.map { it.first } + favorites + recent).toSet()
        return OnlineData(
            tracks = ids.associate { onlineTrack(it, artist = "Artista ${it % 3}").let { t -> t.videoId to t } },
            favorites = favorites.map { onlineTrack(it).videoId },
            recent = recent.map { onlineTrack(it).videoId },
            playCounts = played.associate { onlineTrack(it.first).videoId to it.second },
        )
    }

    @Before fun reset() = OnlineForYou.reset()

    @Test fun seedsAreVariedAcrossArtists() {
        // 1, 4 e 7 são do mesmo artista (n % 3 == 1): só um deles vira semente.
        val d = data(1 to 9, 4 to 8, 7 to 7, 2 to 3, 3 to 1, recent = listOf(4))
        val seeds = OnlineForYou.seedsOf(d)
        assertEquals(3, seeds.size)
        assertEquals(seeds.size, seeds.map { FlowText.artistKey(it.artist) }.toSet().size)
        assertEquals("Música 4", seeds.first().title) // a mais recente vem primeiro
    }

    @Test fun withoutHistoryThereIsNoPersonalSection() = runBlocking {
        OnlineForYou.refresh(force = true, sources = FakeSources(), profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now)
        assertEquals(OnlineForYou.State.NotEnoughHistory, OnlineForYou.state.value)
    }

    @Test fun discoverOnlyHasSongsNeverPlayedAndForYouUsesRealCandidates() = runBlocking {
        val d = data(1 to 5, 2 to 2, favorites = listOf(3))
        val sources = FakeSources(
            related = listOf(onlineTrack(2)) + (100..115).map { onlineTrack(it, artist = "Rel ${it % 5}") },
            online = d,
        )
        OnlineForYou.refresh(force = true, sources = sources, profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now, random = Random(1))
        val picks = OnlineForYou.state.value.picks!!
        val heard = setOf(1, 2, 3).map { onlineTrack(it).videoId }.toSet()
        val relatedIds = sources.related.map { it.videoId }.toSet()
        assertTrue(picks.forYou.isNotEmpty())
        assertTrue(picks.discover.isNotEmpty())
        assertTrue("Descobrir não pode repetir o que já foi ouvido", picks.discover.none { it.videoId in heard })
        assertTrue("Descobrir só vem do catálogo", picks.discover.all { it.videoId in relatedIds })
        assertTrue("Sem repetição entre as seções", picks.discover.none { d2 -> picks.forYou.any { it.videoId == d2.videoId } })
        assertTrue(picks.forYou.size <= 12 && picks.discover.size <= 12)
        // As sementes não aparecem como recomendação delas mesmas.
        val seeds = OnlineForYou.seedsOf(d).map { it.videoId }
        assertTrue(picks.forYou.none { it.videoId in seeds })
    }

    @Test fun networkFailureIsAnErrorNotAnEmptyRecommendation() = runBlocking {
        val sources = FakeSources(online = data(1 to 3), failRelated = true, failArtist = true)
        OnlineForYou.refresh(force = true, sources = sources, profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now)
        assertTrue(OnlineForYou.state.value is OnlineForYou.State.Error)
    }

    @Test fun isDeterministicForTheSameInputs() = runBlocking {
        val d = data(1 to 5, 2 to 2)
        val sources = FakeSources(related = (100..130).map { onlineTrack(it, artist = "Rel ${it % 7}") }, online = d)
        OnlineForYou.refresh(force = true, sources = sources, profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now, random = Random(9))
        val a = OnlineForYou.state.value.picks!!
        OnlineForYou.refresh(force = true, sources = sources, profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now, random = Random(9))
        val b = OnlineForYou.state.value.picks!!
        assertEquals(a.forYou.map { it.videoId }, b.forYou.map { it.videoId })
        assertEquals(a.discover.map { it.videoId }, b.discover.map { it.videoId })
    }

    @Test fun cachedPicksAreNotRebuiltUntilStale() = runBlocking {
        val sources = FakeSources(related = (100..110).map { onlineTrack(it) }, online = data(1 to 2))
        OnlineForYou.refresh(force = true, sources = sources, profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now)
        val calls = sources.relatedCalls
        OnlineForYou.refresh(sources = sources, profile = FlowProfile(), weights = FlowWeights.DEFAULT, now = now + 60_000)
        assertEquals(calls, sources.relatedCalls)
        assertFalse(OnlineForYou.isStale(now + 60_000))
        assertTrue(OnlineForYou.isStale(now + 31 * 60_000))
    }

    @Test fun topArtistsComeOnlyFromRealPlaysAndFavorites() {
        val d = data(1 to 5, 4 to 2, 2 to 1, favorites = listOf(5))
        val artists = d.topArtists()
        // Artista 1 (faixas 1 e 4) soma 7 plays; Artista 2 tem 1 play + 1 favorita (5 % 3 == 2).
        assertEquals(listOf("Artista 1", "Artista 2"), artists.map { it.name })
        assertEquals(7, artists[0].plays)
        assertEquals(1, artists[1].favorites)
        assertTrue(OnlineData().topArtists().isEmpty())
    }

    @Test fun openedCollectionsArePersistedMostRecentFirstWithoutDuplicates() {
        val context = RuntimeEnvironment.getApplication() as Context
        OnlineStore.init(context)
        OnlineStore.clearHistory()
        OnlineStore.rememberCollection(OnlineCollection("MPREb_a", "ALBUM", "Disco A", "Banda", null, 1))
        OnlineStore.rememberCollection(OnlineCollection("VLPL_b", "PLAYLIST", "Lista B", "", null, 2))
        OnlineStore.rememberCollection(OnlineCollection("MPREb_a", "ALBUM", "Disco A", "Banda", null, 3))
        assertEquals(listOf("MPREb_a", "VLPL_b"), OnlineStore.data.value.collections.map { it.id })
        assertTrue(context.getSharedPreferences("onda_online", Context.MODE_PRIVATE).getString("collections", "")!!.contains("Lista B"))
    }
}
