package com.interbus.ondaplayer.online

import com.metrolist.innertubex.extraction.StreamResolveException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterpartResolverTest {
    private val blocked = "vx2u5uUu3DE"
    private val song = "abcdefghijk"

    @After fun clean() = OnlineAvailability.reset()

    private fun unavailable() = StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "unavailable")

    @Test fun blockedMusicVideoPlaysTheSongVersionOfTheSameRecording() = runBlocking {
        val asked = ArrayList<String>()
        val resolver = OnlineStreamResolver(
            extract = { id, _ -> asked += id; if (id == blocked) throw unavailable() else extractedFixture(0).copy(videoId = song) },
            now = { 0 },
            counterpart = { id -> if (id == blocked) song else null },
        )
        val stream = resolver.resolve(blocked)
        assertEquals(listOf(blocked, song), asked)
        // A fila continua com a faixa pedida; o áudio vem da contraparte.
        assertEquals(blocked, stream.videoId)
        assertEquals(song, stream.audioVideoId)
        assertTrue(stream.fromCounterpart)
        assertTrue(resolver.cached(blocked) === stream)
        assertFalse(OnlineAvailability.isUnavailable(blocked, now = 0))
    }

    @Test fun withoutCounterpartTheTrackIsMarkedUnavailableToBeSkipped() = runBlocking {
        val resolver = OnlineStreamResolver(extract = { _, _ -> throw unavailable() }, now = { 0 }, counterpart = { null })
        val failure = assertThrows(OnlineStreamException::class.java) { runBlocking { resolver.resolve(blocked) } }
        assertEquals("UNAVAILABLE", failure.category)
        assertTrue(OnlineAvailability.isUnavailable(blocked, now = 0))
        // O veredito expira: não fica marcada para sempre.
        assertFalse(OnlineAvailability.isUnavailable(blocked, now = 31 * 60 * 1000L))
    }

    @Test fun counterpartFailureKeepsTheOriginalReason() = runBlocking {
        val resolver = OnlineStreamResolver(extract = { _, _ -> throw unavailable() }, now = { 0 }, counterpart = { song })
        val failure = assertThrows(OnlineStreamException::class.java) { runBlocking { resolver.resolve(blocked) } }
        assertEquals("UNAVAILABLE", failure.category)
    }

    @Test fun networkErrorsNeverTriggerCounterpartNorMarkUnavailable() = runBlocking {
        var lookups = 0
        val resolver = OnlineStreamResolver(
            extract = { _, _ -> throw StreamResolveException(StreamResolveException.Reason.NETWORK, "net") },
            now = { 0 },
            counterpart = { lookups++; song },
        )
        val failure = assertThrows(OnlineStreamException::class.java) { runBlocking { resolver.resolve(blocked) } }
        assertEquals("NETWORK", failure.category)
        assertEquals(0, lookups)
        assertFalse(OnlineAvailability.isUnavailable(blocked, now = 0))
    }
}
