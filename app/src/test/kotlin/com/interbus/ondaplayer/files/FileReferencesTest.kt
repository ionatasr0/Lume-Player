package com.interbus.ondaplayer.files
import android.content.Context
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.playback.ResumeStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class FileReferencesTest {
    @Test fun movingAndDeletingUpdatesEveryUserReferenceWithoutPrefixCollisions() {
        val d=UserData(favorites=setOf(1,2,3),favoriteFolders=setOf("/Music/a","/Music/a/sub","/Music/abc"),
            pinnedFolders=setOf("/Music/a"),playCounts=mapOf(1L to 4,2L to 3),recent=listOf(1,2,3),playlists=listOf(Playlist(1,"P",listOf(1,2,3))))
        val next=UserStore.remapped(d,mapOf(1L to 11L),setOf(2),"/Music/a" to "/Music/new")
        assertEquals(setOf(11L,3L),next.favorites);assertEquals(listOf(11L,3L),next.recent)
        assertEquals(listOf(11L,3L),next.playlists.single().trackIds);assertEquals(mapOf(11L to 4),next.playCounts)
        assertEquals(setOf("/Music/new","/Music/new/sub","/Music/abc"),next.favoriteFolders)
        assertEquals(setOf("/Music/new"),next.pinnedFolders)
    }
    @Test fun resumePreservesDuplicateOccurrencesPositionAndSelectionAfterMove() {
        val context=RuntimeEnvironment.getApplication() as Context
        ResumeStore.saveOrigin(context,"a")
        ResumeStore.save(context,listOf(1,2,1,3),2,12345,true)
        ResumeStore.relink(context,mapOf(1L to 11L),setOf(2),"/Music/a" to "/Music/new")
        val p=context.getSharedPreferences("onda_resume",Context.MODE_PRIVATE)
        assertEquals("new",p.getString("origin",null))
        assertEquals("11,11,3",p.getString("ids",null));assertEquals(1,p.getInt("index",-1));assertEquals(12345,p.getLong("position",0));assertTrue(p.getBoolean("shuffle",false))
        ResumeStore.relink(context,emptyMap(),setOf(11))
        assertEquals("3",p.getString("ids",null));assertEquals(0,p.getInt("index",-1));assertEquals(0,p.getLong("position",-1))
    }
}
