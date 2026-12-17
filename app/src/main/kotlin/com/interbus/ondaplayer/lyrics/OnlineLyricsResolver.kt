package com.interbus.ondaplayer.lyrics

import com.interbus.ondaplayer.data.LyricsConfig
import java.io.File

/**
 * Busca online com prioridade para a letra CANTADA (tempo de cada palavra):
 *
 * 1. Better Lyrics: TTML com palavra por palavra quando existe.
 * 2. LRCLIB: linha por linha (ou palavra por palavra, raro).
 * 3. Se o LRCLIB não tiver nada, a versão linha por linha do Better Lyrics.
 *
 * Arquivos no cache, por música: `.ttml` (Better Lyrics), `.wn2` (Better Lyrics não tem),
 * `.lrc` / `.txt` / `.none` (LRCLIB). Quem não tem resposta é perguntado de novo depois de 7 dias.
 * Letras salvas antes, só linha por linha, ganham uma tentativa de virar palavra por palavra.
 * O mesmo arquivo no Onda Player e no Onda Max.
 */
internal object OnlineLyricsResolver {
    private const val RETRY_AFTER_MS = 7L * 24 * 60 * 60 * 1000

    fun resolve(
        dir: File,
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        cfg: LyricsConfig,
        network: Boolean,
        onRetryable: () -> Unit,
    ): Lyrics? {
        val ttml = File(dir, "$id.ttml")
        // ".wn2": as marcas antigas (".wnone") foram gravadas quando a API recusava o app; ficam ignoradas.
        val wnone = File(dir, "$id.wn2")
        val lrc = File(dir, "$id.lrc")
        val txt = File(dir, "$id.txt")
        val none = File(dir, "$id.none")

        val savedWord = if (ttml.isFile) readTtml(ttml) else null
        if (savedWord?.hasWordTiming == true) return savedWord
        val savedLrc = if (lrc.isFile) readLrc(lrc) else null
        if (savedLrc?.hasWordTiming == true) return savedLrc

        // Palavra por palavra só faz sentido com a letra acompanhando a música.
        val wantWord = cfg.synced && cfg.wordByWord && !(wnone.isFile && wnone.isFresh())
        val savedTxt = if (txt.isFile) readLrc(txt) else null
        if (!wantWord) {
            savedLrc?.let { return it }
            savedWord?.let { return it }
            if (savedTxt != null && txt.isFresh()) return savedTxt
            if (none.isFile && none.isFresh()) return null
        }
        if (!network) {
            onRetryable()
            return savedLrc ?: savedWord ?: savedTxt
        }

        var lineFromWordSource: Pair<String, Lyrics>? = null
        if (wantWord) {
            when (val w = WordLyricsClient.find(title, artist, album, durationMs)) {
                is WordLyricsClient.Result.Found -> {
                    val parsed = TtmlParser.parse(w.ttml, WordLyricsClient.SOURCE)
                    if (parsed != null && parsed.hasWordTiming) {
                        if (cfg.saveOffline) {
                            save(ttml, w.ttml)
                            wnone.delete()
                        }
                        return parsed
                    }
                    if (parsed != null && parsed.isSynced) lineFromWordSource = w.ttml to parsed
                    if (cfg.saveOffline) save(wnone, "")
                }
                WordLyricsClient.Result.NotFound -> if (cfg.saveOffline) save(wnone, "")
                WordLyricsClient.Result.Failed -> onRetryable()
            }
        }

        // Já havia uma letra linha por linha salva: continua valendo.
        savedLrc?.let { return it }
        savedWord?.let { return it }
        val fallback = lineFromWordSource?.second
        if (savedTxt != null && txt.isFresh()) return fallback ?: savedTxt
        if (none.isFile && none.isFresh()) return fallback?.also { keepWordSource(cfg, ttml, lineFromWordSource) }

        return when (val r = LrclibClient.find(OnlineTitles.cleanTitle(title), artist, album, durationMs)) {
            is LrclibClient.Result.Found -> {
                val syncedText = r.synced
                val synced = syncedText?.let { LrcParser.parse(it, LyricsRepository.SOURCE_ONLINE) }?.takeIf { it.isSynced }
                if (syncedText != null && synced != null) {
                    if (cfg.saveOffline) {
                        save(lrc, syncedText)
                        txt.delete()
                        none.delete()
                    }
                    synced
                } else if (fallback != null) {
                    keepWordSource(cfg, ttml, lineFromWordSource)
                    fallback
                } else {
                    val plainText = r.plain
                    val plain = plainText?.let { LrcParser.parse(it, LyricsRepository.SOURCE_ONLINE) }?.takeIf { !it.isEmpty }
                    if (plainText != null && plain != null && cfg.saveOffline) {
                        save(txt, plainText)
                        none.delete()
                    }
                    plain ?: savedTxt
                }
            }
            LrclibClient.Result.NotFound -> {
                if (cfg.saveOffline) save(none, "")
                if (fallback != null) keepWordSource(cfg, ttml, lineFromWordSource)
                fallback ?: savedTxt
            }
            LrclibClient.Result.Failed -> {
                onRetryable()
                fallback ?: savedTxt
            }
        }
    }

    /** Guarda a versão linha por linha do Better Lyrics quando ela é a melhor que existe. */
    private fun keepWordSource(cfg: LyricsConfig, ttml: File, found: Pair<String, Lyrics>?) {
        if (cfg.saveOffline && found != null) save(ttml, found.first)
    }

    private fun readTtml(f: File): Lyrics? =
        runCatching { TtmlParser.parse(f.readText(), WordLyricsClient.SOURCE) }.getOrNull()?.takeIf { !it.isEmpty }

    private fun readLrc(f: File): Lyrics? =
        runCatching { LrcParser.parse(f.readText(), LyricsRepository.SOURCE_ONLINE) }.getOrNull()?.takeIf { !it.isEmpty }

    /** Grava inteiro ou nada: quem lê ao mesmo tempo nunca pega meio arquivo. */
    private fun save(f: File, text: String) {
        runCatching {
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, "${f.name}.${Thread.currentThread().id}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) {
                f.writeText(text)
                tmp.delete()
            }
        }
    }

    private fun File.isFresh(): Boolean = System.currentTimeMillis() - lastModified() < RETRY_AFTER_MS
}
