package com.interbus.ondaplayer.data

import android.content.Context
import android.os.Process
import com.interbus.ondaplayer.engine.LumeNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Forma de onda de verdade para a barra "ondinha": a música é lida uma vez, em segundo plano, e
 * vira [BARS] alturas (o volume médio de cada pedacinho). O resultado fica guardado no cache,
 * então da segunda vez em diante aparece na hora. Só roda quando a ondinha está escolhida.
 *
 * Quem lê é o Lume, o mesmo motor que toca. Se ele não abrir a faixa, volta nulo e a barra usa o desenho de reserva.
 */
object Waveforms {
    const val BARS = 72
    private const val VERSION = 2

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

    /** Lê a faixa inteira pelo Lume (o mesmo motor que toca) e mede o volume de cada pedaço. */
    private suspend fun measure(context: Context, t: Track): FloatArray? {
        if (!LumeNative.available) return null
        val handle = context.contentResolver.openFileDescriptor(t.uri, "r")?.use { LumeNative.open(it.fd) } ?: 0L
        if (handle == 0L) return null
        try {
            val meta = LumeNative.info(handle)
            val bits = meta[2].toInt()
            val frames = meta[3]
            if (frames <= 0) return null
            val wide = bits > 16 || bits == 0 // saída float estéreo; senão PCM 16 bits estéreo
            val block = if (wide) 8 else 4
            val pcm = ByteArray(32768)
            val sums = DoubleArray(BARS)
            val counts = IntArray(BARS)
            var frame = 0L
            while (currentCoroutineContext().isActive) {
                val got = LumeNative.read(handle, pcm, wide)
                if (got < 0) return null
                if (got == 0) break
                val bar = ((frame.toDouble() / frames) * BARS).toInt().coerceIn(0, BARS - 1)
                val buf = ByteBuffer.wrap(pcm, 0, got).order(ByteOrder.LITTLE_ENDIAN)
                val count = got / block
                var s = 0.0
                var c = 0
                // Um em cada 8 quadros basta para o volume médio (e gasta 8x menos).
                var i = 0
                while (i < count) {
                    val v = if (wide) buf.getFloat(i * block).toDouble() else buf.getShort(i * block) / 32768.0
                    s += v * v; c++
                    i += 8
                }
                sums[bar] += s; counts[bar] += c
                frame += count
            }
            if (!currentCoroutineContext().isActive) return null
            val rms = FloatArray(BARS) { if (counts[it] > 0) sqrt(sums[it] / counts[it]).toFloat() else 0f }
            // Pedaço sem leitura (raro): copia o vizinho para não abrir buraco na onda.
            for (i in 1 until BARS) if (counts[i] == 0) rms[i] = rms[i - 1]
            val max = rms.maxOrNull()?.takeIf { it > 1e-6f } ?: return null
            return FloatArray(BARS) { (0.14f + 0.86f * (rms[it] / max).pow(0.8f)).coerceIn(0.14f, 1f) }
        } finally {
            LumeNative.close(handle)
        }
    }
}
