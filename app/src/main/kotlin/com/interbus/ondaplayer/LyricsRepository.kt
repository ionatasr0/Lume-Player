package com.interbus.ondaplayer

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

internal object LocalLyricsText {
    @JvmStatic fun decode(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> LyricsMetadata.utf8OrLatin1(bytes)
    }
}

/** Reads verified native/session sources only; never imports, copies audio or talks to the player. */
internal class LyricsRepository(private val context: Context) : AutoCloseable {
    fun interface Listener { fun result(value: JSONObject) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val signals = ConcurrentHashMap.newKeySet<CancellationSignal>()
    private data class Cached(val value: JSONObject, val stamp: Long, val bytes: Int)
    private val cache = linkedMapOf<String, Cached>()
    private var bytes = 0

    fun read(id: String, force: Boolean, listener: Listener): Job = scope.launch {
            try { listener.result(mutex.withLock { readNow(id, force) }) }
            catch (_: CancellationException) { /* Activity closed; no late reply. */ }
            catch (_: Exception) { listener.result(JSONObject().put("sidecar", "").put("warnings", JSONArray().put("Não foi possível ler as letras locais. A reprodução continua normalmente."))) }
    }
    private fun cached(key: String, force: Boolean): JSONObject? {
        val c = cache[key] ?: return null
        return if (!force && SystemClock.elapsedRealtime() - c.stamp < 5000) JSONObject(c.value.toString()) else null
    }
    private fun remember(key: String, value: JSONObject) {
        cache.remove(key)?.let { bytes -= it.bytes }
        val size = value.toString().toByteArray(Charsets.UTF_8).size
        if (size > 1024 * 1024) return
        cache[key] = Cached(JSONObject(value.toString()), SystemClock.elapsedRealtime(), size); bytes += size
        while (cache.size > 32 || bytes > 2 * 1024 * 1024) { val first = cache.keys.first(); bytes -= cache.remove(first)!!.bytes }
    }
    private fun query(uri: Uri, columns: Array<String>): Cursor? {
        val signal = CancellationSignal(); signals.add(signal)
        return try { context.contentResolver.query(uri, columns, null, null, null, signal) }
        finally { signals.remove(signal) }
    }
    private fun Cursor.text(column: String): String { val i = getColumnIndex(column); return if (i < 0 || isNull(i)) "" else getString(i) }
    private fun Cursor.number(column: String): Long { val i = getColumnIndex(column); return if (i < 0 || isNull(i)) 0 else getLong(i) }
    private data class Source(val uri: Uri, val source: JSONObject?, val name: String, val size: Long, val modified: Long, val relative: String, val volume: String, val title: String = "", val artist: String = "")

    private fun source(id: String): Source? {
        val external = ExternalOpen.entry(id)
        val record = ExternalOpen.record(id) ?: NativeMusicFiles.record(context, id)
        val descriptor = record?.optJSONObject("nativeSource")
        val uri = external?.uri ?: NativeMusicFiles.uri(context, id) ?: run {
            val fallback = OndaVault.file(context, id) ?: MainActivity.musicFile(context, id).takeIf { it.isFile && (!NativeMusicFiles.referenced(context, id) || NativeMusicFiles.legacyFallback(context, id)) }
            fallback?.let { Uri.fromFile(it) }
        } ?: return null
        if (uri.scheme == "content" && descriptor?.optString("provider") == "document-tree") {
            val tree = Uri.parse(descriptor.optString("treeUri"))
            if (!NativeMusicFiles.hasTreePermission(context, tree) || !NativeMusicFiles.belongsToTree(context, tree, uri)) throw SecurityException()
        }
        var name = record?.optString("fileName").orEmpty().ifEmpty { external?.name.orEmpty() }
        var size = record?.optLong("fileSize", -1) ?: external?.size ?: -1
        var modified = record?.optLong("lastModified", 0) ?: 0
        var relative = descriptor?.optString("relativePath").orEmpty(); var volume = descriptor?.optString("volume").orEmpty()
        if (uri.scheme == "file") { val file = File(uri.path ?: return null); name = file.name; size = file.length(); modified = file.lastModified() }
        else {
            val media = uri.authority == MediaStore.AUTHORITY
            val columns = if (media) mutableListOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED).apply {
                if (Build.VERSION.SDK_INT >= 29) { add(MediaStore.MediaColumns.RELATIVE_PATH); add(MediaStore.MediaColumns.VOLUME_NAME) }
            }.toTypedArray() else arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val cursor = try { query(uri, columns) } catch (_: IllegalArgumentException) { query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)) }
            (cursor ?: throw java.io.FileNotFoundException()).use { c ->
                if (!c.moveToFirst()) throw java.io.FileNotFoundException()
                c.text(OpenableColumns.DISPLAY_NAME).takeIf { it.isNotEmpty() }?.let { name = it }
                size = c.number(OpenableColumns.SIZE)
                modified = c.number(if (media) MediaStore.MediaColumns.DATE_MODIFIED else DocumentsContract.Document.COLUMN_LAST_MODIFIED) * if (media) 1000 else 1
                if (media && Build.VERSION.SDK_INT >= 29) { relative = c.text(MediaStore.MediaColumns.RELATIVE_PATH); volume = c.text(MediaStore.MediaColumns.VOLUME_NAME).ifEmpty { volume } }
            }
        }
        // Música aberta pelo seletor na raiz "Áudio" (media documents, "audio:123"): a pasta vem do MediaStore.
        if (relative.isEmpty() && Build.VERSION.SDK_INT >= 29 && uri.authority == MEDIA_DOCUMENTS) runCatching {
            val docId = DocumentsContract.getDocumentId(uri)
            if (docId.startsWith("audio:")) query(android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, docId.substringAfter(':').toLong()),
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME))?.use { c ->
                if (c.moveToFirst()) { relative = c.text(MediaStore.MediaColumns.RELATIVE_PATH); volume = c.text(MediaStore.MediaColumns.VOLUME_NAME).ifEmpty { volume } }
            }
        }
        return Source(uri, descriptor, name, size, modified, relative, volume, record?.optString("title").orEmpty(), record?.optString("artist").orEmpty())
    }
    private suspend fun readNow(id: String, force: Boolean): JSONObject {
        currentCoroutineContext().ensureActive()
        val s = source(id) ?: throw java.io.FileNotFoundException()
        val warnings = JSONArray(); val out = JSONObject(); val key = "embedded|${s.uri}|${s.size}|${s.modified}"
        val embedded = cached(key, force) ?: try {
            open(s.uri).use { raw ->
                val job = currentCoroutineContext()[Job]
                val checked = object : FilterInputStream(raw) {
                    override fun read(): Int { job?.ensureActive(); return super.read() }
                    override fun read(b: ByteArray, off: Int, len: Int): Int { job?.ensureActive(); return `in`.read(b, off, len) }
                    override fun skip(n: Long): Long { job?.ensureActive(); return super.skip(n) }
                }
                val result = LyricsMetadata.read(checked)
                JSONObject().put("synced", result.synced).put("plain", result.plain).also { remember(key, it) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { warnings.put("Não foi possível ler as letras embutidas deste arquivo."); JSONObject() }
        out.put("synced", embedded.optString("synced")).put("plain", embedded.optString("plain"))
        val folder = folderSource(s)
        // Android 10+: a permissão de áudio (MediaStore) nunca mostra arquivos .lrc, que não são mídia.
        // Só uma pasta autorizada pelo seletor do Android (árvore SAF) ou, no Android 9 ou anterior, o caminho direto.
        val legacy = if (folder == null) runCatching { legacySibling(s) }.getOrNull() else null
        out.put("canReadSibling", folder != null || legacy != null).put("sidecar", legacy.orEmpty())
        if (folder == null && legacy == null) out.put("message", "Para achar o .lrc ao lado da música, autorize a pasta dela.").put("folderHint", s.relative.trimEnd('/')).put("folderVolume", s.volume)
        if (folder != null) try { out.put("sidecar", sibling(folder.first, folder.second, s, force)) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { warnings.put("Não foi possível ler o .lrc da pasta. Confira o acesso ou selecione a letra.") }
        return out.put("warnings", warnings)
    }
    /** Android 9 ou anterior (ou acesso total ao armazenamento): lê o .lrc direto ao lado do arquivo. */
    private fun legacySibling(s: Source): String? {
        if (s.relative.isEmpty() || s.name.lastIndexOf('.') < 1 || !NativeExplorer.safePath(s.relative)) return null
        if (s.volume.isNotEmpty() && s.volume != "external_primary" && s.volume != "external") return null
        val dir = File(android.os.Environment.getExternalStorageDirectory(), s.relative)
        if (!dir.isDirectory || !dir.canRead()) return null
        val all = dir.listFiles { f -> f.isFile && f.name.lowercase(Locale.ROOT).endsWith(".lrc") }?.toList() ?: return null
        val chosen = LyricsSidecarMatch.pick(all.map { it.name }, s.name, s.title, s.artist) ?: return ""
        val file = all.first { it.name == chosen }
        if (file.length() > LyricsMetadata.MAX_TEXT) return ""
        return file.inputStream().use { LyricsMetadata.clean(LocalLyricsText.decode(LyricsMetadata.limitedText(it))) }
    }
    private fun open(uri: Uri): InputStream = if (uri.scheme == "file") File(uri.path!!).inputStream()
        else context.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException()

    /** A MediaStore audio grant alone never grants access to neighboring text files. */
    private fun folderSource(s: Source): Pair<Uri, Uri>? {
        // A árvore da própria música primeiro; depois qualquer pasta que a pessoa autorizou (inclusive só para letras).
        val declared = s.source?.optString("treeUri").orEmpty()
        val granted = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }.filter { NativeMusicFiles.validTree(it) }
        val trees = (listOfNotNull(declared.takeIf { it.isNotEmpty() }?.let(Uri::parse)) + granted).distinct()
        for (tree in trees) {
            if (!NativeMusicFiles.validTree(tree) || !NativeMusicFiles.hasTreePermission(context, tree)) continue
            val doc = try {
                if (s.uri.authority == tree.authority) DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getDocumentId(s.uri))
                else if ((s.uri.authority == MediaStore.AUTHORITY || s.uri.authority == MEDIA_DOCUMENTS) && tree.authority == "com.android.externalstorage.documents" && NativeExplorer.safePath(s.relative) && s.relative.endsWith("/") && !s.name.contains('/')) {
                    val treeVolume = DocumentsContract.getTreeDocumentId(tree).substringBefore(':')
                    // O MediaStore chama o armazenamento interno de "external_primary" ou só "external"; a árvore, de "primary".
                    val mediaVolume = if (s.volume == "external_primary" || s.volume == "external" || s.volume.isEmpty()) "primary" else s.volume
                    if (!treeVolume.equals(mediaVolume, true)) continue
                    DocumentsContract.buildDocumentUriUsingTree(tree, "$treeVolume:${s.relative}${s.name}")
                } else continue
            } catch (_: Exception) { continue }
            if (NativeMusicFiles.belongsToTree(context, tree, doc)) return tree to doc
        }
        return null
    }
    private suspend fun sibling(tree: Uri, music: Uri, s: Source, force: Boolean): String {
        val name = s.name
        if (name.lastIndexOf('.') < 1) return ""
        val parent = parent(tree, music) ?: return ""
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parent)
        if (!NativeMusicFiles.belongsToTree(context, tree, parentUri)) throw SecurityException()
        val directoryKey = "directory|$tree|$parent"
        val files = cached(directoryKey, force)?.optJSONArray("files") ?: run {
            val result = JSONArray(); var visited = 0
            children(tree, parent)?.use { c -> while (c.moveToNext()) {
                currentCoroutineContext().ensureActive(); if (++visited > 20000) throw java.io.IOException("Pasta muito grande")
                val n = c.text(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (n.lowercase(Locale.ROOT).endsWith(".lrc") && c.text(DocumentsContract.Document.COLUMN_MIME_TYPE) != DocumentsContract.Document.MIME_TYPE_DIR) {
                    val docId = c.text(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val candidate = DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                    if (!NativeMusicFiles.belongsToTree(context, tree, candidate)) continue
                    // Arquivo na raiz do volume ("primary:letra.lrc") também tem a pasta da música como pai.
                    val owner = if (docId.contains('/')) docId.substringBeforeLast('/') else docId.substringBefore(':') + ":"
                    if (tree.authority == "com.android.externalstorage.documents" && owner != parent) continue
                    if (result.length() >= 512) throw java.io.IOException("Muitos arquivos de letras")
                    result.put(JSONObject().put("name", n).put("id", c.text(DocumentsContract.Document.COLUMN_DOCUMENT_ID)).put("size", c.number(DocumentsContract.Document.COLUMN_SIZE)).put("modified", c.number(DocumentsContract.Document.COLUMN_LAST_MODIFIED)))
                }
            } } ?: throw java.io.FileNotFoundException()
            remember(directoryKey, JSONObject().put("files", result)); result
        }
        val listed = (0 until files.length()).map { files.getJSONObject(it) }
        // Nome do áudio, depois nome parecido, depois título/artista; empate = não escolhe (nunca adivinha).
        val chosen = LyricsSidecarMatch.pick(listed.map { it.optString("name") }, name, s.title, s.artist) ?: return ""
        val file = listed.first { it.optString("name") == chosen }
        if (file.optLong("size") > LyricsMetadata.MAX_TEXT) throw java.io.IOException("Letra grande")
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, file.getString("id"))
        if (!NativeMusicFiles.belongsToTree(context, tree, uri)) throw SecurityException()
        val key = "lrc|$uri|${file.optLong("size")}|${file.optLong("modified")}"
        cached(key, force)?.let { return it.optString("text") }
        currentCoroutineContext().ensureActive()
        val text = open(uri).use { LyricsMetadata.clean(LocalLyricsText.decode(LyricsMetadata.limitedText(it))) }
        remember(key, JSONObject().put("text", text)); return text
    }
    private fun children(tree: Uri, parent: String): Cursor? = query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent), arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED))
    private suspend fun parent(tree: Uri, music: Uri): String? {
        val id = DocumentsContract.getDocumentId(music)
        if (tree.authority == "com.android.externalstorage.documents") return if (id.contains('/')) id.substringBeforeLast('/') else id.substringBefore(':') + ":"
        try { val path = DocumentsContract.findDocumentPath(context.contentResolver, music)?.path; if (path != null && path.size > 1) return path[path.size - 2] } catch (_: Exception) { }
        val queue = java.util.ArrayDeque<String>(); val seen = hashSetOf<String>(); queue.add(DocumentsContract.getTreeDocumentId(tree)); var entries = 0
        while (queue.isNotEmpty() && seen.size < 256 && entries < 20000) {
            currentCoroutineContext().ensureActive(); val p = queue.remove(); if (!seen.add(p)) continue
            children(tree, p)?.use { c -> while (c.moveToNext() && entries++ < 20000) {
                currentCoroutineContext().ensureActive(); val child = c.text(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                if (child == id) return p
                if (c.text(DocumentsContract.Document.COLUMN_MIME_TYPE) == DocumentsContract.Document.MIME_TYPE_DIR && queue.size < 256) queue.add(child)
            } }
        }
        return null
    }
    override fun close() { scope.cancel(); signals.forEach { it.cancel() } }
    private companion object { const val MEDIA_DOCUMENTS = "com.android.providers.media.documents" }
}

