package com.interbus.ondaplayer

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import java.io.ByteArrayOutputStream
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.Timeout

/**
 * Operação Labs 29/10 — Etapa 2 (AL-01 a AL-08 no nível do PCM). Verifica amostras reais saindo da camada
 * entre o libFLAC e o AudioTrack; não substitui a audição no aparelho.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class OndaFlacDspTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(30)
    private val rate = 48000

    private class Recorder(var maxWrite: Int = Int.MAX_VALUE) {
        val bytes = ByteArrayOutputStream()
        val seen = ArrayList<ByteBuffer>()
        var flushes = 0
        val api: AudioSink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
            when (method.name) {
                "getFormatSupport" -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                "supportsFormat" -> true
                "handleBuffer" -> {
                    val buffer = args[0] as ByteBuffer
                    if (seen.isEmpty() || seen.last() !== buffer) seen.add(buffer)
                    val size = minOf(maxWrite, buffer.remaining())
                    val data = ByteArray(size); buffer.get(data); bytes.write(data)
                    !buffer.hasRemaining()
                }
                "flush" -> { flushes++; null }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    else -> null
                }
            }
        } as AudioSink
    }

    private fun format(encoding: Int, channels: Int = 2) = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setSampleRate(rate).setChannelCount(channels).setPcmEncoding(encoding).build()

    private fun chain(config: DspConfig, encoding: Int, boost: Float = 1f, recorder: Recorder = Recorder()): Triple<OndaFlacDspSink, AudioLabBackend, Recorder> {
        val lab = AudioLabBackend(config) {}
        val stats = OndaFlacRendererStats()
        val sink = OndaFlacDspSink(recorder.api, OndaFlacDsp(lab) { boost }, stats)
        sink.configure(AudioSink.AudioSinkConfig.Builder(format(encoding)).build())
        return Triple(sink, lab, recorder)
    }

    /** Dois tons (100 Hz e 1 kHz) iguais, estéreo. */
    private fun tones(frames: Int, encoding: Int, amplitude: Double = .25, offset: Int = 0): ByteBuffer {
        val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val b = ByteBuffer.allocateDirect(frames * 2 * bytes).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val t = (i + offset).toDouble() / rate
            val v = amplitude * (Math.sin(2 * Math.PI * 100 * t) + Math.sin(2 * Math.PI * 1000 * t))
            repeat(2) { if (bytes == 4) b.putFloat(v.toFloat()) else b.putShort(Math.round(v * 32767).toShort()) }
        }
        b.flip(); return b
    }

    private fun samples(raw: ByteArray, encoding: Int): DoubleArray {
        val b = ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder())
        return if (encoding == C.ENCODING_PCM_FLOAT) DoubleArray(raw.size / 4) { b.getFloat(it * 4).toDouble() }
        else DoubleArray(raw.size / 2) { b.getShort(it * 2) / 32768.0 }
    }

    /** Goertzel no canal esquerdo, a partir de `skip` frames (descarta o transitório dos filtros). */
    private fun level(left: DoubleArray, hz: Double, skip: Int): Double {
        val k = 2 * Math.cos(2 * Math.PI * hz / rate); var s1 = 0.0; var s2 = 0.0; var n = 0
        var i = skip * 2
        while (i < left.size) { val s = left[i] + k * s1 - s2; s2 = s1; s1 = s; i += 2; n++ }
        return Math.sqrt(s1 * s1 + s2 * s2 - k * s1 * s2) / n
    }

    private fun run(sink: OndaFlacDspSink, input: ByteBuffer) {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (!sink.handleBuffer(input, 0, 1)) {
            check(System.nanoTime() < deadline) { "PCM sink made no progress before test deadline" }
            Thread.yield()
        }
    }

    private fun gains(at: Int, db: Double) = DoubleArray(10).also { it[at] = db }

    @Test fun al01_ganhosPositivosENegativosMudamDeVerdadeOEspectro() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val (flat, _, a) = chain(DspConfig.preset("flat", false), encoding); run(flat, tones(9600, encoding))
            val (up, labUp, b) = chain(DspConfig(true, gains(5, 12.0), 0.0, "custom"), encoding); run(up, tones(9600, encoding))
            val (down, _, c) = chain(DspConfig(true, gains(5, -12.0), 0.0, "custom"), encoding); run(down, tones(9600, encoding))
            val ref = samples(a.bytes.toByteArray(), encoding)
            val boosted = samples(b.bytes.toByteArray(), encoding)
            val cut = samples(c.bytes.toByteArray(), encoding)
            val refRatio = 20 * Math.log10(level(ref, 1000.0, 2400) / level(ref, 100.0, 2400))
            val upRatio = 20 * Math.log10(level(boosted, 1000.0, 2400) / level(boosted, 100.0, 2400))
            val downRatio = 20 * Math.log10(level(cut, 1000.0, 2400) / level(cut, 100.0, 2400))
            assertTrue("+12 dB em 1 kHz sobe a relação 1k/100 Hz ($upRatio vs $refRatio)", upRatio - refRatio > 9)
            assertTrue("−12 dB em 1 kHz derruba a relação ($downRatio vs $refRatio)", refRatio - downRatio > 9)
            assertEquals("ACTIVE", labUp.status)
        }
    }

    @Test fun al02_al08_desligadoRepassaOMesmoBufferEOsMesmosBytes() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val input = tones(4096, encoding, amplitude = .4)
            val original = ByteArray(input.remaining()).also { input.duplicate().get(it) }
            val (sink, lab, rec) = chain(DspConfig.preset("warm", false), encoding)
            run(sink, input)
            assertSame("sem DSP, o próprio buffer do decoder vai ao AudioTrack", input, rec.seen.single())
            assertArrayEquals(original, rec.bytes.toByteArray())
            assertEquals("OFF", lab.status)
        }
    }

    @Test fun al05_float24NaoEReduzidoPara16Bits() {
        // Sinal abaixo de 1 LSB de 16 bits: em PCM16 viraria zero; em float precisa continuar presente.
        val tiny = ByteBuffer.allocateDirect(4800 * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until 4800) { val v = (Math.sin(2 * Math.PI * 1000 * i / rate) * 3.0 / 8388608).toFloat(); tiny.putFloat(v); tiny.putFloat(v) }
        tiny.flip()
        val (sink, _, rec) = chain(DspConfig(true, gains(0, -1.0), 0.0, "custom"), C.ENCODING_PCM_FLOAT)
        run(sink, tiny)
        val out = samples(rec.bytes.toByteArray(), C.ENCODING_PCM_FLOAT)
        val peak = out.maxOf { Math.abs(it) }
        assertTrue("amplitude de 24 bits preservada ($peak)", peak > 1.5 / 8388608 && peak < 1.0 / 32768)
        // Desligado, até os bits mais baixos de 24 bits ficam idênticos.
        val exact = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()).putFloat(1f / 8388608).putFloat(-8388607f / 8388608).flip() as ByteBuffer
        val (off, _, rec2) = chain(DspConfig.preset("flat", false), C.ENCODING_PCM_FLOAT); run(off, exact)
        val back = samples(rec2.bytes.toByteArray(), C.ENCODING_PCM_FLOAT)
        assertEquals(1.0 / 8388608, back[0], 0.0); assertEquals(-8388607.0 / 8388608, back[1], 0.0)
    }

    @Test fun al06_ganhoExtremoNaoSaiDaFaixaNemGeraNaN() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val pro = DspConfig.graphic(true, 10, DoubleArray(10) { 12.0 }, 6.0, 12.0, false).withEffects(.5, .6)
            val (sink, _, rec) = chain(pro, encoding, boost = 3f)
            run(sink, tones(9600, encoding, amplitude = .49))
            val out = samples(rec.bytes.toByteArray(), encoding)
            assertTrue(out.all { it.isFinite() && it >= -1.0 && it <= 1.0 })
            assertTrue("o sinal continua lá", out.maxOf { Math.abs(it) } > .1)
        }
    }

    @Test fun al03_trocarPresetDuranteAReproducaoTransicionaSemEstalo() {
        val encoding = C.ENCODING_PCM_FLOAT
        val (sink, lab, rec) = chain(DspConfig.preset("warm", true), encoding)
        var offset = 0
        repeat(4) { run(sink, tones(2400, encoding, offset = offset)); offset += 2400 }
        lab.configure(DspConfig.preset("voice", true))
        repeat(4) { run(sink, tones(2400, encoding, offset = offset)); offset += 2400 }
        lab.configure(DspConfig.preset("voice", false))
        repeat(4) { run(sink, tones(2400, encoding, offset = offset)); offset += 2400 }
        val out = samples(rec.bytes.toByteArray(), encoding)
        var jump = 0.0
        for (i in 2 until out.size step 2) jump = Math.max(jump, Math.abs(out[i] - out[i - 2]))
        // Os tons mudam no máximo ~0,07 por amostra a 48 kHz; um estalo seria um degrau muito maior.
        assertTrue("sem descontinuidade ($jump)", jump < .2)
        assertEquals("OFF", lab.status)
    }

    @Test fun escritaParcialReenviaAMesmaCopiaEAvancaOBufferDoDecoder() {
        val rec = Recorder(maxWrite = 1000)
        val (sink, _, _) = chain(DspConfig.preset("warm", true), C.ENCODING_PCM_16BIT, recorder = rec)
        val input = tones(1200, C.ENCODING_PCM_16BIT)
        val total = input.remaining()
        assertFalse(sink.handleBuffer(input, 0, 1))
        assertEquals(1000, input.position())
        run(sink, input)
        assertEquals(total, input.position())
        assertEquals("uma cópia só, reenviada até o fim", 1, rec.seen.size)
        assertNotSame(input, rec.seen.single())
        assertEquals(total, rec.bytes.size())
    }

    @Test fun al04_flushZeraEstadoEContinuaProcessando() {
        val (sink, lab, rec) = chain(DspConfig.preset("warm", true), C.ENCODING_PCM_16BIT)
        run(sink, tones(2400, C.ENCODING_PCM_16BIT))
        sink.flush()
        assertEquals(1, rec.flushes)
        run(sink, tones(2400, C.ENCODING_PCM_16BIT, offset = 9000))
        assertEquals("ACTIVE", lab.status)
        assertEquals(2 * 2400 * 2 * 2, rec.bytes.size())
    }

    @Test fun forcarVolumeTambemAgeNoFlac() {
        val (sink, _, rec) = chain(DspConfig.preset("flat", false), C.ENCODING_PCM_FLOAT, boost = 2f)
        run(sink, tones(4800, C.ENCODING_PCM_FLOAT, amplitude = .1))
        run(sink, tones(4800, C.ENCODING_PCM_FLOAT, amplitude = .1, offset = 4800))
        val out = samples(rec.bytes.toByteArray(), C.ENCODING_PCM_FLOAT)
        val late = out.copyOfRange(out.size / 2, out.size).maxOf { Math.abs(it) }
        assertTrue("200% dobra o nível ($late)", late > .35 && late < .45)
    }

    @Test fun zeroWritesReturnWithoutSpinningAndResumeTheSamePcmOnlyOnce() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val config = DspConfig.preset("warm", true)
            val input = tones(1200, encoding)
            val expectedInput = tones(1200, encoding)
            val (reference, _, expected) = chain(config, encoding)
            run(reference, expectedInput)
            val rec = Recorder(maxWrite = 0)
            val (sink, lab, _) = chain(config, encoding, recorder = rec)
            repeat(16) { assertFalse(sink.handleBuffer(input, 0, 1)); assertEquals(0, input.position()) }
            assertEquals(1200L, lab.processedFrames)
            assertEquals(1, rec.seen.size)
            rec.maxWrite = 128
            run(sink, input)
            assertEquals(1200L, lab.processedFrames)
            assertArrayEquals(expected.bytes.toByteArray(), rec.bytes.toByteArray())
        }
    }

    @Test fun replacingAPendingBufferFailsBeforeDroppingItsPcmAndFlushAllowsReplacement() {
        val rec = Recorder(maxWrite = 0)
        val (sink, _, _) = chain(DspConfig.preset("warm", true), C.ENCODING_PCM_FLOAT, recorder = rec)
        val first = tones(1200, C.ENCODING_PCM_FLOAT)
        assertFalse(sink.handleBuffer(first, 0, 1))
        val next = tones(1200, C.ENCODING_PCM_FLOAT, offset = 1200)
        try { sink.handleBuffer(next, 1, 1); fail("Pending PCM was silently replaced") }
        catch (_: IllegalStateException) { }
        assertEquals(0, first.position()); assertEquals(0, next.position())
        rec.maxWrite = Int.MAX_VALUE
        run(sink, first)
        sink.flush()
        run(sink, next)
        assertEquals(first.limit() + next.limit(), rec.bytes.size())
    }
}
