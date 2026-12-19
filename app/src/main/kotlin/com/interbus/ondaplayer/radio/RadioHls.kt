package com.interbus.ondaplayer.radio

import java.io.IOException
import java.io.InputStream
import java.net.URI

/**
 * Rádio em HLS (.m3u8): baixa os segmentos em ordem e entrega só o áudio (AAC/ADTS ou MP3),
 * já tirado do MPEG-TS, como se fosse uma transmissão contínua. Segmentos fMP4 e criptografados
 * não são suportados (são raros em rádio).
 */
internal class HlsStream(url: String, firstText: String? = null) : InputStream() {
    @Volatile private var closed = false
    private var mediaUrl: String
    private var nextSeq = -1L
    private var targetMs = 6000L
    /** fMP4: endereço do segmento de início (#EXT-X-MAP) e o que foi lido dele. */
    private var initUrl: String? = null
    private var initLoaded: String? = null
    private var fmp4: Fmp4.Track? = null
    private var ended = false
    private var lastReload = 0L
    private val pending = ArrayDeque<Pair<Long, String>>()
    private var chunk = ByteArray(0)
    private var pos = 0

    init {
        var u = url
        var text = firstText ?: RadioHttp.text(u).also { u = it.first }.second
        if (!text.trimStart().startsWith("#EXTM3U")) throw IOException("Playlist HLS inválida")
        if (text.contains("#EXT-X-STREAM-INF")) {
            u = pickVariant(u, text)
            text = RadioHttp.text(u).also { u = it.first }.second
        }
        mediaUrl = u
        parseMedia(text, first = true)
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (pos >= chunk.size) {
            if (closed) throw IOException("Fechado")
            if (!loadNext()) return -1
        }
        val n = minOf(len, chunk.size - pos)
        System.arraycopy(chunk, pos, b, off, n)
        pos += n
        return n
    }

    override fun close() { closed = true }

    private fun loadNext(): Boolean {
        while (pending.isEmpty()) {
            if (ended) return false
            val wait = (lastReload + targetMs / 2) - System.currentTimeMillis()
            if (wait > 0) sleep(wait)
            if (closed) throw IOException("Fechado")
            val (u, text) = RadioHttp.text(mediaUrl)
            mediaUrl = u
            parseMedia(text, first = false)
        }
        val (_, segUrl) = pending.removeFirst()
        val bytes = RadioHttp.open(segUrl).use { r -> with(RadioHttp) { r.body.readBounded(16 * 1024 * 1024) } }
        val map = initUrl
        chunk = when {
            map != null -> {
                if (initLoaded != map) {
                    val init = RadioHttp.open(map).use { r -> with(RadioHttp) { r.body.readBounded(4 * 1024 * 1024) } }
                    fmp4 = Fmp4.parseInit(init)
                    initLoaded = map
                }
                Fmp4.toAdts(bytes, fmp4 ?: throw IOException("HLS fMP4 sem faixa de áudio"))
            }
            bytes.isNotEmpty() && bytes[0].toInt() == 0x47 && bytes.size >= 188 -> TsDemux.audio(bytes)
            else -> bytes
        }
        pos = 0
        return true
    }

    private fun sleep(ms: Long) {
        var left = ms.coerceAtMost(10_000L)
        while (left > 0 && !closed) {
            Thread.sleep(minOf(left, 100L))
            left -= 100
        }
    }

    private fun parseMedia(text: String, first: Boolean) {
        lastReload = System.currentTimeMillis()
        var seq = 0L
        val segs = ArrayList<Pair<Long, String>>()
        var expectUri = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-TARGETDURATION:") ->
                    targetMs = ((line.substringAfter(':').toDoubleOrNull() ?: 6.0) * 1000).toLong().coerceIn(1000L, 30_000L)
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-KEY:") && !line.contains("METHOD=NONE") ->
                    throw IOException("Esta rádio usa HLS criptografado, que o Lume FM ainda não toca")
                line.startsWith("#EXT-X-MAP:") -> {
                    if (line.contains("BYTERANGE")) throw IOException("Esta rádio usa HLS fMP4 em pedaços, que o Lume FM ainda não toca")
                    val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                        ?: throw IOException("HLS fMP4 sem segmento de início")
                    initUrl = URI(mediaUrl).resolve(uri).toString()
                }
                line.startsWith("#EXT-X-ENDLIST") -> ended = true
                line.startsWith("#EXTINF") -> expectUri = true
                line.isEmpty() || line.startsWith("#") -> Unit
                expectUri -> {
                    segs += (seq + segs.size) to URI(mediaUrl).resolve(line).toString()
                    expectUri = false
                }
            }
        }
        if (segs.isEmpty()) return
        if (first || nextSeq < 0) {
            // Ao vivo: começa perto do fim, como um rádio de verdade.
            val startAt = if (ended) 0 else (segs.size - 3).coerceAtLeast(0)
            nextSeq = segs[startAt].first
        } else if (nextSeq < segs.first().first) {
            nextSeq = segs.first().first   // ficou para trás: pula para o que ainda existe
        }
        for (s in segs) if (s.first >= nextSeq) {
            pending.addLast(s)
            nextSeq = s.first + 1
        }
    }

    private fun pickVariant(base: String, text: String): String {
        var best: String? = null
        var bestBw = -1L
        var bw = -1L
        var expect = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                expect = true
            } else if (expect && line.isNotEmpty() && !line.startsWith("#")) {
                if (bw > bestBw) { bestBw = bw; best = line }
                expect = false
            }
        }
        return URI(base).resolve(best ?: throw IOException("Playlist HLS sem variantes")).toString()
    }
}

/** Tira o áudio de um segmento MPEG-TS: acha a faixa de áudio na PMT e junta o conteúdo dos PES. */
internal object TsDemux {
    fun audio(ts: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(ts.size)
        var pmtPid = -1
        var audioPid = -1
        var p = 0
        // Alinha no primeiro pacote (0x47 a cada 188 bytes).
        while (p + 188 * 2 <= ts.size && !(ts[p].toInt() == 0x47 && ts[p + 188].toInt() == 0x47)) p++
        while (p + 188 <= ts.size) {
            if (ts[p].toInt() != 0x47) { p++; continue }
            val b1 = ts[p + 1].toInt() and 0xFF
            val pid = (b1 and 0x1F shl 8) or (ts[p + 2].toInt() and 0xFF)
            val pusi = b1 and 0x40 != 0
            val afc = ts[p + 3].toInt() shr 4 and 3
            var q = p + 4
            if (afc == 2 || afc == 0) { p += 188; continue }
            if (afc == 3) q += 1 + (ts[q].toInt() and 0xFF)
            val end = p + 188
            if (q < end) {
                when {
                    pid == 0 && pusi -> pmtPid = patPmt(ts, q, end)
                    pid == pmtPid && pusi -> audioPid = pmtAudio(ts, q, end)
                    pid == audioPid -> {
                        if (pusi && q + 9 <= end && ts[q].toInt() == 0 && ts[q + 1].toInt() == 0 && ts[q + 2].toInt() == 1) {
                            q += 9 + (ts[q + 8].toInt() and 0xFF)
                        }
                        if (q < end) out.write(ts, q, end - q)
                    }
                }
            }
            p += 188
        }
        if (audioPid < 0) throw IOException("Segmento HLS sem áudio AAC ou MP3")
        return out.toByteArray()
    }

    private fun section(ts: ByteArray, q: Int): Int = q + 1 + (ts[q].toInt() and 0xFF)

    private fun patPmt(ts: ByteArray, q0: Int, end: Int): Int {
        val q = section(ts, q0)
        val len = (ts[q + 1].toInt() and 0x0F shl 8) or (ts[q + 2].toInt() and 0xFF)
        var i = q + 8
        val stop = minOf(end, q + 3 + len - 4)
        while (i + 4 <= stop) {
            val program = (ts[i].toInt() and 0xFF shl 8) or (ts[i + 1].toInt() and 0xFF)
            val pid = (ts[i + 2].toInt() and 0x1F shl 8) or (ts[i + 3].toInt() and 0xFF)
            if (program != 0) return pid
            i += 4
        }
        return -1
    }

    private fun pmtAudio(ts: ByteArray, q0: Int, end: Int): Int {
        val q = section(ts, q0)
        val len = (ts[q + 1].toInt() and 0x0F shl 8) or (ts[q + 2].toInt() and 0xFF)
        val infoLen = (ts[q + 10].toInt() and 0x0F shl 8) or (ts[q + 11].toInt() and 0xFF)
        var i = q + 12 + infoLen
        val stop = minOf(end, q + 3 + len - 4)
        while (i + 5 <= stop) {
            val type = ts[i].toInt() and 0xFF
            val pid = (ts[i + 1].toInt() and 0x1F shl 8) or (ts[i + 2].toInt() and 0xFF)
            val esLen = (ts[i + 3].toInt() and 0x0F shl 8) or (ts[i + 4].toInt() and 0xFF)
            // 0x0F = AAC em ADTS; 0x03/0x04 = MPEG áudio (MP3/MP2).
            if (type == 0x0F || type == 0x03 || type == 0x04) return pid
            i += 5 + esLen
        }
        return -1
    }
}

/**
 * HLS em fMP4 (CMAF), como o da NHK: lê o AAC do segmento de início (esds) e, de cada segmento,
 * tira os quadros do mdat pelas tabelas do moof. Cada quadro ganha um cabeçalho ADTS, e daí o
 * resto do caminho é o mesmo de qualquer rádio AAC/AAC+.
 */
internal object Fmp4 {
    /** O que precisa para montar o ADTS: perfil, índice da taxa e canais do núcleo AAC. */
    class Track(val profile: Int, val rateIndex: Int, val channels: Int, val defaultSize: Int)

    private class Box(val type: String, val start: Int, val payload: Int, val end: Int)

    private fun u32(b: ByteArray, i: Int): Long =
        ((b[i].toLong() and 0xFF) shl 24) or ((b[i + 1].toLong() and 0xFF) shl 16) or ((b[i + 2].toLong() and 0xFF) shl 8) or (b[i + 3].toLong() and 0xFF)

    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>()
        var p = from
        while (p + 8 <= to) {
            var size = u32(b, p)
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L && p + 16 <= to) {
                size = (u32(b, p + 8) shl 32) or u32(b, p + 12)
                header = 16
            } else if (size == 0L) size = (to - p).toLong()
            if (size < header || p + size > to) break
            out += Box(type, p, p + header, (p + size).toInt())
            p += size.toInt()
        }
        return out
    }

    private fun find(b: ByteArray, from: Int, to: Int, vararg path: String): Box? {
        var range = from to to
        var found: Box? = null
        for (name in path) {
            found = boxes(b, range.first, range.second).firstOrNull { it.type == name } ?: return null
            range = found.payload to found.end
        }
        return found
    }

    fun parseInit(b: ByteArray): Track {
        val moov = find(b, 0, b.size, "moov") ?: throw IOException("fMP4 sem moov")
        var defaultSize = 0
        find(b, moov.payload, moov.end, "mvex", "trex")?.let { if (it.payload + 24 <= it.end) defaultSize = u32(b, it.payload + 16).toInt() }
        for (trak in boxes(b, moov.payload, moov.end).filter { it.type == "trak" }) {
            val stsd = find(b, trak.payload, trak.end, "mdia", "minf", "stbl", "stsd") ?: continue
            // stsd: versão/flags (4) + quantidade (4), depois as entradas.
            val entries = boxes(b, stsd.payload + 8, stsd.end)
            val mp4a = entries.firstOrNull { it.type == "mp4a" } ?: continue
            // Entrada de áudio: 28 bytes fixos, depois as caixas filhas (esds).
            val esds = boxes(b, mp4a.payload + 28, mp4a.end).firstOrNull { it.type == "esds" } ?: continue
            val asc = decoderSpecificInfo(b, esds.payload + 4, esds.end) ?: continue
            return fromAsc(asc, defaultSize)
        }
        throw IOException("Esta rádio usa um formato em fMP4 que o Lume FM ainda não toca")
    }

    /** Procura o DecoderSpecificInfo (tag 5) dentro dos descritores do esds. */
    private fun decoderSpecificInfo(b: ByteArray, from: Int, to: Int): ByteArray? {
        var p = from
        while (p + 2 <= to) {
            val tag = b[p].toInt() and 0xFF
            p++
            var len = 0
            for (k in 0 until 4) {
                val c = b[p++].toInt() and 0xFF
                len = (len shl 7) or (c and 0x7F)
                if (c and 0x80 == 0) break
            }
            when (tag) {
                3 -> {   // ES_Descriptor: entra nele
                    val flags = b[p + 2].toInt() and 0xFF
                    p += 3
                    if (flags and 0x80 != 0) p += 2
                    if (flags and 0x40 != 0) p += 1 + (b[p].toInt() and 0xFF)
                    if (flags and 0x20 != 0) p += 2
                }
                4 -> p += 13   // DecoderConfigDescriptor: entra depois dos campos fixos
                5 -> return if (p + len <= to) b.copyOfRange(p, p + len) else null
                else -> p += len
            }
        }
        return null
    }

    private fun fromAsc(asc: ByteArray, defaultSize: Int): Track {
        if (asc.size < 2) throw IOException("Configuração AAC inválida")
        val v = ((asc[0].toInt() and 0xFF) shl 8) or (asc[1].toInt() and 0xFF)
        var aot = v shr 11
        val rateIndex = (v shr 7) and 15
        val channels = (v shr 3) and 15
        if (rateIndex == 15) throw IOException("Taxa AAC fora do padrão")
        // HE-AAC explícito (5 = SBR, 29 = PS): o ADTS leva o núcleo LC na taxa do núcleo.
        if (aot == 5 || aot == 29) aot = 2
        if (aot !in 1..4) throw IOException("Esta rádio usa um tipo de AAC que o Lume FM ainda não toca")
        return Track(aot, rateIndex, if (channels == 0) 2 else channels, defaultSize)
    }

    /** Os quadros AAC do segmento, cada um com cabeçalho ADTS. */
    fun toAdts(b: ByteArray, t: Track): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size + b.size / 20)
        val top = boxes(b, 0, b.size)
        for ((k, moof) in top.withIndex()) {
            if (moof.type != "moof") continue
            val mdat = top.drop(k + 1).firstOrNull { it.type == "mdat" } ?: continue
            val traf = find(b, moof.payload, moof.end, "traf") ?: continue
            var defaultSize = t.defaultSize
            var base = moof.start.toLong()
            find(b, traf.payload, traf.end, "tfhd")?.let { h ->
                val flags = u32(b, h.payload).toInt() and 0xFFFFFF
                var p = h.payload + 8
                if (flags and 0x01 != 0) { base = (u32(b, p) shl 32) or u32(b, p + 4); p += 8 }
                if (flags and 0x02 != 0) p += 4
                if (flags and 0x08 != 0) p += 4
                if (flags and 0x10 != 0) { defaultSize = u32(b, p).toInt(); p += 4 }
            }
            for (trun in boxes(b, traf.payload, traf.end).filter { it.type == "trun" }) {
                val flags = u32(b, trun.payload).toInt() and 0xFFFFFF
                val count = u32(b, trun.payload + 4).toInt()
                var p = trun.payload + 8
                var data = mdat.payload.toLong()
                if (flags and 0x01 != 0) { data = base + u32(b, p).toInt(); p += 4 }
                if (flags and 0x04 != 0) p += 4
                for (i in 0 until count.coerceAtMost(100_000)) {
                    if (flags and 0x100 != 0) p += 4
                    var size = defaultSize
                    if (flags and 0x200 != 0) { size = u32(b, p).toInt(); p += 4 }
                    if (flags and 0x400 != 0) p += 4
                    if (flags and 0x800 != 0) p += 4
                    if (size <= 0 || data < 0 || data + size > b.size) break
                    writeAdts(out, t, b, data.toInt(), size)
                    data += size
                }
            }
        }
        return out.toByteArray()
    }

    private fun writeAdts(out: java.io.ByteArrayOutputStream, t: Track, b: ByteArray, at: Int, size: Int) {
        val len = size + 7
        val ch = t.channels.coerceAtMost(7)
        out.write(0xFF)
        out.write(0xF1)
        out.write(((t.profile - 1) shl 6) or (t.rateIndex shl 2) or (ch shr 2))
        out.write(((ch and 3) shl 6) or (len shr 11))
        out.write((len shr 3) and 0xFF)
        out.write(((len and 7) shl 5) or 0x1F)
        out.write(0xFC)
        out.write(b, at, size)
    }
}
