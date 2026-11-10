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
    val thumbnail: String? = null,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
) {
    fun playerSelection(): YouTubeSelection? = when (kind) {
        CatalogKind.SONG -> YouTubeSelection.parse(id)
        CatalogKind.PLAYLIST -> YouTubeSelection.parse("https://music.youtube.com/playlist?list=${id.removePrefix("VL")}")
        CatalogKind.ALBUM, CatalogKind.ARTIST -> null
    }

    /** A música como item de fila do Onda. Só para [CatalogKind.SONG]. */
    fun toTrack(): OnlineTrack? = if (kind != CatalogKind.SONG) null else OnlineTrack(
        videoId = id,
        title = title,
        artist = artist.ifBlank { description.substringBefore(" · ").trim() },
        album = album,
        durationMs = durationMs,
        thumbnailUrl = thumbnail,
    )
}

/** Cabeçalho de um álbum, artista ou playlist aberto no catálogo. */
internal data class CatalogHeader(val title: String, val subtitle: String, val thumbnail: String?, val description: String = "")

/** Uma prateleira da Home ("Em alta", "Lançamentos"…) com o browseId do "ver mais", se houver. */
internal data class CatalogSection(val title: String, val items: List<CatalogItem>, val browseId: String? = null)

internal data class CatalogPage(
    val items: List<CatalogItem>,
    val continuation: String?,
    val header: CatalogHeader? = null,
    val sections: List<CatalogSection> = emptyList(),
)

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

    private var appliedCookie: String? = null

    /**
     * Usa a sessão da conta quando há uma (Home e buscas personalizadas, biblioteca);
     * volta ao modo anônimo ao sair. O cookie nunca é registrado em log.
     */
    @Synchronized
    private fun syncAccount() {
        val cookie = com.interbus.ondaplayer.data.AccountStore.cookie
        if (cookie == appliedCookie) return
        client.cookie = cookie
        client.useLoginForBrowse = cookie != null
        appliedCookie = cookie
    }

    /** Pedido logado recusado: a sessão expirou no Google. */
    private inline fun <T> guardSession(block: () -> T): T = try {
        block()
    } catch (e: com.metrolist.innertubex.InnerTubeHttpException) {
        if (appliedCookie != null && e.status.value in setOf(401, 403)) com.interbus.ondaplayer.data.AccountStore.expire()
        throw e
    }

    /** Uma página da biblioteca da conta (playlists, curtidas, álbuns, artistas). */
    suspend fun library(id: String, continuation: String? = null): CatalogPage = guardSession {
        prepareGuestSession(); syncAccount()
        check(appliedCookie != null) { "Entre na sua conta para ver a biblioteca" }
        parsePage(client.browse(YouTubeClient.WEB_REMIX, browseId = id.takeIf { continuation == null }, continuation = continuation, setLogin = true))
    }

    /** Cria uma playlist privada na conta; devolve o browseId (VL…) ou nulo. */
    suspend fun createPlaylist(title: String): String? = guardSession {
        syncAccount()
        check(appliedCookie != null) { "Entre na sua conta para criar playlists" }
        val response = client.createPlaylist(YouTubeClient.WEB_REMIX, title)
        if (response.status.value !in 200..299) { if (response.status.value in setOf(401, 403)) com.interbus.ondaplayer.data.AccountStore.expire(); return@guardSession null }
        AccountParser.createdPlaylistId(response.bodyAsText())?.let { "VL$it" }
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String): Boolean = guardSession {
        syncAccount()
        val response = client.addToPlaylist(YouTubeClient.WEB_REMIX, playlistId, videoId)
        response.status.value in 200..299 && AccountParser.succeeded(response.bodyAsText())
    }

    /** Curtir/descurtir na conta (as "Músicas curtidas" do YouTube Music). */
    suspend fun setLiked(videoId: String, liked: Boolean): Boolean = guardSession {
        syncAccount()
        if (appliedCookie == null) return@guardSession false
        val response = if (liked) client.likeVideo(YouTubeClient.WEB_REMIX, videoId) else client.unlikeVideo(YouTubeClient.WEB_REMIX, videoId)
        response.status.value in 200..299
    }

    /** Nome, @ e foto da conta logada; nulo se o catálogo não reconhecer a sessão. */
    suspend fun account(): com.interbus.ondaplayer.data.OndaAccount? {
        syncAccount()
        if (appliedCookie == null) return null
        val response = client.accountMenu(YouTubeClient.WEB_REMIX)
        if (response.status.value in setOf(401, 403)) { com.interbus.ondaplayer.data.AccountStore.expire(); return null }
        if (response.status.value !in 200..299) return null
        return withContext(Dispatchers.Default) { AccountParser.account(response.bodyAsText()) }
    }

    override suspend fun search(query: String, filter: CatalogFilter, continuation: String?): CatalogPage {
        prepareGuestSession()
        syncAccount()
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
        syncAccount()
        val response = client.browse(
            client = YouTubeClient.WEB_REMIX,
            browseId = id.takeIf { continuation == null },
            continuation = continuation,
            setLogin = false,
        )
        val page = parsePage(response)
        // Faixas de álbum não trazem capa nem artista próprios: herdam do cabeçalho.
        val header = page.header ?: return page
        val headerArtist = header.subtitle.split(" · ").map { it.trim() }.firstOrNull { it.isNotBlank() && !it.any(Char::isDigit) }.orEmpty()
        return page.copy(items = page.items.map { item ->
            if (item.kind != CatalogKind.SONG) item else item.copy(
                thumbnail = item.thumbnail ?: header.thumbnail,
                artist = item.artist.ifBlank { headerArtist },
                album = item.album.ifBlank { if (id.startsWith("MPRE")) header.title else "" },
            )
        })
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
    private val headerKeys = setOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer", "musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer", "musicEditablePlaylistDetailHeaderRenderer")
    private val shelfKeys = setOf("musicCarouselShelfRenderer", "musicShelfRenderer")
    private val duration = Regex("^(\\d+):(\\d{2})(?::(\\d{2}))?$")
    private val sizeSuffix = Regex("=w\\d+-h\\d+")
    private val kindWords = setOf("Música", "Song", "Vídeo", "Video", "Álbum", "Album", "Single", "EP", "Artista", "Artist", "Playlist")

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
        val header = (payload["header"]?.objects(headerKeys)?.firstOrNull() ?: sections.asSequence().flatMap { it.objects(headerKeys) }.firstOrNull())
            ?.let(::readHeader)
        val shelves = sections.asSequence().flatMap { it.objects(shelfKeys) }.mapNotNull(::readShelf).filter { it.items.isNotEmpty() }.toList()
        return CatalogPage(entries, continuation, header, shelves)
    }

    private fun readHeader(h: JsonObject): CatalogHeader? {
        val title = h.obj("title")?.displayText()?.takeIf { it.isNotBlank() } ?: return null
        val subtitle = listOfNotNull(h.obj("straplineTextOne")?.displayText(), h.obj("subtitle")?.displayText(), h.obj("secondSubtitle")?.displayText())
            .filter { it.isNotBlank() }.joinToString(" · ")
        val thumb = h.thumbnailUrl() ?: h.obj("thumbnail")?.thumbnailUrl() ?: h.obj("foregroundThumbnail")?.thumbnailUrl()
        val description = h.obj("description")?.obj("musicDescriptionShelfRenderer")?.obj("description")?.displayText()
            ?: h.obj("description")?.displayText().orEmpty()
        return CatalogHeader(title, subtitle, thumb, description)
    }

    private fun readShelf(shelf: JsonObject): CatalogSection? {
        val headerObj = shelf.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")
        val title = headerObj?.obj("title")?.displayText() ?: shelf.obj("title")?.displayText() ?: return null
        val more = headerObj?.obj("title")?.let { (it["runs"] as? JsonArray)?.firstOrNull() as? JsonObject }
            ?.obj("navigationEndpoint")?.obj("browseEndpoint")?.text("browseId")
            ?: headerObj?.obj("moreContentButton")?.obj("buttonRenderer")?.obj("navigationEndpoint")?.obj("browseEndpoint")?.text("browseId")
        val items = (shelf["contents"] as? JsonArray).orEmpty().asSequence()
            .flatMap { it.objects(itemKeys) }.mapNotNull(::readItem).distinctBy { it.kind to it.id }.toList()
        return CatalogSection(title.trim(), items, more)
    }

    /** A maior miniatura disponível; nas listas o YouTube manda 60×60, então pedimos 544×544. */
    private fun JsonObject.thumbnailUrl(): String? {
        val holder = obj("thumbnail")?.obj("musicThumbnailRenderer") ?: obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")
            ?: obj("musicThumbnailRenderer") ?: obj("croppedSquareThumbnailRenderer")
        val list = (holder?.obj("thumbnail")?.get("thumbnails") ?: this["thumbnails"]) as? JsonArray ?: return null
        val url = list.lastOrNull()?.let { (it as? JsonObject)?.text("url") } ?: return null
        return if (url.contains("googleusercontent.com")) url.replace(sizeSuffix, "=w544-h544") else url
    }

    private fun parseDuration(text: String?): Long {
        val m = text?.trim()?.let(duration::find) ?: return 0L
        val (a, b, c) = m.destructured
        return if (c.isEmpty()) (a.toLong() * 60 + b.toLong()) * 1000 else ((a.toLong() * 60 + b.toLong()) * 60 + c.toLong()) * 1000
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
        val thumb = item.thumbnailUrl()
        if (kind != null && id != null) return CatalogItem(id, kind, title, subtitle, thumb)
        val song = item.obj("playlistItemData")?.text("videoId")
            ?: endpoint?.obj("watchEndpoint")?.text("videoId")
            ?: item.obj("overlay")?.objects(setOf("watchEndpoint"))?.firstOrNull()?.text("videoId")
        val valid = song?.takeIf(videoId::matches) ?: return null
        // Metadados da música: artista (canal UC…), álbum (MPRE…) e duração, quando vierem nas colunas.
        val subtitleRuns = ((item.obj("subtitle") ?: columns.getOrNull(1))?.get("runs") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val parts = subtitleRuns.filter { it.text("text")?.trim().let { t -> !t.isNullOrEmpty() && t != "·" && t != "•" } }
        val artistRun = parts.firstOrNull { it.obj("navigationEndpoint")?.obj("browseEndpoint")?.text("browseId")?.startsWith("UC") == true }
        val albumRun = parts.firstOrNull { it.obj("navigationEndpoint")?.obj("browseEndpoint")?.text("browseId")?.startsWith("MPRE") == true }
        val plain = parts.filter { it.obj("navigationEndpoint") == null }.mapNotNull { it.text("text")?.trim() }
            .filter { it !in kindWords && !duration.matches(it) && !it.contains("visualiza", true) && !it.contains("views", true) && !it.contains("reprodu", true) }
        val fixed = (item["fixedColumns"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonObject)?.obj("musicResponsiveListItemFixedColumnRenderer")?.obj("text")?.displayText()
        }
        val length = parseDuration(fixed.firstOrNull { duration.matches(it.trim()) } ?: parts.mapNotNull { it.text("text") }.firstOrNull { duration.matches(it.trim()) })
        val artist = artistRun?.text("text") ?: plain.firstOrNull().orEmpty()
        val album = albumRun?.text("text") ?: (if (artistRun == null) plain.getOrNull(1) else plain.firstOrNull()).orEmpty()
        return CatalogItem(valid, CatalogKind.SONG, title, subtitle, thumb, artist.trim(), album.trim(), length)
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
