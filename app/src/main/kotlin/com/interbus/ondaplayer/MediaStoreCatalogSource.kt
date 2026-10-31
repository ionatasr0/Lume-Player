package com.interbus.ondaplayer

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import org.json.JSONObject
import java.io.IOException

/** Metadata queries only: never opens or copies audio. Uses generation windows on API 30+. */
internal class MediaStoreCatalogSource @JvmOverloads constructor(private val context: Context, private val db: SQLiteDatabase, private val platform: MediaStoreCatalogPlatform=MediaStoreCatalogPlatform(context)) {
    private val repository=LibraryCatalogRepository(context,db)
    private fun Cursor.text(key: String): String = getColumnIndex(key).let { if(it<0 || isNull(it)) "" else getString(it) }
    private fun Cursor.number(key: String): Long = getColumnIndex(key).let { if(it<0 || isNull(it)) 0 else getLong(it) }
    fun sync(force: Boolean, dirty: Boolean, signal: CancellationSignal): Int {
        if(!NativeMusicFiles.permitted(context)) { unavailable("permission"); return 0 }
        val volumes=platform.volumes()
        val known=NativeMusicFiles.knownRecords(context)
        var examined=0
        for(source in repository.sources()) if(source.removePrefix("media:") !in volumes) mark(source,"unavailable")
        for(volume in volumes.sorted()) {
            signal.throwIfCanceled()
            val source="media:$volume"
            val started=LibraryDiagnostics.start()
            var outcome=LibraryDiagnostics.Outcome.OK
            try { examined+=volume(volume,source,known,force,dirty,signal) }
            catch(e: android.os.OperationCanceledException) { outcome=LibraryDiagnostics.Outcome.CANCELLED;throw e }
            catch(e: Exception) { outcome=LibraryDiagnostics.failure(e);mark(source,"unavailable") } // Never infer deletion from permission/provider failures.
            finally { LibraryDiagnostics.finish(LibraryDiagnostics.Operation.MEDIASTORE,started,outcome) }
        }
        return examined
    }
    private fun volume(volume: String, source: String, known: List<JSONObject>, force: Boolean, dirty: Boolean, signal: CancellationSignal): Int {
        val modern=Build.VERSION.SDK_INT>=29; val generations=Build.VERSION.SDK_INT>=30
        val version=platform.version(volume)
        val upper=if(generations) platform.generation(volume) else 0L
        val scope=if(NativeMusicFiles.wholeDevice(context)) "device" else "folders"
        val checkpoint=repository.checkpoint(source)
        val last=checkpoint?.optLong("generation") ?: -1
        // Discovery 2X: one read (and one JSON parse per row) of this source's catalog, shared by recovery and reconciliation.
        val stored=repository.records(source)
        val recovering=stored.any { !it.first.startsWith("retired:") && it.second.optString("availability") in setOf("unavailable","permission") }
        val full=force || recovering || checkpoint==null || checkpoint.optString("version")!=version || checkpoint.optString("scope")!=scope || upper<last
        // Recovery after a failed read must revalidate, including when generation has not changed.
        if(!full && !dirty && !recovering && if(generations) upper==last else System.currentTimeMillis()-checkpoint!!.optLong("lastScan")<LibraryScanPolicy.RESUME_INTERVAL) return 0
        val collection=MediaStore.Audio.Media.getContentUri(volume)
        val pathColumn=if(modern) "relative_path" else "_data"
        val columns=mutableListOf("_id","_display_name","mime_type",pathColumn,"title","artist","album","album_id","duration","_size","date_modified","track","is_ringtone","is_alarm","is_notification")
        if(generations) columns.addAll(listOf("generation_modified","is_trashed","genre"))
        if(modern) columns.add("is_pending")
        val existing=stored.toMap()
        val found=linkedMapOf<String,JSONObject>()
        var after=-1L; var examined=0
        // Stable keyset pagination; generation upper bound prevents advancing past unseen changes.
        while(true) {
            signal.throwIfCanceled()
            val terms=mutableListOf("_id>?"); val args=mutableListOf(after.toString())
            if(generations) { terms.add("generation_modified<=?"); args.add(upper.toString()); if(!full) { terms.add("generation_modified>?"); args.add(last.toString()) } }
            val options=android.os.Bundle().apply {
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,terms.joinToString(" AND "))
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,args.toTypedArray())
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER,"_id ASC")
                putInt(android.content.ContentResolver.QUERY_ARG_LIMIT,256)
            }
            var count=0
            context.contentResolver.query(collection,columns.toTypedArray(),options,signal)?.use { c ->
                while(c.moveToNext()) {
                    signal.throwIfCanceled(); count++; examined++; after=c.number("_id")
                    val key=after.toString(); val name=c.text("_display_name"); val mime=c.text("mime_type")
                    var relative=c.text(pathColumn)
                    if(!modern) relative=MusicScanPolicy.relativePath(relative,MusicStorage.roots(context),scope=="device") ?: ""
                    val path=if(modern) relative+name else relative
                    val accepted=MusicScanPolicy.allowed(path,scope=="device") && LibraryScanPolicy.audio(name,mime) && !mime.startsWith("video/") && c.number("_size")>0 && c.number("is_pending")==0L && c.number("is_trashed")==0L && c.number("is_ringtone")==0L && c.number("is_alarm")==0L && c.number("is_notification")==0L
                    if(!accepted) { existing[key]?.let { found[key]=JSONObject(it.toString()).put("availability","excluded") }; continue }
                    val uri=ContentUris.withAppendedId(collection,after)
                    val ref=JSONObject().put("provider","mediastore").put("uri",uri.toString()).put("volume",volume).put("relativePath",relative).put("mediaStoreVersion",version)
                    val size=c.number("_size"); val modified=c.number("date_modified")*1000
                    val r=JSONObject().put("nativeSource",ref).put("fileName",name).put("mime",mime).put("fileSize",size).put("lastModified",modified).put("kind","audio").put("storageVersion",3).put("libraryManaged",true).put("availability","available").put("path",path).put("storageLabel",if(volume=="external_primary"||volume=="external") "Armazenamento interno" else "Cartão SD")
                        .put("title",QuickImport.title(c.text("title"),name)).put("artist",QuickImport.artist(c.text("artist"))).put("album",c.text("album").takeUnless { it=="<unknown>" } ?: "").put("albumId",c.number("album_id")).put("duration",c.number("duration")/1000.0).put("trackNumber",c.number("track")%1000).put("format",QuickImport.format(name,mime)).put("contentHash",QuickImport.quickHash(uri.toString(),size,modified))
                    if(generations) r.put("genre",c.text("genre"))
                    r.put("id",repository.canonical("media:$version:$uri",r,known)); found[key]=r
                }
            } ?: throw IOException("MediaStore returned no cursor")
            if(count<256) break
        }
        // Deleted rows have no generation row. A cheap ID set is required after real changes.
        val present=hashSetOf<String>()
        context.contentResolver.query(collection,arrayOf("_id"),null,null,null,signal)?.use { c -> while(c.moveToNext()) { signal.throwIfCanceled(); present.add(c.getLong(0).toString()) } } ?: throw IOException("Incomplete ID reconciliation")
        signal.throwIfCanceled()
        if(!NativeMusicFiles.permitted(context) || platform.version(volume)!=version) throw IOException("Access/version changed")
        // Discovery 2X: write and publish only what changed. A photo or an unchanged rescan used to rewrite this source
        // and republish the whole catalog (every row parsed, one lookup per song); now it only advances the checkpoint.
        val affected=linkedSetOf<String>()
        db.beginTransaction()
        try {
            for((id,r) in existing) if(id !in found && id !in present && r.optString("availability")!="missing") {
                repository.put(source,id,JSONObject(r.toString()).put("availability","missing"));affected.add(r.optString("id"))
            }
            for((id,r) in found) {
                val old=existing[id]
                if(old!=null && old.optString("id")!=r.optString("id")) {
                    repository.put(source,"retired:${old.optString("id")}",JSONObject(old.toString()).put("availability","missing"));affected.add(old.optString("id"))
                }
                if(old!=null && old.toString()==r.toString()) continue
                repository.put(source,id,r);affected.add(r.optString("id"))
            }
            if(affected.isNotEmpty()) repository.publishIds(affected.toList())
            repository.saveCheckpoint(source,version,upper,scope)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return examined
    }
    private fun mark(source: String,state: String) {
        db.beginTransaction(); try { for((id,r) in repository.records(source)) repository.put(source,id,r.put("availability",state)); repository.publish(); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }
    private fun unavailable(state: String) { repository.sources().forEach { mark(it,state) } }
}

/** Small API boundary lets tests exercise generation windows against a controlled provider. */
internal open class MediaStoreCatalogPlatform(private val context: Context) {
    open fun volumes(): Set<String> = if(Build.VERSION.SDK_INT>=29) MediaStore.getExternalVolumeNames(context) else setOf("external")
    open fun version(volume: String): String = NativeMusicFiles.storeVersion(context,volume)
    open fun generation(volume: String): Long = if(Build.VERSION.SDK_INT>=30) MediaStore.getGeneration(context,volume) else 0
}
