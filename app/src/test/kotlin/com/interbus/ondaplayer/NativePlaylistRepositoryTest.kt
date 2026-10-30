package com.interbus.ondaplayer

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class NativePlaylistRepositoryTest {
    private lateinit var store:PlayerLibraryStore
    @Before fun reset(){
        store=PlayerLibraryStore.get(RuntimeEnvironment.getApplication())
        for(table in listOf("meta","playlists","staging","catalog"))store.writableDatabase.delete(table,null,null)
        call("catalog",JSONObject().put("records",JSONArray()))
        call("begin",JSONObject().put("token","start").put("count",0));call("commit",JSONObject().put("token","start"))
    }
    private fun call(op:String,data:JSONObject)=JSONObject(store.command(op,data.toString())).also{check(it.getBoolean("ok")){it.toString()}}
    private fun track(id:String,uri:String)=JSONObject().put("id",id).put("title",id).put("nativeSource",JSONObject().put("provider","document-tree").put("uri",uri))
    private fun items(vararg ids:String)=JSONArray(ids.map{JSONObject().put("trackId",it)})
    private val keep get()=JSONObject().put("kind","keep")
    @Test fun nativeSavePreservesSelectionPhotoAndOrderWithoutBrowserAndSurvivesReopen()=runBlocking {
        val imported=track("folder-a","content://a")
        val repo=NativePlaylistRepository(store){entries->assertEquals(1,entries.length());listOf(imported)}
        val selection=JSONArray().put(JSONObject().put("entry",JSONObject().put("uri","content://a"))).put(JSONObject().put("trackId","library-b")).put(JSONObject().put("trackId","library-b"))
        val photo=JSONObject().put("kind","photo").put("mime","image/jpeg").put("data","YWJj")
        val saved=repo.save("p",null,"  Forró  ",selection,photo)
        assertEquals("Forró",saved.getString("name"));assertEquals("[\"folder-a\",\"library-b\"]",saved.getJSONArray("trackIds").toString())
        assertEquals("data:image/jpeg;base64,YWJj",saved.getString("coverData"));assertEquals(1,saved.getLong("nativeRevision"))
        store.close()
        assertEquals(saved.toString(),store.playlist("p")!!.toString());assertEquals("content://a",store.track("folder-a")!!.getJSONObject("nativeSource").getString("uri"))
        val renamed=repo.save("p",saved,"Renomeada",items("library-b","folder-a"),keep)
        assertEquals(saved.getLong("createdAt"),renamed.getLong("createdAt"));assertEquals(saved.getString("coverData"),renamed.getString("coverData"))
        assertEquals("[\"library-b\",\"folder-a\"]",renamed.getJSONArray("trackIds").toString())
    }
    @Test fun staleSaveAndDeleteCannotOverwriteConcurrentChangesOrRecreateDeletedPlaylist()=runBlocking {
        val repo=NativePlaylistRepository(store){error("No import expected")}
        val original=repo.save("p",null,"Primeira",items("a"),keep)
        call("add",JSONObject().put("id","p").put("trackId","b"))
        try{repo.save("p",original,"Antiga",items("a"),keep);fail("Stale write accepted")}catch(_:IllegalStateException){}
        try{store.deletePlaylist(original);fail("Stale deletion accepted")}catch(_:IllegalStateException){}
        val latest=store.playlist("p")!!;assertEquals(2,latest.getJSONArray("trackIds").length());store.deletePlaylist(latest)
        try{repo.save("p",latest,"Recriada",items("a"),keep);fail("Deleted playlist recreated")}catch(_:IllegalStateException){}
        assertNull(store.playlist("p"))
    }
    @Test fun failedImportLeavesExistingPlaylistAndItsCoverUntouched()=runBlocking {
        val repo=NativePlaylistRepository(store){emptyList()}
        val original=repo.save("p",null,"Original",items("a","offline"),keep)
        try{repo.save("p",original,"Nova",JSONArray().put(JSONObject().put("entry",JSONObject().put("uri","content://lost"))),keep);fail("Incomplete save accepted")}catch(_:IllegalStateException){}
        assertEquals(original.toString(),store.playlist("p")!!.toString())
    }
    @Test fun staleCatalogProjectionCannotEraseNativeImportsAndExplicitRemovalCan()=runBlocking {
        val repo=NativePlaylistRepository(store){listOf(track("a","content://a"))}
        repo.save("p",null,"Nativa",JSONArray().put(JSONObject().put("entry",JSONObject().put("uri","content://a"))),keep)
        call("catalog",JSONObject().put("records",JSONArray()))
        assertNotNull(store.track("a"));assertEquals(1,call("native-tracks",JSONObject()).getJSONArray("records").length())
        call("track-patch",JSONObject().put("id","a").put("deleted",true))
        assertNull(store.track("a"));assertEquals(0,store.playlist("p")!!.getJSONArray("trackIds").length())
    }
    @Test fun failureInsideTransactionRollsBackTrackMetadataAndPlaylistTogether()=runBlocking {
        val before=store.playlists().size
        val invalid=JSONObject().put("id","p").put("name","Teste").put("trackIds",JSONArray().put("a"))
        try{store.savePlaylist(invalid,null,listOf(track("a","content://a"),track("../invalid","content://bad")));fail("Invalid track accepted")}catch(_:IllegalArgumentException){}
        assertEquals(before,store.playlists().size);assertNull(store.track("a"))
    }
    @Test fun temporaryExplorerIdentityMustBeImportedBeforeItEntersANativePlaylist()=runBlocking {
        call("catalog",JSONObject().put("records",JSONArray().put(track("ext-preview","content://preview"))))
        val repo=NativePlaylistRepository(store){entries->assertEquals("content://preview",entries.getJSONObject(0).getString("uri"));listOf(track("explorer-permanent","content://preview"))}
        val saved=repo.save("p",null,"Durável",JSONArray().put(JSONObject().put("entry",JSONObject().put("uri","content://preview"))),keep)
        assertEquals("[\"explorer-permanent\"]",saved.getJSONArray("trackIds").toString())
        assertTrue(store.track("explorer-permanent")!!.getBoolean("nativePlaylistImport"))
        val add=JSONObject(store.command("add",JSONObject().put("id","p").put("trackId","ext-unregistered").toString()))
        assertFalse(add.getBoolean("ok"));assertEquals(saved.toString(),store.playlist("p")!!.toString())
    }
}
