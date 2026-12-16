package com.interbus.ondaplayer.online

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.common.MediaItem
import java.io.EOFException
import java.io.InterruptedIOException
import java.io.IOException

@OptIn(UnstableApi::class)
internal object OnlineDataSources {
    val resolver = OnlineStreamResolver(counterpart = OnlineCounterpart::lookup)

    fun mediaSourceFactory(context: Context): MediaSource.Factory {
        val local = DefaultMediaSourceFactory(context).setDataSourceFactory(factory(context))
        val online = DefaultMediaSourceFactory(context).setDataSourceFactory(factory(context))
            .setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy() {
                // Queda de rede: o próprio carregamento tenta de novo do ponto onde parou, sem descartar o
                // que já está em buffer. Recusas HTTP e de extração continuam com o PlaybackService.
                override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
                    onlineLoadRetryDelayMs(loadErrorInfo.exception, loadErrorInfo.errorCount)

                override fun getMinimumLoadableRetryCount(dataType: Int): Int = ONLINE_LOAD_RETRIES
            })
        return object : MediaSource.Factory by local {
            override fun createMediaSource(mediaItem: MediaItem): MediaSource =
                (if (OnlineIds.videoId(mediaItem.mediaId) != null) online else local).createMediaSource(mediaItem)
        }
    }

    fun factory(context: Context): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        // Local content:// keeps the original DefaultDataSource path.
        val local = DefaultDataSource.Factory(context, http)
        return DataSource.Factory { OnlineStreamDataSource(local, resolver, http) }
    }

    fun forget(uri: Uri?, excludeClient: Boolean = false) {
        val id = uri?.let(OnlineIds::videoIdOf) ?: return
        resolver.invalidate(id, excludeClient)
    }
}

internal const val ONLINE_LOAD_RETRIES = 8

internal fun onlineLoadRetryDelayMs(failure: IOException, errorCount: Int): Long {
    val transient = when (failure) {
        is HttpDataSource.InvalidResponseCodeException -> false
        is OnlineStreamException -> failure.category == "NETWORK"
        else -> true
    }
    return if (transient && errorCount <= ONLINE_LOAD_RETRIES) minOf(errorCount * 1_000L, 5_000L) else C.TIME_UNSET
}

/** Reopens bounded HTTP ranges without exposing chunk EOF as end of media to ExoPlayer. */
@OptIn(UnstableApi::class)
internal class OnlineStreamDataSource(
    private val localFactory: DataSource.Factory,
    private val streams: OnlineStreamResolver,
    private val httpFactory: DataSource.Factory = localFactory,
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var upstream: DataSource? = null
    private var original: DataSpec? = null
    private var stream: ResolvedStream? = null
    private var position = 0L
    private var remaining = C.LENGTH_UNSET.toLong()
    private var chunkRemaining = C.LENGTH_UNSET.toLong()

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        upstream?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        original = dataSpec
        position = dataSpec.position
        val id = OnlineIds.videoIdOf(dataSpec.uri)
        if (id == null) return newUpstream(localFactory).open(dataSpec)
        stream = resolve(id)
        val total = stream!!.contentLength
        if (total != null && position > total) throw EOFException("Posição fora do áudio")
        remaining = when {
            total != null && dataSpec.length != C.LENGTH_UNSET.toLong() -> minOf(dataSpec.length, total - position)
            total != null -> total - position
            else -> dataSpec.length
        }
        if (remaining == 0L) return 0
        openRange()
        return remaining
    }

    private fun resolve(id: String): ResolvedStream = try {
        streams.resolveBlocking(id)
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("Extração interrompida")
    }

    private fun newUpstream(factory: DataSource.Factory): DataSource = factory.createDataSource().also { source ->
        listeners.forEach(source::addTransferListener)
        upstream = source
    }

    private fun openRange() {
        var resolved = requireNotNull(stream)
        val expiry = resolved.expiresAtMs
        if (expiry != null && expiry - System.currentTimeMillis() <= OnlineStreamResolver.SAFETY_MS) {
            streams.invalidate(resolved.videoId, expected = resolved)
            val fresh = resolve(resolved.videoId)
            if (fresh.itag != resolved.itag || fresh.codecs != resolved.codecs || fresh.mimeType != resolved.mimeType ||
                fresh.contentLength != resolved.contentLength) {
                throw OnlineStreamException("Formato renovado exige reabrir a mídia", "FORMAT_CHANGED")
            }
            resolved = fresh
            stream = resolved
        }
        chunkRemaining = if (resolved.requireBoundedRange || resolved.useRangeChunks) {
            if (remaining == C.LENGTH_UNSET.toLong()) resolved.rangeChunkSizeBytes else minOf(remaining, resolved.rangeChunkSizeBytes)
        } else remaining
        val spec = requireNotNull(original).buildUpon()
            .setUri(Uri.parse(resolved.url))
            .setPosition(position)
            .setLength(chunkRemaining)
            .setFlags(requireNotNull(original).flags and DataSpec.FLAG_ALLOW_GZIP.inv())
            .setHttpRequestHeaders(requireNotNull(original).httpRequestHeaders.filterKeys {
                !it.equals("Range", true) && !it.equals("Accept-Encoding", true)
            } + resolved.headers)
            .build()
        try {
            val source = newUpstream(httpFactory)
            val length = source.open(spec)
            val http = source as? HttpDataSource
            if ((resolved.requireBoundedRange || resolved.useRangeChunks) && http != null) {
                val value = http.responseHeaders.entries.firstOrNull { it.key.equals("Content-Range", true) }?.value?.firstOrNull()
                val range = value?.let { Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(it) }
                if (http.responseCode != 206 || range == null || range.groupValues[1].toLongOrNull() != position ||
                    range.groupValues[2].toLongOrNull() != position + chunkRemaining - 1 ||
                    range.groupValues[3].toLongOrNull() != resolved.contentLength) {
                    throw OnlineStreamException("Servidor ignorou intervalo", "INVALID_RANGE")
                }
            }
            if (position == original?.position) OnlineDiagnostics.record(resolved.videoId, resolved.clientName,
                resolved.mimeType, "OPEN", http = http?.responseCode)
            if (remaining == C.LENGTH_UNSET.toLong() && length != C.LENGTH_UNSET.toLong()) remaining = length
        } catch (failure: Exception) {
            val code = (failure as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            OnlineDiagnostics.record(resolved.videoId, resolved.clientName, resolved.mimeType, "OPEN_FAILED", http = code)
            try { upstream?.close() } catch (_: IOException) { /* Keep the original failure category. */ }
            upstream = null
            throw sanitize(failure)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (stream == null) return requireNotNull(upstream).read(buffer, offset, length)
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (chunkRemaining == 0L) {
            upstream?.close()
            upstream = null
            openRange()
        }
        val requested = if (chunkRemaining == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), chunkRemaining).toInt()
        val read = try { requireNotNull(upstream).read(buffer, offset, requested) }
            catch (failure: IOException) { throw sanitize(failure) }
        if (read == C.RESULT_END_OF_INPUT) {
            if (remaining != C.LENGTH_UNSET.toLong() && remaining > 0) throw EOFException("Áudio interrompido")
            return read
        }
        position += read
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= read
        if (chunkRemaining != C.LENGTH_UNSET.toLong()) chunkRemaining -= read
        return read
    }

    override fun getUri(): Uri? = original?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream?.responseHeaders.orEmpty()
    override fun close() {
        try { upstream?.close() } catch (failure: IOException) {
            if (stream != null) throw sanitize(failure) else throw failure
        } finally {
            upstream = null
            original = null
            stream = null
            remaining = C.LENGTH_UNSET.toLong()
            chunkRemaining = C.LENGTH_UNSET.toLong()
        }
    }

    private fun sanitize(failure: Exception): IOException {
        val code = (failure as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        stream?.let { failed ->
            if (code == 403 || code == 410) streams.invalidate(failed.videoId, excludeClient = code == 403, expected = failed)
        }
        return when (failure) {
        is OnlineStreamException -> failure
        is HttpDataSource.InvalidResponseCodeException -> HttpDataSource.InvalidResponseCodeException(
            failure.responseCode, "HTTP ${failure.responseCode}", null,
            failure.headerFields.filterKeys { it.equals("Retry-After", true) },
            requireNotNull(original), ByteArray(0),
        )
        is HttpDataSource.HttpDataSourceException -> HttpDataSource.HttpDataSourceException(
            "Falha de transferência online", requireNotNull(original), failure.reason, failure.type,
        )
        is InterruptedIOException -> InterruptedIOException("Transferência interrompida")
        else -> IOException("Falha de transferência online")
        }
    }
}
