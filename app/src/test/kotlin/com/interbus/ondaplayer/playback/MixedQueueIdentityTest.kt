package com.interbus.ondaplayer.playback

import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.online.OnlineTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MixedQueueIdentityTest {
    private fun local(id: Long) = Track(id, "Local $id", "Artista", "Disco", 7L, 180_000, 1, 2020, "/Music", "Music", "audio/flac", 0L)

    @Test fun localAndOnlineItemsShareAQueueWithoutMixingIdentifiers() {
        val items = QueueIdentity.unique(listOf(
            local(42).toMediaItem(),
            OnlineTrack("dQw4w9WgXcQ", "Online", "Banda", durationMs = 200_000).toMediaItem(),
            local(42).toMediaItem(),
            OnlineTrack("dQw4w9WgXcQ", "Online", "Banda").toMediaItem(),
        ))
        // Cada ocorrência tem a sua chave, mesmo repetindo a mesma música.
        assertEquals(4, items.mapNotNull(QueueIdentity::key).toSet().size)
        assertEquals(listOf(42L, null, 42L, null), items.map { it.mediaId.toLongOrNull() })
        assertEquals(listOf(null, "dQw4w9WgXcQ", null, "dQw4w9WgXcQ"), items.map { OnlineIds.videoId(it.mediaId) })
        assertEquals("content", items[0].localConfiguration?.uri?.scheme)
        assertEquals(OnlineIds.SCHEME, items[1].localConfiguration?.uri?.scheme)
        // Capa: a local vem do álbum, a online da URL; a duração online vai nos extras.
        assertEquals(7L, items[0].mediaMetadata.extras?.getLong(Playback.EXTRA_ALBUM))
        assertNull(items[0].mediaMetadata.extras?.getString(Playback.EXTRA_ART_URL))
        assertTrue(items[1].mediaMetadata.extras?.getString(Playback.EXTRA_ART_URL)!!.contains("dQw4w9WgXcQ"))
        assertEquals(200_000L, items[1].mediaMetadata.extras?.getLong(Playback.EXTRA_DURATION))
    }
}
