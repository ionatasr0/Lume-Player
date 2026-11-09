package com.interbus.ondaplayer.playback

import android.content.Context
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.online.OnlineTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MixedQueueResumeTest {
    @Test fun savesLocalAndOnlineIdsTogetherAndRelinksOnlyTheLocalOnes() {
        val context = RuntimeEnvironment.getApplication() as Context
        ResumeStore.saveQueue(context, listOf("1", "yt:dQw4w9WgXcQ", "2", "yt:bad id", "lixo"), 1, 4000, false)
        val p = context.getSharedPreferences("onda_resume", Context.MODE_PRIVATE)
        assertEquals("1,yt:dQw4w9WgXcQ,2", p.getString("ids", null))
        ResumeStore.relink(context, mapOf(1L to 11L), setOf(2L))
        assertEquals("11,yt:dQw4w9WgXcQ", p.getString("ids", null))
        assertEquals(1, p.getInt("index", -1))
        assertEquals(4000, p.getLong("position", 0))
    }

    @Test fun restoresOnlineItemsFromRememberedMetadataWithoutTheMediaStore() {
        val context = RuntimeEnvironment.getApplication() as Context
        OnlineStore.init(context)
        OnlineStore.remember(listOf(OnlineTrack("dQw4w9WgXcQ", "Lovefool", "The Cardigans", "First Band on the Moon", 196_000, null)))
        ResumeStore.saveQueue(context, listOf("yt:dQw4w9WgXcQ", "yt:abcdefghijk"), 1, 9000, true)
        val saved = ResumeStore.load(context)!!
        assertEquals(listOf("yt:dQw4w9WgXcQ", "yt:abcdefghijk"), saved.items.map { it.mediaId })
        assertEquals("Lovefool", saved.items[0].mediaMetadata.title)
        assertEquals("Música online", saved.items[1].mediaMetadata.title)
        assertEquals(1, saved.index)
        assertEquals(9000L, saved.positionMs)
        assertEquals(true, saved.shuffle)
        ResumeStore.clear(context)
        assertNull(ResumeStore.load(context))
    }
}
