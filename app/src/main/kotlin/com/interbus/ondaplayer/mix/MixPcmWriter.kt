package com.interbus.ondaplayer.mix

import com.interbus.ondaplayer.engine.EqualizerDsp
import com.interbus.ondaplayer.engine.PlaybackSpeed
import com.interbus.ondaplayer.engine.SpatialEffectsDsp
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Bounded-memory resampling. Position continues across decoder output buffers. */
class MixPcmWriter(private val out: OutputStream, private val channels: Int, speed: Float, private val eq: EqualizerDsp?, private val spatial: SpatialEffectsDsp? = null) {
    private val step = PlaybackSpeed.sanitize(speed).toDouble()
    private val previous = FloatArray(channels)
    private val current = FloatArray(channels)
    private var index = -1L
    private var next = 0.0
    var frames = 0L
        private set
    fun frame(samples: FloatArray) {
        index++
        for(ch in 0 until channels) current[ch] = eq?.sample(samples[ch],ch) ?: samples[ch]
        spatial?.process(current)
        while(next <= index) {
            val fraction = if(index == 0L) 1f else (next - (index-1)).toFloat().coerceIn(0f,1f)
            for(ch in 0 until channels) {
                val x = previous[ch] + (current[ch] - previous[ch]) * fraction
                val sample = ((if(x.isFinite()) x else 0f).coerceIn(-1f,1f) * 32767).roundToInt()
                out.write(sample and 255); out.write((sample shr 8) and 255)
            }
            frames++; next += step
        }
        current.copyInto(previous)
    }
    /** Hold the last sample through the final frame interval. */
    fun finish() {
        while(index >= 0 && next < index + 1) {
            for(ch in 0 until channels) {
                val sample=(current[ch].coerceIn(-1f,1f)*32767).roundToInt()
                out.write(sample and 255); out.write((sample shr 8) and 255)
            }
            frames++; next += step
        }
    }
    companion object {
        fun wavHeader(sampleRate: Int, channels: Int, frames: Long): ByteArray {
            val bytes = frames * channels * 2
            require(bytes <= 0xffffffffL - 36) { "A versão ultrapassa o limite WAV de 4 GB" }
            return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt((36+bytes).toInt()); put("WAVEfmt ".toByteArray()); putInt(16)
                putShort(1); putShort(channels.toShort()); putInt(sampleRate); putInt(sampleRate*channels*2)
                putShort((channels*2).toShort()); putShort(16); put("data".toByteArray()); putInt(bytes.toInt())
            }.array()
        }
    }
}
