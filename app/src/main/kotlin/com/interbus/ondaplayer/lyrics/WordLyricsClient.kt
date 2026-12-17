package com.interbus.ondaplayer.lyrics

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Letras cantadas (palavra por palavra) da API do Better Lyrics (https://better-lyrics.boidu.dev),
 * a mesma que o Metrolist consulta primeiro. Devolve TTML no formato do Apple Music, com o
 * tempo de cada palavra quando existe. Sem bibliotecas extras. Chame fora da main thread.
 * O mesmo arquivo no Lume Player e no Onda Max.
 */
object WordLyricsClient {
    private const val BASE = "https://lyrics-api.boidu.dev/getLyrics"
    // A API fica atrás de um firewall que recusa clientes desconhecidos: o Metrolist usa um
    // User-Agent de navegador, e aqui é igual.
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
    const val SOURCE = "Better Lyrics (online)"

    /** Resultado da última busca, para Ajustes › Letras (ajuda a descobrir por que não veio). */
    @Volatile var lastStatus: String? = null
        private set

    sealed interface Result {
        data class Found(val ttml: String) : Result
        /** A API respondeu, mas não tem essa música. */
        data object NotFound : Result
        /** Sem internet, demorou demais ou erro do servidor: tentar de novo depois. */
        data object Failed : Result
    }

    fun find(title: String, artist: String, album: String, durationMs: Long): Result {
        val t = OnlineTitles.cleanTitle(title)
        val a = LrclibClient.cleanArtist(artist)
        if (t.isEmpty() || a.isEmpty()) return Result.NotFound.also { lastStatus = "sem título ou artista" }
        val params = buildList {
            add("s" to t)
            add("a" to a)
            if (durationMs > 0) add("d" to (durationMs / 1000).toString())
            if (album.isNotBlank()) add("al" to album.trim())
        }
        val query = params.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val conn = try {
            URL("$BASE?$query").openConnection() as HttpURLConnection
        } catch (_: IOException) {
            lastStatus = "sem conexão"
            return Result.Failed
        }
        conn.connectTimeout = 8_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        return try {
            val code = conn.responseCode
            val result = when (code) {
                200 -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val ttml = runCatching { JSONObject(body) }.getOrNull()?.let { o ->
                        if (!o.has("ttml") || o.isNull("ttml")) null else o.getString("ttml").trim()
                    }
                    if (ttml.isNullOrEmpty() || !TtmlParser.looksLikeTtml(ttml)) Result.NotFound else Result.Found(ttml)
                }
                // Só "não existe" de verdade marca a música como sem letra cantada.
                404 -> Result.NotFound
                // 401, 403, 429 e erros do servidor: bloqueio ou instabilidade, tentar de novo depois.
                else -> Result.Failed
            }
            lastStatus = when (result) {
                is Result.Found -> "achou ($t)"
                Result.NotFound -> "não tem essa música ($t)"
                Result.Failed -> "erro HTTP $code"
            }
            result
        } catch (_: IOException) {
            lastStatus = "sem conexão ou tempo esgotado"
            Result.Failed
        } catch (_: JSONException) {
            lastStatus = "resposta inválida"
            Result.Failed
        } catch (_: SecurityException) {
            lastStatus = "sem permissão de rede"
            Result.Failed
        } finally {
            conn.disconnect()
        }
    }
}

/** Limpa títulos de vídeo ("(Official Video)", "[Lyrics]", "(Clipe Oficial)") antes de buscar a letra. */
object OnlineTitles {
    private val noise = Regex(
        """\s*[(\[]([^)\]]*\b(official|oficial|video|vídeo|clipe|clip|audio|áudio|lyrics?|letra|visualizer|mv|hd|4k)\b[^)\]]*)[)\]]""",
        RegexOption.IGNORE_CASE,
    )

    fun cleanTitle(raw: String): String {
        val cleaned = raw.replace(noise, "").replace(Regex("""\s+"""), " ").trim()
        return cleaned.ifEmpty { raw.trim() }
    }
}
