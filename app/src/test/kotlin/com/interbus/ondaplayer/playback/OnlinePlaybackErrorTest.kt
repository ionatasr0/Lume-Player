package com.interbus.ondaplayer.playback

import androidx.media3.common.PlaybackException
import com.interbus.ondaplayer.online.OnlineStreamException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlinePlaybackErrorTest {
    @Test fun dnsErrorDisplaysSafeMessage() {
        val error = PlaybackException("Failed", UnknownHostException("private.hostname"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val message = describeOnlinePlaybackError(error)
        assertTrue(message.contains("servidor"))
        assertFalse(message.contains("private.hostname"))
    }

    @Test fun timeoutErrorDisplaysSafeMessage() {
        val error = PlaybackException("Failed", SocketTimeoutException("https://private.example/?token=secret"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        val message = describeOnlinePlaybackError(error)
        assertTrue(message.contains("demorou"))
        assertFalse(message.contains("secret"))
    }

    @Test fun resolverErrorNeverLeaksSignedUrls() {
        val error = PlaybackException("Failed", OnlineStreamException("https://audio.example/play?expire=123&sig=secret"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        val message = describeOnlinePlaybackError(error)
        assertTrue(message.contains("stream"))
        assertFalse(message.contains("sig="))
        assertFalse(message.contains("secret"))
    }
}
