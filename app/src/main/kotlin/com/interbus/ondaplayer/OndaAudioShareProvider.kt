package com.interbus.ondaplayer

import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.FileNotFoundException
import java.util.UUID

/** Opaque temporary read grants. No raw path access, writes or cached copies of music. */
class OndaAudioShareProvider: ContentProvider() {
    companion object {
        private const val AUTHORITY="com.interbus.ondaplayer.audio-share"
        private const val TTL=24*60*60*1000L
        internal fun publish(context: Context,file: ShareAudio): Uri=publishAll(context,listOf(file)).single()
        internal fun publishAll(context: Context,files: List<ShareAudio>): List<Uri> {
            require(files.all {it.uri.scheme=="content"})
            val prefs=context.getSharedPreferences("onda_audio_share_tokens",Context.MODE_PRIVATE)
            val now=System.currentTimeMillis();val edit=prefs.edit();var live=0
            for((key,value) in prefs.all)try {if(now-JSONObject(value.toString()).getLong("time")>TTL)edit.remove(key) else live++}catch(_: Exception){edit.remove(key)}
            require(live+files.size<=20000){"Limite temporário de compartilhamento atingido. Aguarde os compartilhamentos anteriores expirarem."}
            val uris=files.map {file->
                val token=UUID.randomUUID().toString()
                edit.putString(token,JSONObject().put("uri",file.uri.toString()).put("name",file.name).put("size",file.size).put("mime",file.mime).put("time",now).toString())
                Uri.parse("content://$AUTHORITY/$token")
            }
            check(edit.commit());return uris
        }

    }
    override fun onCreate()=true
    private fun record(uri: Uri): JSONObject {
        if(uri.authority!=AUTHORITY||uri.pathSegments.size!=1)throw FileNotFoundException()
        val text=context!!.getSharedPreferences("onda_audio_share_tokens",Context.MODE_PRIVATE).getString(uri.lastPathSegment,null) ?: throw FileNotFoundException()
        val row=JSONObject(text);val age=System.currentTimeMillis()-row.getLong("time")
        if(age<0||age>TTL)throw FileNotFoundException("Compartilhamento expirado")
        return row
    }
    override fun getType(uri: Uri): String=record(uri).getString("mime")
    override fun query(uri: Uri,projection: Array<out String>?,selection: String?,args: Array<out String>?,sort: String?): Cursor {
        val r=record(uri);val cols=projection ?: arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(cols).apply { addRow(cols.map { when(it){OpenableColumns.DISPLAY_NAME->r.getString("name");OpenableColumns.SIZE->r.getLong("size");else->null} }.toTypedArray()) }
    }
    override fun openFile(uri: Uri,mode: String): ParcelFileDescriptor {
        if(mode!="r")throw FileNotFoundException("Somente leitura")
        val original=Uri.parse(record(uri).getString("uri"))
        if(original.scheme!="content"||original.authority==AUTHORITY)throw FileNotFoundException()
        // Android has already checked the temporary grant to this opaque URI. Forward the
        // read using Onda's persisted grant, rather than the recipient's provider identity.
        val identity=android.os.Binder.clearCallingIdentity()
        return try {context!!.contentResolver.openFileDescriptor(original,"r") ?: throw FileNotFoundException()}
        finally {android.os.Binder.restoreCallingIdentity(identity)}
    }
    override fun insert(uri: Uri,values: ContentValues?): Uri?=throw UnsupportedOperationException()
    override fun update(uri: Uri,values: ContentValues?,selection: String?,args: Array<out String>?)=throw UnsupportedOperationException()
    override fun delete(uri: Uri,selection: String?,args: Array<out String>?)=throw UnsupportedOperationException()
}
