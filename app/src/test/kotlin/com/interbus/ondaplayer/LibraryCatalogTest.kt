package com.interbus.ondaplayer

import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class LibraryCatalogTest {
    private lateinit var context: Context
    private lateinit var db: SQLiteDatabase
    private lateinit var repository: LibraryCatalogRepository
    private lateinit var provider: Provider
    @Before fun setup() {
        context=RuntimeEnvironment.getApplication()
        Shadows.shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE,android.Manifest.permission.READ_MEDIA_AUDIO)
        NativeMusicFiles.setScope(context,"device")
        db=SQLiteDatabase.create(null); LibraryCatalogRepository.migrate(db); repository=LibraryCatalogRepository(context,db)
        provider=Provider(); provider.attachInfo(context,android.content.pm.ProviderInfo().apply { authority="media" })
        ShadowContentResolver.registerProviderInternal("media",provider)
    }
    @After fun close() { db.close() }
    private fun sync(force: Boolean=false,dirty: Boolean=true)=MediaStoreCatalogSource(context,db).sync(force,dirty,CancellationSignal())
    private fun row(id: String="a",state: String="available")=JSONObject().put("id",id).put("availability",state).put("nativeSource",JSONObject().put("provider","mediastore").put("uri","content://media/external/audio/media/1").put("mediaStoreVersion",""))
    @Test fun migrationPreservesLegacySafTablesAndIsIdempotent() {
        db.execSQL("CREATE TABLE documents(identity TEXT PRIMARY KEY,record TEXT)");db.execSQL("INSERT INTO documents VALUES('legacy','saved')")
        LibraryCatalogRepository.migrate(db)
        db.rawQuery("SELECT record FROM documents",null).use { assertTrue(it.moveToFirst());assertEquals("saved",it.getString(0)) }
    }
    @Test fun journalSurvivesReopenAndAckCannotDiscardNewerRevision() {
        repository.put("saf","doc",row());repository.publish()
        val first=sequence(); repository.put("saf","doc",row().put("title","changed"));repository.publish()
        val newer=sequence();assertTrue(newer>first);repository.ack(first);assertEquals(newer,sequence())
        repository.publish();assertEquals(newer,sequence());repository.ack(newer);assertEquals(0,sequence())
    }
    @Test fun rollbackDoesNotAdvanceCheckpointOrLosePendingChanges() {
        db.beginTransaction();try{repository.put("media:external","1",row());repository.publish();repository.saveCheckpoint("media:external","version",9,"device")}finally{db.endTransaction()}
        assertNull(repository.checkpoint("media:external"));assertEquals(0,sequence());assertTrue(repository.records("media:external").isEmpty())
    }
    @Test fun addsRemovesAndReappearsWithoutOpeningAudioOrChangingCanonicalId() {
        assertEquals(2,sync());val first=repository.records("media:external").associate { it.first to it.second.getString("id") }
        provider.ids= listOf(2L,3L);sync();val second=repository.records("media:external").toMap()
        assertEquals("missing",second.getValue("1").getString("availability"));assertEquals(first["2"],second.getValue("2").getString("id"))
        provider.ids=listOf(1L,2L,3L);sync();assertEquals(first["1"],repository.records("media:external").toMap().getValue("1").getString("id"))
        assertEquals(0,provider.opens)
    }
    @Test fun nullCursorAndRevokedPermissionNeverProveDeletion() {
        sync();provider.fail=true;sync();assertEquals("unavailable",repository.records("media:external").first().second.getString("availability"))
        provider.fail=false;sync();assertEquals("available",repository.records("media:external").first().second.getString("availability"))
        Shadows.shadowOf(context as android.app.Application).denyPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        sync();assertEquals("permission",repository.records("media:external").first().second.getString("availability"))
    }
    @Test fun cachedResumeDoesNotEnumerateAndCancellationDoesNotAdvance() {
        sync();val calls=provider.queries;assertEquals(0,sync(dirty=false));assertEquals(calls,provider.queries)
        val signal=CancellationSignal();signal.cancel()
        try{MediaStoreCatalogSource(context,db).sync(true,true,signal);fail("must cancel")}catch(_: OperationCanceledException){}
        assertEquals(calls,provider.queries)
    }
    @Test fun sameNameAndDifferentUrisRemainDistinctAndKnownIdsSurviveMigration() {
        NativeMusicFiles.register(context,row("existing-playlist-id"))
        sync();val rows=repository.records("media:external").toMap()
        assertEquals("existing-playlist-id",rows.getValue("1").getString("id"));assertNotEquals(rows.getValue("1").getString("id"),rows.getValue("2").getString("id"))
    }
    @Test fun availableAliasWinsAndMissingTrackStillHasJournalRecord() {
        repository.put("media:external","1",row());repository.put("saf","doc",row(state="missing"));repository.publish()
        db.rawQuery("SELECT record FROM catalog_journal",null).use { assertTrue(it.moveToFirst());assertEquals("available",JSONObject(it.getString(0)).getString("availability")) }
        repository.put("media:external","1",row(state="missing"));repository.publish()
        db.rawQuery("SELECT record FROM catalog_journal",null).use { assertTrue(it.moveToFirst());assertEquals("missing",JSONObject(it.getString(0)).getString("availability")) }
    }
    private fun sequence(): Long=db.rawQuery("SELECT COALESCE(MAX(sequence),0) FROM catalog_journal",null).use { it.moveToFirst();it.getLong(0) }
    class Provider: ContentProvider() {
        var ids=listOf(1L,2L);var fail=false;var opens=0;var queries=0
        override fun onCreate()=true
        override fun query(uri: Uri,projection: Array<out String>?,selection: String?,args: Array<out String>?,sort: String?): Cursor? {
            queries++;if(fail)return null
            val columns=projection!!;val cursor=MatrixCursor(columns)
            val after=if(selection?.contains("_id>?")==true) args?.firstOrNull()?.toLong() ?: -1 else -1
            for(id in ids.filter { it>after }.sorted())cursor.addRow(columns.map { when(it){
                "_id"->id;"_display_name"->"same.mp3";"mime_type"->"audio/mpeg";"_data"->Environment.getExternalStorageDirectory().toString()+"/Music/same.mp3";"_size"->1000L;"date_modified"->2L;"title"->"Song $id";"artist"->"Artist";"album"->"Album";else->0L
            } }.toTypedArray())
            return cursor
        }
        override fun openFile(uri: Uri,mode: String): ParcelFileDescriptor { opens++;throw AssertionError("Discovery must not open audio") }
        override fun getType(uri: Uri)="audio/mpeg"
        override fun insert(uri: Uri,values: ContentValues?): Uri?=throw AssertionError("Read only")
        override fun update(uri: Uri,values: ContentValues?,selection: String?,args: Array<out String>?)=throw AssertionError("Read only")
        override fun delete(uri: Uri,selection: String?,args: Array<out String>?)=throw AssertionError("Read only")
    }
}
