package com.interbus.ondaplayer

import android.media.MediaFormat
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import java.io.IOException

/** Bounded workaround for the M34's reported FLAC float noise/2× playback.
 * Request PCM16 before opening the codec, rather than guessing the encoding from audio samples.
 * The FLAC file, sample rate, decoder selection and normalization preference are unchanged.
 * This deliberately sacrifices 24-bit output on this device pending a verified float decoder fix.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class FlacDecoderCompatibility(private val delegate: MediaCodecAdapter.Factory) : MediaCodecAdapter.Factory {
    @Throws(IOException::class)
    override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
        if (requiresPcm16(configuration.format.sampleMimeType)) {
            configuration.mediaFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, C.ENCODING_PCM_16BIT)
        }
        return delegate.createAdapter(configuration)
    }

    companion object {
        @JvmStatic fun requiresPcm16(mime: String?): Boolean =
            requiresPcm16(mime, Build.MANUFACTURER, Build.MODEL)

        @JvmStatic fun requiresPcm16(mime: String?, manufacturer: String?, model: String?): Boolean =
            mime == MimeTypes.AUDIO_FLAC && manufacturer.equals("samsung", ignoreCase = true) &&
                model?.startsWith("SM-M346", ignoreCase = true) == true

        const val DESCRIPTION = "FLAC em PCM 16 bits por compatibilidade com o Galaxy M34; normalização opcional"
    }
}
