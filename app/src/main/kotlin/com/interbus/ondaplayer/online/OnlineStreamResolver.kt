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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Cliente HTTP compartilhado pelas consultas online que não passam pelo InnerTubeX. */
internal object OnlineHttp {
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

/** Um stream de áudio resolvido: URL direta, tipo, e até quando vale. */
internal data class ResolvedStream(
    val videoId: String,
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val expiresAtMs: Long,
    val durationMs: Long,
    val userAgent: String,
    val title: String? = null,
    val artist: String? = null,
)

class OnlineStreamException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Clientes do InnerTube que devolvem URLs de áudio diretas (sem cifra de assinatura).
 * A ordem importa: o primeiro que responder com um stream tocável ganha.
 */
internal enum class StreamClient(
    val clientName: String,
    val clientVersion: String,
    val clientId: Int,
    val userAgent: String,
    val device: Map<String, String>,
) {
    ANDROID_VR(
        "ANDROID_VR", "1.62.27", 28,
        "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        mapOf("deviceMake" to "Oculus", "deviceModel" to "Quest 3", "osName" to "Android", "osVersion" to "12L", "androidSdkVersion" to "32"),
    ),
    IOS(
        "IOS", "20.11.6", 5,
        "com.google.ios.youtube/20.11.6 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
        mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2.22D82"),
    ),
}

/**
 * Descobre a URL de áudio de uma música online pelo endpoint `player` do InnerTube.
 * Guarda o resultado até perto da expiração, para a fila não refazer a consulta a cada seek.
 */
internal class OnlineStreamResolver(
    private val http: HttpClient = OnlineHttp.client,
    private val endpoint: String = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
    private val clients: List<StreamClient> = StreamClient.entries,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val cache = ConcurrentHashMap<String, ResolvedStream>()

    fun cached(videoId: String): ResolvedStream? =
        cache[videoId]?.takeIf { it.expiresAtMs - now() > SAFETY_MS }

    fun invalidate(videoId: String) { cache.remove(videoId) }

    suspend fun resolve(videoId: String): ResolvedStream {
        cached(videoId)?.let { return it }
        var last: Exception? = null
        for (client in clients) {
            try {
                val stream = fetch(client, videoId)
                cache[videoId] = stream
                return stream
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                last = failure
            }
        }
        throw last ?: OnlineStreamException("Nenhum cliente respondeu para $videoId")
    }

    /** Para quem não está em uma corrotina (a fonte de dados do ExoPlayer). */
    fun resolveBlocking(videoId: String): ResolvedStream = runBlocking { resolve(videoId) }

    private suspend fun fetch(client: StreamClient, videoId: String): ResolvedStream {
        val locale = Locale.getDefault()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", client.clientName)
                    put("clientVersion", client.clientVersion)
                    put("hl", locale.language.ifBlank { "pt" })
                    put("gl", locale.country.ifBlank { "BR" })
                    put("userAgent", client.userAgent)
                    client.device.forEach { (key, value) ->
                        if (key == "androidSdkVersion") put(key, value.toInt()) else put(key, value)
                    }
                }
            }
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            putJsonObject("playbackContext") {
                putJsonObject("contentPlaybackContext") { put("html5Preference", "HTML5_PREF_WANTS") }
            }
        }
        val response = http.post(endpoint) {
            contentType(ContentType.Application.Json)
            header("User-Agent", client.userAgent)
            header("X-YouTube-Client-Name", client.clientId.toString())
            header("X-YouTube-Client-Version", client.clientVersion)
            header("Origin", "https://www.youtube.com")
            setBody(body.toString())
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw OnlineStreamException("O player devolveu HTTP ${response.status.value} (${client.clientName})")
        }
        return withContext(Dispatchers.Default) { StreamParser.parse(text, videoId, client.userAgent, now()) }
    }

    companion object {
        const val SAFETY_MS = 90_000L
    }
}

/** Lê a resposta do `player`: estado de reprodução, formatos de áudio e metadados. */
internal object StreamParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val preferredItags = listOf(141, 140, 251, 250, 249, 139)

    fun parse(text: String, videoId: String, userAgent: String, nowMs: Long): ResolvedStream {
        val root = json.parseToJsonElement(text) as? JsonObject ?: throw OnlineStreamException("Resposta do player inválida")
        val status = root.obj("playabilityStatus")
        val state = status?.text("status")
        if (state != "OK") {
            val reason = status?.text("reason") ?: status?.obj("errorScreen")?.obj("playerErrorMessageRenderer")?.obj("reason")?.displayText()
            throw OnlineStreamException(reason?.takeIf { it.isNotBlank() } ?: "Esta música não está disponível (${state ?: "sem estado"})")
        }
        val details = root.obj("videoDetails")
        if (details?.text("videoId")?.let { it != videoId } == true) {
            throw OnlineStreamException("O player respondeu com outro vídeo")
        }
        val streaming = root.obj("streamingData") ?: throw OnlineStreamException("Sem dados de stream")
        val formats = ((streaming["adaptiveFormats"] as? JsonArray).orEmpty() + (streaming["formats"] as? JsonArray).orEmpty())
            .mapNotNull { it as? JsonObject }
            .filter { it.text("mimeType")?.startsWith("audio/") == true && !it.text("url").isNullOrBlank() }
        if (formats.isEmpty()) throw OnlineStreamException("Nenhum stream de áudio direto nesta resposta")
        val chosen = formats.minWith(
            compareBy<JsonObject> { f -> preferredItags.indexOf(f.int("itag")).let { if (it < 0) Int.MAX_VALUE else it } }
                .thenByDescending { it.int("bitrate") },
        )
        val url = chosen.text("url")!!
        val expireSeconds = Regex("[?&]expire=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()
            ?: streaming.text("expiresInSeconds")?.toLongOrNull()?.let { nowMs / 1000 + it }
        val expiresAt = expireSeconds?.times(1000) ?: (nowMs + 60 * 60 * 1000L)
        val duration = chosen.text("approxDurationMs")?.toLongOrNull()
            ?: details?.text("lengthSeconds")?.toLongOrNull()?.times(1000) ?: 0L
        return ResolvedStream(
            videoId = videoId,
            url = url,
            mimeType = chosen.text("mimeType").orEmpty().substringBefore(';').trim(),
            bitrate = chosen.int("bitrate"),
            expiresAtMs = expiresAt,
            durationMs = duration,
            userAgent = userAgent,
            title = details?.text("title"),
            artist = details?.text("author"),
        )
    }

    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String) = text(key)?.toIntOrNull() ?: 0
    private fun JsonObject.displayText(): String = (this["runs"] as? JsonArray)
        ?.mapNotNull { (it as? JsonObject)?.text("text") }?.joinToString("") ?: text("simpleText").orEmpty()
}
