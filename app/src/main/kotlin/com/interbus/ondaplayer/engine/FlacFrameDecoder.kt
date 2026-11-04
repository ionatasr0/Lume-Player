package com.interbus.ondaplayer.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** STREAMINFO do FLAC. */
class FlacStreamInfo(
    val minBlockSize: Int,
    val maxBlockSize: Int,
    val maxFrameSize: Int,
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val totalSamples: Long,
) {
    companion object {
        /** Lê a partir do "fLaC" + cabeçalho de bloco, ou direto do bloco STREAMINFO. */
        fun parse(data: ByteArray): FlacStreamInfo {
            val offset = if (data.size >= 42 && data[0] == 'f'.code.toByte() && data[1] == 'L'.code.toByte() &&
                data[2] == 'a'.code.toByte() && data[3] == 'C'.code.toByte()
            ) 8 else 0
            require(data.size >= offset + 18) { "STREAMINFO curto" }
            val r = BitReader(data, offset, data.size)
            val minBlock = r.read(16)
            val maxBlock = r.read(16)
            r.read(24)
            val maxFrame = r.read(24)
            val rate = r.read(20)
            val channels = r.read(3) + 1
            val bps = r.read(5) + 1
            val total = (r.read(4).toLong() shl 32) or (r.read(32).toLong() and 0xFFFFFFFFL)
            return FlacStreamInfo(minBlock, maxBlock, maxFrame, rate, channels, bps, total)
        }
    }
}

class FlacDecodeException(message: String) : Exception(message)

/** Leitor de bits big-endian sobre um array. */
class BitReader(private var buf: ByteArray, private var pos: Int, private var limit: Int) {
    private var cache = 0L
    private var bits = 0

    fun reset(buffer: ByteArray, start: Int, end: Int) {
        buf = buffer; pos = start; limit = end; cache = 0L; bits = 0
    }

    private fun fill(n: Int) {
        while (bits < n) {
            if (pos >= limit) throw FlacDecodeException("Fim inesperado do frame")
            cache = (cache shl 8) or (buf[pos++].toLong() and 0xFF)
            bits += 8
        }
    }

    /** Até 32 bits, sem sinal (devolvido em Int; 32 bits podem ficar negativos). */
    fun read(n: Int): Int {
        if (n == 0) return 0
        fill(n)
        bits -= n
        return ((cache ushr bits) and ((1L shl n) - 1)).toInt()
    }

    fun readSigned(n: Int): Int {
        if (n == 0) return 0
        val v = read(n)
        return (v shl (32 - n)) shr (32 - n)
    }

    fun readLongSigned(n: Int): Long {
        if (n <= 32) return readSigned(n).toLong()
        val hi = read(n - 32).toLong()
        val lo = read(32).toLong() and 0xFFFFFFFFL
        val v = (hi shl 32) or lo
        return (v shl (64 - n)) shr (64 - n)
    }

    fun readUnary(): Int {
        var count = 0
        while (true) {
            if (bits == 0) fill(8)
            val bit = ((cache ushr (bits - 1)) and 1L).toInt()
            bits--
            if (bit == 1) return count
            count++
        }
    }

    fun readRice(k: Int): Int {
        val q = readUnary()
        val r = read(k)
        val u = (q shl k) or r
        return (u ushr 1) xor -(u and 1)
    }

    fun alignToByte() {
        bits -= bits % 8
    }

    fun bytePosition(): Int = pos - bits / 8
}

/**
 * Decodificador de frames FLAC em Kotlin puro.
 * Saída intercalada little-endian: PCM 16 bits para fontes de até 16 bits,
 * float 32 bits (amostra / 2^(bps-1)) para fontes de 17 a 24 bits — sem reduzir para 16.
 */
class FlacFrameDecoder(val info: FlacStreamInfo) {
    val outputFloat: Boolean = info.bitsPerSample > 16
    val bytesPerSample: Int = if (outputFloat) 4 else 2
    private val maxBlock = if (info.maxBlockSize in 16..65535) info.maxBlockSize else 65535
    private val channelData = Array(info.channels.coerceAtLeast(1)) { IntArray(maxBlock) }
    private val reader = BitReader(ByteArray(0), 0, 0)

    /** Bytes do último frame decodificado, incluindo o CRC-16. */
    var lastFrameBytes = 0
        private set

    val maxOutputBytes: Int get() = maxBlock * info.channels * bytesPerSample

    init {
        if (info.bitsPerSample !in 4..24) throw FlacDecodeException("Profundidade não suportada: ${info.bitsPerSample}")
        if (info.channels !in 1..8) throw FlacDecodeException("Canais não suportados: ${info.channels}")
    }

    /** Decodifica um frame e escreve em [out]. Devolve o número de amostras por canal. */
    fun decode(src: ByteArray, length: Int, out: ByteBuffer): Int {
        lastFrameBytes = 0
        if (length !in 0..src.size) throw FlacDecodeException("Limites do frame inválidos")
        var start = 0
        // Procura a sincronia caso venham bytes antes do frame.
        while (start + 1 < length && !((src[start].toInt() and 0xFF) == 0xFF && (src[start + 1].toInt() and 0xFC) == 0xF8)) start++
        if (start + 1 >= length) throw FlacDecodeException("Frame sem sincronia")
        val r = reader
        r.reset(src, start, length)

        r.read(14) // sync
        r.read(1)
        r.read(1) // blocking strategy
        val blockCode = r.read(4)
        val rateCode = r.read(4)
        val channelCode = r.read(4)
        val sizeCode = r.read(3)
        r.read(1)
        readUtf8Number(r)
        val blockSize = when (blockCode) {
            0 -> throw FlacDecodeException("Tamanho de bloco reservado")
            1 -> 192
            in 2..5 -> 576 shl (blockCode - 2)
            6 -> r.read(8) + 1
            7 -> r.read(16) + 1
            else -> 256 shl (blockCode - 8)
        }
        when (rateCode) {
            12 -> r.read(8)
            13, 14 -> r.read(16)
            15 -> throw FlacDecodeException("Taxa inválida")
        }
        r.read(8) // CRC-8 do cabeçalho
        if (FlacCrc.crc8(src, start, r.bytePosition()) != 0) throw FlacDecodeException("CRC-8 FLAC inválido")
        if (blockSize > maxBlock) throw FlacDecodeException("Bloco maior que o STREAMINFO")

        val bps = when (sizeCode) {
            0 -> info.bitsPerSample
            1 -> 8
            2 -> 12
            4 -> 16
            5 -> 20
            6 -> 24
            else -> throw FlacDecodeException("Profundidade do frame não suportada")
        }
        // Output encoding is chosen from STREAMINFO. A changed header must not
        // alter the divisor or the PCM16 shift underneath that encoding.
        if (bps != info.bitsPerSample) throw FlacDecodeException("Profundidade mudou no meio do arquivo")
        val channels: Int
        val assignment: Int
        if (channelCode < 8) {
            channels = channelCode + 1
            assignment = 0
        } else if (channelCode <= 10) {
            channels = 2
            assignment = channelCode
        } else throw FlacDecodeException("Canais reservados")
        if (channels != info.channels) throw FlacDecodeException("Canais mudaram no meio do arquivo")

        for (ch in 0 until channels) {
            val extra = when {
                assignment == 8 && ch == 1 -> 1 // left/side: side tem 1 bit a mais
                assignment == 9 && ch == 0 -> 1 // side/right
                assignment == 10 && ch == 1 -> 1 // mid/side
                else -> 0
            }
            decodeSubframe(r, channelData[ch], blockSize, bps + extra)
        }
        r.alignToByte()
        r.read(16) // Require the footer even when the caller provides a whole packet.
        val frameEnd = r.bytePosition()
        if (FlacCrc.crc16(src, start, frameEnd) != 0) throw FlacDecodeException("CRC-16 FLAC inválido")

        // Descorrelação estéreo.
        if (assignment != 0) {
            val a = channelData[0]
            val b = channelData[1]
            when (assignment) {
                8 -> for (i in 0 until blockSize) b[i] = a[i] - b[i]
                9 -> for (i in 0 until blockSize) a[i] = a[i] + b[i]
                10 -> for (i in 0 until blockSize) {
                    var mid = a[i]
                    val side = b[i]
                    mid = (mid shl 1) or (side and 1)
                    a[i] = (mid + side) shr 1
                    b[i] = (mid - side) shr 1
                }
            }
        }

        // Validate every reconstructed sample before writing any PCM. Clamping
        // here would hide predictor/scale errors and turn corruption into noise.
        val minimum = -(1 shl (bps - 1))
        val maximum = (1 shl (bps - 1)) - 1
        for (ch in 0 until channels) for (i in 0 until blockSize) {
            if (channelData[ch][i] !in minimum..maximum) throw FlacDecodeException("Amostra FLAC fora da escala PCM")
        }
        out.order(ByteOrder.LITTLE_ENDIAN)
        if (outputFloat) {
            val scale = 1f / (1 shl (bps - 1)).toFloat()
            for (i in 0 until blockSize) for (ch in 0 until channels) out.putFloat(channelData[ch][i] * scale)
        } else {
            val shift = 16 - bps
            for (i in 0 until blockSize) for (ch in 0 until channels) out.putShort((channelData[ch][i] shl shift).toShort())
        }
        lastFrameBytes = frameEnd - start
        return blockSize
    }

    private fun readUtf8Number(r: BitReader) {
        val first = r.read(8)
        val extra = when {
            first and 0x80 == 0 -> 0
            first and 0xE0 == 0xC0 -> 1
            first and 0xF0 == 0xE0 -> 2
            first and 0xF8 == 0xF0 -> 3
            first and 0xFC == 0xF8 -> 4
            first and 0xFE == 0xFC -> 5
            first == 0xFE -> 6
            else -> throw FlacDecodeException("Número do frame inválido")
        }
        repeat(extra) { r.read(8) }
    }

    private fun decodeSubframe(r: BitReader, out: IntArray, blockSize: Int, bpsIn: Int) {
        r.read(1)
        val type = r.read(6)
        var wasted = 0
        if (r.read(1) == 1) wasted = r.readUnary() + 1
        val bps = bpsIn - wasted
        if (bps !in 1..bpsIn) throw FlacDecodeException("Bits desperdiçados inválidos")
        when {
            type == 0 -> {
                val v = r.readSigned(bps)
                java.util.Arrays.fill(out, 0, blockSize, v)
            }
            type == 1 -> for (i in 0 until blockSize) out[i] = r.readSigned(bps)
            type in 8..12 -> {
                val order = type - 8
                if (order > blockSize) throw FlacDecodeException("Ordem do preditor inválida")
                for (i in 0 until order) out[i] = r.readSigned(bps)
                readResidual(r, out, blockSize, order)
                restoreFixed(out, blockSize, order)
            }
            type in 32..63 -> {
                val order = type - 31
                if (order > blockSize) throw FlacDecodeException("Ordem LPC inválida")
                for (i in 0 until order) out[i] = r.readSigned(bps)
                val precision = r.read(4) + 1
                if (precision == 16) throw FlacDecodeException("Precisão LPC inválida")
                val shift = r.readSigned(5)
                val coefs = IntArray(order) { r.readSigned(precision) }
                readResidual(r, out, blockSize, order)
                restoreLpc(out, blockSize, coefs, shift)
            }
            else -> throw FlacDecodeException("Subframe reservado: $type")
        }
        val minimum = -(1 shl (bps - 1))
        val maximum = (1 shl (bps - 1)) - 1
        for (i in 0 until blockSize) {
            if (out[i] !in minimum..maximum) throw FlacDecodeException("Preditor FLAC fora da escala PCM")
            if (wasted > 0) out[i] = out[i] shl wasted
        }
    }

    private fun readResidual(r: BitReader, out: IntArray, blockSize: Int, order: Int) {
        val method = r.read(2)
        if (method > 1) throw FlacDecodeException("Resíduo reservado")
        val paramBits = if (method == 0) 4 else 5
        val escape = if (method == 0) 15 else 31
        val partitionOrder = r.read(4)
        val partitions = 1 shl partitionOrder
        if (blockSize % partitions != 0) throw FlacDecodeException("Partições não dividem o bloco")
        val perPartition = blockSize shr partitionOrder
        var index = order
        for (p in 0 until partitions) {
            val count = if (p == 0) perPartition - order else perPartition
            if (count < 0) throw FlacDecodeException("Partição inválida")
            val k = r.read(paramBits)
            if (k == escape) {
                val n = r.read(5)
                for (j in 0 until count) out[index++] = r.readSigned(n)
            } else {
                for (j in 0 until count) out[index++] = r.readRice(k)
            }
        }
    }

    private fun restoreFixed(s: IntArray, n: Int, order: Int) {
        when (order) {
            0 -> Unit
            1 -> for (i in 1 until n) s[i] += s[i - 1]
            2 -> for (i in 2 until n) s[i] += 2 * s[i - 1] - s[i - 2]
            3 -> for (i in 3 until n) s[i] += 3 * s[i - 1] - 3 * s[i - 2] + s[i - 3]
            4 -> for (i in 4 until n) s[i] += 4 * s[i - 1] - 6 * s[i - 2] + 4 * s[i - 3] - s[i - 4]
        }
    }

    private fun restoreLpc(s: IntArray, n: Int, coefs: IntArray, shift: Int) {
        val order = coefs.size
        for (i in order until n) {
            var sum = 0L
            for (j in 0 until order) sum += coefs[j].toLong() * s[i - 1 - j]
            val restored = s[i].toLong() + (if (shift >= 0) sum shr shift else sum shl -shift)
            if (restored !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) throw FlacDecodeException("Overflow LPC")
            s[i] = restored.toInt()
        }
    }
}

/** FLAC CRC polynomials, initial value zero; tables avoid per-bit work in playback. */
private object FlacCrc {
    private fun table(width: Int, polynomial: Int) = IntArray(256) { byte ->
        var value = byte shl (width - 8)
        repeat(8) { value = if (value and (1 shl (width - 1)) != 0) (value shl 1) xor polynomial else value shl 1 }
        value and ((1 shl width) - 1)
    }
    private val crc8Table = table(8, 0x07)
    private val crc16Table = table(16, 0x8005)
    fun crc8(bytes: ByteArray, start: Int, end: Int): Int {
        var crc = 0
        for (i in start until end) crc = crc8Table[crc xor (bytes[i].toInt() and 255)]
        return crc
    }
    fun crc16(bytes: ByteArray, start: Int, end: Int): Int {
        var crc = 0
        for (i in start until end) crc = ((crc shl 8) xor crc16Table[(crc ushr 8) xor (bytes[i].toInt() and 255)]) and 65535
        return crc
    }
}
