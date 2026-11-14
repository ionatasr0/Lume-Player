package com.interbus.ondaplayer.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.SpaceMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Ponte para o C++ (libondaspace.so: Resonance Audio + HRTF SADIE). */
internal object OndaSpaceNative {
    /** A biblioteca carregou? Se não (ABI estranha, erro), o Onda Space some sem quebrar nada. */
    val available: Boolean = runCatching { System.loadLibrary("ondaspace") }.isSuccess

    @JvmStatic external fun nativeCreate(sampleRate: Int): Long
    @JvmStatic external fun nativeDestroy(handle: Long)
    @JvmStatic external fun nativeSetMode(handle: Long, mode: Int, intensity: Float)
    @JvmStatic external fun nativeReset(handle: Long)
    @JvmStatic external fun nativeIsDry(handle: Long): Boolean
    @JvmStatic external fun nativeProcess(handle: Long, samples: FloatArray, frames: Int)
}

/**
 * Aplica o Onda Space no PCM logo antes do AudioTrack. Fica fora dos AudioProcessors do Media3
 * porque eles não rodam quando a saída é float (o FLAC 24 bits do motor Onda).
 *
 * Só estéreo. Liga com rampa de 60 ms; desligado, continua passando o som (com 5 ms de atraso)
 * até a próxima troca de música ou seek, e aí sai do caminho sem estalo.
 */
@OptIn(UnstableApi::class)
class OndaSpaceAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var format: Format? = null
    private var handle = 0L
    private var pending: ByteBuffer? = null
    private var output: ByteBuffer? = null
    private var scratch: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var samples = FloatArray(0)
    private var streamOffsetUs: Long? = null

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        freeSpace()
        format = audioSinkConfig.format
        super.configure(audioSinkConfig)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // O Media3 pode reenviar um buffer escrito pela metade: processa cada cópia uma vez só.
        if (pending !== buffer) {
            pending = buffer
            output = null
            process(buffer)
        }
        val target = output ?: buffer
        val before = target.position()
        val consumed = super.handleBuffer(target, presentationTimeUs, encodedAccessUnitCount)
        if (target !== buffer) buffer.position(buffer.position() + target.position() - before)
        if (consumed) pending = null
        return consumed
    }

    private fun process(buffer: ByteBuffer) {
        val f = format ?: return
        val cfg = OndaSettings.labs.value
        if (f.sampleMimeType != MimeTypes.AUDIO_RAW || f.channelCount != 2 || !OndaSpaceNative.available) return
        val bytes = when (f.pcmEncoding) {
            C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_16BIT -> 2
            else -> return
        }
        if (handle == 0L) {
            if (cfg.space == SpaceMode.Off) return
            handle = OndaSpaceNative.nativeCreate(f.sampleRate)
            if (handle == 0L) return
        }
        OndaSpaceNative.nativeSetMode(handle, cfg.space.native, cfg.spaceIntensity / 100f)

        val frames = buffer.remaining() / (bytes * 2)
        if (frames <= 0) return
        if (scratch.capacity() < buffer.remaining()) {
            scratch = ByteBuffer.allocateDirect(buffer.remaining()).order(ByteOrder.nativeOrder())
        }
        scratch.clear()
        scratch.put(buffer.duplicate())
        scratch.flip()
        if (samples.size < frames * 2) samples = FloatArray(frames * 2)
        val enc = f.pcmEncoding
        for (i in 0 until frames * 2) samples[i] = read(scratch, i * bytes, enc)
        OndaSpaceNative.nativeProcess(handle, samples, frames)
        for (i in 0 until frames * 2) write(scratch, i * bytes, enc, samples[i])
        output = scratch
    }

    private fun read(b: ByteBuffer, p: Int, encoding: Int): Float = when (encoding) {
        C.ENCODING_PCM_FLOAT -> b.getFloat(p)
        C.ENCODING_PCM_32BIT -> (b.getInt(p).toDouble() / 2147483648.0).toFloat()
        C.ENCODING_PCM_24BIT ->
            ((b.get(p).toInt() and 255) or ((b.get(p + 1).toInt() and 255) shl 8) or (b.get(p + 2).toInt() shl 16)) / 8388608f
        else -> b.getShort(p) / 32768f
    }

    private fun write(b: ByteBuffer, p: Int, encoding: Int, y: Float) {
        when (encoding) {
            C.ENCODING_PCM_FLOAT -> b.putFloat(p, y)
            C.ENCODING_PCM_32BIT -> b.putInt(p, (y.toDouble() * 2147483647.0).roundToInt().coerceIn(Int.MIN_VALUE, Int.MAX_VALUE))
            C.ENCODING_PCM_24BIT -> {
                val v = (y * 8388608f).roundToInt().coerceIn(-8388608, 8388607)
                b.put(p, v.toByte())
                b.put(p + 1, (v shr 8).toByte())
                b.put(p + 2, (v shr 16).toByte())
            }
            else -> b.putShort(p, (y * 32768f).roundToInt().coerceIn(-32768, 32767).toShort())
        }
    }

    /** Seek ou troca de música: esvazia o Onda Space, ou tira ele do caminho se está desligado. */
    private fun discontinuity() {
        pending = null
        output = null
        if (handle == 0L) return
        if (OndaSettings.labs.value.space == SpaceMode.Off) freeSpace() else OndaSpaceNative.nativeReset(handle)
    }

    private fun freeSpace() {
        pending = null
        output = null
        if (handle != 0L) {
            OndaSpaceNative.nativeDestroy(handle)
            handle = 0L
        }
    }

    override fun flush() {
        discontinuity()
        super.flush()
    }

    override fun reset() {
        freeSpace()
        super.reset()
    }

    override fun release() {
        freeSpace()
        super.release()
    }

    override fun handleDiscontinuity() {
        discontinuity()
        super.handleDiscontinuity()
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        if (streamOffsetUs != null && streamOffsetUs != outputStreamOffsetUs && handle != 0L &&
            OndaSettings.labs.value.space == SpaceMode.Off && OndaSpaceNative.nativeIsDry(handle)
        ) {
            freeSpace()
        }
        streamOffsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }
}
