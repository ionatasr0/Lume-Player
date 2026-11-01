package com.interbus.ondaplayer.ui

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.interbus.ondaplayer.data.Folder
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.files.LibraryFileOperations
import kotlinx.coroutines.*

internal class FileActions {
    var deleteTarget by mutableStateOf<Track?>(null)
    var folderTarget by mutableStateOf<Folder?>(null)
    var renaming by mutableStateOf(false)
}
internal val LocalFileActions=staticCompositionLocalOf<FileActions> { error("sem ações de arquivos") }

/** Launchers live at app level; closing a menu does not lose consent callbacks. */
@Composable
internal fun FileActionsHost(actions: FileActions,onChanged:()->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var folder by remember { mutableStateOf<Folder?>(null) }
    var source by remember { mutableStateOf<Uri?>(null) }
    var newName by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Track?>(null) }
    var androidDeletes by remember { mutableStateOf(false) }
    fun report(error: Exception) { message=error.message ?: "Não foi possível concluir a operação" }
    fun runOperation(block: suspend ()->String) {
        if(busy) return
        busy=true
        scope.launch {
            try { message=block(); onChanged() }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { report(e) }
            finally { busy=false }
        }
    }
    fun keep(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }
    val consent=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val track=deleting
        if(result.resultCode==Activity.RESULT_OK && track!=null) runOperation {
            withContext(Dispatchers.IO) {
                if(!androidDeletes) context.contentResolver.delete(track.uri,null,null)
                LibraryFileOperations.finishDeletion(context,track)
            }
            deleting=null; "Arquivo excluído e referências atualizadas."
        } else { track?.let { LibraryFileOperations.cancelDeletion(context,it.id) }; deleting=null; message="Exclusão cancelada; arquivo e referências preservados." }
    }
    fun deleteLegacy(track: Track) {
        runOperation {
            try {
                withContext(Dispatchers.IO) { context.contentResolver.delete(track.uri,null,null); LibraryFileOperations.finishDeletion(context,track) }
                deleting=null; "Arquivo excluído e referências atualizadas."
            } catch(e: Exception) {
                if(Build.VERSION.SDK_INT>=29 && e is RecoverableSecurityException) {
                    deleting=track; androidDeletes=false
                    consent.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                    "Confirme a exclusão no Android."
                } else throw e
            }
        }
    }
    val legacyPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val track=deleting
        if(granted && track!=null) deleteLegacy(track) else { track?.let { LibraryFileOperations.cancelDeletion(context,it.id) };deleting=null;message="Permissão negada; o arquivo foi preservado." }
    }
    val destination=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val f=folder;val src=source
        if(uri!=null && f!=null && src!=null) {
            runCatching { keep(uri) }.onSuccess { runOperation { LibraryFileOperations.mutateFolder(context,f,src,uri,null) } }.onFailure { message=it.message }
        } else message="Movimentação cancelada; nenhuma pasta foi alterada."
    }
    val origin=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val f=folder
        if(uri!=null && f!=null) {
            runCatching { keep(uri) }.onSuccess {
                source=uri
                if(newName!=null) runOperation { LibraryFileOperations.mutateFolder(context,f,uri,null,newName) }
                else destination.launch(null)
            }.onFailure { message=it.message }
        } else message="Operação cancelada; nenhuma pasta foi alterada."
    }
    LaunchedEffect(Unit) {
        if(LibraryFileOperations.hasPending(context)) runOperation {
            LibraryFileOperations.recover(context); "Referências da pasta recuperadas."
        }
    }
    actions.deleteTarget?.let { track ->
        AlertDialog(onDismissRequest={actions.deleteTarget=null},title={Text("Excluir do dispositivo?")},
            text={Text("${track.title}\n\nO arquivo será removido do dispositivo, dos favoritos, playlists e fila. Esta ação não pode ser desfeita." )},
            confirmButton={TextButton(enabled=!busy,onClick={
                actions.deleteTarget=null;deleting=track
                if(!LibraryFileOperations.recordDeletion(context,track.id)) {
                    deleting=null;message="Não foi possível registrar a operação; o arquivo foi preservado."
                } else if(Build.VERSION.SDK_INT>=30) {
                    runCatching { MediaStore.createDeleteRequest(context.contentResolver,listOf(track.uri)) }.onSuccess {
                        androidDeletes=true;consent.launch(IntentSenderRequest.Builder(it.intentSender).build())
                    }.onFailure { LibraryFileOperations.cancelDeletion(context,track.id);message=it.message;deleting=null }
                } else if(Build.VERSION.SDK_INT<=28 && ContextCompat.checkSelfPermission(context,Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED) {
                    legacyPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else deleteLegacy(track)
            }){Text("Excluir")}},dismissButton={TextButton(onClick={actions.deleteTarget=null}){Text("Cancelar")}})
    }
    actions.folderTarget?.let { f ->
        LaunchedEffect(f,actions.renaming) { name=f.name }
        AlertDialog(onDismissRequest={actions.folderTarget=null},title={Text(if(actions.renaming) "Renomear pasta" else "Mover pasta")},
            text={Column {
                if(actions.renaming) OutlinedTextField(name,{name=it},label={Text("Novo nome")},singleLine=true)
                Text("Autorize a pasta que contém ${f.name} no seletor Android." + if(actions.renaming) "" else " Depois escolha a pasta de destino.")
                Text("Todo o conteúdo será movido ou renomeado. A reprodução desta pasta será pausada e as referências serão atualizadas.")
            }},confirmButton={TextButton(enabled=!busy && (!actions.renaming || name.isNotBlank()),onClick={
                folder=f;newName=if(actions.renaming) name else null;actions.folderTarget=null
                origin.launch(LibraryFileOperations.initialFolder(f))
            }){Text("Continuar")}},dismissButton={TextButton(onClick={actions.folderTarget=null}){Text("Cancelar")}})
    }
    if(busy) AlertDialog(onDismissRequest={},title={Text("Atualizando arquivos")},text={Column{CircularProgressIndicator();Text("Aguarde a conclusão da operação do Android e a atualização da biblioteca.")}},confirmButton={})
    message?.let { text ->
        AlertDialog(onDismissRequest={message=null},title={Text("Arquivos do Onda")},text={Text(text)},confirmButton={TextButton(onClick={message=null}){Text("Fechar")}},
            dismissButton={if(LibraryFileOperations.hasPending(context)) TextButton(onClick={message=null;runOperation{LibraryFileOperations.recover(context);"Referências atualizadas."}}){Text("Tentar novamente")}})
    }
}
