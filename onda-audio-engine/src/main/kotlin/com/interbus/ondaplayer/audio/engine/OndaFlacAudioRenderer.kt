package com.interbus.ondaplayer.audio.engine

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoConfig
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** libFLAC PCM -> Media3 AudioSink -> non-blocking AudioTrack. One clock/session/timeline. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class OndaFlacAudioRenderer(
    handler: Handler?, listener: AudioRendererEventListener?, sink: AudioSink,
    private val stats: OndaFlacRendererStats,
    private val available: () -> Boolean = { OndaFlacDecoder.isAvailable },
    private val factory: (Format) -> OndaFlacMediaDecoder = { OndaFlacMediaDecoder.create(it) }
) : DecoderAudioRenderer<OndaFlacMediaDecoder>(handler, listener, sink) {
    override fun getName() = "OndaFlacAudioTrackRenderer"
    override fun supportsFormatInternal(format: Format): Int {
        if (!MimeTypes.AUDIO_FLAC.equals(format.sampleMimeType, ignoreCase = true)) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM
        return try {
            OndaFlacMediaDecoder.header(format)
            if (!available() || getSinkFormatSupport(outputFormat(format)) != AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY)
                C.FORMAT_UNSUPPORTED_SUBTYPE else C.FORMAT_HANDLED
        } catch (_: Exception) { C.FORMAT_UNSUPPORTED_SUBTYPE }
    }
    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): OndaFlacMediaDecoder = factory(format).also {
        stats.sourceBits = it.info.bitsPerSample
        stats.encoding = it.outputEncoding
        stats.sampleRate = it.info.sampleRate
        stats.channels = it.info.channels
    }
    override fun getOutputFormat(decoder: OndaFlacMediaDecoder): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(decoder.info.sampleRate)
        .setChannelCount(decoder.info.channels).setPcmEncoding(decoder.outputEncoding).build()
    override fun onEnabled(joining: Boolean, mayRenderStartOfStream: Boolean) {
        super.onEnabled(joining, mayRenderStartOfStream); stats.active = true
    }
    override fun onDisabled() { try { super.onDisabled() } finally { stats.active = false } }
    companion object {
        fun outputFormat(input: Format): Format {
            val header = OndaFlacMediaDecoder.header(input)
            val bits = OndaFlacStreamInfo.read(java.io.ByteArrayInputStream(header)).bitsPerSample
            return Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(input.sampleRate)
                .setChannelCount(input.channelCount).setPcmEncoding(if (bits == 24) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT).build()
        }
    }
}

internal class OndaFlacRendererStats {
    @Volatile var active = false
    @Volatile var sourceBits = 0
    @Volatile var encoding = 0
    @Volatile var sampleRate = 0
    @Volatile var channels = 0
    @Volatile var bufferBytes = 0
    val underruns = AtomicLong()
    val initializedTracks = AtomicLong()
    val pauses = AtomicLong()
    val flushes = AtomicLong()
    /** O último buffer foi recalculado pelo Audio Lab/Forçar volume (então não é o PCM do arquivo). */
    @Volatile var dspApplied = false
    fun snapshot(): JSONObject = JSONObject().put("active", active).put("name", "Onda FLAC Engine")
        .put("renderer", "libFLAC → AudioTrack").put("sourceBits", sourceBits).put("encoding", encoding)
        .put("sampleRate", sampleRate).put("channels", channels).put("bufferBytes", bufferBytes)
        .put("underruns", underruns.get()).put("audioTrackInitializations", initializedTracks.get())
        .put("pauses", pauses.get()).put("flushes", flushes.get()).put("dspApplied", dspApplied)
        .put("dsp", if (dspApplied) "Audio Lab em float (double) antes do AudioTrack" else "PCM intacto")
}
