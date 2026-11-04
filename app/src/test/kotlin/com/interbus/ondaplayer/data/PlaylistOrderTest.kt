package com.interbus.ondaplayer.data

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.interbus.ondaplayer.playback.PlaybackService
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class PlaylistOrderTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private fun reload() {
        UserStore::class.java.getDeclaredField("ready").apply { isAccessible=true }.setBoolean(UserStore,false)
        UserStore.init(context)
    }
    @Before fun setup() { context.getSharedPreferences("onda_user",0).edit().clear().commit();reload() }
    private fun create():Long = UserStore.createPlaylist("Minha playlist",1L).also { id -> for(track in 2L..5L) UserStore.addToPlaylist(id,track) }
    @Test fun confirmedOrderSurvivesReloadAndKeepsMetadataAndOtherUserData() {
        val id=create();val other=UserStore.createPlaylist("Outra",42L)
        UserStore.toggleFavorite(2);UserStore.toggleFolder("/Music");UserStore.markPlayed(3)
        val original=UserStore.data.value
        val order=listOf(4L,2L,5L,1L,3L)
        assertEquals(PlaylistOrderResult.Saved,UserStore.reorderPlaylist(id,(1L..5L).toList(),order))
        reload()
        assertEquals(original.copy(playlists=original.playlists.map { if(it.id==id) it.copy(trackIds=order) else it }),UserStore.data.value)
        assertEquals(listOf(42L),UserStore.data.value.playlists.first{it.id==other}.trackIds)
    }
    @Test fun missingOrDuplicatedIdsAreRejectedWithoutChangingSavedSequence() {
        val id=create();val before=UserStore.data.value
        assertEquals(PlaylistOrderResult.Invalid,UserStore.reorderPlaylist(id,(1L..5L).toList(),listOf(1L,2L,3L,4L,4L)))
        assertEquals(PlaylistOrderResult.Invalid,UserStore.reorderPlaylist(id,(1L..5L).toList(),listOf(1L,2L)))
        reload();assertEquals(before,UserStore.data.value)
    }
    @Test fun staleDraftCannotOverwriteConcurrentAddRemoveOrDeletedPlaylist() {
        val id=create();val draft=(1L..5L).toList()
        UserStore.addToPlaylist(id,9L)
        assertEquals(PlaylistOrderResult.Stale,UserStore.reorderPlaylist(id,draft,draft.reversed()))
        assertEquals(draft+9L,UserStore.data.value.playlists.first().trackIds)
        UserStore.removeFromPlaylist(id,2L)
        assertEquals(PlaylistOrderResult.Stale,UserStore.reorderPlaylist(id,draft,draft.reversed()))
        UserStore.deletePlaylist(id)
        assertEquals(PlaylistOrderResult.NotFound,UserStore.reorderPlaylist(id,draft,draft.reversed()))
    }
    @Test fun legacyDuplicateOccurrencesAndUnavailableMusicIdsArePreserved() {
        context.getSharedPreferences("onda_user",0).edit().putString("playlists","""[{"id":7,"name":"Legado","tracks":[1,1,999999,2]}]""").commit();reload()
        assertEquals(PlaylistOrderResult.Saved,UserStore.reorderPlaylist(7,listOf(1,1,999999,2).map{it.toLong()},listOf(2,1,999999,1).map{it.toLong()}))
        reload();assertEquals(listOf(2L,1L,999999L,1L),UserStore.data.value.playlists.first().trackIds)
    }
    @Test fun savingPlaylistNeverRebuildsOrSeeksThePlayingQueue() {
        val id=create()
        val player=ExoPlayer.Builder(context).build()
        val field=PlaybackService::class.java.getDeclaredField("exo").apply { isAccessible=true }
        field.set(null,player)
        try {
            player.setMediaItems((11..15).map { MediaItem.Builder().setMediaId("$it").setUri("file:///$it.flac").build() },2,9000L)
            assertEquals(PlaylistOrderResult.Saved,UserStore.reorderPlaylist(id,(1L..5L).toList(),(1L..5L).reversed().toList()))
            assertEquals((11..15).map{it.toString()},List(player.mediaItemCount){player.getMediaItemAt(it).mediaId})
            assertEquals(2,player.currentMediaItemIndex);assertEquals(9000L,player.currentPosition);assertFalse(player.playWhenReady)
        } finally { field.set(null,null);player.release() }
    }
    @Test fun rapidCreationNeverReusesAPlaylistId() {
        val ids=List(20) { UserStore.createPlaylist("Lista $it") }
        assertEquals(ids.size,ids.distinct().size)
    }
    @Test fun retryAfterACompletedSaveIsIdempotentWithoutOverwritingAnotherEdit() {
        val id=create();val original=(1L..5L).toList();val next=original.reversed()
        assertEquals(PlaylistOrderResult.Saved,UserStore.reorderPlaylist(id,original,next))
        assertEquals(PlaylistOrderResult.Saved,UserStore.reorderPlaylist(id,original,next))
        UserStore.addToPlaylist(id,9L)
        assertEquals(PlaylistOrderResult.Stale,UserStore.reorderPlaylist(id,original,next))
        assertEquals(next+9L,UserStore.data.value.playlists.first().trackIds)
    }
}
