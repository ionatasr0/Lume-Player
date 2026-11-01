package com.interbus.ondaplayer.mix

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.flac.FlacExtractor
import com.interbus.ondaplayer.engine.FlacFrameDecoder
import com.interbus.ondaplayer.engine.FlacStreamInfo
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer

/** Uses the player's Media3 frame boundaries, independently of Android extractor packet sizes. */
@OptIn(UnstableApi::class)
internal object MixFlacReader {
    fun decode(
        source: InputStream,
        preview: Boolean,
        checkActive: () -> Unit,
        onFormat: (FlacStreamInfo) -> Unit,
        onPcm: (ByteBuffer, Boolean) -> Unit,
        onProgress: (Float) -> Unit,
    ): Boolean {
        val input = DefaultExtractorInput(DataReader { bytes, offset, length ->
            checkActive(); source.read(bytes, offset, length)
        }, 0, C.LENGTH_UNSET.toLong())
        val extractor = FlacExtractor(FlacExtractor.FLAG_DISABLE_ID3_METADATA)
        var decoder: FlacFrameDecoder? = null
        var pcm: ByteBuffer? = null
        var pending = ByteArray(32768)
        var used = 0
        var samples = 0L
        var target = Long.MAX_VALUE
        var done = false
        fun reserve(length: Int) {
            require(length >= 0 && used.toLong() + length <= 32 * 1024 * 1024) { "Frame FLAC excessivamente grande" }
            if (pending.size < used + length) pending = pending.copyOf(maxOf(pending.size * 2, used + length))
        }
        val output = object : TrackOutput {
            override fun format(format: Format) {
                val info = FlacStreamInfo.parse(format.initializationData.firstOrNull() ?: error("FLAC sem STREAMINFO"))
                decoder = FlacFrameDecoder(info)
                pcm = ByteBuffer.allocate(decoder!!.maxOutputBytes)
                target = minOf(info.totalSamples.takeIf { it > 0 } ?: Long.MAX_VALUE,
                    if (preview) info.sampleRate * 20L else Long.MAX_VALUE)
                onFormat(info)
            }
            override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
                checkActive(); reserve(length)
                val count = input.read(pending, used, length)
                if (count == -1) {
                    if (!allowEndOfInput) throw EOFException("Frame FLAC incompleto")
                    return C.RESULT_END_OF_INPUT
                }
                used += count
                return count
            }
            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                checkActive(); reserve(length)
                data.readBytes(pending, used, length); used += length
            }
            override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
                checkActive()
                require(size > 0 && offset >= 0 && size + offset == used && cryptoData == null) { "Limites do frame FLAC inválidos" }
                val d = decoder ?: error("FLAC sem formato")
                val out = pcm!!; out.clear()
                val count = d.decode(pending, size, out)
                require(d.lastFrameBytes == size) { "Frame FLAC incompleto ou com dados excedentes" }
                val keep = minOf(count.toLong(), target - samples).toInt()
                out.flip(); out.limit(keep * d.info.channels * d.bytesPerSample)
                if (keep > 0) onPcm(out, d.outputFloat)
                samples += count
                pending.copyInto(pending, 0, size, used); used = offset
                if (target != Long.MAX_VALUE) onProgress((samples.toDouble() / target).toFloat().coerceIn(0f, 0.99f))
                done = samples >= target
            }
        }
        try {
            if (!extractor.sniff(input)) return false
            input.resetPeekPosition()
            extractor.init(object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = output
                override fun endTracks() {}
                override fun seekMap(seekMap: SeekMap) {}
            })
            val position = PositionHolder()
            while (!done) {
                checkActive()
                when (extractor.read(input, position)) {
                    Extractor.RESULT_END_OF_INPUT -> break
                    Extractor.RESULT_SEEK -> error("A leitura sequencial do FLAC solicitou seek")
                }
            }
            val info = decoder?.info ?: error("FLAC sem STREAMINFO")
            require(samples > 0 && (info.totalSamples == 0L || samples >= target)) { "FLAC incompleto: faltam amostras de áudio" }
            return true
        } finally {
            extractor.release()
        }
    }
}
