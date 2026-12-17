package com.interbus.ondaplayer.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaFormat
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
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

object OndaEngine {
    /** Ligado nos ajustes do Labs. */
    @Volatile var enabled: Boolean = true

    /** Se o motor falhar num arquivo, a sessão volta para o decodificador do sistema. */
    @Volatile var failedThisSession: Boolean = false

    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status

    internal fun report(info: FlacStreamInfo?, float: Boolean) {
        _status.value = if (info == null) EngineStatus() else EngineStatus(true, info.bitsPerSample, info.sampleRate, info.channels, float)
    }

    internal fun report(codec: String, bits: Int, rate: Int, channels: Int, float: Boolean) {
        _status.value = EngineStatus(true, bits, rate, channels, float, codec)
    }

    fun clear() {
        _status.value = EngineStatus()
    }
}

@OptIn(UnstableApi::class)
class OndaFlacException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

/** FLAC → PCM em Kotlin, dentro do pipeline do Media3 (mesmo relógio, fila e MediaSession). */
@Suppress("UNCHECKED_CAST")
@OptIn(UnstableApi::class)
class OndaFlacDecoder(format: Format) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, OndaFlacException>(
    arrayOfNulls<DecoderInputBuffer>(16) as Array<DecoderInputBuffer>,
    arrayOfNulls<SimpleDecoderOutputBuffer>(16) as Array<SimpleDecoderOutputBuffer>,
) {
    val info: FlacStreamInfo = format.initializationData.firstOrNull()?.let { FlacStreamInfo.parse(it) }
        ?: throw OndaFlacException("FLAC sem STREAMINFO")
    private val frames = FlacFrameDecoder(info)
    private var scratch = ByteArray(if (info.maxFrameSize > 0) info.maxFrameSize else 64 * 1024)

    init {
        setInitialInputBufferSize(if (format.maxInputSize != Format.NO_VALUE) format.maxInputSize else scratch.size)
        OndaEngine.report(info, frames.outputFloat)
    }

    override fun getName(): String = "onda-flac-kotlin"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable): OndaFlacException =
        OndaFlacException("Erro inesperado no motor Lume", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): OndaFlacException? {
        val data = inputBuffer.data ?: return OndaFlacException("Buffer vazio")
        val size = data.remaining()
        if (scratch.size < size) scratch = ByteArray(size)
        data.get(scratch, 0, size)
        val out = outputBuffer.init(inputBuffer.timeUs, frames.maxOutputBytes)
        return try {
            frames.decode(scratch, size, out)
            out.flip()
            null
        } catch (e: Exception) {
            OndaFlacException("Frame FLAC inválido: ${e.message}", e)
        }
    }
}

@OptIn(UnstableApi::class)
class OndaFlacRenderer(handler: Handler?, listener: AudioRendererEventListener?, sink: AudioSink) :
    DecoderAudioRenderer<OndaFlacDecoder>(handler, listener, sink) {

    override fun getName(): String = "OndaFlacRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (!OndaEngine.enabled || OndaEngine.failedThisSession) return C.FORMAT_UNSUPPORTED_TYPE
        if (!MimeTypes.AUDIO_FLAC.equals(format.sampleMimeType, ignoreCase = true)) return C.FORMAT_UNSUPPORTED_TYPE
        val init = format.initializationData.firstOrNull() ?: return C.FORMAT_UNSUPPORTED_SUBTYPE
        val info = runCatching { FlacStreamInfo.parse(init) }.getOrNull() ?: return C.FORMAT_UNSUPPORTED_SUBTYPE
        if (info.bitsPerSample !in 4..24 || info.channels !in 1..8) return C.FORMAT_UNSUPPORTED_SUBTYPE
        if (!sinkSupportsFormat(outputFormat(info))) return C.FORMAT_UNSUPPORTED_SUBTYPE
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM
        return C.FORMAT_HANDLED
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): OndaFlacDecoder =
        try {
            OndaFlacDecoder(format)
        } catch (e: OndaFlacException) {
            throw e
        } catch (e: Exception) {
            throw OndaFlacException("Não foi possível abrir o FLAC no motor Lume", e)
        }

    override fun getOutputFormat(decoder: OndaFlacDecoder): Format = outputFormat(decoder.info)

    override fun onDisabled() {
        super.onDisabled()
        OndaEngine.clear()
    }

    private fun outputFormat(info: FlacStreamInfo): Format = Util.getPcmFormat(
        if (info.bitsPerSample > 16) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT,
        info.channels,
        info.sampleRate,
    )
}

/** Fábrica de renderers: o motor Lume entra antes do decodificador do sistema; o AudioTrack aceita float. */
@OptIn(UnstableApi::class)
class OndaRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
        OndaFxSink(
            DefaultAudioSink.Builder(context)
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
        out.add(OndaFlacRenderer(eventHandler, eventListener, audioSink))
        out.add(OndaCodecRenderer(eventHandler, eventListener, audioSink))
        super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
        val system = out.indexOfFirst { it.javaClass == MediaCodecAudioRenderer::class.java }
        if (system >= 0) {
            out[system] = SystemAudioRenderer(context, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink)
        }
    }
}

/**
 * Decodificador do sistema, sempre em 16 bits. Como o AudioTrack aceita float, o Media3 pediria
 * float ao Android; há decodificadores que dizem que sim e continuam entregando 16 bits, e aí a
 * música sai no dobro da velocidade e estourada.
 */
@OptIn(UnstableApi::class)
private class SystemAudioRenderer(
    context: Context,
    selector: MediaCodecSelector,
    decoderFallback: Boolean,
    handler: Handler,
    listener: AudioRendererEventListener,
    sink: AudioSink,
) : MediaCodecAudioRenderer(context, selector, decoderFallback, handler, listener, sink) {
    override fun getMediaFormat(format: Format, codecMimeType: String, codecMaxInputSize: Int, codecOperatingRate: Float): MediaFormat {
        val mediaFormat = super.getMediaFormat(format, codecMimeType, codecMaxInputSize, codecOperatingRate)
        if (MimeTypes.AUDIO_RAW != format.sampleMimeType) {
            mediaFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        }
        return mediaFormat
    }
}
