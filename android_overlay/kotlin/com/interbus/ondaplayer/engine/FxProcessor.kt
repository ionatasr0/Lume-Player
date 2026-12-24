package com.interbus.ondaplayer.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Efeitos do Onda sobre o PCM do Lume, no próprio bloco (estéreo, 16 bits ou float).
 * Sem efeito ligado, o áudio passa direto, sem cópia nem conta.
 */
internal class FxProcessor {
    private val dsp = FxDsp()
    private var bufL = FloatArray(4096)
    private var bufR = FloatArray(4096)
    private var seed = 0x1234567

    fun configure(rate: Int) = dsp.configure(if (rate > 0) rate else 44100)

    fun reset() = dsp.reset()

    fun process(data: ByteArray, length: Int, wide: Boolean) {
        if (!(OndaFx.active || dsp.busy)) return
        val block = if (wide) 8 else 4
        val frames = length / block
        if (frames <= 0) return
        if (bufL.size < frames) { bufL = FloatArray(frames + frames / 2); bufR = FloatArray(bufL.size) }
        val l = bufL
        val r = bufR
        val buf = ByteBuffer.wrap(data, 0, frames * block).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        if (wide) for (i in 0 until frames) {
            l[i] = buf.getFloat(pos); r[i] = buf.getFloat(pos + 4); pos += 8
        } else for (i in 0 until frames) {
            l[i] = buf.getShort(pos) * (1f / 32768f); r[i] = buf.getShort(pos + 2) * (1f / 32768f); pos += 4
        }

        dsp.process(l, r, frames, OndaFx.settings)

        // Em 16 bits entra um dither TPDF bem leve: os efeitos trabalham em float e arredondar
        // seco deixaria um chiadinho granulado nas partes baixas.
        pos = 0
        if (wide) for (i in 0 until frames) {
            buf.putFloat(pos, clamp(l[i])); buf.putFloat(pos + 4, clamp(r[i])); pos += 8
        } else for (i in 0 until frames) {
            buf.putShort(pos, to16(l[i])); buf.putShort(pos + 2, to16(r[i])); pos += 4
        }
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

    private fun clamp(x: Float): Float = if (x > 1f) 1f else if (x < -1f) -1f else x
}
