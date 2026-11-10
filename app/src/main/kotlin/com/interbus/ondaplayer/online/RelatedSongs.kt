package com.interbus.ondaplayer.online

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

/** A fila de relacionadas que o catálogo monta para uma música (a "rádio" dela). */
internal data class RelatedPage(
    val tracks: List<OnlineTrack>,
    /** Playlist de rádio e continuação, para pedir mais relacionadas depois. */
    val playlistId: String?,
    val continuation: String?,
    /**
     * Contrapartes "Música ⇄ Vídeo" do YouTube Music: a mesma gravação em outro formato
     * (videoclipe → faixa só de áudio, e vice-versa). Chave e valor são videoIds.
     */
    val counterparts: Map<String, String> = emptyMap(),
    /** A própria música pedida, como o catálogo a descreve (título, artista, duração). */
    val self: OnlineTrack? = null,
)

/** Pede ao endpoint `next` do catálogo as músicas relacionadas a um videoId. Anônimo, sem tokens. */
internal class RelatedSongs(
    private val http: HttpClient = Http.client,
    private val endpoint: String = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
) {
    suspend fun related(videoId: String, playlistId: String? = null, continuation: String? = null): RelatedPage {
        val locale = Locale.getDefault()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", locale.language.ifBlank { "pt" })
                    put("gl", locale.country.ifBlank { "BR" })
                }
            }
            if (continuation != null) put("continuation", continuation) else {
                put("videoId", videoId)
                put("playlistId", playlistId ?: "RDAMVM$videoId")
                put("isAudioOnly", true)
                put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
                put("enablePersistentPlaylistPanel", true)
            }
        }
        val response = http.post(endpoint) {
            contentType(ContentType.Application.Json)
            header("X-YouTube-Client-Name", "67")
            header("X-YouTube-Client-Version", CLIENT_VERSION)
            header("Origin", "https://music.youtube.com")
            header("Referer", "https://music.youtube.com/")
            setBody(body.toString())
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw IllegalStateException("Relacionadas: HTTP ${response.status.value}")
        return withContext(Dispatchers.Default) { RelatedParser.parse(text, exclude = videoId) }
    }


    private object Http {
        val client: HttpClient by lazy {
            HttpClient(OkHttp) {
                followRedirects = true
                install(HttpTimeout) {
                    requestTimeoutMillis = 15_000
                    connectTimeoutMillis = 8_000
                    socketTimeoutMillis = 12_000
                }
            }
        }
    }

    companion object {
        const val CLIENT_VERSION = "1.20250310.01.00"
    }
}

/** Lê a resposta do `next`: painel da fila (playlistPanelVideoRenderer) e a continuação. */
internal object RelatedParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val duration = Regex("^(\\d+):(\\d{2})(?::(\\d{2}))?$")
    private val sizeSuffix = Regex("=w\\d+-h\\d+")

    fun parse(text: String, exclude: String? = null): RelatedPage {
        val root = json.parseToJsonElement(text) as? JsonObject ?: return RelatedPage(emptyList(), null, null)
        val counterparts = LinkedHashMap<String, String>()
        root.objects("playlistPanelVideoWrapperRenderer").forEach { wrapper ->
            val primary = wrapper.obj("primaryRenderer")?.obj("playlistPanelVideoRenderer")?.text("videoId")
            val other = (wrapper["counterpart"] as? JsonArray).orEmpty().firstNotNullOfOrNull {
                (it as? JsonObject)?.obj("counterpartRenderer")?.obj("playlistPanelVideoRenderer")?.text("videoId")
            }
            if (primary != null && other != null && primary != other &&
                OnlineIds.isValidVideoId(primary) && OnlineIds.isValidVideoId(other)) {
                counterparts.putIfAbsent(primary, other)
                counterparts.putIfAbsent(other, primary)
            }
        }
        // A versão alternativa (contraparte) não entra como outra música da lista.
        val alternates = root.objects("counterpartRenderer").mapNotNull { it.obj("playlistPanelVideoRenderer")?.text("videoId") }.toSet()
        val renderers = root.objects("playlistPanelVideoRenderer").toList()
        val tracks = renderers.mapNotNull(::readTrack)
            .filter { it.videoId != exclude && it.videoId !in alternates }
            .distinctBy { it.videoId }
        val playlistId = root.objects("playlistPanelRenderer").firstOrNull()?.text("playlistId")
            ?: root.objects("watchPlaylistEndpoint").firstOrNull()?.text("playlistId")
        val continuation = root.objects("nextRadioContinuationData").firstOrNull()?.text("continuation")
            ?: root.objects("nextContinuationData").firstOrNull()?.text("continuation")
        val self = exclude?.let { id -> renderers.firstOrNull { it.text("videoId") == id }?.let(::readTrack) }
        return RelatedPage(tracks, playlistId, continuation, counterparts, self)
    }

    private fun readTrack(r: JsonObject): OnlineTrack? {
        val id = r.text("videoId")?.takeIf(OnlineIds::isValidVideoId) ?: return null
        val title = r.obj("title")?.displayText()?.trim().orEmpty()
        if (title.isEmpty()) return null
        val byline = ((r.obj("longBylineText") ?: r.obj("shortBylineText"))?.get("runs") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val parts = byline.filter { it.text("text")?.trim().let { t -> !t.isNullOrEmpty() && t != "•" && t != "·" } }
        val artist = parts.firstOrNull { it.obj("navigationEndpoint")?.obj("browseEndpoint")?.text("browseId")?.startsWith("UC") == true }?.text("text")
            ?: parts.firstOrNull()?.text("text").orEmpty()
        val album = parts.firstOrNull { it.obj("navigationEndpoint")?.obj("browseEndpoint")?.text("browseId")?.startsWith("MPRE") == true }?.text("text").orEmpty()
        val length = parseDuration(r.obj("lengthText")?.displayText())
        val thumb = (r.obj("thumbnail")?.get("thumbnails") as? JsonArray)?.lastOrNull()?.let { (it as? JsonObject)?.text("url") }
            ?.let { if (it.contains("googleusercontent.com")) it.replace(sizeSuffix, "=w544-h544") else it }
        return OnlineTrack(id, title, artist.trim(), album.trim(), length, thumb)
    }

    private fun parseDuration(text: String?): Long {
        val m = text?.trim()?.let(duration::find) ?: return 0L
        val (a, b, c) = m.destructured
        return if (c.isEmpty()) (a.toLong() * 60 + b.toLong()) * 1000 else ((a.toLong() * 60 + b.toLong()) * 60 + c.toLong()) * 1000
    }

    private fun JsonElement.objects(key: String): Sequence<JsonObject> = sequence {
        when (val e = this@objects) {
            is JsonObject -> {
                (e[key] as? JsonObject)?.let { yield(it) }
                e.values.forEach { yieldAll(it.objects(key)) }
            }
            is JsonArray -> e.forEach { yieldAll(it.objects(key)) }
            else -> Unit
        }
    }

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.displayText(): String = (this["runs"] as? JsonArray)
        ?.mapNotNull { (it as? JsonObject)?.text("text") }?.joinToString("") ?: text("simpleText").orEmpty()
}
