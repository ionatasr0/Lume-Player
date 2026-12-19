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
        chunk = if (bytes.isNotEmpty() && bytes[0].toInt() == 0x47 && bytes.size >= 188) TsDemux.audio(bytes) else bytes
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
                line.startsWith("#EXT-X-MAP:") -> throw IOException("Esta rádio usa HLS em fMP4, que o Lume FM ainda não toca")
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
