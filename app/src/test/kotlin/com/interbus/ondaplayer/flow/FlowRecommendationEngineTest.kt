package com.interbus.ondaplayer.flow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FlowRecommendationEngineTest {
    private val engine = FlowRecommendationEngine()

    @Test fun dedupesByIdByRecordingAndAgainstTheQueue() {
        val seed = FlowTrack.of(onlineTrack(1, "Banda", "Tema"))
        val queued = listOf(FlowTrack.of(onlineTrack(2, "Banda", "Já na fila")))
        val candidates = listOf(
            candidate(2, FlowSource.RELATED, rank = 0, artist = "Banda", title = "Já na fila"),            // já na fila
            candidate(3, FlowSource.RELATED, rank = 1, artist = "Banda", title = "Nova"),
            candidate(3, FlowSource.ARTIST, artist = "Banda", title = "Nova"),                             // mesmo id, outra fonte
            candidate(4, FlowSource.HISTORY, artist = "Banda", title = "Nova (Official Video)"),           // mesma gravação, outro id
            candidate(5, FlowSource.RELATED, rank = 2, artist = "Banda - Topic", title = "Tema"),           // é a própria semente
            candidate(6, FlowSource.HOME_CACHE, artist = "Outra", title = "Distinta"),
        )
        val unique = engine.dedupe(candidates, context(seed, queued))
        assertEquals(listOf("yt:v0000000003", "yt:v0000000006"), unique.map { it.track.mediaId })
        assertEquals(setOf(FlowSource.RELATED, FlowSource.ARTIST), unique.first().sources)
        assertEquals(1, unique.first().relatedRank)
    }

    @Test fun relatedSongsOutrankCacheWhenNothingElseIsKnown() {
        val seed = FlowTrack.of(onlineTrack(1, "Banda", "Tema"))
        val candidates = listOf(candidate(10, FlowSource.HOME_CACHE), candidate(11, FlowSource.RELATED, rank = 0), candidate(12, FlowSource.RELATED, rank = 5))
        val picks = engine.rank(candidates, context(seed), 3, Random(1))
        assertEquals(listOf("yt:v0000000011", "yt:v0000000012", "yt:v0000000010"), picks.map { it.track.mediaId })
    }

    @Test fun redistributesWeightsWhenNoSimilaritySignalExists() {
        // Sem relacionadas (sem rede): ainda classifica pelo que existe — favoritos e artista.
        val seed = FlowTrack.of(onlineTrack(1, "Banda", "Tema"))
        val candidates = listOf(candidate(20, FlowSource.HISTORY, artist = "Qualquer"), candidate(21, FlowSource.FAVORITES, artist = "Banda"))
        val picks = engine.rank(candidates, context(seed, favorites = setOf("yt:v0000000021")), 2, Random(3))
        assertEquals("yt:v0000000021", picks.first().track.mediaId)
        assertTrue(picks.all { it.score.isFinite() })
    }

    @Test fun penalizesRecentlyPlayedAndRepeatedlySkippedTracks() {
        val now = 1_000_000_000_000L
        val profile = FlowProfile(
            recent = listOf("yt:v0000000031" to now - 10 * 60 * 1000),
            skips = mapOf("yt:v0000000032" to 3),
            events = 4,
        )
        val candidates = listOf(
            candidate(31, FlowSource.RELATED, rank = 0), // tocou há 10 minutos
            candidate(32, FlowSource.RELATED, rank = 1), // pulada 3 vezes
            candidate(33, FlowSource.RELATED, rank = 2), // limpa
        )
        val picks = engine.rank(candidates, context(FlowTrack.of(onlineTrack(1)), profile = profile, now = now), 3, Random(7))
        assertEquals("yt:v0000000033", picks.first().track.mediaId)
    }

    @Test fun diversitySpreadsArtistsAcrossTheWindow() {
        val seed = FlowTrack.of(onlineTrack(1, "Banda", "Tema"))
        val candidates = (0 until 6).map { candidate(40 + it, FlowSource.RELATED, rank = it, artist = "Banda") } +
            listOf(candidate(50, FlowSource.RELATED, rank = 6, artist = "Outra"), candidate(51, FlowSource.RELATED, rank = 7, artist = "Terceira"))
        val picks = engine.rank(candidates, context(seed), 5, Random(11))
        val artists = picks.map { it.track.artist }
        // A semelhança manda (35% + 25%), mas a repetição do mesmo artista é penalizada:
        // depois de três seguidas, a quarta é de outro artista, e a janela nunca é só "Banda".
        assertTrue("Esperava variedade: $artists", "Outra" in artists)
        assertTrue("Esperava outro artista na 4ª posição: $artists", artists[3] != "Banda")
        assertTrue(artists.count { it == "Banda" } < artists.size)
    }

    @Test fun isDeterministicForTheSameSeedAndDiffersOtherwiseOnlyInTies() {
        val seed = FlowTrack.of(onlineTrack(1))
        val candidates = (0 until 12).map { candidate(60 + it, FlowSource.HOME_CACHE, artist = "A$it") }
        val a = engine.rank(candidates, context(seed), 6, Random(42)).map { it.track.mediaId }
        val b = engine.rank(candidates, context(seed), 6, Random(42)).map { it.track.mediaId }
        assertEquals(a, b)
        assertEquals(6, a.toSet().size)
    }

    @Test fun returnsNothingWithoutCandidatesOrWhenEverythingIsQueued() {
        val seed = FlowTrack.of(onlineTrack(1))
        assertTrue(engine.rank(emptyList(), context(seed), 5).isEmpty())
        val queued = listOf(FlowTrack.of(onlineTrack(2)))
        assertTrue(engine.rank(listOf(candidate(2, FlowSource.RELATED)), context(seed, queued), 5).isEmpty())
    }

    @Test fun weightsMustNotBeNegative() {
        var failed = false
        try { FlowWeights(similarity = -0.1) } catch (_: IllegalArgumentException) { failed = true }
        assertTrue(failed)
        assertEquals(1.0, FlowWeights.DEFAULT.total, 1e-9)
    }
}
