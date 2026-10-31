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
    @Test fun journalIsIdempotentAndAckCannotDiscardNewerRevision() {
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
    @Test fun safDiscoveryPublishesOriginalReferenceWithoutReadingAudioAndKeepsIdAfterRestart() {
        val authority="com.android.externalstorage.documents"
        val tree=android.provider.DocumentsContract.buildTreeDocumentUri(authority,"primary:Music")
        val treeProvider=NativeExplorerTest.TreeProvider();treeProvider.attachInfo(context,android.content.pm.ProviderInfo().apply { this.authority=authority });ShadowContentResolver.registerProviderInternal(authority,treeProvider)
        context.contentResolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);NativeMusicFiles.rememberTree(context,tree)
        val events=java.util.concurrent.LinkedBlockingQueue<JSONObject>()
        val metadata=AndroidMusicDiscovery(context) { }
        var engine=LibraryEngine(context,metadata) { events.add(it) }
        fun done(id: String): List<JSONObject> {
            val batches=mutableListOf<JSONObject>();val end=System.currentTimeMillis()+5000
            while(System.currentTimeMillis()<end) {
                val e=events.poll(100,java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                if(e.optString("requestId")!=id)continue
                if(e.optString("type")=="error")fail(e.toString())
                if(e.optString("type")=="batch") { val items=e.getJSONArray("items");for(i in 0 until items.length())batches.add(items.getJSONObject(i)) }
                if(e.optString("type")=="done")return batches
            };throw AssertionError("Timeout waiting for $id")
        }
        try {
            engine.sync("saf-first",true,false);val first=done("saf-first").first { it.optString("fileName")=="a.flac" }
            assertTrue(first.getString("contentHash").startsWith("quick:"));assertEquals("document-tree",first.getJSONObject("nativeSource").getString("provider"));assertFalse(first.has("file"))
            engine.close();engine=LibraryEngine(context,metadata) { events.add(it) };engine.sync("saf-again",false,false)
            val second=done("saf-again").first { it.optString("fileName")=="a.flac" };assertEquals(first.getString("id"),second.getString("id"))
        }finally{engine.close();metadata.close()}
    }
    @Test fun observerCoalescesBurstsPausesInBackgroundAndClosesWithLifecycle() {
        val calls=java.util.concurrent.atomic.AtomicInteger()
        val coordinator=LibrarySyncCoordinator(context) { calls.incrementAndGet() }
        try {
            coordinator.setActive(false)
            repeat(5){context.contentResolver.notifyChange(Uri.parse("content://media/external/audio/media/1"),null)}
            Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(750);assertEquals(0,calls.get())
            assertTrue(coordinator.takeDirty());coordinator.invalidate();coordinator.setActive(true)
            val deadline=System.currentTimeMillis()+4000;while(calls.get()==0&&System.currentTimeMillis()<deadline)Thread.sleep(20)
            assertEquals(1,calls.get());coordinator.close();coordinator.invalidate();Thread.sleep(750);assertEquals(1,calls.get())
        }finally{coordinator.close()}
    }
    @Test fun journalRemainsPendingAfterDatabaseConnectionIsRecreated() {
        db.close();val file=context.getDatabasePath("catalog-restart-test.db");file.parentFile!!.mkdirs()
        db=SQLiteDatabase.openOrCreateDatabase(file,null);LibraryCatalogRepository.migrate(db);repository=LibraryCatalogRepository(context,db)
        db.beginTransaction();try{repository.put("saf","persisted",row());repository.publish();repository.saveCheckpoint("saf","v",5,"folders");db.setTransactionSuccessful()}finally{db.endTransaction()}
        val pending=sequence();db.close();db=SQLiteDatabase.openOrCreateDatabase(file,null);repository=LibraryCatalogRepository(context,db)
        assertEquals(pending,sequence());assertEquals(5,repository.checkpoint("saf")!!.getLong("generation"));repository.ackRange(pending,pending);assertEquals(0,sequence())
    }
    @Test fun experimentalSchemaUpgradeBackfillsCanonicalIdsWithoutDroppingRecords() {
        db.execSQL("DROP INDEX catalog_entry_id");db.execSQL("DROP TABLE catalog_entries")
        db.execSQL("CREATE TABLE catalog_entries(source TEXT NOT NULL,identity TEXT NOT NULL,record TEXT NOT NULL,PRIMARY KEY(source,identity))")
        db.execSQL("INSERT INTO catalog_entries VALUES(?,?,?)",arrayOf("saf","legacy",row("preserved").toString()))
        LibraryCatalogRepository.migrate(db);repository.publishIds(listOf("preserved"));assertTrue(sequence()>0)
        assertEquals("preserved",repository.records("saf").single().second.getString("id"))
    }
    @Test fun coroutineIoWorkerSerializesJobsOffMainAndDrainsBeforeShutdown() {
        val worker=LibraryIoWorker();val jobs=java.util.concurrent.LinkedBlockingQueue<Int>();val offMain=java.util.concurrent.atomic.AtomicBoolean(true)
        repeat(3){ n -> worker.execute { if(Looper.myLooper()==Looper.getMainLooper())offMain.set(false);jobs.add(n) } };worker.shutdown()
        assertEquals(listOf(0,1,2),(0..2).map { jobs.poll(5,java.util.concurrent.TimeUnit.SECONDS) });assertTrue(offMain.get())
    }
    @Test @Config(sdk=[30]) fun officialMappedFileUriResolvesAudioTableAndSpecificVolumeWithoutNameMatching() {
        repository.bind("media::content://media/external_primary/audio/media/1","canonical-one")
        assertEquals("canonical-one",repository.mappedMediaCanonical(Uri.parse("content://media/external/file/1")))
        assertNull(repository.mappedMediaCanonical(Uri.parse("content://media/external/file/2")))
        assertNull(repository.mappedMediaCanonical(Uri.parse("content://media/external/file/999")))
        assertEquals(0,provider.opens)
    }
    @Test fun explicitRestoreRebuildsPreviouslyAcknowledgedProjectionWithoutChangingIds() {
        repository.put("saf","a",row("retained"));repository.publish();val seq=sequence();repository.ackRange(seq,seq);repository.publish();assertEquals(0,sequence())
        repository.forceSnapshot();assertTrue(sequence()>seq)
        db.rawQuery("SELECT record FROM catalog_journal",null).use { assertTrue(it.moveToFirst());assertEquals("retained",JSONObject(it.getString(0)).getString("id")) }
    }
    private fun modern(): Pair<MediaStoreCatalogSource,TestPlatform> {
        val platform=TestPlatform(context)
        return MediaStoreCatalogSource(context,db,platform) to platform
    }
    private class TestPlatform(context: Context): MediaStoreCatalogPlatform(context) {
        var version="v1";var generation=1L;var mounted=true
        override fun volumes()=if(mounted) setOf("external_primary") else emptySet()
        override fun version(volume: String)=version
        override fun generation(volume: String)=generation
    }
    @Test @Config(sdk=[30]) fun generationWindowFindsNewFilesWithoutFullMetadataScanAndReconcilesDeletion() {
        val (scanner,platform)=modern();assertEquals(2,scanner.sync(false,false,CancellationSignal()))
        var calls=provider.queries;assertEquals(0,scanner.sync(false,false,CancellationSignal()));assertEquals(calls,provider.queries)
        provider.ids=listOf(1,2,3);provider.generations[3]=2;platform.generation=2
        assertEquals(1,scanner.sync(false,false,CancellationSignal()));assertEquals(3,repository.records("media:external_primary").size)
        assertEquals(2,repository.checkpoint("media:external_primary")!!.getLong("generation"))
        provider.ids=listOf(1,3);platform.generation=3
        assertEquals(0,scanner.sync(false,false,CancellationSignal()))
        assertEquals("missing",repository.records("media:external_primary").toMap().getValue("2").getString("availability"));assertEquals(0,provider.opens)
    }
    @Test @Config(sdk=[30]) fun versionResetNeverRelinksRecycledMediaIdByName() {
        val (scanner,platform)=modern();scanner.sync(false,false,CancellationSignal());val old=repository.records("media:external_primary").toMap().getValue("1").getString("id")
        platform.version="reset";platform.generation=1;scanner.sync(false,false,CancellationSignal())
        val rows=repository.records("media:external_primary").toMap();assertNotEquals(old,rows.getValue("1").getString("id"))
        assertEquals("missing",rows.values.first { it.optString("id")==old }.getString("availability"))
    }
    @Test @Config(sdk=[30]) fun detachedStorageAndPendingOrTrashedFilesDoNotAppearAsPlayable() {
        val (scanner,platform)=modern();provider.pending=setOf(1);scanner.sync(false,false,CancellationSignal());assertEquals(1,repository.records("media:external_primary").size)
        platform.mounted=false;scanner.sync(false,true,CancellationSignal());assertEquals("unavailable",repository.records("media:external_primary").single().second.getString("availability"))
        platform.mounted=true;provider.pending=emptySet();provider.trashed=setOf(2);scanner.sync(false,true,CancellationSignal())
        val rows=repository.records("media:external_primary").toMap();assertEquals("available",rows.getValue("1").getString("availability"));assertEquals("excluded",rows.getValue("2").getString("availability"))
    }
    @Test fun acknowledgingLaterBatchCannotDiscardEarlierFailedBatch() {
        repository.put("saf","a",row("a"));repository.put("saf","b",row("b"));repository.publish()
        db.rawQuery("SELECT sequence FROM catalog_journal ORDER BY sequence",null).use { assertTrue(it.moveToFirst());val first=it.getLong(0);assertTrue(it.moveToNext());val last=it.getLong(0);repository.ackRange(last,last);assertEquals(first,sequence()) }
    }
    // ── Discovery 2X ──
    private fun entryWrites(): String=db.rawQuery("SELECT group_concat(record,'|') FROM (SELECT record FROM catalog_entries ORDER BY source,identity)",null).use { it.moveToFirst();it.getString(0).orEmpty() }
    @Test @Config(sdk=[30]) fun unchangedDirtySyncAdvancesCheckpointWithoutRewritingOrRepublishing() {
        val (scanner,platform)=modern();scanner.sync(false,false,CancellationSignal())
        val journal=sequence();repository.ackRange(1,journal);val before=entryWrites()
        // A photo bumps the volume generation; no audio row changed.
        platform.generation=7;assertEquals(0,scanner.sync(false,true,CancellationSignal()))
        assertEquals("nothing republished",0,sequence());assertEquals(before,entryWrites())
        assertEquals(7,repository.checkpoint("media:external_primary")!!.getLong("generation"))
        // A real change still reaches the journal, and only for that song.
        provider.ids=listOf(1,3);platform.generation=8
        scanner.sync(false,true,CancellationSignal())
        db.rawQuery("SELECT record FROM catalog_journal",null).use { c -> assertEquals(1,c.count);c.moveToFirst();assertEquals("missing",JSONObject(c.getString(0)).getString("availability")) }
    }
    @Test fun availabilityCountUsesSqlAndMatchesJson() {
        repository.put("saf","a",row("a"));repository.put("saf","b",row("b",state="missing"))
        repository.put("saf","c",row("c",state="missing").put("title","\"availability\":\"available\""));repository.put("saf","d",row("d").put("title","Uma faixa"));repository.publish()
        val parsed=db.rawQuery("SELECT record FROM catalog_published",null).use { c -> buildSet { while(c.moveToNext()) JSONObject(c.getString(0)).takeIf { it.optString("availability")=="available" }?.let { add(it.getString("id")) } } }
        assertEquals(setOf("a","d"),parsed);assertEquals(parsed,repository.availableIds())
    }
    @Test fun publishingMoreThanSqliteParameterLimitIsChunked() {
        db.beginTransaction();try{ for(i in 0 until 1200)repository.put("saf","doc$i",row("id$i"));db.setTransactionSuccessful() }finally{db.endTransaction()}
        repository.publishIds((0 until 1200).map { "id$it" })
        db.rawQuery("SELECT COUNT(*) FROM catalog_published",null).use { it.moveToFirst();assertEquals(1200,it.getInt(0)) }
    }
    @Test fun photosAndVideosDoNotWakeTheLibraryButAudioDoes() {
        val calls=java.util.concurrent.atomic.AtomicInteger()
        val coordinator=LibrarySyncCoordinator(context) { calls.incrementAndGet() }
        try {
            context.contentResolver.notifyChange(Uri.parse("content://media/external/images/media/9"),null)
            context.contentResolver.notifyChange(Uri.parse("content://media/external/video/media/9"),null)
            Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(900)
            assertEquals(0,calls.get());assertFalse(coordinator.takeDirty())
            context.contentResolver.notifyChange(Uri.parse("content://media/external/audio/media/9"),null)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val deadline=System.currentTimeMillis()+4000;while(calls.get()==0&&System.currentTimeMillis()<deadline)Thread.sleep(20)
            assertEquals(1,calls.get())
        }finally{coordinator.close()}
    }
    private fun sequence(): Long=db.rawQuery("SELECT COALESCE(MAX(sequence),0) FROM catalog_journal",null).use { it.moveToFirst();it.getLong(0) }
    class Provider: ContentProvider() {
        var ids=listOf(1L,2L);var fail=false;var opens=0;var queries=0;var generations=mutableMapOf(1L to 1L,2L to 1L);var pending=emptySet<Long>();var trashed=emptySet<Long>()
        override fun onCreate()=true
        override fun query(uri: Uri,projection: Array<out String>?,selection: String?,args: Array<out String>?,sort: String?): Cursor? {
            queries++;if(fail)return null
            val columns=projection!!;val cursor=MatrixCursor(columns)
            val after=if(selection?.contains("_id>?")==true) args?.firstOrNull()?.toLong() ?: -1 else -1
            val upper=if(selection?.contains("generation_modified<=?")==true) args!![1].toLong() else Long.MAX_VALUE
            val lower=if(selection?.contains("generation_modified>?")==true) args!![2].toLong() else -1L
            val target=uri.lastPathSegment?.toLongOrNull()
            for(id in ids.filter { (target==null || it==target) && it>after && (generations[it] ?: 0L)<=upper && (generations[it] ?: 0L)>lower }.sorted())cursor.addRow(columns.map { when(it){
                "volume_name"->"external_primary";"generation_modified"->(generations[id] ?: 0L);"is_pending"->if(id in pending)1 else 0;"is_trashed"->if(id in trashed)1 else 0;"relative_path"->"Music/";"_id"->id;"_display_name"->"same.mp3";"mime_type"->"audio/mpeg";"_data"->Environment.getExternalStorageDirectory().toString()+"/Music/same.mp3";"_size"->1000L;"date_modified"->2L;"title"->"Song $id";"artist"->"Artist";"album"->"Album";else->0L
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
