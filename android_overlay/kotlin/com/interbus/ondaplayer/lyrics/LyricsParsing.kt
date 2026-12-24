package com.interbus.ondaplayer.lyrics

import java.io.DataInputStream
import java.io.InputStream
import java.nio.charset.Charset

/** Uma palavra (ou sílaba) com o tempo em que começa a ser cantada. `text` guarda o espaço original. */
data class LyricWord(val text: String, val timeMs: Long, val endMs: Long = -1L)

/** Linha com tempo. `words` vazio = a letra só tem tempo por linha. */
/** `endMs` = quando a voz para (-1 = a letra não diz). `background` = voz de fundo, cantada junto. */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val endMs: Long = -1L,
    val background: List<LyricWord> = emptyList(),
) {
    val backgroundText: String get() = background.joinToString("") { it.text }.replace(Regex("""\s+"""), " ").trim()
}

/** De onde veio a letra que está na tela (mostrado no painel de letras). */
enum class LyricsOrigin(val label: String) {
    Online("Letra automática"),
    File("Arquivo"),
    /** Arquivo .lrc/.ttml que a pessoa escolheu para esta música: vale acima de tudo. */
    Chosen("Arquivo escolhido"),
}

/** Letra sincronizada (linhas com tempo) ou só texto. */
data class Lyrics(
    val synced: List<LyricLine>,
    val plain: String,
    val source: String,
    val origin: LyricsOrigin = LyricsOrigin.File,
) {
    val isSynced: Boolean get() = synced.isNotEmpty()
    val isEmpty: Boolean get() = synced.isEmpty() && plain.isBlank()
    /** Tem tempo por palavra (Enhanced LRC ou TTML): dá para acender palavra por palavra. */
    val hasWordTiming: Boolean = synced.any { it.words.isNotEmpty() }
}

/**
 * LRC comum ([00:12.40]linha) e Enhanced LRC, com tempo por palavra ou sílaba:
 * [00:12.40]<00:12.40>Pa<00:12.70>lavra <00:13.10>
 */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val metaTag = Regex("""^\[[a-zA-Z]+:.*]$""")
    private val wordTag = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

    fun looksSynced(text: String): Boolean = timeTag.containsMatchIn(text)

    fun parse(text: String, source: String): Lyrics {
        val clean = text.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")
        if (!looksSynced(clean)) {
            val plain = clean.lines().filterNot { metaTag.matches(it.trim()) }.joinToString("\n").trim()
            return Lyrics(emptyList(), plain, source)
        }
        val offset = offsetTag.find(clean)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = ArrayList<LyricLine>()
        for (raw in clean.lines()) {
            val matches = timeTag.findAll(raw).toList()
            if (matches.isEmpty()) continue
            val rawBody = raw.substring(matches.last().range.last + 1)
            val body = rawBody.replace(wordTag, "").trim()
            // Tempo por palavra é absoluto: só vale quando a linha tem um único tempo (não é refrão repetido).
            val words = if (matches.size == 1) words(rawBody, offset) else emptyList()
            for (m in matches) {
                lines += LyricLine((m.toMs() - offset).coerceAtLeast(0), body, words)
            }
        }
        lines.sortBy { it.timeMs }
        val plain = lines.filter { it.text.isNotEmpty() }.joinToString("\n") { it.text }
        return Lyrics(lines, plain, source)
    }

    private fun words(body: String, offset: Long): List<LyricWord> {
        val tags = wordTag.findAll(body).toList()
        if (tags.isEmpty()) return emptyList()
        val out = ArrayList<LyricWord>(tags.size)
        for ((i, m) in tags.withIndex()) {
            val end = tags.getOrNull(i + 1)?.range?.first ?: body.length
            var segment = body.substring(m.range.last + 1, end)
            if (out.isEmpty()) segment = segment.trimStart()
            if (segment.isBlank()) {
                // Tag final só marca o fim da palavra anterior; o espaço solto vai para ela.
                if (segment.isNotEmpty() && out.isNotEmpty()) {
                    val last = out.removeAt(out.lastIndex)
                    out += last.copy(text = last.text + " ")
                }
                continue
            }
            val stop = tags.getOrNull(i + 1)?.let { (it.toMs() - offset).coerceAtLeast(0) } ?: -1L
            out += LyricWord(segment, (m.toMs() - offset).coerceAtLeast(0), stop)
        }
        return out
    }

    private fun MatchResult.toMs(): Long {
        val min = groupValues[1].toLong()
        val sec = groupValues[2].toLong()
        val frac = groupValues[3]
        val ms = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return min * 60_000 + sec * 1000 + ms
    }

    fun decode(bytes: ByteArray): String = when {
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> utf8OrLatin1(bytes)
    }

    fun utf8OrLatin1(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
        return try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            String(bytes, Charset.forName("ISO-8859-1"))
        }
    }
}

/** Lê letras embutidas: FLAC (Vorbis comment), MP3 (ID3v2 USLT) e M4A (©lyr). */
object EmbeddedLyrics {
    private const val MAX_TEXT = 512 * 1024

    fun read(input: InputStream): String? {
        val s = DataInputStream(input.buffered(64 * 1024))
        s.mark(16)
        val head = ByteArray(12)
        val got = readFullyUpTo(s, head)
        s.reset()
        if (got < 4) return null
        return when {
            head[0] == 'f'.code.toByte() && head[1] == 'L'.code.toByte() && head[2] == 'a'.code.toByte() && head[3] == 'C'.code.toByte() -> flac(s)
            head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() -> id3(s)
            got >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> mp4(s)
            else -> null
        }
    }

    private fun readFullyUpTo(s: InputStream, b: ByteArray): Int {
        var n = 0
        while (n < b.size) {
            val r = s.read(b, n, b.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    private fun skip(s: InputStream, count: Long) {
        var left = count
        while (left > 0) {
            val k = s.skip(left)
            if (k <= 0) {
                if (s.read() < 0) return
                left--
            } else left -= k
        }
    }

    // ── FLAC ──
    private fun flac(s: DataInputStream): String? {
        skip(s, 4)
        while (true) {
            val header = s.readInt()
            val last = (header ushr 31) != 0
            val type = (header ushr 24) and 0x7F
            val len = header and 0xFFFFFF
            if (type == 4 && len < 8 * 1024 * 1024) {
                val block = ByteArray(len)
                s.readFully(block)
                return vorbisLyrics(block)
            }
            skip(s, len.toLong())
            if (last) return null
        }
    }

    fun vorbisLyrics(block: ByteArray): String? {
        var p = 0
        fun le32(): Int {
            val v = (block[p].toInt() and 0xFF) or ((block[p + 1].toInt() and 0xFF) shl 8) or
                ((block[p + 2].toInt() and 0xFF) shl 16) or ((block[p + 3].toInt() and 0xFF) shl 24)
            p += 4
            return v
        }
        val vendor = le32()
        p += vendor
        val count = le32()
        var unsynced: String? = null
        repeat(count) {
            if (p + 4 > block.size) return unsynced
            val len = le32()
            if (len < 0 || p + len > block.size) return unsynced
            val entry = String(block, p, len, Charsets.UTF_8)
            p += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase()
                val value = entry.substring(eq + 1)
                if (key == "LYRICS" || key == "SYNCEDLYRICS") return value
                if (key == "UNSYNCEDLYRICS") unsynced = value
            }
        }
        return unsynced
    }

    // ── ID3v2 ──
    private fun id3(s: DataInputStream): String? {
        val h = ByteArray(10)
        s.readFully(h)
        val version = h[3].toInt()
        val flags = h[5].toInt()
        val size = syncsafe(h, 6)
        if (size <= 0 || size > 32 * 1024 * 1024) return null
        val tag = ByteArray(size)
        s.readFully(tag)
        var data = tag
        if (flags and 0x80 != 0 && version < 4) data = unsync(tag)
        var p = 0
        if (flags and 0x40 != 0) {
            val ext = if (version >= 4) syncsafe(data, 0) else be32(data, 0) + 4
            p += ext
        }
        var txxxFallback: String? = null
        while (p + 10 <= data.size) {
            val id = String(data, p, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val len = if (version >= 4) syncsafe(data, p + 4) else be32(data, p + 4)
            val start = p + 10
            if (len <= 0 || start + len > data.size) break
            if (id == "USLT" || id == "TXXX") {
                var frame = data.copyOfRange(start, start + len)
                if (version >= 4 && (data[p + 9].toInt() and 0x02) != 0) frame = unsync(frame)
                if (id == "USLT") return uslt(frame, skipLanguage = true)
                if (txxxFallback == null) txxxFallback = txxxLyrics(frame)
            }
            p = start + len
        }
        return txxxFallback
    }

    /** TXXX com descrição "LYRICS" (alguns programas gravam assim). */
    private fun txxxLyrics(f: ByteArray): String? {
        val desc = uslt(f, skipLanguage = false, descriptionOnly = true) ?: return null
        if (desc.trim().lowercase() !in setOf("lyrics", "unsyncedlyrics", "syncedlyrics", "uslt")) return null
        return uslt(f, skipLanguage = false)
    }

    private fun uslt(f: ByteArray, skipLanguage: Boolean, descriptionOnly: Boolean = false): String? {
        if (f.size < 2) return null
        val enc = f[0].toInt()
        var p = if (skipLanguage) 4 else 1 // encoding (+ idioma)
        val descStart = p
        val charset = when (enc) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        val wide = enc == 1 || enc == 2
        // pula a descrição (termina em 0 ou 00 00)
        if (wide) {
            while (p + 1 < f.size && !(f[p].toInt() == 0 && f[p + 1].toInt() == 0)) p += 2
        } else {
            while (p < f.size && f[p].toInt() != 0) p++
        }
        if (descriptionOnly) return String(f, descStart, (p - descStart).coerceAtLeast(0), charset).trimEnd('\u0000')
        p += if (wide) 2 else 1
        if (p >= f.size) return null
        return String(f, p, f.size - p, charset).trimEnd('\u0000').takeIf { it.isNotBlank() }
    }

    private fun syncsafe(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun be32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun unsync(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    // ── MP4 ──
    private fun mp4(s: DataInputStream): String? = atoms(s, Long.MAX_VALUE, 0)

    private val containers = setOf("moov", "udta", "ilst")

    private fun atoms(s: DataInputStream, limit: Long, depth: Int): String? {
        var consumed = 0L
        while (consumed + 8 <= limit) {
            val size32 = try { s.readInt().toLong() and 0xFFFFFFFFL } catch (_: Exception) { return null }
            val type = ByteArray(4).also { s.readFully(it) }.toString(Charsets.ISO_8859_1)
            var header = 8L
            var size = size32
            if (size32 == 1L) { size = s.readLong(); header = 16 }
            if (size32 == 0L) size = limit - consumed
            if (size < header) return null
            val body = size - header
            when {
                type in containers -> atoms(s, body, depth + 1)?.let { return it }
                type == "meta" -> {
                    skip(s, 4)
                    atoms(s, body - 4, depth + 1)?.let { return it }
                }
                type == "©lyr" -> return mp4Data(s, body)
                else -> skip(s, body)
            }
            consumed += size
        }
        return null
    }

    private fun mp4Data(s: DataInputStream, body: Long): String? {
        if (body > MAX_TEXT + 64) return null
        val b = ByteArray(body.toInt())
        s.readFully(b)
        // [tam][data][tipo 4][locale 4][texto]
        if (b.size < 16) return null
        return String(b, 16, b.size - 16, Charsets.UTF_8).takeIf { it.isNotBlank() }
    }
}
