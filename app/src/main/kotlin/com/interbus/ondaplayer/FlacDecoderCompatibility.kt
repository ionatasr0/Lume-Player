package com.interbus.ondaplayer

import android.content.Context
import android.media.MediaFormat
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import java.io.IOException

/**
 * Objetivo 3 — alta resolução que funciona em qualquer aparelho, sem lista de modelos.
 *
 * 1. FLAC usa primeiro o decodificador do próprio Android (c2.android / OMX.google), que entrega
 *    float de verdade; os decodificadores do fabricante ficam como reserva (fallback ligado).
 *    Foi um decodificador do fabricante (c2.sec.flac.decoder, Galaxy M34) que anunciou float e
 *    entregou 16 bits, o que virou ruído e música em 2×.
 * 2. Se mesmo assim um decodificador mentir, o [OndaAudioSink] percebe pelas amostras
 *    ([FloatPcmCheck]) e o nome dele fica salvo: nas próximas aberturas ele já recebe pedido de
 *    PCM 16 bits antes de abrir. Isso vale para qualquer marca, sem depender de modelo.
 * A normalização não participa: ela não é mais exigida por nenhum caminho.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class FlacDecoderCompatibility(
    private val delegate: MediaCodecAdapter.Factory,
    private val pcm16Decoders: () -> Set<String>
) : MediaCodecAdapter.Factory {
    @Throws(IOException::class)
    override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
        val format = configuration.mediaFormat
        if (requiresPcm16(configuration.format.sampleMimeType, configuration.codecInfo.name, pcm16Decoders()) &&
            format.containsKey(MediaFormat.KEY_PCM_ENCODING) && format.getInteger(MediaFormat.KEY_PCM_ENCODING) == C.ENCODING_PCM_FLOAT
        ) format.setInteger(MediaFormat.KEY_PCM_ENCODING, C.ENCODING_PCM_16BIT)
        return delegate.createAdapter(configuration)
    }

    companion object {
        /** Só áudio, e só um decodificador que já foi pego entregando 16 bits como float. */
        @JvmStatic fun requiresPcm16(mime: String?, decoder: String?, known: Set<String>): Boolean =
            mime != null && MimeTypes.isAudio(mime) && decoder != null && decoder in known

        /** Decodificador de software do próprio Android (AOSP), igual em todas as marcas. */
        @JvmStatic fun platformSoftware(name: String): Boolean =
            name.startsWith("c2.android.") || name.startsWith("OMX.google.")

        /** FLAC: decodificadores do Android primeiro, na ordem original; os demais depois. Outros formatos: sem mudança. */
        @JvmStatic fun <T> preferPlatform(mime: String?, decoders: List<T>, name: (T) -> String): List<T> =
            if (mime != MimeTypes.AUDIO_FLAC) decoders else decoders.filter { platformSoftware(name(it)) } + decoders.filterNot { platformSoftware(name(it)) }

        @JvmField val SELECTOR = MediaCodecSelector { mime, secure, tunneling ->
            preferPlatform(mime, MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)) { info: MediaCodecInfo -> info.name }
        }

        private const val PREFS = "onda_decoders"
        private const val PCM16 = "pcm16"

        /** Decodificadores que este aparelho já mostrou entregar 16 bits quando anunciavam float. */
        @JvmStatic fun knownPcm16(context: Context): Set<String> =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(PCM16, emptySet())?.toSet() ?: emptySet()

        @JvmStatic fun rememberPcm16(context: Context, decoder: String?) {
            if (decoder.isNullOrBlank() || decoder.length > 128) return
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val known = knownPcm16(context)
            if (decoder !in known) prefs.edit().putStringSet(PCM16, known + decoder).apply()
        }

        const val DESCRIPTION = "Este decodificador já entregou 16 bits dizendo ser float; o Onda pede 16 bits a ele"
    }
}
