package com.interbus.ondaplayer

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class SuaOndaPersistenceTest {
    @Test fun nativeReadsKeepExistingStatsAndClearDoesNotTouchPlaylists(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val stats=ListeningStats.get(context)
        val song=JSONObject().put("id","stats-kept").put("title","Música existente").put("artist","Meu artista").put("album","Meu álbum")
        stats.add(song,190_000,true);stats.add(song,12_000,false)
        val library=PlayerLibraryStore.get(context)
        library.command("begin",JSONObject().put("token","stats-fixture").put("count",0).toString())
        library.command("commit",JSONObject().put("token","stats-fixture").toString())
        library.command("put",JSONObject().put("record",JSONObject().put("id","playlist-kept").put("name","Minha playlist").put("trackIds",org.json.JSONArray().put("stats-kept"))).toString())
        val playlist=library.playlist("playlist-kept")!!.toString()
        NativeSessionStore.recordListening(context,"stats-kept")
        val history=NativeSessionStore.listeningHistory(context).toString()
        val before=stats.snapshot("all").toString()
        val repository=SuaOndaRepository(context)
        for(period in SuaOndaFormat.periods.map{it.first}){
            val report=repository.read(period).report
            assertEquals(202_000L,report.totalMs);assertEquals(1L,report.plays)
            assertEquals("Música existente",report.tracks.single().title)
            assertEquals(1,report.history.size)
        }
        assertEquals(before,stats.snapshot("all").toString())
        assertEquals(history,NativeSessionStore.listeningHistory(context).toString())
        assertEquals(playlist,library.playlist("playlist-kept")!!.toString())
        val index=org.robolectric.util.ReflectionHelpers.getField<android.database.sqlite.SQLiteOpenHelper>(stats,"index")
        assertEquals("onda-sua-onda.db",index.databaseName)
        assertEquals(1,index.readableDatabase.version)
        repository.clear()
        val empty=repository.read("all").report
        assertEquals(0L,empty.totalMs);assertEquals(0L,empty.plays);assertTrue(empty.history.isEmpty())
        assertEquals(playlist,library.playlist("playlist-kept")!!.toString())
    }
}
