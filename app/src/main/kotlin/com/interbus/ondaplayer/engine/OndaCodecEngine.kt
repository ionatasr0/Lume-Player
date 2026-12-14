package com.interbus.ondaplayer.engine

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import java.nio.ByteBuffer

/** Ponte com o decodificador em onda_dec.c (FFmpeg). */
internal object DecNative {
    external fun open(codec: String, extra: ByteArray?, rate: Int, channels: Int): Long
    external fun close(handle: Long)
    external fun flush(handle: Long)
    external fun decode(handle: Long, input: ByteArray, size: Int, output: ByteBuffer, max: Int): Int
    external fun rate(handle: Long): Int
    external fun channels(handle: Long): Int
}

/** Os formatos com perdas que o motor Onda assume. FLAC tem o seu, em Kotlin; WAV já é PCM. */
private fun codecFor(mime: String?): Pair<String, String>? = when (mime) {
    MimeTypes.AUDIO_MPEG -> "mp3float" to "MP3"
    MimeTypes.AUDIO_AAC -> "aac" to "AAC"
    MimeTypes.AUDIO_OPUS -> "opus" to "Opus"
    else -> null
}

/** Cabe o maior quadro possível (HE-AAC estéreo) com folga. */
private const val MAX_OUTPUT = 64 * 1024

@Suppress("UNCHECKED_CAST")
@OptIn(UnstableApi::class)
class OndaCodecDecoder internal constructor(private val format: Format) :
    SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, OndaFlacException>(
        arrayOfNulls<DecoderInputBuffer>(16) as Array<DecoderInputBuffer>,
        arrayOfNulls<SimpleDecoderOutputBuffer>(16) as Array<SimpleDecoderOutputBuffer>,
    ) {
    val label: String
    private var handle: Long
    private var scratch = ByteArray(16 * 1024)

    init {
        val (codec, name) = codecFor(format.sampleMimeType) ?: throw OndaFlacException("Formato sem decodificador")
        label = name
        handle = DecNative.open(codec, format.initializationData.firstOrNull(), format.sampleRate, format.channelCount)
        if (handle == 0L) throw OndaFlacException("O motor Onda não abriu este $name")
        setInitialInputBufferSize(if (format.maxInputSize != Format.NO_VALUE) format.maxInputSize else scratch.size)
    }

    val sampleRate: Int get() = DecNative.rate(handle)
    val channels: Int get() = DecNative.channels(handle)

    override fun getName(): String = "onda-${label.lowercase()}"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable): OndaFlacException =
        OndaFlacException("Erro inesperado no motor Onda", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): OndaFlacException? {
        if (reset) DecNative.flush(handle)
        val data = inputBuffer.data ?: return OndaFlacException("Buffer vazio")
        val size = data.remaining()
        if (scratch.size < size + 64) scratch = ByteArray(size + 64)
        data.get(scratch, 0, size)
        scratch.fill(0, size, size + 64)
        val out = outputBuffer.init(inputBuffer.timeUs, MAX_OUTPUT)
        val written = DecNative.decode(handle, scratch, size, out, MAX_OUTPUT)
        if (written < 0) return OndaFlacException("O motor Onda não conseguiu decodificar este $label")
        out.position(0)
        out.limit(written)
        // Pacote sem áudio (o decodificador ainda está enchendo): não manda nada para a saída.
        if (written == 0) outputBuffer.shouldBeSkipped = true
        return null
    }

    override fun release() {
        // Espera a thread de decodificação parar antes de soltar a memória nativa.
        super.release()
        DecNative.close(handle)
        handle = 0L
    }
}

@OptIn(UnstableApi::class)
class OndaCodecRenderer(handler: Handler?, listener: AudioRendererEventListener?, sink: AudioSink) :
    DecoderAudioRenderer<OndaCodecDecoder>(handler, listener, sink) {

    override fun getName(): String = "OndaCodecRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (!OndaEngine.enabled || OndaEngine.failedThisSession || !WmaNative.available) return C.FORMAT_UNSUPPORTED_TYPE
        if (codecFor(format.sampleMimeType) == null) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.channelCount !in 1..2 || format.sampleRate <= 0) return C.FORMAT_UNSUPPORTED_SUBTYPE
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM
        return C.FORMAT_HANDLED
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): OndaCodecDecoder = OndaCodecDecoder(format)

    override fun getOutputFormat(decoder: OndaCodecDecoder): Format {
        OndaEngine.report(decoder.label, 16, decoder.sampleRate, decoder.channels, float = false)
        return Util.getPcmFormat(C.ENCODING_PCM_16BIT, decoder.channels, decoder.sampleRate)
    }

    override fun onDisabled() {
        super.onDisabled()
        OndaEngine.clear()
    }
}
