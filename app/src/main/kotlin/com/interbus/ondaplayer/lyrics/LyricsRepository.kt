package com.interbus.ondaplayer.lyrics

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import com.interbus.ondaplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * Encontra a letra de uma música, nesta ordem:
 * 1. arquivo .lrc escolhido à mão para ela;
 * 2. .lrc com o mesmo nome ao lado da música (acesso direto ou por pasta autorizada);
 * 3. letra embutida no arquivo (FLAC, MP3, M4A).
 * Nada sai do aparelho.
 */
object LyricsRepository {
    private const val MAX_LRC = 512 * 1024
    private lateinit var prefs: SharedPreferences
    private val cache = object : android.util.LruCache<Long, Lyrics>(64) {}
    private val missing = HashSet<Long>()

    fun init(context: Context) {
        if (!::prefs.isInitialized) prefs = context.applicationContext.getSharedPreferences("onda_lyrics", Context.MODE_PRIVATE)
    }

    fun peek(trackId: Long): Lyrics? = cache.get(trackId)

    suspend fun load(context: Context, track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        init(context)
        if (!force) {
            cache.get(track.id)?.let { return@withContext it }
            synchronized(missing) { if (track.id in missing) return@withContext null }
        }
        val found = runCatching { find(context, track) }.getOrNull()?.takeIf { !it.isEmpty }
        if (found != null) cache.put(track.id, found) else synchronized(missing) { missing += track.id }
        found
    }

    fun forget(trackId: Long) {
        cache.remove(trackId)
        synchronized(missing) { missing.remove(trackId) }
    }

    /** Depois de autorizar uma pasta, tenta de novo as que não tinham letra. */
    fun forgetMissing() = synchronized(missing) { missing.clear() }

    fun setManual(context: Context, trackId: Long, uri: Uri) {
        init(context)
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit().putString("manual_$trackId", uri.toString()).apply()
        forget(trackId)
    }

    fun clearManual(context: Context, trackId: Long) {
        init(context)
        prefs.edit().remove("manual_$trackId").apply()
        forget(trackId)
    }

    fun hasManual(trackId: Long): Boolean = ::prefs.isInitialized && prefs.contains("manual_$trackId")

    fun grantFolder(context: Context, tree: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        forgetMissing()
    }

    fun grantedFolders(context: Context): List<Uri> =
        context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && runCatching { DocumentsContract.getTreeDocumentId(it.uri) }.isSuccess }
            .map { it.uri }

    private fun find(context: Context, track: Track): Lyrics? {
        prefs.getString("manual_${track.id}", null)?.let { s ->
            readText(context, Uri.parse(s))?.let { return LrcParser.parse(it, "Arquivo escolhido") }
        }
        sidecar(context, track)?.let { return LrcParser.parse(it, "Arquivo .lrc da pasta") }
        val embedded = context.contentResolver.openInputStream(track.uri)?.use { EmbeddedLyrics.read(it) }
        if (!embedded.isNullOrBlank()) return LrcParser.parse(embedded, "Letra no arquivo")
        return null
    }

    private fun sidecar(context: Context, track: Track): String? {
        val path = track.dataPath
        if (path.isEmpty() || !path.contains('.')) return null
        val base = path.substringBeforeLast('.')
        val names = listOf("$base.lrc", "$base.LRC", "$base.Lrc")
        // Acesso direto (Android 9 ou anterior, ou quando o sistema permite).
        for (n in names) {
            val f = File(n)
            if (runCatching { f.isFile && f.canRead() && f.length() <= MAX_LRC }.getOrDefault(false)) {
                runCatching { LrcParser.decode(f.readBytes()) }.getOrNull()?.let { return it }
            }
        }
        // Pastas autorizadas pelo seletor do Android.
        val (volume, relative) = splitPath(path) ?: return null
        val relBase = relative.substringBeforeLast('.')
        for (tree in grantedFolders(context)) {
            val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: continue
            val treeVolume = treeId.substringBefore(':')
            val treePath = treeId.substringAfter(':', "").trim('/')
            if (!treeVolume.equals(volume, ignoreCase = true)) continue
            if (treePath.isNotEmpty() && !relBase.startsWith("$treePath/")) continue
            for (ext in listOf(".lrc", ".LRC", ".Lrc")) {
                val doc = DocumentsContract.buildDocumentUriUsingTree(tree, "$treeVolume:$relBase$ext")
                readText(context, doc)?.let { return it }
            }
        }
        return null
    }

    /** "/storage/emulated/0/Music/a.flac" → ("primary", "Music/a.flac"); cartão SD → ("ABCD-1234", …). */
    private fun splitPath(path: String): Pair<String, String>? {
        val primary = "/storage/emulated/0/"
        if (path.startsWith(primary)) return "primary" to path.removePrefix(primary)
        if (path.startsWith("/storage/")) {
            val rest = path.removePrefix("/storage/")
            val vol = rest.substringBefore('/')
            return vol to rest.substringAfter('/', "")
        }
        return null
    }

    private fun readText(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { limited(it) }?.let { LrcParser.decode(it) }
    }.getOrNull()

    private fun limited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_LRC) error("Letra grande demais")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
