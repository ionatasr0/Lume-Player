package com.interbus.ondaplayer.online

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal enum class CatalogKind(val label: String) {
    SONG("Música"), ALBUM("Álbum"), ARTIST("Artista"), PLAYLIST("Playlist"),
}

internal enum class CatalogFilter(val label: String, val params: String?, val kind: CatalogKind?) {
    ALL("Tudo", null, null),
    SONGS("Músicas", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D", CatalogKind.SONG),
    ALBUMS("Álbuns", "EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D", CatalogKind.ALBUM),
    ARTISTS("Artistas", "EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D", CatalogKind.ARTIST),
    PLAYLISTS("Playlists", "EgeKAQQoAEABagoQAxAEEAoQCRAF", CatalogKind.PLAYLIST),
}

internal data class CatalogItem(
    val id: String,
    val kind: CatalogKind,
    val title: String,
    val description: String,
) {
    fun playerSelection(): YouTubeSelection? = when (kind) {
        CatalogKind.SONG -> YouTubeSelection.parse(id)
        CatalogKind.PLAYLIST -> YouTubeSelection.parse("https://music.youtube.com/playlist?list=${id.removePrefix("VL")}")
        CatalogKind.ALBUM, CatalogKind.ARTIST -> null
    }
}

internal data class CatalogPage(val items: List<CatalogItem>, val continuation: String?)

internal interface CatalogSource : AutoCloseable {
    suspend fun search(query: String, filter: CatalogFilter, continuation: String? = null): CatalogPage
    suspend fun browse(id: String, continuation: String? = null): CatalogPage
}

// WEB_REMIX rejects an empty country even when the system supplies a valid language.
internal fun YouTubeLocale.withCatalogRegion(): YouTubeLocale =
    if (gl.isBlank()) copy(gl = "US") else this

internal class MusicCatalog(
    private val http: HttpClient = HttpClient(OkHttp) {
        followRedirects = false
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 12_000
            connectTimeoutMillis = 7_000
            socketTimeoutMillis = 10_000
        }
    },
) : CatalogSource {
    private val client = InnerTube(http).apply {
        val catalogLocale = locale.withCatalogRegion()
        if (catalogLocale != locale) locale = catalogLocale
    }

    override suspend fun search(query: String, filter: CatalogFilter, continuation: String?): CatalogPage {
        prepareGuestSession()
        val response = client.search(
            client = YouTubeClient.WEB_REMIX,
            query = query.takeIf { continuation == null },
            params = filter.params.takeIf { continuation == null },
            continuation = continuation,
            setLogin = false,
        )
        val page = parsePage(response)
        return page.copy(
            items = page.items.filter { filter.kind == null || it.kind == filter.kind },
            continuation = page.continuation.takeIf { filter != CatalogFilter.ALL },
        )
    }

    override suspend fun browse(id: String, continuation: String?): CatalogPage {
        prepareGuestSession()
        val response = client.browse(
            client = YouTubeClient.WEB_REMIX,
            browseId = id.takeIf { continuation == null },
            continuation = continuation,
            setLogin = false,
        )
        return parsePage(response)
    }

    private suspend fun prepareGuestSession() {
        if (client.visitorData.isNullOrBlank()) {
            client.fetchFreshVisitorData(client.sessionSnapshot())
        }
    }

    private suspend fun parsePage(response: HttpResponse): CatalogPage = withContext(Dispatchers.Default) {
        CatalogParser.parse(response.bodyAsText())
    }

    override fun close() {
        client.close()
        http.close()
    }
}

internal object CatalogParser {
    private val roots = setOf("contents", "continuationContents", "onResponseReceivedActions", "onResponseReceivedCommands")
    private val videoId = Regex("[A-Za-z0-9_-]{11}")
    private val browseId = Regex("[A-Za-z0-9_-]{3,160}")
    private val itemKeys = setOf("musicResponsiveListItemRenderer", "musicTwoRowItemRenderer", "musicCardShelfRenderer")

    fun parse(json: String): CatalogPage {
        val payload = Json.parseToJsonElement(json) as? JsonObject ?: error("Resposta de catálogo inválida")
        val sections = roots.mapNotNull(payload::get)
        check(sections.isNotEmpty()) { "Resposta de catálogo sem resultados reconhecíveis" }
        val entries = sections.asSequence().flatMap { it.objects(itemKeys) }
            .mapNotNull(::readItem).distinctBy { it.kind to it.id }.take(100).toList()
        val continuation = sections.asSequence()
            .flatMap { it.objects(setOf("nextContinuationData", "continuationItemRenderer")) }
            .mapNotNull { it.text("continuation") ?: it.obj("continuationEndpoint")?.obj("continuationCommand")?.text("token") }
            .firstOrNull()
        return CatalogPage(entries, continuation)
    }

    private fun readItem(item: JsonObject): CatalogItem? {
        val columns = (item["flexColumns"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonObject)?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")
        }
        val titleNode = item.obj("title") ?: columns.getOrNull(0) ?: return null
        val title = titleNode.displayText().takeIf { it.isNotBlank() } ?: return null
        val subtitle = (item.obj("subtitle") ?: columns.getOrNull(1))?.displayText().orEmpty()
        val firstRun = (titleNode["runs"] as? JsonArray)?.firstOrNull() as? JsonObject
        val endpoint = item.obj("navigationEndpoint") ?: item.obj("onTap") ?: firstRun?.obj("navigationEndpoint")
        val browse = endpoint?.obj("browseEndpoint")
        val id = browse?.text("browseId")?.takeIf(browseId::matches)
        val pageType = browse?.obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")?.text("pageType")
        val kind = when {
            id == null -> null
            id.startsWith("MPRE") || pageType == "MUSIC_PAGE_TYPE_ALBUM" -> CatalogKind.ALBUM
            id.startsWith("VL") || pageType == "MUSIC_PAGE_TYPE_PLAYLIST" -> CatalogKind.PLAYLIST
            id.startsWith("UC") || pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL" -> CatalogKind.ARTIST
            else -> null
        }
        if (kind != null && id != null) return CatalogItem(id, kind, title, subtitle)
        val song = item.obj("playlistItemData")?.text("videoId")
            ?: endpoint?.obj("watchEndpoint")?.text("videoId")
            ?: item.obj("overlay")?.objects(setOf("watchEndpoint"))?.firstOrNull()?.text("videoId")
        return song?.takeIf(videoId::matches)?.let { CatalogItem(it, CatalogKind.SONG, title, subtitle) }
    }

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.displayText(): String = (this["runs"] as? JsonArray)
        ?.mapNotNull { (it as? JsonObject)?.text("text") }?.joinToString("") ?: text("simpleText").orEmpty()

    private fun JsonElement.objects(keys: Set<String>, depth: Int = 0): Sequence<JsonObject> = sequence {
        if (depth >= 32) return@sequence
        when (val node = this@objects) {
            is JsonObject -> node.forEach { (key, value) ->
                if (key in keys && value is JsonObject) {
                    yield(value)
                    value["contents"]?.let { yieldAll(it.objects(keys, depth + 1)) }
                } else {
                    yieldAll(value.objects(keys, depth + 1))
                }
            }
            is JsonArray -> node.forEach { yieldAll(it.objects(keys, depth + 1)) }
            is JsonPrimitive -> Unit
        }
    }
}
