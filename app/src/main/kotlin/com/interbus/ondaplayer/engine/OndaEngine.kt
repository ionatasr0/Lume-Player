package com.interbus.ondaplayer.engine

import android.content.Context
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
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/** O que o motor está fazendo agora — mostrado no player. */
data class EngineStatus(
    val active: Boolean = false,
    val bitsPerSample: Int = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val floatOutput: Boolean = false,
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

    fun clear() {
        _status.value = EngineStatus()
    }
}

@OptIn(UnstableApi::class)
class OndaFlacException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

/** Never bypass a rejected FLAC frame by retrying its data through another decoder. */
internal fun allowsSystemDecoderFallback(error: Throwable): Boolean {
    var cause: Throwable? = error
    var fromEngine = false
    while (cause != null) {
        if (cause is FlacDecodeException) return false
        if (cause is OndaFlacException) fromEngine = true
        cause = cause.cause
    }
    return fromEngine
}

/** FLAC → PCM no pipeline do Media3, com a mesma fila, sessão e saída AudioTrack. */
@Suppress("UNCHECKED_CAST")
@OptIn(UnstableApi::class)
class OndaFlacDecoder(format: Format) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, OndaFlacException>(
    arrayOfNulls<DecoderInputBuffer>(16) as Array<DecoderInputBuffer>,
    arrayOfNulls<SimpleDecoderOutputBuffer>(16) as Array<SimpleDecoderOutputBuffer>,
) {
    private val initialization = format.initializationData.firstOrNull()
        ?: throw OndaFlacException("FLAC sem STREAMINFO")
    val info: FlacStreamInfo = FlacStreamInfo.parse(initialization)
    private val outputFloat = info.bitsPerSample > 16
    private val maxOutputBytes: Int
    private val nativeFrames: NativeFlacFrames?
    private val kotlinFrames: FlacFrameDecoder?
    private var scratch = ByteArray(0)

    init {
        try {
            val inputSize = when {
                format.maxInputSize > 0 -> format.maxInputSize
                info.maxFrameSize > 0 -> info.maxFrameSize
                else -> 64 * 1024
            }
            setInitialInputBufferSize(inputSize)
            nativeFrames = NativeFlacFrames.open(initialization, info.bitsPerSample)
            kotlinFrames = if (nativeFrames == null) FlacFrameDecoder(info) else null
            maxOutputBytes = kotlinFrames?.maxOutputBytes ?: info.maxBlockSize * info.channels * (if (outputFloat) 4 else 2)
        } catch (error: Throwable) {
            super.release()
            throw error
        }
        OndaEngine.report(info, outputFloat)
    }

    override fun getName(): String = if (nativeFrames == null) "onda-flac-kotlin" else "onda-libFLAC-1.5.0"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable): OndaFlacException =
        OndaFlacException("Erro inesperado no motor Onda", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): OndaFlacException? {
        val data = inputBuffer.data ?: return OndaFlacException("Buffer vazio")
        val size = data.remaining()
        val out = outputBuffer.init(inputBuffer.timeUs, maxOutputBytes)
        return try {
            if (nativeFrames != null) {
                nativeFrames.decode(data, out)
            } else {
                if (scratch.size < size) scratch = ByteArray(size)
                data.get(scratch, 0, size)
                checkNotNull(kotlinFrames).decode(scratch, size, out)
                out.flip()
            }
            null
        } catch (e: IOException) {
            val failure = FlacDecodeException(e.message ?: "Falha no libFLAC").apply { initCause(e) }
            OndaFlacException("Frame FLAC inválido: ${failure.message}", failure)
        } catch (e: Exception) {
            OndaFlacException("Frame FLAC inválido: ${e.message}", e)
        }
    }

    override fun release() {
        try {
            super.release()
        } finally {
            nativeFrames?.close()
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
            throw OndaFlacException("Não foi possível abrir o FLAC no motor Onda", e)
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

/** Fábrica de renderers: o motor Onda entra antes do decodificador do sistema; o AudioTrack aceita float. */
@OptIn(UnstableApi::class)
class OndaRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
        EffectsAudioSink(DefaultAudioSink.Builder(context)
            // Recovery build: keep both the Onda and system decoders on AudioTrack.
            // Do not rely on Media3's default provider when updating dependencies.
            .setAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build())
            .setEnableFloatOutput(true)
            .setEnableAudioOutputPlaybackParameters(true)
            .build())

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
        super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
    }
}
