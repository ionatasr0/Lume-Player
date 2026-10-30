package com.interbus.ondaplayer

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uses actual libFLAC frame JNI, independent reference samples and FFprobe packet boundaries. */
class OndaFlacFrameNativeTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(20)
    private val root = File(System.getProperty("onda.jni.fixtures"))
    private data class Packet(val offset: Int, val size: Int, val sample: Long)
    private fun packets(name: String) = File(root, "$name.frames").readLines().map {
        val p = it.split(','); Packet(p[0].toInt(), p[1].toInt(), p[2].toLong())
    }
    private fun header(bytes: ByteArray) = bytes.copyOf(42).apply { this[4] = 0x80.toByte() }
    private fun direct(bytes: ByteArray) = ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { flip() }
    private fun decodePacket(decoder: OndaFlacFrameDecoder, file: ByteArray, packet: Packet): ByteBuffer {
        // A nonzero input offset exercises JNI direct-buffer bounds and positions.
        val input = ByteBuffer.allocateDirect(packet.size + 9).put(ByteArray(9)).put(file, packet.offset, packet.size)
        input.flip(); input.position(9)
        val output = ByteBuffer.allocateDirect(decoder.info.maximumBlockSize * decoder.bytesPerFrame)
        val decoded = decoder.decode(input, output)
        assertEquals(packet.sample, decoded.firstSample)
        assertEquals(decoded.bytes, output.remaining())
        return output.order(ByteOrder.LITTLE_ENDIAN)
    }
    private fun checkSamples(name: String, decoder: OndaFlacFrameDecoder, packet: Packet, output: ByteBuffer) {
        val raw = File(root, "$name.pcm").readBytes()
        val width = decoder.info.bitsPerSample / 8
        var source = packet.sample.toInt() * decoder.info.channels * width
        if (width == 2) {
            val actual = ByteArray(output.remaining()); output.get(actual)
            assertArrayEquals(raw.copyOfRange(source, source + actual.size), actual)
        } else {
            while (output.hasRemaining()) {
                var value = (raw[source].toInt() and 255) or ((raw[source + 1].toInt() and 255) shl 8) or
                    ((raw[source + 2].toInt() and 255) shl 16)
                if (value and 0x800000 != 0) value = value or -0x1000000
                assertEquals(value.toFloat() / 8388608f, output.float, 0f)
                source += 3
            }
        }
    }
    @Test fun allPcm16BytesAndEveryPcm24SampleAreExact() {
        for (name in listOf("flac-16-44100", "flac-24-48000", "flac-24-96000", "edge16mono", "edge16stereo", "edge24stereo", "edge24six", "edge24eight")) {
            val bytes = File(root, "$name.flac").readBytes()
            var samples = 0L
            OndaFlacFrameDecoder(header(bytes)).use { decoder ->
                for (packet in packets(name)) {
                    val pcm = decodePacket(decoder, bytes, packet)
                    samples += pcm.remaining() / decoder.bytesPerFrame
                    checkSamples(name, decoder, packet, pcm)
                }
                assertEquals(decoder.info.totalSamples, samples)
            }
            println("$name: frame JNI PCM exact, $samples sample frames")
        }
    }
    @Test fun forwardBackwardAndRepeatedFramesHaveNoStalePcm() {
        val name = "flac-24-96000"
        val bytes = File(root, "$name.flac").readBytes()
        val frames = packets(name)
        OndaFlacFrameDecoder(header(bytes)).use { decoder ->
            for (at in listOf(frames.lastIndex, 0, frames.size / 2, 1, frames.lastIndex, 0)) {
                checkSamples(name, decoder, frames[at], decodePacket(decoder, bytes, frames[at]))
            }
        }
    }
    @Test fun crcCorruptionIsNotConvertedToConcealmentSilence() {
        val bytes = File(root, "edge24stereo.flac").readBytes()
        val packet = packets("edge24stereo")[0]
        bytes[packet.offset + 20] = (bytes[packet.offset + 20].toInt() xor 64).toByte()
        OndaFlacFrameDecoder(header(bytes)).use { decoder ->
            try { decodePacket(decoder, bytes, packet); fail("Corrupt frame must fail") }
            catch (_: IOException) { }
        }
    }
    @Test fun boundsAndRepeatedCloseAreSafe() {
        val bytes = File(root, "edge24stereo.flac").readBytes()
        val packet = packets("edge24stereo")[0]
        val decoder = OndaFlacFrameDecoder(header(bytes))
        try {
            try { decoder.decode(direct(bytes.copyOfRange(packet.offset, packet.offset + packet.size)), ByteBuffer.allocateDirect(1)); fail("Expected bounds failure") }
            catch (_: IOException) { }
        } finally { decoder.close(); decoder.close() }
        try { decodePacket(decoder, bytes, packet); fail("Closed decoder must reject") }
        catch (_: IllegalStateException) { }
    }

    @Test fun truncatedFramesFailAndTheSameHandleStillDecodesTheNextValidFrame() {
        val name = "edge24stereo"
        val bytes = File(root, "$name.flac").readBytes()
        val packet = packets(name)[0]
        OndaFlacFrameDecoder(header(bytes)).use { decoder ->
            val pcm = ByteBuffer.allocateDirect(decoder.info.maximumBlockSize * decoder.bytesPerFrame)
            for (size in listOf(1, 2, packet.size / 2)) {
                try {
                    decoder.decode(direct(bytes.copyOfRange(packet.offset, packet.offset + size)), pcm.apply { clear() })
                    fail("Truncated frame was accepted")
                } catch (_: IOException) { }
                checkSamples(name, decoder, packet, decodePacket(decoder, bytes, packet))
            }
        }
    }

    @Test fun concurrentDecodeAndReleaseFinishWithinADeadlineWithoutUseAfterFree() {
        val bytes = File(root, "edge24stereo.flac").readBytes()
        val packet = packets("edge24stereo")[0]
        repeat(12) {
            val decoder = OndaFlacFrameDecoder(header(bytes))
            val gate = java.util.concurrent.CountDownLatch(1)
            val workers = java.util.concurrent.Executors.newFixedThreadPool(2)
            try {
                val decoding = workers.submit(java.util.concurrent.Callable {
                    check(gate.await(2, java.util.concurrent.TimeUnit.SECONDS))
                    try { decodePacket(decoder, bytes, packet); true }
                    catch (_: IllegalStateException) { false } // release won the monitor; no JNI call allowed
                })
                val closing = workers.submit(java.util.concurrent.Callable {
                    check(gate.await(2, java.util.concurrent.TimeUnit.SECONDS))
                    decoder.close()
                })
                gate.countDown()
                decoding.get(3, java.util.concurrent.TimeUnit.SECONDS)
                closing.get(3, java.util.concurrent.TimeUnit.SECONDS)
            } finally { workers.shutdownNow(); decoder.close() }
        }
    }
}
