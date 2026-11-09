package com.interbus.ondaplayer.online

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import java.util.zip.GZIPInputStream
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.statement.bodyAsText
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

private const val QUERY = "The Cardigans"
private val allowedFields = setOf(
    "context", "client", "clientName", "clientVersion", "gl", "hl", "userAgent", "platform",
    "osName", "osVersion", "deviceMake", "deviceModel", "androidSdkVersion", "query", "params",
    "request", "user", "lockedSafetyMode", "useSsl", "internalExperimentFlags",
)
private val safeHeaders = setOf(
    "content-type", "content-length", "content-encoding", "accept", "accept-language",
    "accept-encoding", "origin", "x-origin", "referer", "user-agent", "x-goog-api-format-version",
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

private fun client(label: String, encodeDefaults: Boolean, explicitNulls: Boolean) = HttpClient(OkHttp) {
    followRedirects = false
    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            this.encodeDefaults = encodeDefaults
            this.explicitNulls = explicitNulls
        })
    }
    install(HttpTimeout) {
        requestTimeoutMillis = 12_000
        connectTimeoutMillis = 7_000
        socketTimeoutMillis = 10_000
    }
    engine {
        config {
            addNetworkInterceptor { chain ->
                val original = chain.request()
                val request = if (label == "gl-only-header-control" && original.url.encodedPath == "/youtubei/v1/search") {
                    original.newBuilder().header("Accept-Language", "en").build()
                } else original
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

private suspend fun direct(
    label: String,
    encodeDefaults: Boolean,
    explicitNulls: Boolean,
    profile: YouTubeClient = YouTubeClient.WEB_REMIX,
    locale: YouTubeLocale? = null,
) {
    client(label, encodeDefaults, explicitNulls).use { http ->
        val tube = InnerTube(http)
        try {
            if (locale != null) tube.locale = locale
            val response = tube.search(profile, query = QUERY, setLogin = false)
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

private suspend fun onda(label: String, encodeDefaults: Boolean, explicitNulls: Boolean) {
    MusicCatalog(client(label, encodeDefaults, explicitNulls)).use { catalog ->
        try {
            val page = catalog.search(QUERY, CatalogFilter.ALL)
            println("ONDA_RESULT $label 200 parsed=${page.items.size} playable=${page.items.count { it.playerSelection()?.videoId != null }}")
        } catch (error: InnerTubeHttpException) {
            println("ONDA_RESULT $label ${error.status.value}")
        } catch (error: Exception) {
            println("ONDA_RESULT $label exception=${error::class.simpleName}")
        }
    }
}

fun main() = runBlocking {
    direct("baseline", true, false, locale = YouTubeLocale(gl = "", hl = "en"))
    direct("gl-only", true, false, locale = YouTubeLocale(gl = "US", hl = "en"))
    direct("gl-only-header-control", true, false, locale = YouTubeLocale(gl = "US", hl = "en"))
    direct("hl-only", true, false, locale = YouTubeLocale(gl = "", hl = "pt-BR"))
    direct("br-gl-only", true, false, locale = YouTubeLocale(gl = "BR", hl = "en"))
}
