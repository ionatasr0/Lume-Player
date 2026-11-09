package com.interbus.ondaplayer.online

import android.net.Uri
import com.interbus.ondaplayer.playback.Playback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineIdsTest {
    @Test fun onlineIdsNeverCollideWithMediaStoreIds() {
        val online = OnlineTrack("dQw4w9WgXcQ", "Faixa", "Banda", "Disco", 213_000, null)
        assertEquals("yt:dQw4w9WgXcQ", online.mediaId)
        assertNull(online.mediaId.toLongOrNull())
        assertEquals("dQw4w9WgXcQ", OnlineIds.videoId(online.mediaId))
        assertNull(OnlineIds.videoId("12345"))
        assertNull(OnlineIds.videoId("yt:short"))
        assertFalse(OnlineIds.isOnline("yt:bad?id!!!!"))
        assertTrue(OnlineIds.isOnline("yt:dQw4w9WgXcQ"))
    }

    @Test fun streamUriRoundTripsAndKeepsCase() {
        val uri = OnlineIds.streamUri("aBcDeFgHiJk")
        assertEquals("onda-online", uri.scheme)
        assertEquals("aBcDeFgHiJk", OnlineIds.videoIdOf(uri))
        assertNull(OnlineIds.videoIdOf(Uri.parse("content://media/external/audio/media/7")))
    }

    @Test fun mediaItemCarriesMetadataAndSurvivesTheRoundTrip() {
        val track = OnlineTrack("dQw4w9WgXcQ", "Faixa", "Banda", "Disco", 213_000, "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
        val item = track.toMediaItem()
        assertEquals("yt:dQw4w9WgXcQ", item.mediaId)
        assertEquals(OnlineIds.streamUri("dQw4w9WgXcQ"), item.localConfiguration?.uri)
        assertEquals("Faixa", item.mediaMetadata.title)
        assertEquals(213_000L, item.mediaMetadata.extras?.getLong(Playback.EXTRA_DURATION))
        assertEquals(track, OnlineTrack.fromMediaItem(item))
        assertNull(OnlineTrack.fromMediaItem(androidx.media3.common.MediaItem.Builder().setMediaId("42").build()))
    }

    @Test fun fallbackArtworkIsDerivedFromTheVideo() {
        val track = OnlineTrack("dQw4w9WgXcQ", "Faixa", "Banda")
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", track.artUrl)
        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ", OnlineIds.shareUrl("dQw4w9WgXcQ"))
    }
}
