package com.jonatas.lume_mini

import android.app.Activity
import android.content.Intent
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.Playlist
import com.interbus.ondaplayer.data.PlaylistBackup
import com.interbus.ondaplayer.data.PlaylistCovers
import com.interbus.ondaplayer.data.PlaylistFiles
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * As playlists moram no UserStore do Lume. A tela pede as mudanças e recebe de volta tudo como ficou;
 * o que muda por fora (músicas ausentes que chegaram, o histórico) vem pelo canal de estado.
 */
class PlaylistsBridge(private val activity: Activity, messenger: BinaryMessenger) :
    MethodChannel.MethodCallHandler, EventChannel.StreamHandler {
    private val commands = MethodChannel(messenger, "lume/playlists")
    private val events = EventChannel(messenger, "lume/playlists/state")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null

    /** O que a pessoa está escolhendo no seletor do Android: quem espera e o que fazer com o arquivo. */
    private var picking: Pair<MethodChannel.Result, suspend (android.net.Uri) -> Any?>? = null
    private var preview: PlaylistBackup.Preview? = null

    init {
        commands.setMethodCallHandler(this)
        events.setStreamHandler(this)
    }

    fun close() {
        scope.cancel()
        commands.setMethodCallHandler(null)
        events.setStreamHandler(null)
    }

    override fun onListen(arguments: Any?, sink: EventChannel.EventSink) {
        watching?.cancel()
        watching = scope.launch {
            launch { UserStore.data.map { it.playlists to it.favoritePlaylists }.distinctUntilChanged().collect { sink.success(state()) } }
            launch {
                UserStore.data.map { it.playCounts to it.recent }.distinctUntilChanged().collect { (counts, recent) ->
                    val top = counts.entries.sortedByDescending { it.value }.take(50).map { it.key }
                    sink.success(mapOf("top" to top.toLongArray(), "recent" to recent.toLongArray()))
                }
            }
        }
    }

    override fun onCancel(arguments: Any?) {
        watching?.cancel()
    }

    private fun state(): Map<String, Any> = UserStore.data.value.let { d: UserData ->
        mapOf(
            "playlists" to d.playlists.map {
                mapOf("id" to it.id, "name" to it.name, "ids" to it.trackIds.toLongArray(), "missing" to it.missing.size, "cover" to it.cover)
            },
            "starred" to d.favoritePlaylists.toLongArray(),
        )
    }

    private val library get() = (LibraryRepository.state.value as? LibraryState.Ready)?.library

    override fun onMethodCall(call: MethodCall, result: MethodChannel.Result) {
        val id = call.argument<Number>("id")?.toLong()
        val name = call.argument<String>("name").orEmpty()
        val ids = (call.argument<LongArray>("ids") ?: LongArray(0)).toList()
        when (call.method) {
            "save" -> {
                val before = UserStore.data.value.playlists.firstOrNull { it.id == id }
                val cover = call.argument<String>("cover")
                val saved = UserStore.savePlaylist(id, name, ids, cover)
                if (before?.cover != cover) PlaylistCovers.delete(before?.cover)
                return result.success(state() + ("saved" to saved))
            }
            "add" -> ids.forEach { UserStore.addToPlaylist(id!!, it) }
            "remove" -> ids.forEach { UserStore.removeFromPlaylist(id!!, it) }
            "rename" -> UserStore.renamePlaylist(id!!, name)
            "delete" -> UserStore.deletePlaylist(id!!)
            "star" -> UserStore.toggleFavoritePlaylist(id!!)
            "pickCover" -> return pick(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), result) { PlaylistCovers.import(activity, it) ?: "" }
            // Só apaga foto que o próprio app guardou.
            "dropCover" -> {
                val path = call.argument<String>("path")!!
                if (File(path).parentFile == File(activity.filesDir, "playlist_covers")) PlaylistCovers.delete(path)
                return result.success(null)
            }
            "export" -> {
                val lib = library ?: return result.success(false)
                val missing = UserStore.data.value.playlists.firstOrNull { it.id == id }?.missing.orEmpty()
                val text = PlaylistFiles.toM3u8(Playlist(id ?: 0L, name, ids, missing), lib)
                val file = name.replace(Regex("[\\\\/:*?\"<>|]"), "-") + ".m3u8"
                // "octet-stream": com um tipo de áudio o Android poderia acrescentar outra extensão ao nome.
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, file)
                return pick(intent, result) { uri ->
                    activity.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
                }
            }
            "load" -> {
                val lib = library ?: return result.success(emptyMap<String, Any>())
                return pick(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), result) { uri ->
                    preview = PlaylistBackup.read(activity, uri, lib)
                    preview?.let {
                        mapOf(
                            "name" to it.name, "found" to it.found.size, "missing" to it.missing.size,
                            "names" to it.missing.take(40).map { m -> if (m.artist.isEmpty()) m.title else "${m.artist} · ${m.title}" },
                        )
                    } ?: emptyMap<String, Any>()
                }
            }
            "restore" -> {
                preview?.let { UserStore.importPlaylist(it.name, it.found, it.missing) }
                preview = null
            }
            else -> return result.notImplemented()
        }
        result.success(state())
    }

    /** Responde null se a pessoa desistiu; senão, o que [use] fez com o arquivo, fora da tela. */
    private fun pick(intent: Intent, result: MethodChannel.Result, use: suspend (android.net.Uri) -> Any?) {
        picking?.first?.success(null)
        picking = result to use
        @Suppress("DEPRECATION")
        runCatching { activity.startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), CODE) }.onFailure {
            picking = null
            result.error("lume", "Este aparelho não tem um seletor de arquivos", null)
        }
    }

    fun onPicked(code: Int, data: Intent?): Boolean {
        if (code != CODE) return false
        val (result, use) = picking ?: return true
        picking = null
        val uri = data?.data
        if (uri == null) {
            result.success(null)
        } else {
            scope.launch {
                val value = withContext(Dispatchers.IO) { runCatching { use(uri) } }
                value.fold({ result.success(it) }, { result.error("lume", it.message, null) })
            }
        }
        return true
    }

    private companion object {
        const val CODE = 83
    }
}
