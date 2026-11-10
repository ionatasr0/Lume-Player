package com.interbus.ondaplayer.online

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** Real network + Media3 demux/seek. Does not claim device decoding or audible playback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class StreamLiveTest {
    @Test fun referenceTrackTransfersAudioAndSeeks() = live("dQw4w9WgXcQ")

    @Test fun bonJoviTransfersAudioAndSeeks() = live("vx2u5uUu3DE")

    @Test fun iriasTransfersAudioAndSeeksWhenPresentInPublicCatalog() {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        val match = runBlocking {
            MusicCatalog().use { catalog ->
                catalog.search("live my life IRIAS", CatalogFilter.SONGS).items.firstOrNull {
                    it.title.equals("live my life", ignoreCase = true) &&
                        (it.artist + " " + it.description).contains("IRIAS", ignoreCase = true)
                }
            }
        }
        // Availability is reported separately; never silently substitute another song.
        assumeTrue("IRIAS não encontrado no catálogo público", match != null)
        live(requireNotNull(match).id)
    }

    private fun live(videoId: String) {
        assumeTrue(System.getenv("ONDA_CATALOG_LIVE") == "1")
        var phase = "resolve"
        try {
            // O mesmo resolvedor do app, com a contraparte em áudio para videoclipes bloqueados.
            val resolver = OnlineStreamResolver(counterpart = OnlineCounterpart::lookup)
            val stream = runBlocking { resolver.resolve(videoId) }
            assertTrue(stream.mimeType.startsWith("audio/"))
            assertTrue(stream.durationMs > 0)
            assertFalse(stream.title.isNullOrBlank())
            val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(15_000).setReadTimeoutMs(15_000)
            val source = OnlineStreamDataSource(http, resolver)
            val uri = OnlineIds.streamUri(videoId)
            val bytes = ByteArrayOutputStream()
            phase = "transfer"
            try {
                source.open(DataSpec.Builder().setUri(uri).build())
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val count = source.read(buffer, 0, buffer.size)
                    if (count < 0) break
                    assertTrue("Resposta maior que o limite do teste", bytes.size() + count <= 64 * 1024 * 1024)
                    bytes.write(buffer, 0, count)
                }
            } finally { source.close() }
            val audio = bytes.toByteArray()
            assertTrue("Nenhum áudio transferido", audio.size > 32768)
            stream.contentLength?.let { assertEquals(it, audio.size.toLong()) }
            // Reconnect at distinct ranges and compare actual bytes, including a backward seek.
            phase = "ranges"
            for (position in listOf(audio.size / 2L, 0L, audio.size - 4096L)) {
                val range = ByteArrayOutputStream()
                try {
                    source.open(DataSpec.Builder().setUri(uri).setPosition(position).setLength(4096).build())
                    val buffer = ByteArray(4096)
                    while (true) {
                        val count = source.read(buffer, 0, buffer.size)
                        if (count < 0) break
                        range.write(buffer, 0, count)
                    }
                } finally { source.close() }
                assertArrayEquals("Intervalo incorreto", audio.copyOfRange(position.toInt(), position.toInt() + 4096), range.toByteArray())
            }
            phase = "demux_and_seek"
            val samples = verifyMedia3AudioAndSeek(audio)
            // Diagnostic A/B: same extracted URL and headers, with only the bounded Range removed.
            // Failure here is evidence about the former transport contract, not a passing playback test.
            phase = "compare_unbounded"
            val unbounded = http.createDataSource()
            var unboundedCode = 0
            var unboundedBytes = 0
            try {
                unbounded.open(DataSpec.Builder().setUri(stream.url).setHttpRequestHeaders(stream.headers).build())
                unboundedCode = unbounded.responseCode
                unboundedBytes = maxOf(0, unbounded.read(ByteArray(4096), 0, 4096))
            } catch (failure: HttpDataSource.InvalidResponseCodeException) {
                unboundedCode = failure.responseCode
            } catch (_: java.io.IOException) {
                // Keep network exception details out of test reports.
            } finally { runCatching { unbounded.close() } }
            try {
                source.open(DataSpec.Builder().setUri(uri).setLength(4096).build())
                assertTrue("Intervalo recusado após comparação", source.read(ByteArray(4096), 0, 4096) > 0)
            } finally { source.close() }
            println("ONDA_LIVE_STREAM_COMPARE track=$videoId client=${stream.clientName} " +
                "unboundedHttp=$unboundedCode unboundedBytes=$unboundedBytes boundedBeforeAndAfter=true")
            // URL renewal uses another real extraction and a new real HTTP open.
            phase = "renew"
            resolver.invalidate(videoId)
            try {
                source.open(DataSpec.Builder().setUri(uri).setLength(4096).build())
                assertTrue(source.read(ByteArray(4096), 0, 4096) > 0)
            } finally { source.close() }
            println("ONDA_LIVE_STREAM track=$videoId client=${stream.clientName} transport=direct mime=${stream.mimeType} " +
                "bytes=${audio.size} samples=$samples ranges=3 seeks=2 renewed=true androidPlayback=false")
        } catch (failure: Throwable) {
            // JUnit XML and CI logs must never serialize a signed media URL through a nested cause.
            if (failure is org.junit.AssumptionViolatedException) throw failure
            val category = (failure as? OnlineStreamException)?.category ?: failure.javaClass.simpleName
            val code = (failure as? HttpDataSource.InvalidResponseCodeException)?.responseCode ?: 0
            // Só palavras fixas e ids públicos: como terminou a busca da versão em áudio.
            OnlineCounterpart.outcomes[videoId]?.let { println("ONDA_LIVE_STREAM_COUNTERPART track=$videoId outcome=$it") }
            throw AssertionError("ONDA_LIVE_STREAM track=$videoId phase=$phase category=$category http=$code")
        }
    }

    private fun verifyMedia3AudioAndSeek(audio: ByteArray): Int {
        val memory = ByteArrayDataSource(audio)
        val uri = "memory:///audio"
        fun input(position: Long): DefaultExtractorInput {
            memory.close()
            memory.open(DataSpec.Builder().setUri(uri).setPosition(position).build())
            return DefaultExtractorInput(memory, position, audio.size.toLong())
        }
        var current = input(0)
        val extractor = DefaultExtractorsFactory().createExtractors().firstOrNull { candidate ->
            try { candidate.sniff(current) } catch (_: java.io.IOException) { false }
            finally { current.resetPeekPosition() }
        } ?: throw AssertionError("Container de áudio não reconhecido pelo Media3")
        var samples = 0
        var seekMap: SeekMap? = null
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = object : TrackOutput by DiscardingTrackOutput() {
                private var audioTrack = false
                override fun format(format: Format) { audioTrack = format.sampleMimeType.orEmpty().startsWith("audio/") }
                override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
                    if (audioTrack) {
                        assertNull("Áudio protegido não é aceito neste teste", cryptoData)
                        assertTrue(size > 0)
                        samples++
                    }
                }
            }
            override fun endTracks() = Unit
            override fun seekMap(map: SeekMap) { seekMap = map }
        })
        val holder = PositionHolder()
        fun readSamples() {
            val target = samples + 120
            var reads = 0
            while (samples < target && reads++ < 50_000) {
                when (extractor.read(current, holder)) {
                    Extractor.RESULT_SEEK -> current = input(holder.position)
                    Extractor.RESULT_END_OF_INPUT -> break
                }
            }
            assertTrue("Media3 não extraiu amostras de áudio suficientes", samples >= target)
        }
        try {
            readSamples()
            val map = requireNotNull(seekMap)
            assertTrue("Áudio sem seek", map.isSeekable)
            assertTrue(map.durationUs > 0)
            for (time in listOf(map.durationUs / 2, map.durationUs / 4)) {
                val point = map.getSeekPoints(time).first
                extractor.seek(point.position, point.timeUs)
                current = input(point.position)
                readSamples()
            }
            return samples
        } finally { extractor.release(); memory.close() }
    }
}
