package com.interbus.ondaplayer

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.FileNotFoundException
import java.security.MessageDigest

/** Canonical folder locations, never file IDs, recursive lists or arbitrary incoming URI extras. */
internal object ExplorerFolderAccess {
    fun canonical(input: JSONObject): JSONObject = when (input.optString("kind")) {
        "tree" -> {
            val tree = Uri.parse(input.getString("treeUri")); val doc = input.getString("documentId")
            require(NativeMusicFiles.validTree(tree) && doc.isNotEmpty() && !doc.contains('\u0000'))
            JSONObject().put("kind", "tree").put("treeUri", tree.toString()).put("documentId", doc)
        }
        "media" -> {
            val volume = input.getString("volume"); val path = input.getString("path")
            require(volume.matches(Regex("[A-Za-z0-9_-]{1,80}")) && NativeExplorer.safePath(path) && (path.isEmpty() || path.endsWith('/')))
            require(!input.has("id") && !input.optBoolean("all"))
            JSONObject().put("kind", "media").put("volume", volume).put("path", path).apply {
                if (input.has("legacyRoot")) put("legacyRoot", input.getString("legacyRoot"))
            }
        }
        else -> throw IllegalArgumentException("Escolha uma pasta do aparelho.")
    }
    fun validate(context: Context, input: JSONObject): JSONObject {
        val loc = canonical(input); val resolver = context.contentResolver
        if (loc.getString("kind") == "tree") {
            val tree = Uri.parse(loc.getString("treeUri")); val uri = DocumentsContract.buildDocumentUriUsingTree(tree, loc.getString("documentId"))
            if (!NativeMusicFiles.hasTreePermission(context, tree) || !NativeMusicFiles.belongsToTree(context, tree, uri)) throw SecurityException()
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use {
                if (!it.moveToFirst() || it.getString(0) != DocumentsContract.Document.MIME_TYPE_DIR) throw FileNotFoundException()
            } ?: throw FileNotFoundException()
        } else {
            if (!NativeMusicFiles.permitted(context)) throw SecurityException()
            val volume = loc.getString("volume"); if (!MusicStorage.volumes(context).contains(volume)) throw FileNotFoundException()
            val path = loc.getString("path")
            if (Build.VERSION.SDK_INT >= 29) {
                val escaped = path.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
                var where = "${MediaStore.MediaColumns.IS_PENDING}=0 AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? ESCAPE '\\'"
                if (Build.VERSION.SDK_INT >= 30) where += " AND ${MediaStore.MediaColumns.IS_TRASHED}=0"
                resolver.query(MediaStore.Audio.Media.getContentUri(volume), arrayOf(MediaStore.MediaColumns._ID), where, arrayOf(escaped), null)?.use {
                    if (!it.moveToFirst()) throw FileNotFoundException()
                } ?: throw FileNotFoundException()
            } else {
                val root = loc.optString("legacyRoot", MusicStorage.roots(context).first())
                if (!MusicStorage.roots(context).contains(root)) throw SecurityException()
                val folder = java.io.File(root, path)
                if (!folder.isDirectory) throw FileNotFoundException()
            }
        }
        return loc
    }
}

internal object FolderShortcutStore {
    const val ACTION = "com.interbus.ondaplayer.OPEN_EXPLORER_FOLDER"
    const val EXTRA = "onda_folder_id"
    const val PINNED = "com.interbus.ondaplayer.EXPLORER_FOLDER_PINNED"
    private fun prefs(context: Context) = context.getSharedPreferences("onda_folder_shortcuts", Context.MODE_PRIVATE)
    fun validId(id: String) = id.matches(Regex("onda-folder-[a-f0-9]{32}"))
    fun id(location: JSONObject): String = "onda-folder-" + MessageDigest.getInstance("SHA-256").digest(ExplorerRepository.key(ExplorerFolderAccess.canonical(location)).toByteArray(Charsets.UTF_8)).take(16).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun get(context: Context, id: String): JSONObject? {
        if (!validId(id)) return null
        return try { JSONObject(prefs(context).getString(id, null) ?: return null) } catch (_: Exception) { null }
    }
    fun save(context: Context, id: String, item: JSONObject) {
        require(validId(id)); val p = prefs(context)
        if (!p.contains(id) && p.all.size >= 200) throw IllegalStateException("Limite de atalhos alcançado.")
        val name = item.optString("name", "Pasta").trim().take(100).ifEmpty { "Pasta" }
        val record = JSONObject().put("name", name).put("location", ExplorerFolderAccess.canonical(item.getJSONObject("location"))).put("shortcutId", id)
        if (!p.edit().putString(id, record.toString()).commit()) throw java.io.IOException()
    }
    fun intent(context: Context, id: String): Intent = Intent(context, MainActivity::class.java).setAction(ACTION).putExtra(EXTRA, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    fun confirmed(context: Context, id: String) { if (get(context, id) != null) context.getSharedPreferences("onda_folder_shortcut_confirmations", Context.MODE_PRIVATE).edit().putBoolean(id, true).apply() }
}

/** Activity-owned coroutine scope; queries/persistence on IO, launcher requests on Main. */
internal class FolderShortcuts(private val activity: Activity, private val listener: Listener) : AutoCloseable {
    interface Listener { fun event(value: JSONObject); fun navigationReady() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var opening: Job? = null
    private var pending: String? = null
    @Synchronized fun consume(): String { val value = pending; pending = null; return value ?: "" }
    @Synchronized private fun pending(value: JSONObject) { pending = value.toString() }
    private fun emit(request: String, type: String, message: String) = listener.event(JSONObject().put("requestId", request).put("type", type).put("message", message))
    private fun shortcut(id: String, item: JSONObject): ShortcutInfo = ShortcutInfo.Builder(activity, id)
        .setShortLabel(item.optString("name", "Pasta").take(100).ifEmpty { "Pasta" })
        .setIcon(Icon.createWithResource(activity, R.mipmap.ic_launcher))
        .setIntent(FolderShortcutStore.intent(activity, id)).build()

    fun pin(request: String, json: String) { scope.launch {
        try {
            val manager = activity.getSystemService(ShortcutManager::class.java)
            if (manager == null || !manager.isRequestPinShortcutSupported) { emit(request, "error", "A tela inicial deste aparelho não permite solicitar atalhos."); return@launch }
            val pair = withContext(Dispatchers.IO) {
                val item = JSONObject(json); val loc = ExplorerFolderAccess.validate(activity, item.getJSONObject("location")); item.put("location", loc)
                val id = FolderShortcutStore.id(loc); FolderShortcutStore.save(activity, id, item); id to FolderShortcutStore.get(activity, id)!!
            }
            if (manager.pinnedShortcuts.any { it.id == pair.first }) {
                manager.updateShortcuts(listOf(shortcut(pair.first, pair.second)))
                emit(request, "done", "Esta pasta já tem um atalho na tela inicial."); return@launch
            }
            val callback = PendingIntent.getBroadcast(activity, pair.first.hashCode(), Intent(activity, FolderShortcutPinnedReceiver::class.java)
                .setAction(FolderShortcutStore.PINNED).setData(Uri.parse("onda-shortcut-confirmed://" + pair.first)).putExtra(FolderShortcutStore.EXTRA, pair.first), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val accepted = manager.requestPinShortcut(shortcut(pair.first, pair.second), callback.intentSender)
            emit(request, if (accepted) "done" else "error", if (accepted) "Solicitação enviada. Confirme o atalho na tela inicial do Android." else "O Android não aceitou a solicitação de atalho.")
        } catch (_: CancellationException) { }
        catch (_: SecurityException) { emit(request, "error", "Autorize esta pasta antes de criar o atalho.") }
        catch (_: Exception) { emit(request, "error", "Pasta indisponível ou sem áudios acessíveis. Atualize ou autorize a pasta novamente.") }
    } }
    fun open(intent: Intent?) {
        if (intent?.action != FolderShortcutStore.ACTION) return
        val id = intent.getStringExtra(FolderShortcutStore.EXTRA).orEmpty()
        opening?.cancel(); opening = scope.launch {
            val result = withContext(Dispatchers.IO) {
                val item = FolderShortcutStore.get(activity, id)
                if (item == null) JSONObject().put("error", "Este atalho não está mais registrado no Onda. Crie-o novamente pelo menu da pasta.")
                else {
                    val data = JSONObject().put("folder", item)
                    try { ExplorerFolderAccess.validate(activity, item.getJSONObject("location")); data }
                    catch (_: SecurityException) { data.put("error", "O acesso a esta pasta foi revogado. Autorize a pasta novamente.") }
                    catch (_: Exception) { data.put("error", "Pasta removida, cartão indisponível ou sem áudios acessíveis. Reconecte a pasta.") }
                }
            }
            ensureActive(); pending(result); listener.navigationReady()
        }
    }
    fun reconnect(request: String, id: String, json: String) { scope.launch {
        try {
            val item = withContext(Dispatchers.IO) {
                if (FolderShortcutStore.get(activity, id) == null) throw FileNotFoundException()
                val next = JSONObject(json); next.put("location", ExplorerFolderAccess.validate(activity, next.getJSONObject("location")))
                FolderShortcutStore.save(activity, id, next); FolderShortcutStore.get(activity, id)!!
            }
            activity.getSystemService(ShortcutManager::class.java)?.updateShortcuts(listOf(shortcut(id, item)))
            emit(request, "done", "Atalho reconectado à pasta escolhida.")
        } catch (_: CancellationException) { }
        catch (_: Exception) { emit(request, "error", "Não foi possível reconectar este atalho. Crie outro pelo menu da pasta.") }
    } }
    override fun close() { scope.cancel() }
}

/** Only our explicit immutable PendingIntent can confirm this private receiver. */
class FolderShortcutPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == FolderShortcutStore.PINNED) FolderShortcutStore.confirmed(context, intent.getStringExtra(FolderShortcutStore.EXTRA).orEmpty())
    }
}
