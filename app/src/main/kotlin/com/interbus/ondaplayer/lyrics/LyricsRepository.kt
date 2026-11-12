package com.interbus.ondaplayer.lyrics

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import com.interbus.ondaplayer.data.LyricsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.online.OnlineTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Encontra a letra de uma música, nesta ordem (Ajustes › Letras › Onde buscar):
 * 1. arquivo escolhido à mão para ela (sempre vale);
 * 2. .ttml ou .lrc com o mesmo nome ao lado da música (acesso direto ou por pasta autorizada);
 * 3. letra embutida no arquivo (FLAC, MP3, M4A);
 * 4. online: primeiro a cópia já salva no aparelho, depois o LRCLIB.
 *
 * Músicas do streaming (Onda Max) vão direto para o passo 4, por título, artista e duração.
 * A cópia salva é a mesma: a música do aparelho e a do streaming dividem a letra.
 *
 * Para poupar rede e bateria: "não encontrada" online fica marcada por 7 dias, e letra só em
 * texto espera 7 dias antes de procurar de novo uma versão sincronizada.
 */
object LyricsRepository {
    private const val MAX_LRC = 512 * 1024
    private const val RETRY_AFTER_MS = 7L * 24 * 60 * 60 * 1000
    const val SOURCE_ONLINE = "LRCLIB (online)"

    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File
    /** Chave = música + fontes ligadas, para trocar um ajuste já buscar de novo. */
    private val cache = object : android.util.LruCache<String, Lyrics>(64) {}
    private val missing = HashSet<String>()
    private val onlineCache = object : android.util.LruCache<String, Lyrics>(64) {}
    private val onlineMissing = HashSet<String>()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences("onda_lyrics", Context.MODE_PRIVATE)
        dir = File(app.filesDir, "lyrics")
    }

    private fun key(trackId: Long): String {
        val cfg = OndaSettings.lyrics.value
        val online = cfg.useOnline && OndaSettings.network.value
        return "$trackId|${cfg.sourcesKey}|$online"
    }

    fun peek(trackId: Long): Lyrics? = cache.get(key(trackId))

    fun peekOnline(videoId: String): Lyrics? = onlineCache.get(videoId)

    /** Letra de uma música do streaming: LRCLIB, com a cópia salva no aparelho antes. */
    suspend fun loadOnline(context: Context, track: OnlineTrack, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        init(context)
        if (!force) {
            onlineCache.get(track.videoId)?.let { return@withContext it }
            synchronized(onlineMissing) { if (track.videoId in onlineMissing) return@withContext null }
        }
        var retryable = false
        val found = runCatching {
            online(track.title, track.artist, track.album, track.durationMs, OndaSettings.lyrics.value) { retryable = true }
        }.getOrNull()?.takeIf { !it.isEmpty }
        when {
            found != null -> onlineCache.put(track.videoId, found)
            !retryable -> synchronized(onlineMissing) { onlineMissing += track.videoId }
        }
        found
    }

    suspend fun load(context: Context, track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        init(context)
        val k = key(track.id)
        if (!force) {
            cache.get(k)?.let { return@withContext it }
            synchronized(missing) { if (k in missing) return@withContext null }
        }
        var retryable = false
        val found = runCatching { find(context, track) { retryable = true } }.getOrNull()?.takeIf { !it.isEmpty }
        when {
            found != null -> cache.put(k, found)
            // Sem internet agora: não marca como "sem letra", tenta de novo na próxima vez.
            !retryable -> synchronized(missing) { missing += k }
        }
        found
    }

    fun forget(trackId: Long) {
        val prefix = "$trackId|"
        cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }
        synchronized(missing) { missing.removeAll { it.startsWith(prefix) } }
    }

    /** Depois de autorizar uma pasta, tenta de novo as que não tinham letra. */
    fun forgetMissing() = synchronized(missing) { missing.clear() }

    /** Ajustes › Letras › Apagar letras salvas. */
    suspend fun clearSaved(context: Context) = withContext(Dispatchers.IO) {
        init(context)
        cache.evictAll()
        onlineCache.evictAll()
        forgetMissing()
        synchronized(onlineMissing) { onlineMissing.clear() }
        dir.listFiles()?.forEach { it.delete() }
    }

    fun savedCount(context: Context): Int {
        init(context)
        return dir.listFiles()?.count { it.extension == "lrc" || it.extension == "txt" } ?: 0
    }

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

    private fun find(context: Context, track: Track, onRetryable: () -> Unit): Lyrics? {
        val cfg = OndaSettings.lyrics.value
        prefs.getString("manual_${track.id}", null)?.let { s ->
            readText(context, Uri.parse(s))?.let { text -> parseAny(text, "Arquivo escolhido")?.let { return it } }
        }
        if (cfg.useFiles) {
            sidecar(context, track, listOf(".ttml", ".TTML"))?.let { text ->
                TtmlParser.parse(text, "Arquivo .ttml da pasta")?.let { return it }
            }
            sidecar(context, track, listOf(".lrc", ".LRC", ".Lrc"))?.let { return LrcParser.parse(it, "Arquivo .lrc da pasta") }
        }
        if (cfg.useEmbedded) {
            val embedded = runCatching {
                context.contentResolver.openInputStream(track.uri)?.use { EmbeddedLyrics.read(it) }
            }.getOrNull()
            if (!embedded.isNullOrBlank()) parseAny(embedded, "Letra no arquivo")?.let { return it }
        }
        if (cfg.useOnline) return online(track.title, track.artist, track.album, track.durationMs, cfg, onRetryable)
        return null
    }

    /** TTML ou LRC/texto, conforme o conteúdo. */
    private fun parseAny(text: String, source: String): Lyrics? =
        if (TtmlParser.looksLikeTtml(text)) TtmlParser.parse(text, source) else LrcParser.parse(text, source)

    // ── Online ──

    private fun online(title: String, artist: String, album: String, durationMs: Long, cfg: LyricsConfig, onRetryable: () -> Unit): Lyrics? {
        val id = onlineKey(title, artist, album, durationMs)
        val lrc = File(dir, "$id.lrc")
        val txt = File(dir, "$id.txt")
        val none = File(dir, "$id.none")

        if (lrc.isFile) readSaved(lrc)?.let { return it }
        val saved = if (txt.isFile) readSaved(txt) else null
        if (saved != null && txt.isFresh()) return saved
        if (none.isFile && none.isFresh()) return null
        if (!OndaSettings.network.value) {
            onRetryable()
            return saved
        }

        return when (val r = LrclibClient.find(title, artist, album, durationMs)) {
            is LrclibClient.Result.Found -> {
                val syncedText = r.synced
                val plainText = r.plain
                val synced = syncedText?.let { LrcParser.parse(it, SOURCE_ONLINE) }?.takeIf { it.isSynced }
                if (syncedText != null && synced != null) {
                    if (cfg.saveOffline) {
                        save(lrc, syncedText)
                        txt.delete()
                        none.delete()
                    }
                    synced
                } else {
                    val plain = plainText?.let { LrcParser.parse(it, SOURCE_ONLINE) }?.takeIf { !it.isEmpty }
                    if (plainText != null && plain != null && cfg.saveOffline) {
                        save(txt, plainText)
                        none.delete()
                    }
                    plain ?: saved
                }
            }
            LrclibClient.Result.NotFound -> {
                if (cfg.saveOffline) save(none, "")
                saved
            }
            LrclibClient.Result.Failed -> {
                onRetryable()
                saved
            }
        }
    }

    private fun readSaved(f: File): Lyrics? =
        runCatching { LrcParser.parse(f.readText(), SOURCE_ONLINE) }.getOrNull()?.takeIf { !it.isEmpty }

    private fun save(f: File, text: String) {
        runCatching {
            dir.mkdirs()
            f.writeText(text)
        }
    }

    private fun File.isFresh(): Boolean = System.currentTimeMillis() - lastModified() < RETRY_AFTER_MS

    /** Mesma música = mesma chave, mesmo que o arquivo mude de pasta. */
    private fun onlineKey(title: String, artist: String, album: String, durationMs: Long): String {
        val raw = listOf(LrclibClient.cleanArtist(artist), title, album).joinToString("|") { it.trim().lowercase() } +
            "|" + (durationMs / 1000)
        return MessageDigest.getInstance("SHA-1").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // ── Arquivo ao lado da música ──

    private fun sidecar(context: Context, track: Track, extensions: List<String>): String? {
        val path = track.dataPath
        if (path.isEmpty() || !path.contains('.')) return null
        val base = path.substringBeforeLast('.')
        // Acesso direto (Android 9 ou anterior, ou quando o sistema permite).
        for (ext in extensions) {
            val f = File(base + ext)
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
            for (ext in extensions) {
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
