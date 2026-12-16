package com.interbus.ondaplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import com.interbus.ondaplayer.online.OnlineStreamException
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal fun Throwable.onlineCauses(): List<Throwable> = generateSequence(this) { it.cause }.take(12).toList()

internal data class OnlineRetry(val delayMs: Long, val renew: Boolean = false, val excludeClient: Boolean = false)

@OptIn(UnstableApi::class)
internal fun onlineRetry(error: PlaybackException, attempts: Int, nowMs: Long = System.currentTimeMillis()): OnlineRetry? {
    if (attempts >= NETWORK_ATTEMPTS || error.errorCode in 3000..4999 || error.errorCode in 6000..6999) return null
    val causes = error.onlineCauses()
    val http = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    // Recusas do servidor desistem cedo; queda de rede merece mais paciência.
    if (http != null && attempts >= 2) return null
    if (http != null) return when (http.responseCode) {
        403 -> OnlineRetry(500, renew = true, excludeClient = true)
        410 -> OnlineRetry(500, renew = true)
        429 -> {
            val value = http.headerFields.entries.firstOrNull { it.key.equals("Retry-After", true) }?.value?.firstOrNull()
            val seconds = value?.toLongOrNull()?.takeIf { it >= 0 }
            val retryMs = seconds?.let { if (it > 120) return null else it * 1000 }
                ?: value?.let { runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - nowMs }.getOrNull() }
                ?: 30_000L
            if (retryMs > 120_000) null else OnlineRetry(maxOf(5_000, retryMs))
        }
        in 500..599 -> OnlineRetry(1_000L shl attempts)
        else -> null
    }
    val extraction = causes.filterIsInstance<OnlineStreamException>().firstOrNull()
    if (extraction != null) return when (extraction.category) {
        "NETWORK" -> OnlineRetry(networkDelayMs(attempts))
        "RATE_LIMITED" -> if (attempts < 2) OnlineRetry(30_000) else null
        "EXPIRED" -> if (attempts < 2) OnlineRetry(500, renew = true) else null
        "FORMAT_CHANGED" -> if (attempts < 2) OnlineRetry(500) else null
        else -> null
    }
    return if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
        causes.any { it is IOException }) OnlineRetry(networkDelayMs(attempts)) else null
}

private const val NETWORK_ATTEMPTS = 6

private fun networkDelayMs(attempts: Int): Long = minOf(1_000L shl attempts, 15_000L)

/** Falha que vale retomar assim que a internet voltar: de rede, sem recusa do servidor. */
@OptIn(UnstableApi::class)
internal fun resumesOnNetwork(error: PlaybackException): Boolean =
    error.onlineCauses().none { it is HttpDataSource.InvalidResponseCodeException } && onlineRetry(error, 0) != null
