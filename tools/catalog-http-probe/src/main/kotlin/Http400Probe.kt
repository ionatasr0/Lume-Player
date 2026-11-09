package com.interbus.ondaplayer.online

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import java.util.zip.GZIPInputStream
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.header
import io.ktor.client.request.url
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Request
import okio.Buffer
import java.util.concurrent.TimeUnit

private const val QUERY = "The Cardigans"
private val allowedFields = setOf(
    "context", "client", "clientName", "clientVersion", "gl", "hl", "userAgent", "platform",
    "osName", "osVersion", "deviceMake", "deviceModel", "androidSdkVersion", "query", "params",
    "request", "user", "lockedSafetyMode", "useSsl", "internalExperimentFlags",
)
private val safeHeaders = setOf(
    "content-type", "content-length", "content-encoding", "accept", "accept-language",
    "accept-encoding", "cache-control", "origin", "x-origin", "referer", "user-agent", "x-goog-api-format-version",
    "x-youtube-client-name", "x-youtube-client-version",
)

private fun redact(value: JsonElement): JsonElement = when (value) {
    is JsonObject -> JsonObject(value.mapValues { (key, field) ->
        if (key in allowedFields) redact(field) else JsonPrimitive("[redacted]")
    })
    is JsonArray -> JsonArray(value.map(::redact))
    is JsonPrimitive -> value
}

private fun emptyFields(value: JsonElement, path: String = ""): List<String> = when {
    value == JsonNull -> listOf("$path=null")
    value is JsonObject -> value.flatMap { (key, field) -> emptyFields(field, if (path.isEmpty()) key else "$path.$key") }
    value is JsonArray -> if (value.isEmpty()) listOf("$path=[]") else value.flatMapIndexed { index, field -> emptyFields(field, "$path[$index]") }
    value is JsonPrimitive && value.contentOrNull.isNullOrBlank() -> listOf("$path=blank")
    else -> emptyList()
}

private fun jsonObject(data: String): JsonObject? =
    runCatching { Json.parseToJsonElement(data) as? JsonObject }.getOrNull()

private fun printRequest(label: String, request: Request) {
    val content = request.body ?: return
    if (content.isOneShot() || content.isDuplex()) {
        println("ONDA_REQ $label request body is non-repeatable")
        return
    }
    val buffer = Buffer()
    content.writeTo(buffer)
    val payload = jsonObject(buffer.readUtf8())
    val headers = request.headers.names().associateWith { name ->
        if (name.lowercase() in safeHeaders) request.headers.values(name).joinToString(", ") else "[redacted]"
    }
    println("ONDA_REQ $label ${request.method} ${request.url.host}${request.url.encodedPath}")
    println("ONDA_HEADERS $label " + JsonObject(headers.mapValues { JsonPrimitive(it.value) }))
    println("ONDA_BODY $label " + (payload?.let(::redact) ?: "[invalid JSON]"))
    if (payload != null) println("ONDA_EMPTY $label " + emptyFields(payload).joinToString(", "))
}

private fun client(label: String, metrolist: Boolean = false) = HttpClient(OkHttp) {
    expectSuccess = false
    if (metrolist) {
        install(ContentEncoding) {
            gzip(0.9F)
            deflate(0.8F)
        }
        defaultRequest {
            url("https://music.youtube.com/youtubei/v1/")
            header("Accept", "application/json")
            header("Cache-Control", "no-cache")
        }
    } else followRedirects = false
    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        })
    }
    install(HttpTimeout) {
        requestTimeoutMillis = if (metrolist) 60_000 else 12_000
        connectTimeoutMillis = if (metrolist) 30_000 else 7_000
        socketTimeoutMillis = if (metrolist) 60_000 else 10_000
    }
    engine {
        config {
            if (metrolist) {
                connectionPool(okhttp3.ConnectionPool(10, 5, TimeUnit.MINUTES))
                connectTimeout(30, TimeUnit.SECONDS)
                readTimeout(60, TimeUnit.SECONDS)
                writeTimeout(60, TimeUnit.SECONDS)
                protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
                retryOnConnectionFailure(true)
            }
            addNetworkInterceptor { chain ->
                val request = chain.request()
                val isSearch = request.url.host in setOf("music.youtube.com", "www.youtube.com") &&
                    request.url.encodedPath == "/youtubei/v1/search"
                if (isSearch) printRequest(label, request)
                val response = chain.proceed(request)
                if (isSearch) {
                    val error = if (response.isSuccessful) null else {
                        val bytes = response.peekBody(8192).bytes()
                        val decoded = if (response.header("Content-Encoding").equals("gzip", true)) {
                            runCatching {
                                GZIPInputStream(bytes.inputStream()).use { it.readNBytes(8192).decodeToString() }
                            }.getOrDefault("")
                        } else bytes.decodeToString()
                        jsonObject(decoded)?.get("error") as? JsonObject
                    }
                    val publicError = error.orEmpty().filter { (key, value) ->
                        key in setOf("code", "status", "message") && value is JsonPrimitive
                    }
                    val details = (error?.get("details") as? JsonArray)?.size ?: 0
                    println("ONDA_HTTP $label ${response.code} ${JsonObject(publicError)} details=$details")
                }
                response
            }
        }
    }
}

private suspend fun metrolist() {
    val label = "metrolist-13.7.0"
    client(label, metrolist = true).use { http ->
        val tube = InnerTube(http)
        try {
            tube.locale = YouTubeLocale(gl = "US", hl = "en")
            tube.fetchFreshVisitorData()?.let { tube.visitorData = it }
            val response = tube.search(YouTubeClient.WEB_REMIX, query = QUERY)
            val body = jsonObject(response.bodyAsText())
            println("ONDA_RESULT $label ${response.status.value} keys=${body?.keys}")
        } catch (error: InnerTubeHttpException) {
            println("ONDA_RESULT $label ${error.status.value}")
        } catch (error: Exception) {
            println("ONDA_RESULT $label exception=${error::class.simpleName}")
        } finally {
            tube.close()
        }
    }
}

private suspend fun onda(label: String, filter: CatalogFilter) {
    MusicCatalog(client(label)).use { catalog ->
        try {
            val page = catalog.search(QUERY, filter)
            println("ONDA_RESULT $label 200 parsed=${page.items.size} playable=${page.items.count { it.playerSelection()?.videoId != null }}")
            if (filter in setOf(CatalogFilter.ARTISTS, CatalogFilter.ALBUMS, CatalogFilter.PLAYLISTS)) {
                page.items.firstOrNull()?.let { item ->
                    val details = catalog.browse(item.id)
                    println("ONDA_BROWSE $label kind=${item.kind} entries=${details.items.size}")
                }
            }
        } catch (error: InnerTubeHttpException) {
            println("ONDA_RESULT $label ${error.status.value}")
        } catch (error: Exception) {
            println("ONDA_RESULT $label exception=${error::class.simpleName}")
        }
    }
}

fun main() = runBlocking {
    if (System.getenv("ONDA_PROBE_METROLIST") == "1") {
        metrolist()
    } else {
        onda("onda-fixed-general", CatalogFilter.ALL)
        onda("onda-fixed-songs", CatalogFilter.SONGS)
        onda("onda-fixed-artists", CatalogFilter.ARTISTS)
        onda("onda-fixed-albums", CatalogFilter.ALBUMS)
        onda("onda-fixed-playlists", CatalogFilter.PLAYLISTS)
    }
}
