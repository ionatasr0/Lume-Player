package com.interbus.ondaplayer.files

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.ResumeStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/** Folder mutation belongs to the document provider; audio decoding is never involved. */
internal data class FileReferenceChange(val mapping:Map<Long,Long>,val deleted:Set<Long>,val folder:Pair<String,String>?=null)

object LibraryFileOperations {
    private val _changes=MutableSharedFlow<FileReferenceChange>(extraBufferCapacity=16)
    internal val changes=_changes.asSharedFlow()
    private val mutex=Mutex()
    private const val PREFS="onda_file_operations"
    private const val DELETIONS="pending_deletions"
    private const val JOURNAL="pending_folder"
    private const val AUTHORITY="com.android.externalstorage.documents"

    fun initialFolder(folder: Folder): Uri? = folder.tracks.firstOrNull()?.dataPath?.let { path ->
        val root=File(path).parentFile?.parent ?: return@let null
        val id=if(root.startsWith("/storage/emulated/0/")) "primary:"+root.removePrefix("/storage/emulated/0/")
        else root.removePrefix("/storage/").replaceFirst('/',':')
        DocumentsContract.buildDocumentUri(AUTHORITY,id)
    }
    private fun treePath(tree: Uri): String {
        require(tree.authority==AUTHORITY) { "Escolha uma pasta no armazenamento do aparelho ou cartão SD" }
        return FolderPaths.documentPath(DocumentsContract.getTreeDocumentId(tree))
    }
    private fun pathId(path: String): String = if(path=="/storage/emulated/0" || path.startsWith("/storage/emulated/0/"))
        "primary:"+path.removePrefix("/storage/emulated/0").trimStart('/') else path.removePrefix("/storage/").replaceFirst('/',':')
    private fun exists(context: Context,uri: String): Boolean? = try {
        context.contentResolver.query(Uri.parse(uri),arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),null,null,null)?.use { it.moveToFirst() }
    } catch(_: java.io.FileNotFoundException) { false } catch(_: SecurityException) { null }
    private fun document(tree: Uri)=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
    private fun children(context: Context, tree: Uri, id: String): Set<String> {
        val uri=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id)
        val result=HashSet<String>()
        context.contentResolver.query(uri,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use { c ->
            while(c.moveToNext()) result+=c.getString(0)
        } ?: error("Não foi possível conferir a pasta de destino")
        return result
    }
    private fun flags(context: Context, uri: Uri): Int = context.contentResolver.query(uri,arrayOf(DocumentsContract.Document.COLUMN_FLAGS),null,null,null)?.use {
        check(it.moveToFirst()) { "A pasta não está mais disponível" }; it.getInt(0)
    } ?: error("A pasta não está disponível")

    suspend fun mutateFolder(context: Context, folder: Folder, sourceTree: Uri, destinationTree: Uri?, newName: String?): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            val app=context.applicationContext
            val prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
            check(prefs.getString(JOURNAL,null)==null) { "Há uma atualização de pasta pendente. Use Tentar novamente." }
            require(folder.tracks.isNotEmpty()) { "A pasta está vazia" }
            val oldRoot=File(folder.tracks.first().dataPath).parent ?: error("Caminho de origem indisponível")
            val parentPath=File(oldRoot).parent ?: error("Não é possível alterar a raiz do armazenamento")
            require(FolderPaths.contains(treePath(sourceTree),parentPath)) { "Selecione a pasta que contém ${folder.name}, e não a própria pasta" }
            val source=DocumentsContract.buildDocumentUriUsingTree(sourceTree,pathId(oldRoot))
            val parentId=pathId(parentPath)
            val sourceParent=DocumentsContract.buildDocumentUriUsingTree(sourceTree,parentId)
            val name=newName ?: File(oldRoot).name
            require(FolderPaths.validName(name)) { "Use um nome sem barras, pontos isolados ou espaços nas pontas" }
            val newRoot: String
            if(destinationTree!=null) {
                val target=treePath(destinationTree)
                require(!FolderPaths.contains(oldRoot,target)) { "A pasta não pode ser movida para dentro dela mesma" }
                require(name !in children(app,destinationTree,DocumentsContract.getTreeDocumentId(destinationTree))) { "Já existe uma pasta com esse nome no destino" }
                require(flags(app,source) and DocumentsContract.Document.FLAG_SUPPORTS_MOVE != 0) { "Este armazenamento não oferece movimentação nativa de pastas. Nenhum arquivo foi alterado." }
                newRoot="$target/$name"
            } else {
                require(newName!=null && newName!=File(oldRoot).name) { "Escolha um nome diferente" }
                require(flags(app,source) and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0) { "Este armazenamento não permite renomear a pasta" }
                require(name !in children(app,sourceTree,parentId)) { "Já existe uma pasta com esse nome" }
                newRoot=parentPath+"/"+name
            }
            // Persist before the atomic provider operation, so process death can be reconciled.
            val allTracks=(LibraryRepository.state.value as? LibraryState.Ready)?.library?.tracks
                ?.filter { FolderPaths.contains(oldRoot,it.dataPath) }?.takeIf { it.isNotEmpty() } ?: folder.tracks
            val expectedUri=DocumentsContract.buildDocumentUriUsingTree(destinationTree ?: sourceTree,pathId(newRoot))
            val journal=JSONObject().put("sourceUri",source.toString()).put("newUri",expectedUri.toString()).put("oldRoot",oldRoot).put("newRoot",newRoot).put("oldDisplay",folder.path)
                .put("tracks",JSONArray().apply { allTracks.forEach { put(JSONObject().put("id",it.id).put("path",it.dataPath)) } })
            check(prefs.edit().putString(JOURNAL,journal.toString()).commit()) { "Não foi possível salvar a operação antes de começar" }
            withContext(Dispatchers.Main) { Playback.pauseFiles(allTracks.map { it.id }.toSet()) }
            try {
                // Cancellation cannot interrupt the provider operation between move and journal update.
                withContext(NonCancellable+Dispatchers.IO) {
                    val changed=if(destinationTree!=null) DocumentsContract.moveDocument(app.contentResolver,source,sourceParent,document(destinationTree))
                        else DocumentsContract.renameDocument(app.contentResolver,source,name)
                    check(changed!=null) { "O Android não concluiu a operação" }
                    val actualRoot=FolderPaths.documentPath(DocumentsContract.getDocumentId(changed))
                    journal.put("newRoot",actualRoot).put("newUri",DocumentsContract.buildDocumentUriUsingTree(destinationTree ?: sourceTree,DocumentsContract.getDocumentId(changed)).toString()).put("moved",true)
                    check(prefs.edit().putString(JOURNAL,journal.toString()).commit()) { "Pasta alterada; atualização das referências pendente" }
                    reconcile(app,journal)
                }
            } catch(e: Exception) {
                // An unchanged source is safe to retry. Never discard an already moved journal.
                if(!journal.optBoolean("moved") && exists(app,source.toString())==true) prefs.edit().remove(JOURNAL).commit()
                throw e
            }
            "Pasta atualizada. Fila, favoritos e playlists foram sincronizados."
        }
    }

    fun recordDeletion(context: Context,id: Long): Boolean {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        return p.edit().putStringSet(DELETIONS,p.getStringSet(DELETIONS,emptySet()).orEmpty()+id.toString()).commit()
    }
    fun cancelDeletion(context: Context,id: Long) {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        p.edit().putStringSet(DELETIONS,p.getStringSet(DELETIONS,emptySet()).orEmpty()-id.toString()).apply()
    }
    fun hasPending(context: Context): Boolean {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        return p.contains(JOURNAL) || p.getStringSet(DELETIONS,emptySet()).orEmpty().isNotEmpty()
    }
    private suspend fun recoverDeletions(context: Context): Boolean {
        val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val ids=p.getStringSet(DELETIONS,emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }
        if(ids.isEmpty()) return false
        val deleted=ids.filter { id ->
            val uri=ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,id)
            context.contentResolver.query(uri,arrayOf(MediaStore.Audio.Media._ID),null,null,null)?.use { !it.moveToFirst() } ?: false
        }.toSet()
        if(deleted.isNotEmpty()) {
            UserStore.relinkFiles(emptyMap(),deleted);ResumeStore.relink(context,emptyMap(),deleted)
            withContext(Dispatchers.Main) { Playback.relinkFiles(emptyMap(),deleted) }
        }
        // A consent request that never deleted its row must never be repeated automatically.
        check(p.edit().remove(DELETIONS).commit())
        if(deleted.isNotEmpty()) { LibraryRepository.refresh(context);_changes.emit(FileReferenceChange(emptyMap(),deleted)) }
        return deleted.isNotEmpty()
    }
    suspend fun recover(context: Context): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
            val deleted=recoverDeletions(context)
            val raw=prefs.getString(JOURNAL,null) ?: return@withContext deleted
            val journal=JSONObject(raw)
            if(!journal.optBoolean("moved")) {
                // A crash before the provider call must not move anything on its own.
                if(exists(context,journal.getString("sourceUri"))==true) { prefs.edit().remove(JOURNAL).commit(); return@withContext false }
                check(exists(context,journal.getString("sourceUri"))==false && exists(context,journal.getString("newUri"))==true) { "Confira a pasta no seletor Android antes de tentar novamente" }
            }
            reconcile(context,journal); true
        }
    }
    private suspend fun reconcile(context: Context,journal: JSONObject) {
        val oldRoot=journal.getString("oldRoot");val newRoot=journal.getString("newRoot")
        val a=journal.getJSONArray("tracks")
        val originals=List(a.length()) { a.getJSONObject(it) }
        val newPaths=originals.map { FolderPaths.movedPath(oldRoot,newRoot,it.getString("path")) }
        val remap=LinkedHashMap<Long,Long>()
        for(i in originals.indices) {
            currentCoroutineContext().ensureActive()
            val uri=withTimeoutOrNull(30_000) { scan(context,newPaths[i]) }
                ?: error("Pasta alterada, mas o Android ainda não indexou todas as faixas. Use Tentar novamente; os arquivos estão em $newRoot")
            remap[originals[i].getLong("id")]=ContentUris.parseId(uri)
        }
        // Scan old names too, removing stale MediaStore rows left behind by providers.
        for(original in originals) {
            // Await stale-row cleanup too; otherwise a successful move can briefly duplicate folders.
            withTimeout(15_000) { scan(context,original.getString("path")) }
        }
        val folder=journal.getString("oldDisplay") to FolderPaths.display(newRoot)
        UserStore.relinkFiles(remap,emptySet(),folder)
        ResumeStore.relink(context,remap,emptySet(),folder)
        withContext(Dispatchers.Main) { Playback.relinkFiles(remap,emptySet(),folder) }
        check(context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().remove(JOURNAL).commit()) { "Referências atualizadas; não foi possível finalizar o registro" }
        LibraryRepository.refresh(context)
        _changes.emit(FileReferenceChange(remap,emptySet(),folder))
    }
    private suspend fun scan(context: Context,path: String): Uri?=suspendCancellableCoroutine { continuation ->
        MediaScannerConnection.scanFile(context,arrayOf(path),null) { _,uri -> if(continuation.isActive) continuation.resume(uri) }
    }
    suspend fun finishDeletion(context: Context,track: Track) = withContext(Dispatchers.IO) {
        // Android's consent result is not enough: only remove references after the row is gone.
        val exists=context.contentResolver.query(track.uri,arrayOf(MediaStore.Audio.Media._ID),null,null,null)?.use { it.moveToFirst() } ?: false
        check(!exists) { "O arquivo continua no dispositivo; nenhuma referência foi removida" }
        UserStore.relinkFiles(emptyMap(),setOf(track.id))
        ResumeStore.relink(context,emptyMap(),setOf(track.id))
        withContext(Dispatchers.Main) { Playback.relinkFiles(emptyMap(),setOf(track.id)) }
        cancelDeletion(context,track.id)
        LibraryRepository.refresh(context)
        _changes.emit(FileReferenceChange(emptyMap(),setOf(track.id)))
    }
}
