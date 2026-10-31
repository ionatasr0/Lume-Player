package com.interbus.ondaplayer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.json.JSONObject
import java.security.MessageDigest

/** Tables in the existing library database. Called only on LibraryEngine's serial I/O worker. */
internal class LibraryCatalogRepository(private val context: Context, private val db: SQLiteDatabase) {
    companion object {
        @JvmStatic fun migrate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS catalog_sources(source TEXT PRIMARY KEY,version TEXT NOT NULL,generation INTEGER NOT NULL,last_scan INTEGER NOT NULL,scope TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS catalog_entries(source TEXT NOT NULL,identity TEXT NOT NULL,id TEXT NOT NULL,record TEXT NOT NULL,PRIMARY KEY(source,identity))")
            // Also accepts the first experimental v2 schema without dropping its journal or IDs.
            val hasId=db.rawQuery("PRAGMA table_info(catalog_entries)",null).use { c -> var found=false;while(c.moveToNext()) if(c.getString(1)=="id")found=true;found }
            if(!hasId) {
                db.execSQL("ALTER TABLE catalog_entries ADD COLUMN id TEXT NOT NULL DEFAULT ''")
                db.rawQuery("SELECT source,identity,record FROM catalog_entries",null).use { c -> while(c.moveToNext()) {
                    val id=JSONObject(c.getString(2)).getString("id")
                    db.execSQL("UPDATE catalog_entries SET id=? WHERE source=? AND identity=?",arrayOf(id,c.getString(0),c.getString(1)))
                } }
            }
            db.execSQL("CREATE INDEX IF NOT EXISTS catalog_entry_id ON catalog_entries(id)")
            db.execSQL("CREATE TABLE IF NOT EXISTS catalog_aliases(alias TEXT PRIMARY KEY,id TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS catalog_journal(sequence INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT UNIQUE NOT NULL,record TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS catalog_published(id TEXT PRIMARY KEY,record TEXT NOT NULL)")
        }
        private fun digest(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).take(16).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    fun checkpoint(source: String): JSONObject? = db.rawQuery("SELECT version,generation,last_scan,scope FROM catalog_sources WHERE source=?", arrayOf(source)).use {
        if (!it.moveToFirst()) null else JSONObject().put("version",it.getString(0)).put("generation",it.getLong(1)).put("lastScan",it.getLong(2)).put("scope",it.getString(3))
    }
    fun saveCheckpoint(source: String, version: String, generation: Long, scope: String) {
        db.insertWithOnConflict("catalog_sources",null,ContentValues().apply { put("source",source); put("version",version); put("generation",generation); put("scope",scope); put("last_scan",System.currentTimeMillis()) },SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun records(source: String): List<Pair<String,JSONObject>> = db.rawQuery("SELECT identity,record FROM catalog_entries WHERE source=?",arrayOf(source)).use {
        buildList { while(it.moveToNext()) add(it.getString(0) to JSONObject(it.getString(1))) }
    }
    fun sources(): List<String> = db.rawQuery("SELECT source FROM catalog_sources WHERE source LIKE 'media:%'",null).use { buildList { while(it.moveToNext()) add(it.getString(0)) } }
    fun alias(key: String): String? = db.rawQuery("SELECT id FROM catalog_aliases WHERE alias=?",arrayOf(key)).use { if(it.moveToFirst()) it.getString(0) else null }
    fun bind(key: String, id: String) { db.insertWithOnConflict("catalog_aliases",null,ContentValues().apply { put("alias",key); put("id",id) },SQLiteDatabase.CONFLICT_IGNORE) }
    fun canonical(key: String, record: JSONObject, known: List<JSONObject>): String {
        alias(key)?.let { return it }
        val source=record.getJSONObject("nativeSource")
        if(source.optString("provider")=="mediastore" && Build.VERSION.SDK_INT>=29) {
            try {
                val document=MediaStore.getDocumentUri(context,Uri.parse(source.optString("uri")))
                if(document!=null) {
                    val identity=LibraryScanPolicy.identity(document.authority,android.provider.DocumentsContract.getDocumentId(document))
                    val previous=alias(identity) ?: known.firstOrNull { NativeMusicFiles.documentIdentity(it.optJSONObject("nativeSource"))==identity }?.optString("id")
                    if(previous!=null && MainActivity.validId(previous)) { bind(key,previous); return previous }
                }
            } catch(_: Exception) { /* Provider has no proven alias. Keep sources distinct. */ }
        }
        val old=known.firstOrNull { candidate ->
            val ref=candidate.optJSONObject("nativeSource")
            ref?.optString("uri")==source.optString("uri") &&
                (source.optString("provider")!="mediastore" || ref.optString("mediaStoreVersion")==source.optString("mediaStoreVersion"))
        }
        val id=old?.optString("id")?.takeIf { MainActivity.validId(it) } ?: "catalog-${digest(key)}"
        bind(key,id)
        return id
    }
    /** Official provider mapping only; same name is never sufficient to merge two files. */
    fun documentCanonical(uri: Uri): String? {
        if(Build.VERSION.SDK_INT<29 || !NativeMusicFiles.permitted(context)) return null
        return try {
            val media=MediaStore.getMediaUri(context,uri) ?: return null
            mappedMediaCanonical(media)
        } catch (_: Exception) { null }
    }
    internal fun mappedMediaCanonical(media: Uri): String? { return try {
        val volume=media.pathSegments.firstOrNull() ?: return null
            // getMediaUri may return the Files table or the aggregate external volume.
            // Prove that the mapped row is audio, then resolve its specific volume.
            val audio=android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volume),android.content.ContentUris.parseId(media))
            context.contentResolver.query(audio,arrayOf("_id","volume_name"),null,null,null)?.use { c ->
                if(!c.moveToFirst() || c.isNull(1)) return null
                val actual=c.getString(1)
                val canonical=android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(actual),c.getLong(0))
                alias("media:${NativeMusicFiles.storeVersion(context,actual)}:$canonical")
            }
    } catch (_: Exception) { null } }
    fun put(source: String, identity: String, record: JSONObject) {
        db.insertWithOnConflict("catalog_entries",null,ContentValues().apply { put("source",source); put("identity",identity); put("id",record.getString("id")); put("record",record.toString()) },SQLiteDatabase.CONFLICT_REPLACE)
    }
    /** Coalesce by canonical ID, preferring a still-readable alias over a missing one. */
    fun publish() = publishSelected(null)
    /** Republish only these canonical IDs (all of their aliases). Chunked under SQLite's 999-parameter limit. */
    fun publishIds(ids: List<String>) {
        if(ids.isEmpty()) { publishSelected(null); return }
        for(chunk in ids.distinct().chunked(400)) publishSelected(chunk)
    }
    /** IDs of published songs that are playable now. SQL text match, no JSON parse per row (org.json writes it compactly). */
    fun availableIds(): Set<String> = db.rawQuery("SELECT id FROM catalog_published WHERE record LIKE ?",arrayOf("%\"availability\":\"available\"%")).use {
        buildSet { while(it.moveToNext()) add(it.getString(0)) }
    }
    private fun publishSelected(ids: List<String>?) {
        val merged=linkedMapOf<String,JSONObject>()
        db.rawQuery("SELECT record FROM catalog_entries"+(if(ids==null) "" else " WHERE id IN (${ids.joinToString(",") { "?" }})")+" ORDER BY source,identity",ids?.toTypedArray()).use { c -> while(c.moveToNext()) {
            val r=JSONObject(c.getString(0)); val id=r.getString("id"); val prior=merged[id]
            if(prior==null || prior.optString("availability")!="available") merged[id]=r
        } }
        for((id,r) in merged) {
            val text=r.toString()
            val prior=db.rawQuery("SELECT record FROM catalog_published WHERE id=?",arrayOf(id)).use { if(it.moveToFirst()) it.getString(0) else null }
            if(prior==text) continue
            db.insertWithOnConflict("catalog_published",null,ContentValues().apply { put("id",id); put("record",text) },SQLiteDatabase.CONFLICT_REPLACE)
            db.delete("catalog_journal","id=?",arrayOf(id))
            db.insertOrThrow("catalog_journal",null,ContentValues().apply { put("id",id); put("record",text) })
        }
    }
    /** Explicit refresh/restore can rebuild a lost UI projection even after previous acknowledgements. */
    fun forceSnapshot() {
        db.beginTransaction()
        try { db.delete("catalog_published",null,null);publish();db.setTransactionSuccessful() } finally { db.endTransaction() }
    }
    fun ackRange(start: Long, sequence: Long) { if(start>0 && sequence>=start) db.delete("catalog_journal","sequence>=? AND sequence<=?",arrayOf(start.toString(),sequence.toString())) }
    fun ack(sequence: Long) { if(sequence>0) db.delete("catalog_journal","sequence<=?",arrayOf(sequence.toString())) }
}
