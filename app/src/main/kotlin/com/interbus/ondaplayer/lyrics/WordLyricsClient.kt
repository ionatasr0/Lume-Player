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
 * O mesmo arquivo no Onda Player e no Onda Max.
 */
object WordLyricsClient {
    private const val BASE = "https://lyrics-api.boidu.dev/getLyrics"
    private const val CLIENT = "OndaPlayer (https://github.com/ionatasr0/onda-player)"
    const val SOURCE = "Better Lyrics (online)"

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
        if (t.isEmpty() || a.isEmpty()) return Result.NotFound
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
            return Result.Failed
        }
        conn.connectTimeout = 8_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", CLIENT)
        conn.setRequestProperty("Accept", "application/json")
        return try {
            when (val code = conn.responseCode) {
                200 -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val ttml = runCatching { JSONObject(body) }.getOrNull()?.let { o ->
                        if (!o.has("ttml") || o.isNull("ttml")) null else o.getString("ttml").trim()
                    }
                    if (ttml.isNullOrEmpty() || !TtmlParser.looksLikeTtml(ttml)) Result.NotFound else Result.Found(ttml)
                }
                404 -> Result.NotFound
                429 -> Result.Failed
                else -> if (code in 400..499) Result.NotFound else Result.Failed
            }
        } catch (_: IOException) {
            Result.Failed
        } catch (_: JSONException) {
            Result.Failed
        } catch (_: SecurityException) {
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
