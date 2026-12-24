package com.jonatas.lume_mini

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.TagEditor
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.TrackFiles
import com.interbus.ondaplayer.playback.Playback
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Editar a música (quem grava é o TrackFiles do Lume) e escolher a imagem do álbum e do artista. */
class EditBridge(private val activity: Activity, messenger: BinaryMessenger) : MethodChannel.MethodCallHandler {
    private val channel = MethodChannel(messenger, "lume/edit").also { it.setMethodCallHandler(this) }
    private var picking: Pair<MethodChannel.Result, suspend (Uri) -> Any?>? = null
    private var asking: Pair<MethodChannel.Result, () -> Unit>? = null

    fun close() = channel.setMethodCallHandler(null)

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "read" -> {
                val track = track(call) ?: return result.error("lume", GONE, null)
                scope.launch { result.success(read(track)) }
            }
            "pickCover" -> pick(result) { uri -> TrackFiles.coverFrom(activity, uri)?.bytes ?: ByteArray(0) }
            "save" -> save(call, result)
            "pickAlbum" -> {
                val id = call.argument<Number>("album")!!.toLong()
                val ids = call.argument<LongArray>("ids")!!
                pick(result) { ArtPicks.pickAlbum(activity, id, ids, it) }
            }
            "pickArtist" -> {
                val name = call.argument<String>("name")!!
                pick(result) { ArtPicks.pickArtist(activity, name, it) }
            }
            "clearAlbum" -> {
                ArtPicks.clearAlbum(activity, call.argument<Number>("album")!!.toLong())
                result.success(null)
            }
            "clearArtist" -> {
                ArtPicks.clearArtist(activity, call.argument<String>("name")!!)
                result.success(null)
            }
            else -> result.notImplemented()
        }
    }

    private fun track(call: MethodCall): Track? =
        (LibraryRepository.state.value as? LibraryState.Ready)?.library?.byId?.get(call.argument<Number>("id")!!.toLong())

    /** O que está gravado no arquivo agora; se não der para ler, o que o Android sabe. */
    private suspend fun read(track: Track): Map<String, Any?> {
        val name = TrackFiles.fileName(track)
        val tags = runCatching { TrackFiles.readTags(activity, track) }.getOrNull() ?: known(track)
        return mapOf(
            "file" to name, "title" to tags.title, "artist" to tags.artist, "album" to tags.album,
            // Formato em que só o nome do arquivo pode mudar.
            "locked" to TagEditor.unsupportedReason(name),
            "problem" to TrackFiles.NEEDS_ANDROID_11.takeUnless { TrackFiles.supported },
        )
    }

    private fun known(track: Track) =
        TagEditor.Fields(track.title, track.artist.takeUnless { it == Library.UNKNOWN_ARTIST }.orEmpty(), track.album)

    private fun save(call: MethodCall, result: MethodChannel.Result) {
        val track = track(call) ?: return result.error("lume", GONE, null)
        if (asking != null) return result.error("lume", NO_REQUEST, null)
        fun fields(prefix: String) =
            TagEditor.Fields(call.argument<String>("${prefix}title")!!, call.argument<String>("${prefix}artist")!!, call.argument<String>("${prefix}album")!!)
        val bytes = call.argument<ByteArray>("cover")
        val cover = when {
            bytes != null -> TagEditor.Cover.Set(bytes, TagEditor.imageMime(bytes) ?: "image/jpeg")
            call.argument<Boolean>("noCover") == true -> TagEditor.Cover.Remove
            else -> TagEditor.Cover.Keep
        }
        val edit = TrackFiles.Edit(call.argument<String>("name")!!, fields(""), cover)
        val before = fields("old_")
        val sender: IntentSender? = runCatching { TrackFiles.writeRequest(activity, track) }.getOrNull()
        if (sender == null) return result.error("lume", if (TrackFiles.supported) NO_REQUEST else TrackFiles.NEEDS_ANDROID_11, null)
        asking = result to { write(track, before, edit, result) }
        @Suppress("DEPRECATION")
        runCatching { activity.startIntentSenderForResult(sender, ASK, null, 0, 0, 0) }.onFailure {
            asking = null
            result.error("lume", NO_REQUEST, null)
        }
    }

    private fun write(track: Track, before: TagEditor.Fields, edit: TrackFiles.Edit, result: MethodChannel.Result) {
        val app = activity.applicationContext
        // Fora da tela: fechar o app no meio não pode deixar a gravação pela metade.
        scope.launch {
            val hold = Playback.holdForFileEdit(track.id)
            val outcome = runCatching { TrackFiles.save(app, track, before, edit) }
                .getOrElse { TrackFiles.Outcome.Failed("Algo deu errado ao salvar. Confira a música antes de tentar de novo.") }
            val saved = outcome as? TrackFiles.Outcome.Saved
            if (saved != null && edit.cover !is TagEditor.Cover.Keep) ArtPicks.coverEdited(app, track.id)
            Playback.releaseFileEdit(
                hold,
                saved?.let {
                    track.copy(
                        title = edit.fields.title.trim().ifEmpty { edit.baseName.trim() },
                        artist = edit.fields.artist.trim().ifEmpty { Library.UNKNOWN_ARTIST },
                        album = edit.fields.album.trim().ifEmpty { track.album },
                    )
                },
            )
            when (outcome) {
                is TrackFiles.Outcome.Saved -> result.success(outcome.renamedTo)
                is TrackFiles.Outcome.Failed -> result.error("lume", outcome.reason, null)
            }
        }
    }

    private fun pick(result: MethodChannel.Result, use: suspend (Uri) -> Any?) {
        picking?.first?.success(null)
        picking = result to use
        val intent = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        @Suppress("DEPRECATION")
        runCatching { activity.startActivityForResult(intent, PICK) }.onFailure {
            picking = null
            result.error("lume", "Este aparelho não tem um seletor de imagens.", null)
        }
    }

    fun onAnswer(request: Int, code: Int, data: Intent?): Boolean {
        if (request == ASK) {
            val (result, go) = asking ?: return true
            asking = null
            if (code == Activity.RESULT_OK) go() else result.error("desistiu", null, null)
            return true
        }
        if (request != PICK) return false
        val (result, use) = picking ?: return true
        picking = null
        val uri = data?.data
        if (uri == null) result.success(null)
        else scope.launch {
            val value = withContext(Dispatchers.IO) { runCatching { use(uri) } }
            value.fold({ result.success(it) }, { result.error("lume", "Não consegui usar essa imagem.", it.message) })
        }
        return true
    }

    private companion object {
        const val PICK = 87
        const val ASK = 89
        const val GONE = "Não achei mais esse arquivo."
        const val NO_REQUEST = "Não deu para pedir a permissão ao Android."
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
