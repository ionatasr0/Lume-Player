package com.interbus.ondaplayer.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.interbus.ondaplayer.online.OnlineStreamException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineRecoveryTest {
    private fun error(code: Int, retryAfter: String? = null): PlaybackException {
        val http = HttpDataSource.InvalidResponseCodeException(code, "redacted", null,
            if (retryAfter == null) emptyMap() else mapOf("Retry-After" to listOf(retryAfter)),
            DataSpec.Builder().setUri("https://r1.googlevideo.com/videoplayback").build(), ByteArray(0))
        return PlaybackException("safe", IOException("wrapped", http), PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
    }

    @Test fun forbiddenExcludesClientAndGoneRenewsWithoutExclusion() {
        assertEquals(OnlineRetry(500, true, true), onlineRetry(error(403), 0))
        assertEquals(OnlineRetry(500, true, false), onlineRetry(error(410), 0))
        assertNull(onlineRetry(error(401), 0))
        assertNull(onlineRetry(error(404), 0))
    }

    @Test fun rateLimitWaitsAndHonorsSecondsAndHttpDate() {
        assertEquals(30000L, onlineRetry(error(429), 0)!!.delayMs)
        assertEquals(60000L, onlineRetry(error(429, "60"), 0)!!.delayMs)
        assertEquals(60000L, onlineRetry(error(429, "Thu, 01 Jan 1970 00:01:00 GMT"), 0, 0)!!.delayMs)
        assertNull(onlineRetry(error(429, "600"), 0))
    }

    @Test fun serverAndNetworkRetriesAreLimited() {
        assertEquals(1000L, onlineRetry(error(503), 0)!!.delayMs)
        assertEquals(2000L, onlineRetry(error(503), 1)!!.delayMs)
        for (code in listOf(403, 410, 429, 500, 502, 503)) assertNull(onlineRetry(error(code), 2))
        val network = PlaybackException("safe", IOException(), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertNotNull(onlineRetry(network, 0))
        assertEquals(15000L, onlineRetry(network, 5)!!.delayMs)
        assertNull(onlineRetry(network, 6))
        assertTrue(resumesOnNetwork(network))
        assertFalse(resumesOnNetwork(error(503)))
    }

    @Test fun loaderRetriesOnlyNetworkFailures() {
        val delay = { e: IOException, n: Int -> com.interbus.ondaplayer.online.onlineLoadRetryDelayMs(e, n) }
        assertEquals(1000L, delay(IOException(), 1))
        assertEquals(5000L, delay(IOException(), 8))
        assertEquals(androidx.media3.common.C.TIME_UNSET, delay(IOException(), 9))
        assertEquals(androidx.media3.common.C.TIME_UNSET, delay(error(403).cause!!.cause as IOException, 1))
    }

    @Test fun decoderAndRestrictionsNeverCauseNetworkRetry() {
        val decoder = PlaybackException("safe", IOException(), PlaybackException.ERROR_CODE_DECODING_FAILED)
        assertNull(onlineRetry(decoder, 0))
        val restricted = PlaybackException("safe", OnlineStreamException("safe", "AGE_RESTRICTED"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        assertNull(onlineRetry(restricted, 0))
        assertTrue(describeOnlinePlaybackError(restricted).contains("autorização"))
    }
}
