package com.interbus.ondaplayer.online

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.EOFException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineDataSourceTest {
    private val payload = ByteArray(21) { it.toByte() }
    private val requests = mutableListOf<DataSpec>()
    private var truncate = false
    private val upstream = DataSource.Factory {
        object : DataSource {
            private var pos = 0
            private var end = 0
            private var uri: Uri? = null
            override fun open(spec: DataSpec): Long {
                requests += spec
                uri = spec.uri
                pos = spec.position.toInt()
                end = if (spec.length < 0) payload.size else minOf(payload.size, pos + spec.length.toInt())
                if (truncate) end = minOf(end, pos + 2)
                return (end - pos).toLong()
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (pos == end) return C.RESULT_END_OF_INPUT
                val count = minOf(length, end - pos)
                payload.copyInto(buffer, offset, pos, pos + count)
                pos += count
                return count
            }
            override fun getUri() = uri
            override fun addTransferListener(listener: TransferListener) = Unit
            override fun close() = Unit
        }
    }
    private fun source() = OnlineStreamDataSource(upstream, OnlineStreamResolver(extract = { _, _ -> extractedFixture() }))
    private fun spec(position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()) = DataSpec.Builder()
        .setUri(OnlineIds.streamUri("dQw4w9WgXcQ")).setPosition(position).setLength(length).build()
    private fun drain(source: DataSource): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(5)
        while (true) {
            val read = source.read(buffer, 0, buffer.size)
            if (read < 0) break
            bytes.write(buffer, 0, read)
        }
        return bytes.toByteArray()
    }

    @Test fun boundedChunksDeliverWholeFileWithoutPrematureEof() {
        val source = source()
        assertEquals(21L, source.open(spec()))
        assertArrayEquals(payload, drain(source))
        assertEquals(listOf(0L, 8L, 16L), requests.map { it.position })
        assertEquals(listOf(8L, 8L, 5L), requests.map { it.length })
        assertEquals("test-client", requests.first().httpRequestHeaders["User-Agent"])
        assertEquals(OnlineIds.streamUri("dQw4w9WgXcQ"), source.uri)
        source.close()
    }

    @Test fun forwardAndBackwardSeekReopensAtRequestedPosition() {
        val source = source()
        for (position in listOf(12L, 3L)) {
            source.open(spec(position))
            assertArrayEquals(payload.copyOfRange(position.toInt(), payload.size), drain(source))
            source.close()
        }
        assertEquals(listOf(12L, 20L, 3L, 11L, 19L), requests.map { it.position })
    }

    @Test fun finiteReadAndEndOfFileAreRespected() {
        val source = source()
        assertEquals(4L, source.open(spec(17, 100)))
        assertArrayEquals(payload.copyOfRange(17, 21), drain(source))
        source.close()
        assertEquals(0L, source.open(spec(21)))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(1), 0, 1))
        source.close()
    }

    @Test fun truncatedRangeFailsInsteadOfSilentlyFinishingTrack() {
        truncate = true
        val source = source()
        source.open(spec())
        assertThrows(EOFException::class.java) { drain(source) }
        source.close()
    }

    @Test fun localUrisBypassExtractionAndChunking() {
        val resolver = OnlineStreamResolver(extract = { _, _ -> error("Local track reached online extraction") })
        val source = OnlineStreamDataSource(upstream, resolver)
        val local = DataSpec.Builder().setUri("content://media/external/audio/media/42").build()
        source.open(local)
        assertArrayEquals(payload, drain(source))
        assertEquals(1, requests.size)
        assertEquals(local.uri, requests.single().uri)
        source.close()
    }
}
