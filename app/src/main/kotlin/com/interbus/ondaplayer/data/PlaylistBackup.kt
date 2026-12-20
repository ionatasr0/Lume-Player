package com.interbus.ondaplayer.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

/**
 * Backup das playlists em arquivos .m3u8 numa pasta que a pessoa escolhe uma vez (por exemplo
 * Música/Lume/Playlists). Depois disso, toda mudança numa playlist regrava o arquivo dela sozinha.
 * Para voltar no celular novo: "Carregar playlist" lê um .m3u8 e acha as músicas pelo caminho,
 * ou pelo título, artista e duração. O que não achar fica marcado como ausente.
 */
object PlaylistBackup {
    private const val PREFS = "lume_playlist_backup"
    private const val MAX_BYTES = 4 * 1024 * 1024

    private lateinit var app: Context
    private var last: List<Playlist>? = null

    class Preview(val name: String, val found: List<Long>, val missing: List<MissingTrack>) {
        val total: Int get() = found.size + missing.size
    }

    fun attach(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun folderUri(): Uri? =
        if (!::app.isInitialized) null else prefs().getString("tree", null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    /** "Music/Lume/Playlists", para mostrar nos Ajustes. */
    fun folderLabel(): String? {
        val uri = folderUri() ?: return null
        return runCatching { DocumentsContract.getTreeDocumentId(uri).substringAfter(':') }.getOrNull()?.ifEmpty { "Armazenamento" }
    }

    /** Guarda a pasta escolhida (com permissão que sobrevive a reiniciar) e já grava as playlists nela. */
    fun setFolder(context: Context, uri: Uri): Boolean {
        attach(context)
        val ok = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess
        if (!ok) return false
        prefs().edit().putString("tree", uri.toString()).apply()
        last = null
        return true
    }

    fun clearFolder() {
        if (::app.isInitialized) prefs().edit().remove("tree").apply()
        last = null
    }

    /** Grava agora todas as playlists. Devolve quantos arquivos foram gravados, ou -1 sem pasta escolhida. */
    fun exportNow(): Int {
        if (!::app.isInitialized) return -1
        val lib = (LibraryRepository.state.value as? LibraryState.Ready)?.library ?: return -1
        val list = UserStore.data.value.playlists
        val n = write(list, lib)
        if (n >= 0) last = list
        return n
    }

    /** Chamado pelo [UserStore] depois de gravar: só regrava quando as playlists mudaram. */
    fun onPersisted(playlists: List<Playlist>) {
        if (!::app.isInitialized || folderUri() == null || playlists == last) return
        val lib = (LibraryRepository.state.value as? LibraryState.Ready)?.library ?: return
        val n = runCatching { write(playlists, lib) }.getOrDefault(-1)
        if (n >= 0) last = playlists
    }

    private fun write(playlists: List<Playlist>, lib: Library): Int {
        val tree = folderUri() ?: return -1
        val resolver = app.contentResolver
        val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val existing = HashMap<String, Uri>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                existing[c.getString(1).lowercase()] = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        val used = HashSet<String>()
        var count = 0
        for (p in playlists) {
            val base = p.name.replace(Regex("[\\\\/:*?\"<>|]"), "-").trim().ifEmpty { "Playlist" }
            var file = "$base.m3u8"
            var k = 2
            while (!used.add(file.lowercase())) {
                file = "$base ($k).m3u8"
                k++
            }
            // "octet-stream": com um tipo de áudio o Android poderia acrescentar outra extensão ao nome.
            val doc = existing[file.lowercase()] ?: DocumentsContract.createDocument(resolver, rootDoc, "application/octet-stream", file) ?: continue
            resolver.openOutputStream(doc, "wt")?.use { it.write(PlaylistFiles.toM3u8(p, lib).toByteArray(Charsets.UTF_8)) }
            count++
        }
        return count
    }

    /** Lê um .m3u8 e diz quantas faixas esta biblioteca tem e quantas faltam. Nulo se não for uma playlist. */
    fun read(context: Context, uri: Uri, lib: Library): Preview? {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { s ->
                val bytes = s.readBytes()
                if (bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
            }
        }.getOrNull() ?: return null
        val parsed = PlaylistFiles.parse(text)
        if (parsed.entries.isEmpty()) return null
        val display = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()?.substringBeforeLast('.')
        val name = parsed.name ?: display?.ifBlank { null } ?: "Playlist restaurada"
        val matcher = PlaylistFiles.Matcher(lib)
        val found = ArrayList<Long>()
        val missing = ArrayList<MissingTrack>()
        for (e in parsed.entries) {
            val t = matcher.find(e)
            if (t != null) {
                if (t.id !in found) found.add(t.id)
            } else {
                missing.add(MissingTrack(e.path, e.title.ifEmpty { e.path.substringAfterLast('/').substringBeforeLast('.') }, e.artist, e.durationMs))
            }
        }
        return Preview(name, found, missing)
    }
}
