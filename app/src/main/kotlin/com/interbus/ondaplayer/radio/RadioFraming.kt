package com.interbus.ondaplayer.radio

import java.io.IOException
import java.io.InputStream

/*
 * Separa a transmissão em quadros inteiros para o decodificador do Android. Cada formato tem o
 * seu "demuxer": MP3, AAC/AAC+ (ADTS), FLAC puro e Ogg (Vorbis, Opus e FLAC dentro do Ogg).
 * Nada aqui decodifica áudio: só acha onde cada quadro começa e termina, e o que o codec precisa
 * saber antes (taxa, canais, cabeçalhos).
 */

/** Configuração do decodificador para os quadros que vêm a seguir. */
internal class CodecConfig(
    val mime: String,
    val sampleRate: Int,
    val channels: Int,
    val csd: List<ByteArray> = emptyList(),
    val adts: Boolean = false,
    /** Nome curto para o selo: "MP3", "AAC", "FLAC", "Opus"... */
    val label: String,
    /** Bits por amostra do original (FLAC); 0 nos formatos com perda. */
    val bits: Int = 0,
) {
    fun sameCodec(o: CodecConfig?): Boolean =
        o != null && o.mime == mime && o.sampleRate == sampleRate && o.channels == channels && o.adts == adts &&
            o.csd.size == csd.size && o.csd.indices.all { o.csd[it].contentEquals(csd[it]) }
}

internal sealed interface Demuxed {
    class Config(val config: CodecConfig) : Demuxed
    class Frame(val data: ByteArray, val length: Int = data.size) : Demuxed
    /** Música que está tocando, lida dos comentários do Ogg/FLAC ("Artista - Título"). */
    class Title(val text: String) : Demuxed
}

internal interface Demuxer {
    /** O próximo pedaço, ou null quando a transmissão acabou. */
    fun next(): Demuxed?
}

/** Janela de leitura sobre a transmissão: olhar adiante sem consumir. */
internal class ByteFeed(private val input: InputStream) {
    var buf = ByteArray(64 * 1024)
        private set
    var start = 0
        private set
    private var end = 0
    private var eof = false

    val available: Int get() = end - start

    /** Garante [n] bytes na janela; false se a transmissão acabou antes. */
    fun fill(n: Int): Boolean {
        if (available >= n) return true
        if (n > MAX_WINDOW) throw IOException("Quadro grande demais")
        if (start > 0 && (start > buf.size / 2 || buf.size - start < n)) {
            System.arraycopy(buf, start, buf, 0, end - start)
            end -= start
            start = 0
        }
        if (buf.size < n) buf = buf.copyOf(maxOf(n, buf.size * 2))
        while (end - start < n) {
            if (eof) return false
            val r = input.read(buf, end, buf.size - end)
            if (r < 0) { eof = true; return false }
            end += r
        }
        return true
    }

    fun at(i: Int): Int = buf[start + i].toInt() and 0xFF

    fun skip(n: Int) { start += n.coerceAtMost(available) }

    fun take(n: Int): ByteArray {
        val out = buf.copyOfRange(start, start + n)
        start += n
        return out
    }

    fun startsWith(s: String): Boolean {
        if (!fill(s.length)) return false
        for (i in s.indices) if (at(i) != s[i].code) return false
        return true
    }

    /** Pula etiquetas ID3v2 no começo (comuns em HLS e em alguns servidores). */
    fun skipId3() {
        while (fill(10) && at(0) == 'I'.code && at(1) == 'D'.code && at(2) == '3'.code) {
            val size = 10 + ((at(6) and 0x7F) shl 21 or ((at(7) and 0x7F) shl 14) or ((at(8) and 0x7F) shl 7) or (at(9) and 0x7F)) +
                (if (at(5) and 0x10 != 0) 10 else 0)
            var left = size
            while (left > 0) {
                if (!fill(1)) return
                val n = minOf(left, available)
                skip(n)
                left -= n
            }
        }
    }

    companion object {
        const val MAX_WINDOW = 4 * 1024 * 1024
    }
}

internal object Sniffer {
    enum class Kind { Mp3, Adts, Flac, Ogg, Unknown }

    fun sniff(feed: ByteFeed, contentType: String): Kind {
        feed.skipId3()
        if (feed.startsWith("OggS")) return Kind.Ogg
        if (feed.startsWith("fLaC")) return Kind.Flac
        // Procura dois quadros seguidos de um mesmo tipo, olhando aos poucos (rádio de 32 kbps
        // levaria 16 s para juntar 64 KB de uma vez).
        for (window in intArrayOf(4096, 16384, 65536)) {
            val full = feed.fill(window)
            val limit = (feed.available - 8).coerceAtLeast(0)
            for (i in 0 until limit) {
                if (feed.at(i) != 0xFF) continue
                val adts = AdtsDemuxer.frameLength(feed, i)
                if (adts > 0 && i + adts + 2 <= feed.available && AdtsDemuxer.frameLength(feed, i + adts) > 0) {
                    feed.skip(i); return Kind.Adts
                }
                val mp3 = Mp3Demuxer.header(feed, i)
                if (mp3 != null && i + mp3.length + 4 <= feed.available && Mp3Demuxer.header(feed, i + mp3.length) != null) {
                    feed.skip(i); return Kind.Mp3
                }
            }
            if (!full) break
        }
        return when {
            contentType.contains("aac") -> Kind.Adts
            contentType.contains("mpeg") -> Kind.Mp3
            contentType.contains("ogg") -> Kind.Ogg
            contentType.contains("flac") -> Kind.Flac
            else -> Kind.Unknown
        }
    }

    fun demuxer(kind: Kind, feed: ByteFeed): Demuxer = when (kind) {
        Kind.Mp3 -> Mp3Demuxer(feed)
        Kind.Adts -> AdtsDemuxer(feed)
        Kind.Flac -> FlacDemuxer(feed)
        Kind.Ogg -> OggDemuxer(feed)
        Kind.Unknown -> throw IOException("Formato da rádio não reconhecido")
    }
}

// ── MP3 (MPEG-1/2/2.5, camadas I, II e III) ──

internal class Mp3Demuxer(private val feed: ByteFeed) : Demuxer {
    class Header(val length: Int, val sampleRate: Int, val channels: Int, val layer: Int, val version: Int)

    private var config: CodecConfig? = null

    override fun next(): Demuxed? {
        while (true) {
            if (!feed.fill(4)) return null
            val h = header(feed, 0)
            if (h == null) { feed.skip(1); continue }
            // Confere o próximo cabeçalho para não aceitar um "FF" qualquer como quadro.
            if (feed.fill(h.length + 4)) {
                val n = header(feed, h.length)
                if (n == null || n.sampleRate != h.sampleRate || n.layer != h.layer) { feed.skip(1); continue }
            } else if (!feed.fill(h.length)) return null
            val c = config
            if (c == null || c.sampleRate != h.sampleRate || c.channels != h.channels) {
                val mime = if (h.layer == 2) "audio/mpeg-L2" else if (h.layer == 1) "audio/mpeg-L1" else "audio/mpeg"
                val label = if (h.layer == 3) "MP3" else "MP${h.layer}"
                config = CodecConfig(mime, h.sampleRate, h.channels, label = label)
                return Demuxed.Config(config!!)
            }
            return Demuxed.Frame(feed.take(h.length))
        }
    }

    companion object {
        private val V1L1 = intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
        private val V1L2 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
        private val V1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        private val V2L1 = intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256)
        private val V2L23 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        private val RATES = intArrayOf(44100, 48000, 32000)

        fun header(feed: ByteFeed, i: Int): Header? {
            if (i + 4 > feed.available) return null
            val b0 = feed.at(i); val b1 = feed.at(i + 1); val b2 = feed.at(i + 2); val b3 = feed.at(i + 3)
            if (b0 != 0xFF || b1 and 0xE0 != 0xE0) return null
            val ver = b1 shr 3 and 3           // 3 = MPEG-1, 2 = MPEG-2, 0 = MPEG-2.5
            val layerBits = b1 shr 1 and 3     // 3 = I, 2 = II, 1 = III
            if (ver == 1 || layerBits == 0) return null
            val layer = 4 - layerBits
            val bri = b2 shr 4
            val sri = b2 shr 2 and 3
            if (bri == 0 || bri == 15 || sri == 3) return null
            val pad = b2 shr 1 and 1
            val rate = RATES[sri] shr (if (ver == 3) 0 else if (ver == 2) 1 else 2)
            val kbps = when {
                ver == 3 && layer == 1 -> V1L1[bri]
                ver == 3 && layer == 2 -> V1L2[bri]
                ver == 3 -> V1L3[bri]
                layer == 1 -> V2L1[bri]
                else -> V2L23[bri]
            }
            val len = when {
                layer == 1 -> (12 * kbps * 1000 / rate + pad) * 4
                layer == 3 && ver != 3 -> 72 * kbps * 1000 / rate + pad
                else -> 144 * kbps * 1000 / rate + pad
            }
            if (len < 24) return null
            return Header(len, rate, if (b3 shr 6 == 3) 1 else 2, layer, ver)
        }
    }
}

// ── AAC e AAC+ (HE-AAC v1/v2) em ADTS ──

internal class AdtsDemuxer(private val feed: ByteFeed) : Demuxer {
    private var config: CodecConfig? = null

    override fun next(): Demuxed? {
        while (true) {
            if (!feed.fill(7)) return null
            val len = frameLength(feed, 0)
            if (len <= 0) { feed.skip(1); continue }
            if (feed.fill(len + 2)) {
                if (feed.at(len) != 0xFF || feed.at(len + 1) and 0xF6 != 0xF0) { feed.skip(1); continue }
            } else if (!feed.fill(len)) return null
            val profile = (feed.at(2) shr 6) + 1
            val rateIdx = feed.at(2) shr 2 and 15
            val ch = (feed.at(2) and 1 shl 2) or (feed.at(3) shr 6)
            val rate = RATES[rateIdx]
            val channels = if (ch == 0) 2 else ch
            val header = if (feed.at(1) and 1 == 0) 9 else 7   // 9 com CRC
            val c = config
            if (c == null || c.sampleRate != rate || c.channels != channels) {
                // Como o Media3 faz: tira o cabeçalho ADTS e entrega o AudioSpecificConfig (csd-0)
                // com os quadros crus. O "is-adts" do MediaCodec não funciona em todo aparelho.
                // O AAC+ (SBR/PS) é implícito: o ADTS anuncia metade da taxa e o decodificador
                // dobra ao achar o SBR. O selo é corrigido quando sai o primeiro som.
                val asc = byteArrayOf(
                    ((profile shl 3) or (rateIdx shr 1)).toByte(),
                    (((rateIdx and 1) shl 7) or (ch shl 3)).toByte(),
                )
                config = CodecConfig("audio/mp4a-latm", rate, channels, csd = listOf(asc), adts = true, label = "AAC")
                return Demuxed.Config(config!!)
            }
            feed.skip(header)
            return Demuxed.Frame(feed.take(len - header))
        }
    }

    companion object {
        val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

        /** Tamanho do quadro ADTS em [i], ou 0 se não houver um quadro válido ali. */
        fun frameLength(feed: ByteFeed, i: Int): Int {
            if (i + 7 > feed.available) return 0
            if (feed.at(i) != 0xFF || feed.at(i + 1) and 0xF6 != 0xF0) return 0
            val rateIdx = feed.at(i + 2) shr 2 and 15
            if (rateIdx >= 13) return 0
            val len = (feed.at(i + 3) and 3 shl 11) or (feed.at(i + 4) shl 3) or (feed.at(i + 5) shr 5)
            val header = if (feed.at(i + 1) and 1 == 0) 9 else 7
            return if (len > header) len else 0
        }
    }
}

// ── FLAC ──

internal object FlacBits {
    private val crc8 = IntArray(256).also { t ->
        for (i in 0 until 256) {
            var c = i
            repeat(8) { c = if (c and 0x80 != 0) (c shl 1) xor 0x07 else c shl 1 }
            t[i] = c and 0xFF
        }
    }
    val crc16 = IntArray(256).also { t ->
        for (i in 0 until 256) {
            var c = i shl 8
            repeat(8) { c = if (c and 0x8000 != 0) (c shl 1) xor 0x8005 else c shl 1 }
            t[i] = c and 0xFFFF
        }
    }

    /** Tamanho do cabeçalho de quadro em [i] (com o CRC-8 conferido), ou 0. */
    fun frameHeader(b: ByteArray, i: Int, avail: Int): Int {
        if (avail - i < 6) return 0
        val b0 = b[i].toInt() and 0xFF
        val b1 = b[i + 1].toInt() and 0xFF
        if (b0 != 0xFF || b1 and 0xFE != 0xF8) return 0
        val b2 = b[i + 2].toInt() and 0xFF
        val b3 = b[i + 3].toInt() and 0xFF
        val bs = b2 shr 4
        val sr = b2 and 15
        if (bs == 0 || sr == 15 || b3 shr 4 > 10 || b3 shr 1 and 7 == 3 || b3 and 1 != 0) return 0
        val u = b[i + 4].toInt() and 0xFF
        val utf = when {
            u < 0x80 -> 1
            u and 0xE0 == 0xC0 -> 2
            u and 0xF0 == 0xE0 -> 3
            u and 0xF8 == 0xF0 -> 4
            u and 0xFC == 0xF8 -> 5
            u and 0xFE == 0xFC -> 6
            u == 0xFE -> 7
            else -> return 0
        }
        val len = 4 + utf + (if (bs == 6) 1 else if (bs == 7) 2 else 0) + (if (sr == 12) 1 else if (sr == 13 || sr == 14) 2 else 0)
        if (avail - i < len + 1) return 0
        var c = 0
        for (k in 0 until len) c = crc8[c xor (b[i + k].toInt() and 0xFF)]
        return if (c == (b[i + len].toInt() and 0xFF)) len + 1 else 0
    }

    class StreamInfo(val sampleRate: Int, val channels: Int, val bits: Int)

    fun streamInfo(si: ByteArray, off: Int): StreamInfo {
        fun u(k: Int) = si[off + k].toInt() and 0xFF
        val rate = (u(10) shl 12) or (u(11) shl 4) or (u(12) shr 4)
        val ch = (u(12) shr 1 and 7) + 1
        val bits = ((u(12) and 1) shl 4 or (u(13) shr 4)) + 1
        return StreamInfo(rate, ch, bits)
    }

    /** csd-0 do FLAC para o MediaCodec: "fLaC" + bloco STREAMINFO (marcado como o último). */
    fun csd(streamInfo34: ByteArray): ByteArray =
        byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0x80.toByte(), 0, 0, 34) + streamInfo34

    fun config(streamInfo34: ByteArray): CodecConfig {
        val info = streamInfo(streamInfo34, 0)
        return CodecConfig("audio/flac", info.sampleRate, info.channels, listOf(csd(streamInfo34)), label = "FLAC", bits = info.bits)
    }
}

/** Comentários Vorbis (Ogg, Opus e FLAC): monta "Artista - Título" quando tem os dois. */
internal object VorbisComments {
    fun title(b: ByteArray, off: Int, end: Int): String? = runCatching {
        var p = off
        fun le32(): Int {
            val v = (b[p].toInt() and 0xFF) or (b[p + 1].toInt() and 0xFF shl 8) or (b[p + 2].toInt() and 0xFF shl 16) or (b[p + 3].toInt() and 0xFF shl 24)
            p += 4
            return v
        }
        val vendor = le32()
        p += vendor
        val count = le32()
        var title: String? = null
        var artist: String? = null
        repeat(count.coerceIn(0, 512)) {
            if (p + 4 > end) return@repeat
            val len = le32()
            if (len < 0 || p + len > end) return@repeat
            val s = String(b, p, len, Charsets.UTF_8)
            p += len
            val eq = s.indexOf('=')
            if (eq > 0) {
                when (s.substring(0, eq).uppercase()) {
                    "TITLE" -> title = s.substring(eq + 1).trim()
                    "ARTIST" -> artist = s.substring(eq + 1).trim()
                }
            }
        }
        when {
            !title.isNullOrBlank() && !artist.isNullOrBlank() -> "$artist - $title"
            !title.isNullOrBlank() -> title
            else -> null
        }
    }.getOrNull()
}

/**
 * FLAC puro ("fLaC" + metadados + quadros). Os quadros não dizem o próprio tamanho: o fim de um
 * quadro é o começo do próximo cabeçalho válido em que o CRC-16 do quadro inteiro fecha em zero.
 */
internal class FlacDemuxer(private val feed: ByteFeed) : Demuxer {
    private var headerDone = false
    private var pendingTitle: String? = null

    override fun next(): Demuxed? {
        if (!headerDone) return readHeader()
        pendingTitle?.let { pendingTitle = null; return Demuxed.Title(it) }
        // Acha o começo do quadro.
        while (true) {
            if (!feed.fill(32)) return null
            if (FlacBits.frameHeader(feed.buf, feed.start, feed.start + feed.available) > 0) break
            feed.skip(1)
        }
        var crc = 0
        var i = 0
        val first = FlacBits.frameHeader(feed.buf, feed.start, feed.start + feed.available)
        val table = FlacBits.crc16
        while (true) {
            // Mais dados quando a janela acaba (o próximo cabeçalho pode precisar de até 16 bytes).
            if (i + 16 >= feed.available && !feed.fill(feed.available + 16 * 1024)) {
                if (!feed.fill(i + 1)) {
                    // Fim da transmissão: o resto vira o último quadro.
                    return if (feed.available > first) Demuxed.Frame(feed.take(feed.available)) else null
                }
            }
            if (i > first + 2 && crc == 0 && feed.at(i) == 0xFF &&
                FlacBits.frameHeader(feed.buf, feed.start + i, feed.start + feed.available) > 0
            ) {
                return Demuxed.Frame(feed.take(i))
            }
            crc = ((crc shl 8) xor table[(crc shr 8) xor feed.at(i)]) and 0xFFFF
            i++
            if (i > ByteFeed.MAX_WINDOW - 64 * 1024) {
                // Quadro impossível: perdeu o fio. Descarta e procura de novo.
                feed.skip(1)
                return next()
            }
        }
    }

    private fun readHeader(): Demuxed? {
        feed.skipId3()
        if (!feed.startsWith("fLaC")) throw IOException("FLAC sem cabeçalho")
        feed.skip(4)
        var config: CodecConfig? = null
        while (true) {
            if (!feed.fill(4)) return null
            val last = feed.at(0) and 0x80 != 0
            val type = feed.at(0) and 0x7F
            val len = (feed.at(1) shl 16) or (feed.at(2) shl 8) or feed.at(3)
            if (!feed.fill(4 + len)) return null
            val block = feed.take(4 + len)
            if (type == 0 && len >= 34) config = FlacBits.config(block.copyOfRange(4, 38))
            if (type == 4) pendingTitle = VorbisComments.title(block, 4, block.size)
            if (last) break
        }
        headerDone = true
        return Demuxed.Config(config ?: throw IOException("FLAC sem STREAMINFO"))
    }
}

// ── Ogg (Vorbis, Opus e FLAC) ──

internal class OggDemuxer(private val feed: ByteFeed) : Demuxer {
    private enum class Codec { Unknown, Vorbis, Opus, Flac }

    private val out = ArrayDeque<Demuxed>()
    private var codec = Codec.Unknown
    private var partial = java.io.ByteArrayOutputStream()
    private var vorbisId: ByteArray? = null
    private var vorbisSetup = false
    private var flacConfig: CodecConfig? = null
    private var configured = false

    override fun next(): Demuxed? {
        while (out.isEmpty()) if (!readPage()) return null
        return out.removeFirst()
    }

    private fun readPage(): Boolean {
        while (true) {
            if (!feed.fill(27)) return false
            if (feed.startsWith("OggS")) break
            feed.skip(1)
        }
        val type = feed.at(5)
        val segs = feed.at(26)
        if (!feed.fill(27 + segs)) return false
        val lacing = IntArray(segs) { feed.at(27 + it) }
        val bodyLen = lacing.sum()
        if (!feed.fill(27 + segs + bodyLen)) return false
        feed.skip(27 + segs)
        val body = feed.take(bodyLen)
        if (type and 2 != 0) {
            // Começo de uma nova corrente (servidores Icecast trocam a cada música): recomeça.
            codec = Codec.Unknown
            vorbisId = null; vorbisSetup = false; flacConfig = null; configured = false
            partial.reset()
        } else if (type and 1 == 0 && partial.size() > 0) {
            partial.reset()   // continuação perdida
        }
        var p = 0
        for (l in lacing) {
            partial.write(body, p, l)
            p += l
            if (l < 255) {
                onPacket(partial.toByteArray())
                partial.reset()
            }
        }
        return true
    }

    private fun onPacket(pkt: ByteArray) {
        if (pkt.isEmpty()) return
        when (codec) {
            Codec.Unknown -> when {
                pkt.size >= 30 && pkt[0].toInt() == 1 && String(pkt, 1, 6, Charsets.ISO_8859_1) == "vorbis" -> {
                    codec = Codec.Vorbis; vorbisId = pkt
                }
                pkt.size >= 19 && String(pkt, 0, 8, Charsets.ISO_8859_1) == "OpusHead" -> {
                    codec = Codec.Opus
                    val ch = pkt[9].toInt() and 0xFF
                    val preSkip = (pkt[10].toInt() and 0xFF) or (pkt[11].toInt() and 0xFF shl 8)
                    val delayNs = preSkip * 1_000_000_000L / 48000
                    configured = true
                    out.add(Demuxed.Config(CodecConfig("audio/opus", 48000, ch, listOf(pkt, le64(delayNs), le64(80_000_000L)), label = "Opus")))
                }
                pkt.size >= 51 && pkt[0].toInt() and 0xFF == 0x7F && String(pkt, 1, 4, Charsets.ISO_8859_1) == "FLAC" -> {
                    codec = Codec.Flac
                    flacConfig = FlacBits.config(pkt.copyOfRange(17, 51))
                }
            }
            Codec.Vorbis -> when (pkt[0].toInt()) {
                3 -> VorbisComments.title(pkt, 7, pkt.size)?.let { out.add(Demuxed.Title(it)) }
                5 -> if (!vorbisSetup) {
                    vorbisSetup = true
                    val id = vorbisId ?: return
                    val ch = id[11].toInt() and 0xFF
                    val rate = (id[12].toInt() and 0xFF) or (id[13].toInt() and 0xFF shl 8) or (id[14].toInt() and 0xFF shl 16) or (id[15].toInt() and 0xFF shl 24)
                    configured = true
                    out.add(Demuxed.Config(CodecConfig("audio/vorbis", rate, ch, listOf(id, pkt), label = "Vorbis")))
                }
                else -> if (configured && pkt[0].toInt() and 1 == 0) {
                    // O Vorbis do Android espera, no fim de cada pacote, 4 bytes com as amostras da página (-1 = não sei).
                    val withCount = pkt.copyOf(pkt.size + 4)
                    for (k in 1..4) withCount[pkt.size + k - 1] = 0xFF.toByte()
                    out.add(Demuxed.Frame(withCount))
                }
            }
            Codec.Opus -> if (pkt.size >= 8 && String(pkt, 0, 8, Charsets.ISO_8859_1) == "OpusTags") {
                VorbisComments.title(pkt, 8, pkt.size)?.let { out.add(Demuxed.Title(it)) }
            } else if (configured) out.add(Demuxed.Frame(pkt))
            Codec.Flac -> if (pkt[0].toInt() and 0xFF == 0xFF) {
                if (!configured) { configured = true; flacConfig?.let { out.add(Demuxed.Config(it)) } }
                out.add(Demuxed.Frame(pkt))
            } else if (pkt[0].toInt() and 0x7F == 4) {
                VorbisComments.title(pkt, 4, pkt.size)?.let { out.add(Demuxed.Title(it)) }
            }
        }
    }

    private fun le64(v: Long) = ByteArray(8) { (v shr (8 * it)).toByte() }
}
