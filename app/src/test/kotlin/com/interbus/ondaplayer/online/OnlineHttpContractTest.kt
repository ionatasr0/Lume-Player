package com.interbus.ondaplayer.online

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

/** Local HTTP server verifies Media3's actual Range/header behavior; this is not a live-stream proof. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineHttpContractTest {
    @Test fun media3SendsBoundedRangeAndRequiredHeadersAcrossChunks() {
        val requests = mutableListOf<String>()
        val payload = ByteArray(21) { it.toByte() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/audio") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            synchronized(requests) { requests += range.orEmpty() + ":" + exchange.requestHeaders.getFirst("User-Agent") }
            val match = Regex("bytes=(\\d+)-(\\d+)").matchEntire(range.orEmpty())!!
            val start = match.groupValues[1].toInt()
            val end = match.groupValues[2].toInt()
            val bytes = payload.copyOfRange(start, end + 1)
            exchange.responseHeaders.add("Content-Type", "audio/mp4")
            exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${payload.size}")
            exchange.sendResponseHeaders(206, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val http = DefaultHttpDataSource.Factory()
            val routed = DataSource.Factory {
                val delegate = http.createDataSource()
                object : HttpDataSource by delegate {
                    override fun open(dataSpec: DataSpec): Long = delegate.open(dataSpec.withUri(Uri.parse("http://127.0.0.1:${server.address.port}/audio")))
                }
            }
            val source = OnlineStreamDataSource(routed, OnlineStreamResolver(extract = { _, _ -> extractedFixture() }))
            val output = java.io.ByteArrayOutputStream()
            try {
                source.open(DataSpec.Builder().setUri(OnlineIds.streamUri("dQw4w9WgXcQ")).build())
                val buffer = ByteArray(4)
                while (true) {
                    val count = source.read(buffer, 0, buffer.size)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            } finally { source.close() }
            assertArrayEquals(payload, output.toByteArray())
            assertEquals(listOf("bytes=0-7:test-client", "bytes=8-15:test-client", "bytes=16-20:test-client"), requests)
        } finally { server.stop(0) }
    }

    @Test fun forbiddenHttpInvalidatesCacheAndExcludesRejectedClient() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/audio") { exchange -> exchange.sendResponseHeaders(403, -1); exchange.close() }
        server.start()
        var excluded = emptySet<String>()
        val resolver = OnlineStreamResolver(extract = { _, clients ->
            excluded = clients
            if (clients.isEmpty()) extractedFixture() else extractedFixture().copy(clientName = "IOS", profileId = "IOS")
        })
        try {
            val http = DefaultHttpDataSource.Factory()
            val routed = DataSource.Factory {
                val delegate = http.createDataSource()
                object : HttpDataSource by delegate {
                    override fun open(dataSpec: DataSpec): Long = delegate.open(dataSpec.withUri(Uri.parse("http://127.0.0.1:${server.address.port}/audio")))
                }
            }
            val source = OnlineStreamDataSource(routed, resolver)
            try {
                val failure = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) {
                    source.open(DataSpec.Builder().setUri(OnlineIds.streamUri("dQw4w9WgXcQ")).build())
                }
                assertEquals(OnlineIds.streamUri("dQw4w9WgXcQ"), failure.dataSpec.uri)
                assertNull(failure.cause)
                assertTrue(failure.responseBody.isEmpty())
                assertFalse(failure.toString().contains("private"))
            } finally { source.close() }
            assertNull(resolver.cached("dQw4w9WgXcQ"))
            resolver.resolveBlocking("dQw4w9WgXcQ")
            assertTrue("Rejected client must not be reused", "ANDROID_VR" in excluded)
        } finally { server.stop(0) }
    }
}
