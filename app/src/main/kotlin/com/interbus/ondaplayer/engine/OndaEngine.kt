package com.interbus.ondaplayer.engine

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.DecoderOutputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** O que o motor está fazendo agora — mostrado no player. */
data class EngineStatus(
    val active: Boolean = false,
    val bitsPerSample: Int = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val floatOutput: Boolean = false,
    val codec: String = "FLAC",
)

/** Estado do Lume. Não existe mais interruptor: o Lume é o único decodificador. */
object OndaEngine {
    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status

    internal fun report(codec: String, bits: Int, rate: Int, channels: Int, float: Boolean) {
        _status.value = EngineStatus(true, bits, rate, channels, float, codec)
    }

    fun clear() {
        _status.value = EngineStatus()
    }
}

/**
 * Só o renderer do Lume. O Lume já entrega PCM (16 bits ou float) dentro de um WAV virtual;
 * este renderer apenas repassa esse PCM à saída do Onda, sem tocar em nenhum codec do Android.
 */
@OptIn(UnstableApi::class)
class OndaRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
        OndaFxSink(
            DefaultAudioSink.Builder(context)
                // O AudioTrack é do Onda (LumeOutput.kt); o Media3 só organiza os buffers.
                .setAudioOutputProvider(LumeAudioOutputProvider(context))
                .setEnableFloatOutput(true)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .build(),
        )

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        // Nenhum MediaCodec, nenhum renderer de extensão, nenhuma tentativa com outro motor.
        out.add(LumePcmRenderer(eventHandler, eventListener, audioSink))
    }
}

@OptIn(UnstableApi::class)
private class LumePcmRenderer(
    handler: Handler,
    listener: AudioRendererEventListener,
    private val sink: AudioSink,
) : DecoderAudioRenderer<LumePcmDecoder>(handler, listener, sink) {
    override fun getName(): String = "LumePcmRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.pcmEncoding != C.ENCODING_PCM_16BIT && format.pcmEncoding != C.ENCODING_PCM_FLOAT) return C.FORMAT_UNSUPPORTED_SUBTYPE
        return if (sink.supportsFormat(format)) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE
    }

    override fun createDecoder(format: Format, cryptoConfig: androidx.media3.decoder.CryptoConfig?): LumePcmDecoder = LumePcmDecoder(format)

    override fun getOutputFormat(decoder: LumePcmDecoder): Format = decoder.format
}

/** "Decodificador" que só copia: o PCM já veio pronto do Lume. */
@OptIn(UnstableApi::class)
private class LumePcmDecoder(val format: Format) :
    SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, DecoderException>(
        // Só os vãos: o SimpleDecoder preenche com createInputBuffer/createOutputBuffer.
        Array(8) { DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT) },
        Array(8) { SimpleDecoderOutputBuffer(DecoderOutputBuffer.Owner<SimpleDecoderOutputBuffer> { }) },
    ) {
    override fun getName(): String = "LumePcmDecoder"

    override fun createInputBuffer(): DecoderInputBuffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer(DecoderOutputBuffer.Owner<SimpleDecoderOutputBuffer> { buffer -> releaseOutputBuffer(buffer) })

    override fun createUnexpectedDecodeException(error: Throwable): DecoderException = DecoderException("Falha ao repassar o PCM do Lume", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): DecoderException? {
        val data = inputBuffer.data ?: return null
        val out = outputBuffer.init(inputBuffer.timeUs, data.remaining())
        out.put(data)
        out.position(0)
        return null
    }
}
