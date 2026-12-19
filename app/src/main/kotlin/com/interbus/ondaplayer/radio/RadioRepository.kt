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
    /** Endereço do áudio ao vivo (o diretório já resolve .m3u/.pls; HLS fica como .m3u8). */
    val url: String,
    val state: String,
    /** Código do país (BR, PT, US...). */
    val country: String,
    val bitrate: Int,
    val codec: String,
    val tags: String,
    /** Logo da emissora (pode ser vazio, .png, .jpg, .ico). */
    val favicon: String = "",
    val hls: Boolean = false,
) {
    /** "AAC+", "FLAC", "MP3"... como o diretório informa, já arrumado para o selo. */
    val codecLabel: String
        get() = when (val c = codec.trim().uppercase()) {
            "", "UNKNOWN" -> ""
            "AAC+", "HE-AAC", "AACP" -> "AAC+"
            "OGG" -> "Vorbis"
            "OPUS" -> "Opus"
            else -> c
        }

    val isLossless: Boolean get() = codecLabel == "FLAC"
    val isAacPlus: Boolean get() = codecLabel == "AAC+"

    /** Linha de apoio: "Alagoas · 128 kbps · MP3". */
    val subtitle: String
        get() = listOf(
            state.ifBlank { RadioPlaces.countryName(country) },
            if (bitrate > 0) "$bitrate kbps" else "",
            codecLabel,
        ).filter { it.isNotBlank() }.joinToString(" · ")

    /** Gêneros do diretório, os três primeiros, com a inicial maiúscula. */
    val genres: List<String>
        get() = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() && it.length < 24 }
            .take(3).map { t -> t.replaceFirstChar { it.uppercase() } }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("url", url).put("state", state)
        .put("country", country).put("bitrate", bitrate).put("codec", codec).put("tags", tags)
        .put("favicon", favicon).put("hls", hls)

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
                favicon = o.optString("favicon").trim(),
                hls = o.optBoolean("hls", false),
            )
        }
    }
}

/** Um país ou estado com quantas emissoras tem no diretório. */
data class RadioPlace(val code: String, val name: String, val count: Int)

/** Filtro de qualidade da lista. */
enum class RadioQuality(val label: String) {
    All("Todas"),
    AacPlus("AAC+"),
    Flac("FLAC"),
    High("Alta (256k+)"),
}

/**
 * Diretório de emissoras (Radio Browser, gratuito e sem chave). Só é chamado com a rede liberada;
 * nada da pessoa é enviado, só o que ela busca.
 */
object RadioRepository {
    private val servers = listOf(
        "https://de1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
        "https://at1.api.radio-browser.info",
        "https://fi1.api.radio-browser.info",
    )

    /** Busca emissoras; o que ficar vazio não entra no pedido. */
    suspend fun search(
        name: String = "",
        state: String = "",
        countryCode: String = "",
        tag: String = "",
        quality: RadioQuality = RadioQuality.All,
        order: String = "clickcount",
        limit: Int = 80,
    ): List<RadioStation> = withContext(Dispatchers.IO) {
        val query = params {
            add("name", name)
            add("state", state)
            add("countrycode", countryCode)
            add("tag", tag)
            when (quality) {
                RadioQuality.Flac -> add("codec", "FLAC")
                RadioQuality.AacPlus -> add("codec", "AAC+")
                RadioQuality.High -> add("bitrateMin", "256")
                RadioQuality.All -> Unit
            }
            add("hidebroken", "true")
            add("order", order)
            add("reverse", "true")
            add("limit", limit.coerceIn(1, 300).toString())
        }
        parseStations(get("/json/stations/search?$query")).filter { quality.accepts(it) }
    }

    /** Emissoras pelo id (para abrir favoritas com o endereço atualizado). */
    suspend fun byIds(ids: List<String>): List<RadioStation> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        parseStations(get("/json/stations/byuuid?uuids=" + URLEncoder.encode(ids.joinToString(","), "UTF-8")))
    }

    /** Países com emissoras, os com mais emissoras primeiro. */
    suspend fun countries(): List<RadioPlace> = withContext(Dispatchers.IO) {
        val array = JSONArray(get("/json/countries?order=stationcount&reverse=true&hidebroken=true"))
        val out = ArrayList<RadioPlace>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val code = o.optString("iso_3166_1").trim().uppercase()
            val count = o.optInt("stationcount", 0)
            if (code.length != 2 || count <= 0) continue
            out += RadioPlace(code, RadioPlaces.countryName(code, o.optString("name")), count)
        }
        out
    }

    /** Estados (ou províncias) de um país, pelo número de emissoras. */
    suspend fun states(countryCode: String): List<RadioPlace> = withContext(Dispatchers.IO) {
        val country = RadioPlaces.englishName(countryCode)
        val path = "/json/states/" + URLEncoder.encode(country, "UTF-8").replace("+", "%20") + "/?order=stationcount&reverse=true&hidebroken=true"
        val array = JSONArray(get(path))
        val merged = LinkedHashMap<String, Int>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val name = RadioPlaces.cleanState(o.optString("name"))
            if (name.isBlank()) continue
            merged[name] = (merged[name] ?: 0) + o.optInt("stationcount", 0)
        }
        merged.entries.sortedByDescending { it.value }.map { RadioPlace(it.key, it.key, it.value) }
    }

    private fun RadioQuality.accepts(s: RadioStation): Boolean = when (this) {
        RadioQuality.All -> true
        RadioQuality.AacPlus -> s.isAacPlus
        RadioQuality.Flac -> s.isLossless
        RadioQuality.High -> s.bitrate >= 256 || s.isLossless
    }

    private class Params { val sb = StringBuilder()
        fun add(key: String, value: String) {
            if (value.isBlank()) return
            if (sb.isNotEmpty()) sb.append('&')
            sb.append(key).append('=').append(URLEncoder.encode(value.trim(), "UTF-8"))
        }
    }

    private fun params(block: Params.() -> Unit): String = Params().apply(block).sb.toString()

    private fun get(path: String): String {
        var failure: Exception? = null
        for (server in servers.shuffled()) {
            try {
                return fetch(server + path)
            } catch (e: Exception) {
                failure = e
            }
        }
        throw IOException("Diretório de rádios fora do ar", failure)
    }

    private fun fetch(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("User-Agent", "LumeFM/1.0")
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseStations(body: String): List<RadioStation> {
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
                state = RadioPlaces.cleanState(o.optString("state")),
                country = o.optString("countrycode").trim().uppercase(),
                bitrate = o.optInt("bitrate", 0),
                codec = o.optString("codec").trim(),
                tags = o.optString("tags").trim(),
                favicon = o.optString("favicon").trim().takeIf { it.startsWith("http") }.orEmpty(),
                hls = o.optInt("hls", 0) == 1,
            )
        }
        return out
    }
}

/** Nomes de países e estados em português. */
object RadioPlaces {
    /** Os 27 estados do Brasil, como o diretório escreve (com e sem acento). */
    val brazilStates = listOf(
        "AC" to "Acre", "AL" to "Alagoas", "AP" to "Amapá", "AM" to "Amazonas", "BA" to "Bahia",
        "CE" to "Ceará", "DF" to "Distrito Federal", "ES" to "Espírito Santo", "GO" to "Goiás",
        "MA" to "Maranhão", "MT" to "Mato Grosso", "MS" to "Mato Grosso do Sul", "MG" to "Minas Gerais",
        "PA" to "Pará", "PB" to "Paraíba", "PR" to "Paraná", "PE" to "Pernambuco", "PI" to "Piauí",
        "RJ" to "Rio de Janeiro", "RN" to "Rio Grande do Norte", "RS" to "Rio Grande do Sul",
        "RO" to "Rondônia", "RR" to "Roraima", "SC" to "Santa Catarina", "SP" to "São Paulo",
        "SE" to "Sergipe", "TO" to "Tocantins",
    )

    private val stateFix: Map<String, String> = brazilStates.associate { strip(it.second) to it.second } +
        brazilStates.associate { it.first.lowercase() to it.second } +
        mapOf("sao paulo state" to "São Paulo", "state of sao paulo" to "São Paulo", "rio de janeiro state" to "Rio de Janeiro",
            "federal district" to "Distrito Federal", "brasilia" to "Distrito Federal")

    private fun strip(s: String) = java.text.Normalizer.normalize(s.trim().lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

    /** "Sao Paulo", "SP", "São Paulo" → "São Paulo". Outros países ficam como vêm. */
    fun cleanState(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return stateFix[strip(t)] ?: t
    }

    /** Nomes que o diretório aceita para buscar um estado brasileiro (com e sem acento). */
    fun stateQueries(state: String): List<String> = listOf(state, strip(state).split(' ').joinToString(" ") { w ->
        if (w in setOf("de", "do", "da", "dos")) w else w.replaceFirstChar { it.uppercase() }
    }).distinct()

    private val names = mapOf(
        "BR" to "Brasil", "PT" to "Portugal", "US" to "Estados Unidos", "GB" to "Reino Unido", "DE" to "Alemanha",
        "FR" to "França", "ES" to "Espanha", "IT" to "Itália", "NL" to "Países Baixos", "AR" to "Argentina",
        "MX" to "México", "CA" to "Canadá", "RU" to "Rússia", "CN" to "China", "JP" to "Japão", "KR" to "Coreia do Sul",
        "IN" to "Índia", "AU" to "Austrália", "CH" to "Suíça", "AT" to "Áustria", "BE" to "Bélgica", "PL" to "Polônia",
        "GR" to "Grécia", "TR" to "Turquia", "CL" to "Chile", "CO" to "Colômbia", "PE" to "Peru", "UY" to "Uruguai",
        "PY" to "Paraguai", "BO" to "Bolívia", "VE" to "Venezuela", "EC" to "Equador", "AO" to "Angola",
        "MZ" to "Moçambique", "CV" to "Cabo Verde", "ZA" to "África do Sul", "IE" to "Irlanda", "SE" to "Suécia",
        "NO" to "Noruega", "DK" to "Dinamarca", "FI" to "Finlândia", "CZ" to "Tchéquia", "HU" to "Hungria",
        "RO" to "Romênia", "UA" to "Ucrânia", "IL" to "Israel", "EG" to "Egito", "MA" to "Marrocos", "NG" to "Nigéria",
        "NZ" to "Nova Zelândia", "ID" to "Indonésia", "PH" to "Filipinas", "TH" to "Tailândia", "VN" to "Vietnã",
        "CU" to "Cuba", "DO" to "República Dominicana", "PR" to "Porto Rico", "JM" to "Jamaica",
    )

    private val english = mapOf("BR" to "Brazil", "US" to "The United States Of America", "GB" to "The United Kingdom Of Great Britain And Northern Ireland")

    fun countryName(code: String, fallback: String = ""): String {
        val c = code.trim().uppercase()
        if (c.isEmpty()) return fallback
        names[c]?.let { return it }
        val local = runCatching { java.util.Locale("pt", c).getDisplayCountry(java.util.Locale("pt", "BR")) }.getOrNull()
        return local?.takeIf { it.isNotBlank() && !it.equals(c, true) } ?: fallback.ifBlank { c }
    }

    fun englishName(code: String): String =
        english[code.uppercase()] ?: java.util.Locale("", code.uppercase()).getDisplayCountry(java.util.Locale.ENGLISH)

    /** Bandeira em emoji a partir do código do país. */
    fun flag(code: String): String {
        val c = code.uppercase()
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
        return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
    }
}

/** Gêneros da aba Rádio: rótulo em português e a etiqueta usada no diretório. */
enum class RadioGenre(val label: String, val tag: String) {
    Pop("Pop", "pop"),
    JPop("J-Pop", "jpop"),
    Anime("Anime", "anime"),
    CityPop("City pop", "city pop"),
    Rock("Rock", "rock"),
    Sertanejo("Sertanejo", "sertanejo"),
    Mpb("MPB", "mpb"),
    Gospel("Gospel", "gospel"),
    Noticias("Notícias", "news"),
    Esportes("Esportes", "sports"),
    Forro("Forró", "forro"),
    Pagode("Pagode", "pagode"),
    Samba("Samba", "samba"),
    Funk("Funk", "funk"),
    Axe("Axé", "axe"),
    Eletronica("Eletrônica", "electronic"),
    Jazz("Jazz", "jazz"),
    Classica("Clássica", "classical"),
    LoFi("Lo-fi", "lofi"),
    HipHop("Hip hop", "hip hop"),
    Reggae("Reggae", "reggae"),
    Anos80("Anos 80", "80s"),
    Indie("Indie", "indie"),
    Metal("Metal", "metal"),
    Ambient("Ambiente", "ambient"),
    Talk("Conversa", "talk"),
    Infantil("Infantil", "kids"),
}

/** Emissoras favoritas e as últimas ouvidas, guardadas só no aparelho. */
object RadioFavorites {
    private const val PREFS = "lume_radio"
    private const val KEY = "favorites"
    private const val RECENT = "recent"
    private const val LAST_STATE = "last_state"

    private val _list = MutableStateFlow<List<RadioStation>>(emptyList())
    val list: StateFlow<List<RadioStation>> = _list
    private val _recent = MutableStateFlow<List<RadioStation>>(emptyList())
    val recent: StateFlow<List<RadioStation>> = _recent
    private val _lastState = MutableStateFlow("")
    /** Último estado aberto em Estados: aparece na Início da Rádio. */
    val lastState: StateFlow<String> = _lastState
    private var app: Context? = null

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        val prefs = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _list.value = load(prefs.getString(KEY, null))
        _recent.value = load(prefs.getString(RECENT, null))
        _lastState.value = prefs.getString(LAST_STATE, "").orEmpty()
    }

    private fun load(raw: String?): List<RadioStation> = raw?.let {
        runCatching {
            val array = JSONArray(it)
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(RadioStation::fromJson) }
        }.getOrDefault(emptyList())
    }.orEmpty()

    private fun save(key: String, list: List<RadioStation>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(key, array.toString())?.apply()
    }

    fun isFavorite(id: String): Boolean = _list.value.any { it.id == id }

    fun toggle(station: RadioStation) {
        _list.value = if (isFavorite(station.id)) _list.value.filterNot { it.id == station.id } else listOf(station) + _list.value
        save(KEY, _list.value)
    }

    fun played(station: RadioStation) {
        _recent.value = (listOf(station) + _recent.value.filterNot { it.id == station.id }).take(20)
        save(RECENT, _recent.value)
    }

    fun openedState(state: String) {
        _lastState.value = state
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(LAST_STATE, state)?.apply()
    }
}

/** O que a rádio está fazendo agora, para a tela e o player. */
object RadioLive {
    sealed interface State {
        data object Idle : State
        data object Connecting : State
        data object Playing : State
        data object Reconnecting : State
        data class Failed(val message: String) : State
    }

    data class Info(
        val stationId: String = "",
        val state: State = State.Idle,
        /** Música no ar (ICY ou comentários do Ogg/FLAC); vazio se a emissora não informa. */
        val songTitle: String = "",
        /** "AAC+", "FLAC"… o que o decodificador realmente achou. */
        val format: String = "",
        val bits: Int = 0,
        val sampleRate: Int = 0,
    )

    private val _info = MutableStateFlow(Info())
    val info: StateFlow<Info> = _info

    internal fun update(stationId: String, f: (Info) -> Info) {
        val cur = _info.value
        _info.value = f(if (cur.stationId == stationId) cur else Info(stationId = stationId))
    }

    internal fun clear() { _info.value = Info() }
}
