package com.interbus.ondaplayer.engine

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/** Lê do cabeçalho ASF qual codec WMA é: a extensão não diz se é sem perdas. */
object WmaCodec {
    private const val LOSSLESS = 0x0163

    private fun guid(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private val ASF = guid("30 26 B2 75 8E 66 CF 11 A6 D9 00 AA 00 62 CE 6C")
    private val STREAM = guid("91 07 DC B7 B7 A9 CF 11 8E E6 00 C0 0C 20 53 65")
    private val AUDIO = guid("40 9E 69 F8 4D 5B CF 11 A8 FD 00 80 5F 5C 44 2B")

    fun isLossless(input: InputStream): Boolean = formatTag(input) == LOSSLESS

    private fun ByteArray.le(offset: Int, count: Int): Long =
        (0 until count).fold(0L) { acc, i -> acc or ((this[offset + i].toLong() and 0xFF) shl (8 * i)) }

    /** wFormatTag da primeira faixa de áudio, ou null se não der para ler. */
    private fun formatTag(input: InputStream): Int? {
        try {
            val data = DataInputStream(input.buffered())
            fun read(n: Int) = ByteArray(n).also { data.readFully(it) }

            val header = read(30)
            if (!header.copyOf(16).contentEquals(ASF)) return null

            repeat(header.le(24, 4).toInt()) {
                val obj = read(24)
                var rest = obj.le(16, 8) - 24
                if (obj.copyOf(16).contentEquals(STREAM) && rest >= 56) {
                    val body = read(56)
                    rest -= 56
                    if (body.copyOf(16).contentEquals(AUDIO)) return body.le(54, 2).toInt()
                }
                while (rest > 0) {
                    val skipped = data.skip(rest)
                    if (skipped > 0) rest -= skipped
                    else {
                        data.readByte()
                        rest--
                    }
                }
            }
        } catch (_: IOException) {
            // arquivo cortado ou corrompido
        }
        return null
    }
}
