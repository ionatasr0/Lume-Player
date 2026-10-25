package com.interbus.ondaplayer

import android.content.*
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal data class ShareAudio(val uri: Uri,val name: String,val size: Long,val mime: String)

/** Only direct children: never traverses an unselected subtree or reads/copies the audio bytes. */
internal class FolderAudioReader(private val context: Context) {
    suspend fun read(item: JSONObject,signal: CancellationSignal,onProgress: (Int)->Unit): List<ShareAudio> {
        val location=item.getJSONObject("location")
        ExplorerFolderAccess.validate(context,location)
        val out=mutableListOf<ShareAudio>();val resolver=context.contentResolver
        val tree=location.optString("kind")=="tree"
        val uri: Uri;val columns: Array<String>;val selection: String?;val args: Array<String>?
        if(tree) {
            val grant=Uri.parse(location.getString("treeUri"));val id=location.getString("documentId")
            uri=DocumentsContract.buildChildDocumentsUriUsingTree(grant,id)
            columns=arrayOf("document_id","_display_name","mime_type","_size","flags");selection=null;args=null
        } else {
            val volume=location.getString("volume");require(NativeMusicFiles.permitted(context)&&MusicStorage.volumes(context).contains(volume))
            uri=MediaStore.Audio.Media.getContentUri(volume)
            columns=if(Build.VERSION.SDK_INT>=29)arrayOf("_id","_display_name","mime_type","_size") else arrayOf("_id","_display_name","mime_type","_size","_data")
            if(Build.VERSION.SDK_INT>=29) { selection="relative_path=? AND is_pending=0"+(if(Build.VERSION.SDK_INT>=30)" AND is_trashed=0" else "");args=arrayOf(location.optString("path")) }
            else { selection="_data LIKE ?";val root=location.optString("legacyRoot",MusicStorage.roots(context).first());args=arrayOf(root+"/"+location.optString("path")+"%") }
        }
        resolver.query(uri,columns,selection,args,null,signal)?.use { c ->
            fun text(key: String)=c.getColumnIndex(key).let { if(it<0||c.isNull(it))"" else c.getString(it) }
            fun number(key: String)=c.getColumnIndex(key).let { if(it<0||c.isNull(it))0L else c.getLong(it) }
            while(c.moveToNext()) {
                currentCoroutineContext().ensureActive();signal.throwIfCanceled()
                if(!tree && Build.VERSION.SDK_INT<29){
                    val root=location.optString("legacyRoot",MusicStorage.roots(context).first());val expected=java.io.File(root,location.optString("path")).canonicalFile
                    if(java.io.File(text("_data")).canonicalFile.parentFile!=expected)continue
                }
                val name=text("_display_name");val mime=text("mime_type")
                if(!LibraryScanPolicy.audio(name,mime)||mime.startsWith("video/")||mime==DocumentsContract.Document.MIME_TYPE_DIR)continue
                val original=if(tree) {
                    if(number("flags") and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT.toLong()!=0L)continue
                    val grant=Uri.parse(location.getString("treeUri"));val doc=DocumentsContract.buildDocumentUriUsingTree(grant,text("document_id"))
                    if(!NativeMusicFiles.belongsToTree(context,grant,doc))continue
                    doc
                } else ContentUris.withAppendedId(uri,number("_id"))
                out.add(ShareAudio(original,name,number("_size"),mime.ifEmpty { "audio/*" }))
                if(out.size%50==0)onProgress(out.size)
                require(out.size<=20000){"Esta pasta tem mais de 20 mil áudios. Escolha uma subpasta para compartilhar."}
            }
        } ?: error("A pasta não respondeu. Confira o acesso e o cartão SD.")
        return out.distinctBy { it.uri }
    }
}

internal object AudioShareIntents {
    const val BATCH=80
    fun build(context: Context,files: List<ShareAudio>): Intent {
        require(files.isNotEmpty()&&files.size<=BATCH)
        val uris=ArrayList(files.map { OndaAudioShareProvider.publish(context,it) })
        val send=Intent(if(uris.size==1)Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if(uris.size==1)send.putExtra(Intent.EXTRA_STREAM,uris[0]) else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
        send.clipData=ClipData.newUri(context.contentResolver,"Áudios do Onda",uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return Intent.createChooser(send,"Compartilhar áudios").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
