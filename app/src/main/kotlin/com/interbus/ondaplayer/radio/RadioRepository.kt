package com.interbus.ondaplayer.radio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Uma emissora de rádio (FM ou web) do diretório Radio Browser. */
data class RadioStation(
    val id: String,
    val name: String,
    /** Endereço do áudio ao vivo, já resolvido (sem playlist .m3u/.pls). */
    val url: String,
    val state: String,
    val country: String,
    val bitrate: Int,
    val codec: String,
    val tags: String,
) {
    /** Linha de apoio: "Alagoas · 128 kbps · MP3". */
    val subtitle: String
        get() = listOf(
            state.ifBlank { country },
            if (bitrate > 0) "$bitrate kbps" else "",
            codec,
        ).filter { it.isNotBlank() }.joinToString(" · ")

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("url", url).put("state", state)
        .put("country", country).put("bitrate", bitrate).put("codec", codec).put("tags", tags)

    companion object {
        fun fromJson(o: JSONObject): RadioStation? {
            val url = o.optString("url")
            if (url.isBlank()) return null
            return RadioStation(
                id = o.optString("id").ifBlank { url },
                name = o.optString("name").trim().ifBlank { "Rádio" },
                url = url,
                state = o.optString("state").trim(),
                country = o.optString("country").trim(),
                bitrate = o.optInt("bitrate", 0),
                codec = o.optString("codec").trim(),
                tags = o.optString("tags").trim(),
            )
        }
    }
}

/**
 * Diretório de emissoras (Radio Browser, gratuito e sem chave). Só é chamado com
 * Ajustes › Rede e privacidade ligado; nenhuma informação da pessoa é enviada, só a busca.
 */
object RadioRepository {
    private val servers = listOf(
        "https://de1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
        "https://at1.api.radio-browser.info",
    )

    /** Filtros da busca; o que ficar vazio não entra no pedido. */
    suspend fun search(
        name: String = "",
        state: String = "",
        countryCode: String = "",
        tag: String = "",
        limit: Int = 60,
    ): List<RadioStation> = withContext(Dispatchers.IO) {
        val query = buildString {
            fun add(key: String, value: String) {
                if (value.isBlank()) return
                if (isNotEmpty()) append('&')
                append(key).append('=').append(URLEncoder.encode(value.trim(), "UTF-8"))
            }
            add("name", name)
            add("state", state)
            add("countrycode", countryCode)
            add("tag", tag)
            if (isNotEmpty()) append('&')
            append("hidebroken=true&order=clickcount&reverse=true&limit=").append(limit.coerceIn(1, 200))
        }
        var failure: Exception? = null
        for (server in servers) {
            try {
                return@withContext parse(get("$server/json/stations/search?$query"))
            } catch (e: Exception) {
                failure = e
            }
        }
        throw IOException("Diretório de rádios fora do ar", failure)
    }

    private fun get(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("User-Agent", "OndaPlayer/2.0")
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String): List<RadioStation> {
        val array = JSONArray(body)
        val seen = HashSet<String>()
        val out = ArrayList<RadioStation>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }.trim()
            if (!(url.startsWith("http://") || url.startsWith("https://"))) continue
            val name = o.optString("name").trim()
            if (name.isEmpty()) continue
            // O mesmo nome com o mesmo endereço aparece várias vezes no diretório.
            if (!seen.add(name.lowercase() + "|" + url)) continue
            out += RadioStation(
                id = o.optString("stationuuid").ifBlank { url },
                name = name,
                url = url,
                state = o.optString("state").trim(),
                country = o.optString("countrycode").trim(),
                bitrate = o.optInt("bitrate", 0),
                codec = o.optString("codec").trim(),
                tags = o.optString("tags").trim(),
            )
        }
        return out
    }
}

/** Emissoras favoritas, guardadas só no aparelho. */
object RadioFavorites {
    private const val PREFS = "onda_radio"
    private const val KEY = "favorites"

    private val _list = MutableStateFlow<List<RadioStation>>(emptyList())
    val list: StateFlow<List<RadioStation>> = _list
    private var app: Context? = null

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        val raw = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return
        _list.value = runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(RadioStation::fromJson) }
        }.getOrDefault(emptyList())
    }

    fun isFavorite(id: String): Boolean = _list.value.any { it.id == id }

    fun toggle(station: RadioStation) {
        _list.value = if (isFavorite(station.id)) _list.value.filterNot { it.id == station.id } else listOf(station) + _list.value
        val array = JSONArray()
        _list.value.forEach { array.put(it.toJson()) }
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, array.toString())?.apply()
    }
}
