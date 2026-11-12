package com.interbus.ondaplayer.lyrics

import com.interbus.ondaplayer.data.Track
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Busca letras no LRCLIB (https://lrclib.net), banco aberto e gratuito.
 * Sem bibliotecas extras: HttpURLConnection + org.json, que já vêm no Android.
 *
 * 1. /api/get com título, artista, álbum e duração (em segundos).
 * 2. Se não achar, /api/search e escolhe o resultado com duração parecida,
 *    preferindo letra sincronizada.
 *
 * Chame fora da main thread.
 */
object LrclibClient {
    private const val BASE = "https://lrclib.net"
    private const val USER_AGENT = "OndaPlayer (https://github.com/ionatasr0/onda-player)"

    sealed interface Result {
        data class Found(val synced: String?, val plain: String?) : Result
        /** O LRCLIB respondeu, mas não tem essa música (ou ela é instrumental). */
        data object NotFound : Result
        /** Sem internet, demorou demais ou erro do servidor: tentar de novo depois. */
        data object Failed : Result
    }

    fun find(track: Track): Result {
        val exact = get(track)
        return if (exact == Result.NotFound) search(track) else exact
    }

    private fun get(track: Track): Result {
        val params = buildList {
            add("track_name" to track.title)
            add("artist_name" to track.artist)
            if (track.album.isNotBlank()) add("album_name" to track.album)
            if (track.durationMs > 0) add("duration" to (track.durationMs / 1000).toString())
        }
        val r = request("/api/get", params) ?: return Result.Failed
        return when (r.code) {
            200 -> parsing { JSONObject(r.body).toResult() }
            404 -> Result.NotFound
            else -> Result.Failed
        }
    }

    private fun search(track: Track): Result {
        val r = request("/api/search", listOf("track_name" to track.title, "artist_name" to track.artist))
            ?: return Result.Failed
        if (r.code == 404) return Result.NotFound
        if (r.code != 200) return Result.Failed
        return parsing {
            val arr = JSONArray(r.body)
            val seconds = track.durationMs / 1000.0
            val best = (0 until arr.length())
                .map { arr.getJSONObject(it) }
                .filter { !it.optBoolean("instrumental") }
                .filter { seconds <= 0 || abs(it.optDouble("duration", -1.0) - seconds) <= 3.0 }
                .maxByOrNull { if (it.str("syncedLyrics") != null) 1 else 0 }
            best?.toResult() ?: Result.NotFound
        }
    }

    private fun JSONObject.toResult(): Result {
        if (optBoolean("instrumental")) return Result.NotFound
        val synced = str("syncedLyrics")
        val plain = str("plainLyrics")
        return if (synced == null && plain == null) Result.NotFound else Result.Found(synced, plain)
    }

    /** optString do Android devolve "null" como texto; aqui null é null. */
    private fun JSONObject.str(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key).takeIf { it.isNotBlank() }

    private inline fun parsing(block: () -> Result): Result =
        try { block() } catch (_: JSONException) { Result.Failed }

    private class Response(val code: Int, val body: String)

    private fun request(path: String, params: List<Pair<String, String>>): Response? {
        val query = params.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val conn = try {
            URL("$BASE$path?$query").openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return null
        }
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            Response(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
