package com.interbus.ondaplayer.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fica entre o renderer e o DefaultAudioSink: pega cada pedaço de PCM, aplica os efeitos e
 * entrega adiante. Sem efeito ligado, o áudio passa direto, sem cópia.
 */
@OptIn(UnstableApi::class)
class OndaFxSink(sink: AudioSink) : ForwardingAudioSink(sink), FxSinkState {
    private var inEnc = C.ENCODING_INVALID
    private var outEnc = C.ENCODING_INVALID
    private var channels = 0
    private var supported = false

    /** A entrada é 24 bits, 32 bits ou float. */
    @Volatile private var highRes = false
    override val highResInput: Boolean get() = highRes

    /** Alta resolução sendo convertida para 16 bits (slowed). */
    @Volatile private var toInt16 = false
    override val converting: Boolean get() = toInt16

    private val dsp = FxDsp()

    // Um pedaço processado que o sink de baixo ainda não aceitou inteiro.
    private var pending: ByteBuffer? = null
    private var pendingPts = 0L
    // Um pedaço que foi direto e ainda não terminou: continua direto, mesmo se um efeito ligar.
    private var passthrough: ByteBuffer? = null
    private var out: ByteBuffer = ByteBuffer.allocateDirect(16 * 1024).order(ByteOrder.LITTLE_ENDIAN)

    init {
        OndaFx.sink = this
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        clearPending()
        val f = audioSinkConfig.format
        val pcm = MimeTypes.AUDIO_RAW == f.sampleMimeType
        inEnc = if (pcm) f.pcmEncoding else C.ENCODING_INVALID
        channels = f.channelCount
        supported = pcm && channels in 1..2 && inEnc in SUPPORTED
        highRes = supported && inEnc != C.ENCODING_PCM_16BIT
        toInt16 = highRes && OndaFx.forceInt16
        if (supported) dsp.configure(if (f.sampleRate > 0) f.sampleRate else 44100)
        if (toInt16) {
            val nf = f.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build()
            @Suppress("DEPRECATION")
            val b = AudioSink.AudioSinkConfig.Builder(nf)
                .setPreferredBufferSizeOverride(audioSinkConfig.preferredBufferSizeOverride)
                .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                .setTimeline(audioSinkConfig.timeline)
                .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
            super.configure(b.build())
            outEnc = C.ENCODING_PCM_16BIT
        } else {
            super.configure(audioSinkConfig)
            outEnc = inEnc
        }
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // Continuação de um pedaço que já estava indo direto.
        passthrough?.let { p ->
            if (p === buffer) {
                val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                if (done) passthrough = null
                return done
            }
            passthrough = null
        }
        if (pending == null) {
            val needs = supported && (toInt16 || OndaFx.active || dsp.busy)
            if (!needs) {
                val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                if (!done) passthrough = buffer
                return done
            }
            pending = process(buffer)
            pendingPts = presentationTimeUs
        }
        val done = super.handleBuffer(pending!!, pendingPts, encodedAccessUnitCount)
        if (done) pending = null
        return done
    }

    override fun flush() {
        clearPending()
        dsp.reset()
        super.flush()
    }

    override fun reset() {
        clearPending()
        dsp.reset()
        super.reset()
    }

    private fun clearPending() {
        pending = null
        passthrough = null
    }

    // Blocos de trabalho, reaproveitados entre chamadas (nada de alocar na thread de áudio).
    private var bufL = FloatArray(4096)
    private var bufR = FloatArray(4096)
    private var seed = 0x1234567

    private fun process(buffer: ByteBuffer): ByteBuffer {
        val inBytes = bytesPer(inEnc)
        val outBytes = bytesPer(outEnc)
        val src = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val frames = src.remaining() / (inBytes * channels)
        val need = frames * channels * outBytes
        if (out.capacity() < need) out = ByteBuffer.allocateDirect(need + need / 2).order(ByteOrder.LITTLE_ENDIAN)
        if (bufL.size < frames) { bufL = FloatArray(frames + frames / 2); bufR = FloatArray(bufL.size) }
        out.clear()
        val l = bufL
        val r = bufR
        val stereo = channels == 2

        // Leitura em bloco.
        var pos = src.position()
        when (inEnc) {
            C.ENCODING_PCM_16BIT -> for (i in 0 until frames) {
                l[i] = src.getShort(pos) * (1f / 32768f); pos += 2
                r[i] = if (stereo) src.getShort(pos).also { pos += 2 } * (1f / 32768f) else l[i]
            }
            C.ENCODING_PCM_FLOAT -> for (i in 0 until frames) {
                l[i] = src.getFloat(pos); pos += 4
                r[i] = if (stereo) src.getFloat(pos).also { pos += 4 } else l[i]
            }
            else -> for (i in 0 until frames) {
                l[i] = read(src, pos, inEnc); pos += inBytes
                r[i] = if (stereo) read(src, pos, inEnc).also { pos += inBytes } else l[i]
            }
        }

        dsp.process(l, r, frames, OndaFx.settings)

        // Escrita em bloco. Em 16 bits entra um dither TPDF bem leve: os efeitos trabalham em
        // float e arredondar seco deixaria um chiadinho granulado nas partes baixas.
        when (outEnc) {
            C.ENCODING_PCM_16BIT -> for (i in 0 until frames) {
                out.putShort(to16(l[i]))
                if (stereo) out.putShort(to16(r[i]))
            }
            C.ENCODING_PCM_FLOAT -> for (i in 0 until frames) {
                out.putFloat(clamp(l[i]))
                if (stereo) out.putFloat(clamp(r[i]))
            }
            else -> for (i in 0 until frames) {
                write(out, l[i], outEnc)
                if (stereo) write(out, r[i], outEnc)
            }
        }
        buffer.position(buffer.limit())
        out.flip()
        return out
    }

    private fun rnd(): Float {
        var x = seed
        x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5)
        seed = x
        return (x ushr 9) * (1f / 8388608f) // 0..1
    }

    private fun to16(x: Float): Short {
        val v = clamp(x) * 32767f + (rnd() - rnd())
        val i = if (v >= 0f) (v + 0.5f).toInt() else (v - 0.5f).toInt()
        return i.coerceIn(-32768, 32767).toShort()
    }

    private companion object {
        val SUPPORTED = setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)

        fun bytesPer(enc: Int): Int = when (enc) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }

        fun read(b: ByteBuffer, i: Int, enc: Int): Float = when (enc) {
            C.ENCODING_PCM_16BIT -> b.getShort(i) / 32768f
            C.ENCODING_PCM_24BIT -> {
                val v = (b.get(i).toInt() and 0xFF) or ((b.get(i + 1).toInt() and 0xFF) shl 8) or (b.get(i + 2).toInt() shl 16)
                v / 8388608f
            }
            C.ENCODING_PCM_32BIT -> b.getInt(i) / 2147483648f
            else -> b.getFloat(i)
        }

        fun clamp(x: Float): Float = if (x > 1f) 1f else if (x < -1f) -1f else x

        fun write(b: ByteBuffer, x: Float, enc: Int) {
            val v = clamp(x)
            when (enc) {
                C.ENCODING_PCM_16BIT -> b.putShort((v * 32767f).toInt().toShort())
                C.ENCODING_PCM_24BIT -> {
                    val s = (v * 8388607f).toInt()
                    b.put(s.toByte()); b.put((s shr 8).toByte()); b.put((s shr 16).toByte())
                }
                C.ENCODING_PCM_32BIT -> b.putInt((v * 2147483647.0).toInt())
                else -> b.putFloat(v)
            }
        }
    }
}

