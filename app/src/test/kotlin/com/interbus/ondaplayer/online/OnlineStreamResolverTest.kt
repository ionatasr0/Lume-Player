package com.interbus.ondaplayer.online

import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.StreamResolveException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import kotlin.time.Instant

internal fun extractedFixture(now: Long = System.currentTimeMillis()): ExtractedStream = ExtractedStream(
    videoId = "dQw4w9WgXcQ", audioUrl = "https://r1.googlevideo.com/videoplayback?sig=private",
    headers = mapOf("User-Agent" to "test-client", "Origin" to "https://www.youtube.com", "Range" to "bytes=0-1"),
    loudnessDb = null, expiresAt = Instant.fromEpochMilliseconds(now + 600_000), contentLengthBytes = 21,
    itag = 140, mimeType = "audio/mp4", codecs = "mp4a.40.2", bitrate = 128000, sampleRate = 44100,
    clientName = "ANDROID_VR", profileId = "ANDROID_VR", requireBoundedRange = true,
    rangeChunkSizeBytes = 8, useRangeChunks = true,
)

class OnlineStreamResolverTest {
    @Test fun preservesFormatHeadersAndRangeContractWithoutLeakingUrl() {
        val stream = extractedFixture(0).toResolvedStream("dQw4w9WgXcQ", 0)
        assertEquals("audio/mp4", stream.mimeType)
        assertEquals("mp4a.40.2", stream.codecs)
        assertEquals(128000, stream.bitrate)
        assertEquals(600_000L, stream.expiresAtMs)
        assertEquals(21L, stream.contentLength)
        assertEquals("test-client", stream.headers["User-Agent"])
        assertEquals("https://www.youtube.com", stream.headers["Origin"])
        assertFalse(stream.headers.containsKey("Range"))
        assertTrue(stream.requireBoundedRange)
        assertEquals(8L, stream.rangeChunkSizeBytes)
        assertFalse(stream.toString().contains("private"))
    }

    @Test fun refusesExpiredWrongTrackHlsAndInvalidRangeContracts() {
        val fixture = extractedFixture(0)
        for (candidate in listOf(
            fixture.copy(expiresAt = Instant.fromEpochMilliseconds(100)),
            fixture.copy(videoId = "vx2u5uUu3DE"),
            fixture.copy(mimeType = "application/x-mpegURL"),
            fixture.copy(audioUrl = "https://evil.example/videoplayback"),
            fixture.copy(audioUrl = "http://r1.googlevideo.com/videoplayback"),
            fixture.copy(contentLengthBytes = null), fixture.copy(rangeChunkSizeBytes = 0),
        )) assertThrows(OnlineStreamException::class.java) { candidate.toResolvedStream("dQw4w9WgXcQ", 0) }
    }

    @Test fun sharesConcurrentExtractionAndExpiresCacheBeforeDeadline() = runBlocking {
        var time = 0L
        var calls = 0
        val resolver = OnlineStreamResolver(extract = { _, _ -> calls++; extractedFixture(time) }, now = { time })
        val results = List(10) { async { resolver.resolve("dQw4w9WgXcQ") } }.awaitAll()
        assertTrue(results.all { it === results.first() })
        assertEquals(1, calls)
        time = 510_001
        resolver.resolve("dQw4w9WgXcQ")
        assertEquals(2, calls)
    }

    @Test fun rejectedClientIsExcludedButExpirationAllowsSameClient() = runBlocking {
        var excluded = emptySet<String>()
        val resolver = OnlineStreamResolver(extract = { _, clients ->
            excluded = clients
            if (clients.isEmpty()) extractedFixture(0) else extractedFixture(0).copy(clientName = "IOS", profileId = "IOS")
        }, now = { 0 })
        resolver.resolve("dQw4w9WgXcQ")
        resolver.invalidate("dQw4w9WgXcQ")
        resolver.resolve("dQw4w9WgXcQ")
        assertTrue(excluded.isEmpty())
        resolver.invalidate("dQw4w9WgXcQ", excludeClient = true)
        resolver.resolve("dQw4w9WgXcQ")
        assertTrue(excluded.contains("ANDROID_VR"))
    }

    @Test fun missingExpiryIsNeverReused() = runBlocking {
        var calls = 0
        val resolver = OnlineStreamResolver(extract = { _, _ -> calls++; extractedFixture().copy(expiresAt = null) })
        resolver.resolve("dQw4w9WgXcQ")
        resolver.resolve("dQw4w9WgXcQ")
        assertEquals(2, calls)
    }

    @Test fun lateFailureOfOldUrlCannotEvictNewStream() = runBlocking {
        var version = 0
        val resolver = OnlineStreamResolver(extract = { _, _ ->
            if (version == 0) extractedFixture() else extractedFixture().copy(clientName = "IOS", profileId = "IOS")
        })
        val old = resolver.resolve("dQw4w9WgXcQ")
        resolver.invalidate(old.videoId)
        version++
        val fresh = resolver.resolve(old.videoId)
        resolver.invalidate(old.videoId, excludeClient = true, expected = old)
        assertSame(fresh, resolver.cached(old.videoId))
    }

    @Test fun cancellationNeverPopulatesCache() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val resolver = OnlineStreamResolver(extract = { _, _ -> entered.complete(Unit); CompletableDeferred<ExtractedStream>().await() })
        val request = async { resolver.resolve("dQw4w9WgXcQ") }
        entered.await()
        request.cancelAndJoin()
        assertNull(resolver.cached("dQw4w9WgXcQ"))
    }

    @Test fun invalidationDuringExtractionCannotReinsertRejectedUrl() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val resolver = OnlineStreamResolver(extract = { _, _ -> entered.complete(Unit); release.await(); extractedFixture() })
        val request = async { runCatching { resolver.resolve("dQw4w9WgXcQ") } }
        entered.await()
        resolver.invalidate("dQw4w9WgXcQ")
        release.complete(Unit)
        assertTrue(request.await().isFailure)
        assertNull(resolver.cached("dQw4w9WgXcQ"))
    }

    @Test fun restrictionReasonSurvivesWithoutSensitiveCause() = runBlocking {
        val resolver = OnlineStreamResolver(extract = { _, _ -> throw StreamResolveException(
            StreamResolveException.Reason.UNAVAILABLE, "https://private.example/?token=secret") })
        val failure = runCatching { resolver.resolve("dQw4w9WgXcQ") }.exceptionOrNull() as OnlineStreamException
        assertEquals("UNAVAILABLE", failure.category)
        assertFalse(failure.message.orEmpty().contains("secret"))
        assertNull(failure.cause)
    }
}
