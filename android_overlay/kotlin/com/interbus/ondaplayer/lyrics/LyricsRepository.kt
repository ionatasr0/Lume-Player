package com.interbus.ondaplayer.lyrics

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import com.interbus.ondaplayer.data.Connectivity
import com.interbus.ondaplayer.data.LyricsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Encontra a letra de uma música:
 * 1. arquivo escolhido à mão para ela (sempre vale);
 * 2. online (Better Lyrics, depois LRCLIB), sincronizada quando houver — só com "Buscar online"
 *    ligado, a rede liberada em Ajustes › Rede e privacidade e o aparelho com internet;
 * 3. sem internet, com erro, demora (mais de [ONLINE_DEADLINE_MS]) ou sem resultado: a cópia
 *    online guardada no aparelho, se houver;
 * 4. senão, a do arquivo da música: .ttml/.lrc ao lado dela ou a letra embutida.
 * Exceção: online só em texto parado não troca uma letra sincronizada do arquivo
 * (ver [LyricsPriority]).
 *
 * O arquivo da música nunca é alterado: o que vem da internet fica em `files/lyrics` do app.
 * Quem desliga "Buscar online" fica só com as letras do aparelho, sem rede nem cópias online.
 *
 * Para poupar rede e bateria: "não encontrada" online fica marcada por 7 dias, e letra só em
 * texto espera 7 dias antes de procurar de novo uma versão sincronizada.
 */
object LyricsRepository {
    private const val MAX_LRC = 512 * 1024
    const val SOURCE_ONLINE = "LRCLIB (online)"
    /** Depois disso, mostra a letra do arquivo; a busca segue e entra quando chegar. */
    const val ONLINE_DEADLINE_MS = 4_000L

    /** A busca online não trava a tela: roda à parte e pode terminar depois do prazo. */
    private val fetcher = Executors.newCachedThreadPool { r -> Thread(r, "onda-letras-online").apply { isDaemon = true } }

    /** Uma busca que passou do prazo terminou com letra: id da música, para o painel trocar. */
    private val _arrived = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val arrived: SharedFlow<Long> = _arrived

    private lateinit var prefs: SharedPreferences
    private lateinit var dir: File
    /** Chave = música + fontes ligadas, para trocar um ajuste já buscar de novo. */
    private val cache = object : android.util.LruCache<String, Lyrics>(64) {}
    private val missing = HashSet<String>()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        val app = context.applicationContext
        prefs = app.getSharedPreferences("onda_lyrics", Context.MODE_PRIVATE)
        dir = File(app.filesDir, "lyrics")
        Connectivity.init(app)
    }

    /** Com e sem internet são buscas diferentes: voltar a rede busca a online de novo. */
    private fun key(trackId: Long): String {
        val cfg = OndaSettings.lyrics.value
        val online = cfg.useOnline && OndaSettings.network.value && Connectivity.online.value
        return "$trackId|${cfg.sourcesKey}|$online"
    }

    fun peek(trackId: Long): Lyrics? = cache.get(key(trackId))

    suspend fun load(context: Context, track: Track, force: Boolean = false): Lyrics? = withContext(Dispatchers.IO) {
        init(context)
        Connectivity.isOnline(context) // estado da rede na hora, para a chave abaixo
        val k = key(track.id)
        if (!force) {
            cache.get(k)?.let { return@withContext it }
            synchronized(missing) { if (k in missing) return@withContext null }
        }
        var retryable = false
        val found = runCatching { find(context, track, k) { retryable = true } }.getOrNull()?.takeIf { !it.isEmpty }
            ?.shifted(shift(track.id))
        when {
            found != null -> if (!retryable) cache.put(k, found)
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
        forgetMissing()
        dir.listFiles()?.forEach { it.delete() }
    }

    fun savedCount(context: Context): Int {
        init(context)
        return dir.listFiles()?.count { it.extension == "lrc" || it.extension == "txt" || it.extension == "ttml" } ?: 0
    }

    /**
     * Usa este arquivo (.lrc, .ttml ou texto) como a letra da música, acima da online e das outras.
     * Só lê o arquivo, nunca altera. Devolve false (e não guarda nada) se não for uma letra.
     */
    suspend fun setManual(context: Context, trackId: Long, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        init(context)
        val ok = readText(context, uri)?.takeIf { LyricsPriority.looksLikeText(it) }?.let { parseAny(it, "Arquivo escolhido") }?.isEmpty == false
        if (!ok) return@withContext false
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val old = prefs.getString("manual_$trackId", null)
        prefs.edit().putString("manual_$trackId", uri.toString()).putString("choice_$trackId", LyricsChoice.Chosen.name).apply()
        old?.takeIf { it != uri.toString() }?.let { releaseIfUnused(context, it) }
        forget(trackId)
        true
    }

    fun hasManual(context: Context, trackId: Long): Boolean {
        init(context)
        return prefs.contains("manual_$trackId")
    }

    /** Tira o arquivo escolhido desta música (e volta à letra automática se ele estava em uso). */
    fun clearManual(context: Context, trackId: Long) {
        init(context)
        val old = prefs.getString("manual_$trackId", null) ?: return
        val edit = prefs.edit().remove("manual_$trackId")
        if (prefs.getString("choice_$trackId", null) == LyricsChoice.Chosen.name) edit.remove("choice_$trackId")
        edit.apply()
        releaseIfUnused(context, old)
        forget(trackId)
    }

    /**
     * Qual letra esta música usa. Sem escolha salva: a automática — ou o arquivo escolhido,
     * para quem já tinha escolhido um antes deste menu existir.
     */
    fun choice(context: Context, trackId: Long): LyricsChoice {
        init(context)
        prefs.getString("choice_$trackId", null)?.let { n -> LyricsChoice.entries.firstOrNull { it.name == n }?.let { return it } }
        return if (prefs.contains("manual_$trackId")) LyricsChoice.Chosen else LyricsChoice.Auto
    }

    fun setChoice(context: Context, trackId: Long, choice: LyricsChoice) {
        init(context)
        prefs.edit().putString("choice_$trackId", choice.name).apply()
        forget(trackId)
    }

    /** A faixa tem letra própria (embutida ou .lrc/.ttml ao lado)? Para o menu "Da faixa". */
    suspend fun hasTrackLyrics(context: Context, track: Track): Boolean = withContext(Dispatchers.IO) {
        init(context)
        runCatching { findLocal(context, track, OndaSettings.lyrics.value) != null }.getOrDefault(false)
    }

    /** Ajuste de sincronia desta música, em ms (negativo = letra adiantada). */
    fun shift(trackId: Long): Long = if (::prefs.isInitialized) prefs.getLong("shift_$trackId", 0L) else 0L

    fun setShift(context: Context, trackId: Long, ms: Long) {
        init(context)
        prefs.edit().apply { if (ms == 0L) remove("shift_$trackId") else putLong("shift_$trackId", ms) }.apply()
        forget(trackId)
    }

    /** Devolve a permissão de leitura do arquivo se nenhuma outra música usa ele. */
    private fun releaseIfUnused(context: Context, uri: String) {
        if (prefs.all.any { (k, v) -> k.startsWith("manual_") && v == uri }) return
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun grantFolder(context: Context, tree: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        forgetMissing()
    }

    fun grantedFolders(context: Context): List<Uri> =
        context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && runCatching { DocumentsContract.getTreeDocumentId(it.uri) }.isSuccess }
            .map { it.uri }

    /**
     * Segue a escolha da música ([choice]): arquivo escolhido, da faixa ou automática (online
     * primeiro, ver o topo do arquivo). Se a escolhida não existir, cai na automática.
     * Entre as letras da faixa, a mais animada: palavra por palavra, linha por linha, texto.
     */
    private fun find(context: Context, track: Track, key: String, onRetryable: () -> Unit): Lyrics? {
        val cfg = OndaSettings.lyrics.value
        val choice = choice(context, track.id)
        if (choice == LyricsChoice.Chosen) {
            prefs.getString("manual_${track.id}", null)?.let { s ->
                readText(context, Uri.parse(s))?.let { text ->
                    parseAny(text, "Arquivo escolhido")?.takeIf { !it.isEmpty }?.let { return it.copy(origin = LyricsOrigin.Chosen) }
                }
            }
        }
        val local by lazy { findLocal(context, track, cfg) }
        if (choice == LyricsChoice.Track) local?.let { return it }
        if (!cfg.useOnline) return local
        val canFetch = OndaSettings.network.value && Connectivity.isOnline(context)
        // Sem internet (ou rede não liberada): direto para a cópia guardada; a chave já separa
        // esse caso, então quando a internet voltar a online é buscada de novo.
        val online = (if (canFetch) fetchWithDeadline(track, cfg, key, onRetryable) { local } else null)
            ?: saved(track, cfg)
        return LyricsPriority.choose(online, { local }) { rank(it, cfg) }
    }

    /** Busca online com prazo. Passou do prazo: null agora, e a letra entra pelo [arrived] quando vier. */
    private fun fetchWithDeadline(
        track: Track,
        cfg: LyricsConfig,
        key: String,
        onRetryable: () -> Unit,
        local: () -> Lyrics?,
    ): Lyrics? {
        var failed = false
        val got = Deadline.run(
            fetcher, ONLINE_DEADLINE_MS,
            block = { online(track, cfg, network = true) { failed = true } },
            onTimeout = onRetryable,
            late = { late ->
                val chosen = LyricsPriority.choose(late, local) { rank(it, cfg) }
                if (chosen?.origin == LyricsOrigin.Online) {
                    cache.put(key, chosen.shifted(shift(track.id)))
                    _arrived.tryEmit(track.id)
                }
            },
        )
        if (failed) onRetryable()
        return got
    }

    /** Só a cópia online já guardada no aparelho, sem rede. */
    private fun saved(track: Track, cfg: LyricsConfig): Lyrics? =
        runCatching { online(track, cfg, network = false) {} }.getOrNull()

    /** .ttml / .lrc ao lado da música e letra embutida, conforme os ajustes. */
    private fun findLocal(context: Context, track: Track, cfg: LyricsConfig): Lyrics? {
        val best = bestRank(cfg)
        var local: Lyrics? = null
        fun keep(l: Lyrics?): Boolean {
            if (l == null || l.isEmpty) return false
            if (local.let { it == null || rank(l, cfg) > rank(it, cfg) }) local = l
            return rank(l, cfg) >= best
        }
        if (cfg.useFiles) {
            val ttml = sidecar(context, track, listOf(".ttml", ".TTML"))
            if (keep(ttml?.let { TtmlParser.parse(it, "Arquivo .ttml da pasta") })) return local
            val lrc = sidecar(context, track, listOf(".lrc", ".LRC", ".Lrc"))
            if (keep(lrc?.let { LrcParser.parse(it, "Arquivo .lrc da pasta") })) return local
        }
        if (cfg.useEmbedded) {
            val embedded = runCatching {
                context.contentResolver.openInputStream(track.uri)?.use { EmbeddedLyrics.read(it) }
            }.getOrNull()
            if (!embedded.isNullOrBlank() && keep(parseAny(embedded, "Letra no arquivo"))) return local
        }
        return local
    }

    /** 2 = palavra por palavra, 1 = linha por linha, 0 = texto parado. */
    fun rank(l: Lyrics, cfg: LyricsConfig): Int = when {
        !cfg.synced || !l.isSynced -> 0
        cfg.wordByWord && l.synced.any { it.words.isNotEmpty() } -> 2
        else -> 1
    }

    /** O máximo de animação que os ajustes deixam mostrar. */
    fun bestRank(cfg: LyricsConfig): Int = when {
        !cfg.synced -> 0
        cfg.wordByWord -> 2
        else -> 1
    }

    /** TTML ou LRC/texto, conforme o conteúdo. */
    private fun parseAny(text: String, source: String): Lyrics? =
        if (TtmlParser.looksLikeTtml(text)) TtmlParser.parse(text, source) else LrcParser.parse(text, source)

    // ── Online ──

    private fun online(track: Track, cfg: LyricsConfig, network: Boolean, onRetryable: () -> Unit): Lyrics? =
        OnlineLyricsResolver.resolve(
            dir, onlineKey(track), track.title, track.artist, track.album, track.durationMs,
            cfg, network, onRetryable,
        )


    /** Mesma música = mesma chave, mesmo que o arquivo mude de pasta. */
    private fun onlineKey(track: Track): String {
        val raw = listOf(track.artist, track.title, track.album).joinToString("|") { it.trim().lowercase() } +
            "|" + (track.durationMs / 1000)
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
