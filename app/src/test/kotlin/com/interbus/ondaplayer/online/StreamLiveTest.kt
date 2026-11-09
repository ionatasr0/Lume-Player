package com.interbus.ondaplayer.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

/** Resolve um stream de verdade e confere que a URL entrega áudio. Só roda com ONDA_CATALOG_LIVE=1. */
class StreamLiveTest {
    @Test fun resolvesAPlayableAudioStreamForAPublicSong() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        val resolver = OnlineStreamResolver()
        val stream = runBlocking { resolver.resolve("dQw4w9WgXcQ") }
        assertTrue("URL vazia", stream.url.startsWith("https://"))
        assertTrue("Sem áudio no tipo ${stream.mimeType}", stream.mimeType.startsWith("audio/"))
        assertTrue("Stream já expirado", stream.expiresAtMs > System.currentTimeMillis())
        val connection = URL(stream.url).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", stream.userAgent)
        connection.setRequestProperty("Range", "bytes=0-4095")
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        val code = connection.responseCode
        val bytes = runCatching { connection.inputStream.use { it.readBytes() } }.getOrDefault(ByteArray(0))
        connection.disconnect()
        assertTrue("A URL do stream respondeu HTTP $code", code in 200..299)
        assertTrue("A URL do stream não entregou bytes", bytes.isNotEmpty())
        println("ONDA_LIVE_STREAM mime=${stream.mimeType} bitrate=${stream.bitrate} bytes=${bytes.size} http=$code")
    }
}
