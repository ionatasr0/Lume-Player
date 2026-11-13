package com.interbus.ondaplayer.online

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeHttpException
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException

internal class ResolvedStream(
    val videoId: String,
    val url: String,
    val headers: Map<String, String>,
    val mimeType: String,
    val codecs: String?,
    val bitrate: Int,
    val expiresAtMs: Long?,
    val durationMs: Long,
    val contentLength: Long?,
    val itag: Int,
    val clientName: String,
    val profileId: String,
    val requireBoundedRange: Boolean,
    val useRangeChunks: Boolean,
    val rangeChunkSizeBytes: Long,
    val title: String? = null,
    val artist: String? = null,
    /** De onde o áudio veio: o próprio videoId, ou a contraparte "música" da mesma gravação. */
    val audioVideoId: String = videoId,
) {
    val fromCounterpart: Boolean get() = audioVideoId != videoId

    /** O mesmo stream, servido para o item da fila [requestedId] (a contraparte toca no lugar dele). */
    fun servedAs(requestedId: String): ResolvedStream = ResolvedStream(
        requestedId, url, headers, mimeType, codecs, bitrate, expiresAtMs, durationMs, contentLength, itag,
        clientName, profileId, requireBoundedRange, useRangeChunks, rangeChunkSizeBytes, title, artist, audioVideoId = videoId,
    )

    override fun toString() = "ResolvedStream(client=$clientName, mime=$mimeType, transport=direct, counterpart=$fromCounterpart)"
}

class OnlineStreamException(
    message: String,
    val category: String = "NO_PLAYABLE_STREAM",
) : IOException(message)

/** Separate anonymous extraction session; the catalog keeps its existing session and item identities. */
private object OnlineExtraction {
    private val http by lazy {
        HttpClient(OkHttp) {
            followRedirects = false
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 8_000
                socketTimeoutMillis = 12_000
            }
        }
    }
    private val innerTube by lazy { InnerTube(http) }
    private val extractor by lazy {
        val store = RemotePlayerConfigStore(http, PlayerConfigRepository.disabled())
        val cipher = YouTubeCipherService(http, store)
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(http, innerTube, store, cipherService = cipher),
            cipherService = cipher,
            innerTube = innerTube,
        )
    }

    @Volatile private var appliedCookie: String? = null

    /**
     * Com a conta conectada, a extração usa a sessão do próprio usuário (clientes logados), o que
     * evita recusas que o modo anônimo sofre. Sem conta, segue anônima como antes.
     */
    @Synchronized
    private fun syncAccount() {
        val cookie = com.interbus.ondaplayer.data.AccountStore.cookie
        if (cookie == appliedCookie) return
        innerTube.cookie = cookie
        appliedCookie = cookie
    }

    suspend fun extract(videoId: String, excluded: Set<String>): ExtractedStream? = syncAccount().let { extractor.extract(
        videoId = videoId,
        // The native progressive source supports direct audio and bounded byte ranges.
        // Negotiate capabilities before selection: never send SABR/UMP or an HLS manifest to it.
        hints = ContentHints(wantVideo = false).withStreamCapabilities(
            allowHls = false, allowSabr = false, allowBoundedRange = true,
        ),
        excludedClients = excluded,
        audioQuality = if (OnlineQuality.current() == com.interbus.ondaplayer.data.StreamQuality.Low) AudioQuality.LOW else AudioQuality.HIGH,
    ) }
}

internal class OnlineStreamResolver(
    private val extract: suspend (String, Set<String>) -> ExtractedStream? = OnlineExtraction::extract,
    private val now: () -> Long = System::currentTimeMillis,
    /**
     * Contraparte "música ⇄ vídeo" da mesma gravação no catálogo. Videoclipes de gravadora costumam
     * ser bloqueados para clientes anônimos; a versão só de áudio da mesma faixa, não.
     * Nulo nos testes que não querem rede; o app usa [OnlineCounterpart.lookup].
     */
    private val counterpart: (suspend (String) -> String?)? = null,
) {
    private val mutex = Mutex()
    private val cache = linkedMapOf<String, ResolvedStream>()
    private data class Rejected(val clients: Set<String>, val until: Long)
    private val rejected = linkedMapOf<String, Rejected>()
    private var activeVideoId: String? = null
    private var activeGeneration = 0L

    @Synchronized fun cached(videoId: String): ResolvedStream? = cache[videoId]?.takeIf {
        it.expiresAtMs?.let { expiry -> expiry - now() > SAFETY_MS } == true
    }

    @Synchronized fun invalidate(videoId: String, excludeClient: Boolean = false, expected: ResolvedStream? = null) {
        val cached = cache[videoId]
        val stream = expected ?: cached
        val appliesToCurrent = expected == null || cached == null || cached === expected
        if (expected == null || cached === expected) cache.remove(videoId)
        if (activeVideoId == videoId && appliesToCurrent) activeGeneration++
        if (excludeClient && stream != null) {
            val clients = rejected[videoId]?.takeIf { it.until > now() }?.clients.orEmpty()
            rejected[videoId] = Rejected(clients + stream.profileId + stream.clientName, now() + 300_000)
        }
        trim()
    }

    suspend fun resolve(videoId: String): ResolvedStream = withContext(Dispatchers.IO) {
        if (!Regex("[A-Za-z0-9_-]{11}").matches(videoId)) throw OnlineStreamException("ID inválido")
        mutex.withLock {
            cached(videoId)?.let { return@withLock it }
            val (generation, excluded) = synchronized(this@OnlineStreamResolver) {
                activeVideoId = videoId
                activeGeneration to rejected[videoId]?.takeIf { it.until > now() }?.clients.orEmpty()
            }
            val started = now()
            try {
                val stream = try {
                    extractOnce(videoId, excluded)
                } catch (failure: StreamResolveException) {
                    // Recusa definitiva (ex.: videoclipe bloqueado): tenta uma vez a mesma gravação em áudio.
                    val alternate = if (failure.reason.name in OnlineAvailability.TERMINAL) {
                        runCatching { counterpart?.invoke(videoId) }.getOrNull()?.takeIf { it != videoId && OnlineIds.isValidVideoId(it) }
                    } else null
                    if (alternate == null) throw failure
                    currentCoroutineContext().ensureActive()
                    try {
                        extractOnce(alternate, emptySet()).servedAs(videoId).also {
                            OnlineDiagnostics.record(videoId, it.clientName, it.mimeType, "counterpart")
                        }
                    } catch (_: StreamResolveException) {
                        throw failure
                    } catch (_: OnlineStreamException) {
                        throw failure
                    }
                }
                synchronized(this@OnlineStreamResolver) {
                    if (activeGeneration != generation) {
                        throw OnlineStreamException("Extração invalidada", "CANCELLED")
                    }
                    cache[videoId] = stream
                    trim()
                }
                OnlineDiagnostics.record(videoId, stream.clientName, stream.mimeType,
                    if (stream.fromCounterpart) "resolved_counterpart" else "resolved", elapsedMs = now() - started)
                OnlineAvailability.clear(videoId)
                stream
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: StreamResolveException) {
                // Do not retain the original cause: third-party network messages may include signed URLs.
                val http = generateSequence<Throwable>(failure) { it.cause }.take(12)
                    .filterIsInstance<InnerTubeHttpException>().firstOrNull()?.status?.value
                val category = when (http) {
                    429 -> "RATE_LIMITED"
                    401, 403 -> "AUTHORIZATION_REQUIRED"
                    else -> failure.reason.name
                }
                OnlineDiagnostics.record(videoId, category = category, http = http,
                    attempt = failure.diagnostics?.attempts?.size ?: 1, elapsedMs = now() - started)
                // O player pula esta faixa em vez de travar tentando prepará-la.
                OnlineAvailability.markUnavailable(videoId, category, now())
                throw OnlineStreamException("Extração indisponível", category)
            } catch (failure: OnlineStreamException) {
                OnlineAvailability.markUnavailable(videoId, failure.category, now())
                throw failure
            } catch (_: Exception) {
                OnlineDiagnostics.record(videoId, category = "NETWORK", elapsedMs = now() - started)
                throw OnlineStreamException("Falha ao consultar stream", "NETWORK")
            } finally {
                synchronized(this@OnlineStreamResolver) { activeVideoId = null }
            }
        }
    }

    fun resolveBlocking(videoId: String): ResolvedStream = runBlocking { resolve(videoId) }

    /** Uma extração, já validada e convertida; lança StreamResolveException ou OnlineStreamException. */
    private suspend fun extractOnce(id: String, excluded: Set<String>): ResolvedStream {
        val result = extract(id, excluded) ?: throw OnlineStreamException("Sem áudio disponível")
        if (result.profileId in excluded || result.clientName in excluded) {
            // Clientes recusados ficam de fora só por alguns minutos: não é indisponibilidade definitiva.
            throw OnlineStreamException("Sem cliente alternativo disponível", "CLIENT_EXCLUDED")
        }
        currentCoroutineContext().ensureActive()
        return result.toResolvedStream(id, now())
    }

    private fun trim() {
        while (cache.size > 128) cache.remove(cache.keys.first())
        rejected.entries.removeAll { it.value.until <= now() }
        while (rejected.size > 128) rejected.remove(rejected.keys.first())
    }

    companion object { const val SAFETY_MS = 90_000L }
}

@OptIn(ExperimentalSabrApi::class)
internal fun ExtractedStream.toResolvedStream(expectedId: String, nowMs: Long): ResolvedStream {
    if (videoId != expectedId) throw OnlineStreamException("Resposta de outra faixa")
    if (sabrBootstrap != null || sabrVideoBootstrap != null || !mimeType.orEmpty().startsWith("audio/")) {
        throw OnlineStreamException("Transporte não suportado", "UNSUPPORTED_TRANSPORT")
    }
    val parsed = runCatching { Url(audioUrl) }.getOrNull()
    if (parsed == null || parsed.protocol != URLProtocol.HTTPS || parsed.port != 443 ||
        parsed.user != null || parsed.password != null || parsed.encodedPath != "/videoplayback" ||
        !(parsed.host == "googlevideo.com" || parsed.host.endsWith(".googlevideo.com") ||
            parsed.host == "youtube.com" || parsed.host.endsWith(".youtube.com"))) {
        throw OnlineStreamException("URL de áudio inválida")
    }
    val expiry = expiresAt?.toEpochMilliseconds()
    if (expiry != null && expiry - nowMs <= OnlineStreamResolver.SAFETY_MS) {
        throw OnlineStreamException("Stream expirado", "EXPIRED")
    }
    if ((requireBoundedRange || useRangeChunks) && (rangeChunkSizeBytes <= 0 || contentLengthBytes == null || contentLengthBytes!! <= 0)) {
        throw OnlineStreamException("Intervalos sem tamanho válido")
    }
    return ResolvedStream(
        videoId, audioUrl, headers.filterKeys { !it.equals("Range", true) && !it.equals("Accept-Encoding", true) }.toMap(),
        mimeType.orEmpty().substringBefore(';'), codecs, bitrate ?: 0, expiry,
        (mediaMetadata?.durationSeconds ?: 0) * 1000, contentLengthBytes, itag, clientName, profileId,
        requireBoundedRange, useRangeChunks, rangeChunkSizeBytes, mediaMetadata?.title, mediaMetadata?.author,
    )
}
