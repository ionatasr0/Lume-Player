package com.interbus.ondaplayer.playback

import android.content.Context
import android.net.Uri
import com.interbus.ondaplayer.data.NormalizeMode
import java.io.FileInputStream
import kotlin.math.pow

/**
 * Normalização de volume pelas tags ReplayGain que já estão nos arquivos.
 * Lê FLAC/OGG/Opus (Vorbis comment), MP3 (ID3 TXXX), M4A (iTunes "----") e Opus (R128).
 * Só abaixa o volume: ganho positivo vira 0 dB, então nunca estoura.
 * Música sem tag toca como está.
 *
 * Sem biblioteca de mídia: procura o nome da tag nos bytes do começo (e do fim, onde o M4A guarda
 * o moov) do arquivo e lê o número que vem depois dele.
 */
object ReplayGain {
    private const val HEAD = 1024 * 1024
    private const val TAIL = 512 * 1024

    /** Fator de volume (0.05..1) para a faixa em [uri]. Chamar fora da thread principal. */
    fun factor(context: Context, uri: Uri, mode: NormalizeMode): Float {
        if (mode == NormalizeMode.Off) return 1f
        val text = readEdges(context, uri) ?: return 1f
        val db = gainFromText(text, mode) ?: return 1f
        return 10f.pow(db.coerceAtMost(0f) / 20f).coerceIn(0.05f, 1f)
    }

    private fun readEdges(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val size = ch.size()
                val head = java.nio.ByteBuffer.allocate(minOf(size, HEAD.toLong()).toInt())
                ch.position(0)
                while (head.hasRemaining() && ch.read(head) > 0) { /* lê tudo */ }
                val sb = StringBuilder(String(head.array(), 0, head.position(), Charsets.ISO_8859_1))
                if (size > HEAD) {
                    val tailStart = maxOf(HEAD.toLong(), size - TAIL)
                    val tail = java.nio.ByteBuffer.allocate((size - tailStart).toInt())
                    ch.position(tailStart)
                    while (tail.hasRemaining() && ch.read(tail) > 0) { /* lê tudo */ }
                    sb.append(String(tail.array(), 0, tail.position(), Charsets.ISO_8859_1))
                }
                sb.toString()
            }
        }
    }.getOrNull()

    private fun gainFromText(text: String, mode: NormalizeMode): Float? {
        val album = mode == NormalizeMode.Album
        val primary = if (album) "REPLAYGAIN_ALBUM_GAIN" else "REPLAYGAIN_TRACK_GAIN"
        val fallback = if (album) "REPLAYGAIN_TRACK_GAIN" else "REPLAYGAIN_ALBUM_GAIN"
        valueAfter(text, primary)?.let { parseDb(it) }?.let { return it }
        // Opus: R128 em 1/256 dB, referência −23 LUFS (o ReplayGain usa −18: soma 5 dB).
        val r128 = if (album) "R128_ALBUM_GAIN" else "R128_TRACK_GAIN"
        valueAfter(text, r128)?.let { Regex("^[+-]?\\d+").find(it)?.value?.toIntOrNull() }?.let { return it / 256f + 5f }
        return valueAfter(text, fallback)?.let { parseDb(it) }
    }

    /** Até 48 caracteres depois do nome da tag (sem diferenciar maiúsculas), onde mora o valor. */
    private fun valueAfter(text: String, key: String): String? {
        val at = text.indexOf(key, ignoreCase = true)
        if (at < 0) return null
        val from = at + key.length
        return text.substring(from, minOf(text.length, from + 48))
    }

    /** "=-7.32 dB", "\u0000+1,5 dB", "-3.2" → dB (primeiro número que aparecer logo depois da tag). */
    private fun parseDb(raw: String): Float? {
        val number = Regex("[+-]?\\d+([.,]\\d+)?").find(raw)?.value?.replace(',', '.') ?: return null
        return number.toFloatOrNull()?.takeIf { it in -60f..60f }
    }
}
