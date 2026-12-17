package com.interbus.ondaplayer.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaFormat
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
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

    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status

    internal fun report(codec: String, bits: Int, rate: Int, channels: Int, float: Boolean) {
        _status.value = EngineStatus(true, bits, rate, channels, float, codec)
    }

    fun clear() {
        _status.value = EngineStatus()
    }
}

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
        // Lume já entrega PCM. Quando desligado, apenas MediaCodec do Android.
        // Nenhum renderer de extensão, nem tentativa com outro motor.
        out.add(SystemAudioRenderer(context, MediaCodecSelector.DEFAULT, false, eventHandler, eventListener, audioSink))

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
