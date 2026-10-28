package com.interbus.ondaplayer
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class PlayerLibraryStoreTest {
    private lateinit var store:PlayerLibraryStore
    @Before fun reset(){store=PlayerLibraryStore.get(RuntimeEnvironment.getApplication());for(table in listOf("meta","playlists","staging","catalog"))store.writableDatabase.delete(table,null,null);call("catalog","""{"records":[]}""")}
    private fun call(op:String,value:String="{}")=JSONObject(store.command(op,value))
    private fun migrate(){assertTrue(call("begin","""{"token":"one","count":1}""").getBoolean("ok"));assertTrue(call("import","""{"token":"one","record":{"id":"p","name":"Minha playlist","trackIds":["b","a"],"createdAt":12,"updatedAt":20,"coverData":"data:image/png;base64,YQ==","coverTemplate":"onda-blue"}}""").getBoolean("ok"));assertTrue(call("commit","""{"token":"one"}""").getBoolean("ok"))}
    @Test fun interruptedImportDoesNotActivatePartialDataAndRestartPreservesOriginalFields(){
        call("begin","""{"token":"bad","count":2}""");call("import","""{"token":"bad","record":{"id":"x","name":"Incompleta","trackIds":[]}}""")
        assertFalse(call("commit","""{"token":"bad"}""").getBoolean("ok"));assertFalse(store.ready());assertTrue(store.playlists().isEmpty())
        migrate();val p=store.playlists().single();assertEquals("p",p.getString("id"));assertEquals("[\"b\",\"a\"]",p.getJSONArray("trackIds").toString());assertEquals(12,p.getInt("createdAt"));assertEquals("data:image/png;base64,YQ==",p.getString("coverData"));assertEquals("onda-blue",p.getString("coverTemplate"))
        call("begin","""{"token":"again","count":0}""");assertEquals(1,store.playlists().size)
    }
    @Test fun nativeAddDeduplicatesAndStaleWebEditorCannotOverwriteIt(){
        migrate();val old=store.playlists().single()
        assertTrue(call("add","""{"id":"p","trackId":"c"}""").getBoolean("ok"));call("add","""{"id":"p","trackId":"c"}""")
        assertEquals("[\"b\",\"a\",\"c\"]",store.playlists().single().getJSONArray("trackIds").toString())
        assertFalse(call("put",JSONObject().put("record",old).toString()).getBoolean("ok"));assertEquals(3,store.playlists().single().getJSONArray("trackIds").length())
    }
    @Test fun catalogIsMetadataOnlyAndTrackRemovalKeepsOtherPlaylistIds(){
        migrate();call("catalog","""{"records":[{"id":"a","title":"Editado","nativeSource":{"provider":"document","uri":"content://original"}}]}""")
        assertEquals("content://original",store.track("a")!!.getJSONObject("nativeSource").getString("uri"))
        call("remove-track","""{"id":"a"}""");assertEquals("[\"b\"]",store.playlists().single().getJSONArray("trackIds").toString())
    }
}
