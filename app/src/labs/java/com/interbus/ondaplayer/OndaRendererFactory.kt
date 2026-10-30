package com.interbus.ondaplayer

import android.content.Context
import android.os.Handler
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import org.json.JSONObject

/** Default for Labs. Configurações 2.0 › Decodificador can pick Standard (Media3); it applies when the player is created. FLAC gets the float Audio Lab chain; other formats keep the existing DSP path. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object OndaRendererFactory {
    fun create(context: Context, loudness: OndaLoudness, lab: AudioLabBackend): OndaAudioController.LoudnessRenderers =
        object : OndaAudioController.LoudnessRenderers(context, loudness, lab) {
            private val stats = OndaFlacRendererStats()
            override fun engineDiagnostics(): JSONObject = stats.snapshot()
            override fun buildAudioRenderers(
                context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean, audioSink: AudioSink, eventHandler: Handler,
                eventListener: AudioRendererEventListener, out: ArrayList<Renderer>
            ) {
                if (OndaSettings.choice(context, OndaSettings.DECODER) == "media3") {
                    super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
                    return
                }
                val dsp = OndaFlacDsp(lab) { loudness.boost() }
                out.add(OndaFlacAudioRenderer(eventHandler, eventListener, OndaFlacAudioSink.create(context, stats, dsp), stats))
                // Fail explicitly if native FLAC/float output is unavailable; never silently reduce FLAC24 via MediaCodec.
                val otherFormats = MediaCodecSelector { mime, secure, tunneling ->
                    if (MimeTypes.AUDIO_FLAC.equals(mime, true)) emptyList()
                    else mediaCodecSelector.getDecoderInfos(mime, secure, tunneling)
                }
                super.buildAudioRenderers(context, extensionRendererMode, otherFormats, enableDecoderFallback,
                    audioSink, eventHandler, eventListener, out)
            }
        }
}
