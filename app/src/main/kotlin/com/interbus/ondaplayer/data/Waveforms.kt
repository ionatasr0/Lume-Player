package com.interbus.ondaplayer.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Forma de onda de verdade para a barra "ondinha": a música é lida uma vez, em segundo plano, e
 * vira [BARS] alturas (o volume médio de cada pedacinho). O resultado fica guardado no cache,
 * então da segunda vez em diante aparece na hora. Só roda quando a ondinha está escolhida.
 *
 * Formatos que o Android não abre sozinho (WMA) voltam nulo: a barra usa o desenho de reserva.
 */
object Waveforms {
    const val BARS = 72
    private const val VERSION = 1

    private val memory = object : android.util.LruCache<String, FloatArray>(24) {}

    private fun key(t: Track) = "${t.id}_${t.sizeBytes}_$VERSION"

    /** Já pronta na memória (sem ler nada). */
    fun cached(t: Track): FloatArray? = memory.get(key(t))

    suspend fun load(context: Context, t: Track): FloatArray? = withContext(Dispatchers.IO) {
        val k = key(t)
        memory.get(k)?.let { return@withContext it }
        val dir = File(context.cacheDir, "ondas").apply { mkdirs() }
        val file = File(dir, "$k.bin")
        if (file.exists()) {
            runCatching {
                DataInputStream(file.inputStream().buffered()).use { inp -> FloatArray(inp.readInt()) { inp.readFloat() } }
            }.getOrNull()?.takeIf { it.size == BARS }?.let { memory.put(k, it); return@withContext it }
        }
        // Prioridade baixa: a música tocando vem sempre antes do desenho da barra.
        val tid = Process.myTid()
        val before = runCatching { Process.getThreadPriority(tid) }.getOrDefault(Process.THREAD_PRIORITY_DEFAULT)
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        val peaks = try {
            runCatching { measure(context, t) }.getOrNull()
        } finally {
            runCatching { Process.setThreadPriority(before) }
        }
        if (peaks != null) {
            memory.put(k, peaks)
            runCatching {
                DataOutputStream(file.outputStream().buffered()).use { out -> out.writeInt(peaks.size); peaks.forEach { out.writeFloat(it) } }
            }
        }
        peaks
    }

    private suspend fun measure(context: Context, t: Track): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, t.uri, null)
            val idx = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            val fmt = ex.getTrackFormat(idx)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            val durUs = (if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L)
                .takeIf { it > 0 } ?: (t.durationMs * 1000L).takeIf { it > 0 } ?: return null
            ex.selectTrack(idx)
            codec = MediaCodec.createDecoderByType(mime).apply { configure(fmt, null, null, 0); start() }

            val sums = DoubleArray(BARS)
            val counts = IntArray(BARS)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var floatPcm = false
            var channels = fmt.takeIf { it.containsKey(MediaFormat.KEY_CHANNEL_COUNT) }?.getInteger(MediaFormat.KEY_CHANNEL_COUNT) ?: 2
            var idle = 0
            while (currentCoroutineContext().isActive) {
                if (!inputDone) {
                    val ib = codec.dequeueInputBuffer(5_000)
                    if (ib >= 0) {
                        val buf = codec.getInputBuffer(ib) ?: continue
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ib, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val ob = codec.dequeueOutputBuffer(info, 5_000)
                when {
                    ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING) && of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    ob >= 0 -> {
                        idle = 0
                        val out = codec.getOutputBuffer(ob)
                        if (out != null && info.size > 0) {
                            val b = ((info.presentationTimeUs.toDouble() / durUs) * BARS).toInt().coerceIn(0, BARS - 1)
                            out.position(info.offset); out.limit(info.offset + info.size)
                            out.order(ByteOrder.nativeOrder())
                            // Um em cada 8 quadros basta para o volume médio (e gasta 8x menos).
                            val step = 8 * channels.coerceAtLeast(1)
                            var s = 0.0
                            var c = 0
                            if (floatPcm) {
                                val fb = out.asFloatBuffer()
                                var i = 0
                                while (i < fb.limit()) { val v = fb.get(i).toDouble(); s += v * v; c++; i += step }
                            } else {
                                val sb = out.asShortBuffer()
                                var i = 0
                                while (i < sb.limit()) { val v = sb.get(i) / 32768.0; s += v * v; c++; i += step }
                            }
                            sums[b] += s; counts[b] += c
                        }
                        codec.releaseOutputBuffer(ob, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                    else -> if (inputDone && ++idle > 200) break // decodificador parado: desiste
                }
            }
            if (!currentCoroutineContext().isActive) return null
            val rms = FloatArray(BARS) { if (counts[it] > 0) sqrt(sums[it] / counts[it]).toFloat() else 0f }
            // Pedaço sem leitura (raro): copia o vizinho para não abrir buraco na onda.
            for (i in 1 until BARS) if (counts[i] == 0) rms[i] = rms[i - 1]
            val max = rms.maxOrNull()?.takeIf { it > 1e-6f } ?: return null
            return FloatArray(BARS) { (0.14f + 0.86f * (rms[it] / max).pow(0.8f)).coerceIn(0.14f, 1f) }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ex.release() }
        }
    }
}
