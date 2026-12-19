package com.interbus.ondaplayer.radio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Process
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Uma emissora tocando: uma thread de rede lê a transmissão, separa os quadros e entrega ao
 * decodificador do Android (MediaCodec), que devolve PCM. O PCM fica numa fila de alguns segundos
 * (sempre float estéreo, como o Lume entrega) e a thread de áudio do player lê dali com [read].
 *
 * O decodificador do Android só entra aqui, nas rádios: as músicas do aparelho continuam só no Lume.
 * Ele toca MP3, AAC, AAC+ (HE-AAC v1 e v2, com SBR e PS), FLAC, Vorbis e Opus.
 */
class RadioSession(
    val station: RadioStation,
    /** Chamado na thread de rede quando a música no ar muda ("" quando o servidor limpa). */
    private val onTitle: (String) -> Unit,
    /** Estado para a tela: conectando, tocando, reconectando… (thread de rede). */
    private val onState: (RadioLive.State) -> Unit,
) {
    private class Chunk(val rate: Int, val data: ByteArray, var pos: Int = 0)

    private val lock = Object()
    private val chunks = ArrayDeque<Chunk>()
    private var bufferedBytes = 0L
    @Volatile private var closed = false
    @Volatile private var failure: String? = null
    private var buffering = true
    private var currentInput: InputStream? = null
    private var currentResponse: RadioHttp.Response? = null
    private val thread = Thread(::run, "LumeFM:${station.name.take(16)}")

    /** Taxa do PCM que [read] está entregando agora. */
    var rate = 0
        private set
    /** Nome do formato para o selo ("AAC+", "FLAC"...), bits do original (FLAC) e bitrate. */
    @Volatile var label = station.codec.ifBlank { "Rádio" }
        private set
    @Volatile var bits = 0
        private set

    fun start() { thread.start() }

    fun close() {
        closed = true
        synchronized(lock) { chunks.clear(); bufferedBytes = 0; lock.notifyAll() }
        runCatching { currentResponse?.close() }
        runCatching { currentInput?.close() }
        thread.interrupt()
    }

    /** Espera o primeiro som (ou um erro). Devolve a mensagem de erro, ou null se já há áudio. */
    fun awaitFirstAudio(timeoutMs: Long, stillWanted: () -> Boolean): String? {
        val deadline = System.currentTimeMillis() + timeoutMs
        synchronized(lock) {
            while (true) {
                failure?.let { if (chunks.isEmpty()) return it }
                chunks.firstOrNull()?.let { rate = it.rate; return null }
                if (closed || !stillWanted()) return "Cancelado"
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) return "A rádio demorou demais para responder"
                lock.wait(minOf(left, 50L))
            }
        }
    }

    /**
     * Copia PCM (float estéreo) para [dst]. Devolve bytes copiados, [WAIT] (enchendo o buffer),
     * [FORMAT] (a taxa mudou: [rate] já tem a nova) ou [ENDED] (a rádio caiu de vez).
     */
    fun read(dst: ByteArray): Int {
        synchronized(lock) { return readLocked(dst) }
    }

    private fun readLocked(dst: ByteArray): Int {
        if (chunks.isEmpty()) {
            if (failure != null) return ENDED
            buffering = true
            return WAIT
        }
        if (buffering) {
            val head = chunks.first()
            val needed = head.rate.toLong() * FRAME * PREBUFFER_MS / 1000
            if (bufferedBytes < needed && failure == null) return WAIT
            buffering = false
        }
        val head = chunks.first()
        if (head.rate != rate) {
            rate = head.rate
            return FORMAT
        }
        var done = 0
        while (done < dst.size) {
            val c = chunks.firstOrNull() ?: break
            if (c.rate != rate) break
            val n = minOf(dst.size - done, c.data.size - c.pos)
            System.arraycopy(c.data, c.pos, dst, done, n)
            c.pos += n
            done += n
            if (c.pos >= c.data.size) chunks.removeFirst()
        }
        bufferedBytes -= done
        lock.notifyAll()
        return done
    }

    fun bufferedMs(): Long {
        synchronized(lock) {
            val r = chunks.firstOrNull()?.rate ?: return 0L
            return bufferedBytes * 1000L / (r.toLong() * FRAME)
        }
    }

    // ── Thread de rede e decodificação ──

    private fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        var attempt = 0
        var lastGood = 0L
        while (!closed) {
            onState(if (attempt == 0) RadioLive.State.Connecting else RadioLive.State.Reconnecting)
            var gotAudio = false
            try {
                stream { gotAudio = true; lastGood = System.currentTimeMillis() }
                if (closed) break
                throw IOException("A transmissão terminou")
            } catch (e: Throwable) {
                if (closed) break
                val message = (e as? IOException)?.message ?: e.message ?: "Erro na rádio"
                // Erro de formato não melhora tentando de novo.
                val permanent = e is UnsupportedOperationException || message.contains("não toca") || message.contains("não reconhecido")
                if (gotAudio || System.currentTimeMillis() - lastGood < 60_000L) attempt = 1 else attempt++
                if (permanent || attempt > MAX_RETRIES) {
                    synchronized(lock) { failure = message; lock.notifyAll() }
                    onState(RadioLive.State.Failed(message))
                    return
                }
                val wait = (1000L shl (attempt - 1).coerceIn(0, 4)).coerceAtMost(8000L)
                var left = wait
                while (left > 0 && !closed) { runCatching { Thread.sleep(100) }; left -= 100 }
            }
        }
    }

    /** Uma conexão: abre, descobre o formato e decodifica até cair. */
    private fun stream(onAudio: () -> Unit) {
        val (input, contentType) = openInput(station.url, depth = 0)
        currentInput = input
        val feed = ByteFeed(input)
        val kind = Sniffer.sniff(feed, contentType)
        val demuxer = Sniffer.demuxer(kind, feed)
        var codec: MediaCodec? = null
        var config: CodecConfig? = null
        val info = MediaCodec.BufferInfo()
        var outRate = 0
        var outChannels = 0
        var outEncoding = AudioFormat.ENCODING_PCM_16BIT
        var pts = 0L
        var announced = false
        var checkedEncoding = false

        fun readFormat(f: MediaFormat) {
            outRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            outChannels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            outEncoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            checkedEncoding = false
            val cfg = config
            if (cfg != null && cfg.adts) {
                // AAC+: o SBR dobra a taxa; o PS transforma mono em estéreo (v2).
                label = when {
                    outRate > cfg.sampleRate && cfg.channels == 1 && outChannels >= 2 -> "AAC+ v2"
                    outRate > cfg.sampleRate -> "AAC+"
                    else -> "AAC"
                }
            }
        }

        fun drain(c: MediaCodec) {
            while (!closed) {
                val i = c.dequeueOutputBuffer(info, 0)
                if (i >= 0 && outRate <= 0) {
                    // Alguns decodificadores entregam o primeiro som sem avisar o formato antes.
                    readFormat(runCatching { c.getOutputFormat(i) }.getOrElse { c.outputFormat })
                }
                when {
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> readFormat(c.outputFormat)
                    i >= 0 -> {
                        val buf = c.getOutputBuffer(i)
                        if (buf != null && info.size > 0 && outRate > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val data = buf.slice().order(ByteOrder.nativeOrder())
                            if (!checkedEncoding) {
                                checkedEncoding = true
                                outEncoding = guessEncoding(data, outChannels, outEncoding)
                            }
                            val pcm = toFloatStereo(data, outChannels, outEncoding)
                            if (pcm.isNotEmpty()) {
                                if (!announced) {
                                    announced = true
                                    onState(RadioLive.State.Playing)
                                }
                                onAudio()
                                push(outRate, pcm)
                            }
                        }
                        c.releaseOutputBuffer(i, false)
                    }
                    else -> return
                }
            }
        }

        try {
            while (!closed) {
                when (val d = demuxer.next() ?: return) {
                    is Demuxed.Title -> onTitle(d.text)
                    is Demuxed.Config -> {
                        if (d.config.sameCodec(config) && codec != null) continue
                        codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
                        codec = null
                        config = d.config
                        label = d.config.label
                        bits = d.config.bits
                        outRate = 0
                        codec = createCodec(d.config)
                    }
                    is Demuxed.Frame -> {
                        val c = codec ?: continue
                        var queued = false
                        while (!queued && !closed) {
                            val i = c.dequeueInputBuffer(10_000)
                            if (i >= 0) {
                                val buf = c.getInputBuffer(i) ?: continue
                                buf.clear()
                                val n = minOf(d.length, buf.capacity())
                                buf.put(d.data, 0, n)
                                c.queueInputBuffer(i, 0, n, pts, 0)
                                pts += 20_000
                                queued = true
                            }
                            drain(c)
                        }
                    }
                }
            }
        } finally {
            codec?.let { runCatching { it.stop() }; runCatching { it.release() } }
            runCatching { input.close() }
            runCatching { currentResponse?.close() }
        }
    }

    private fun createCodec(cfg: CodecConfig): MediaCodec {
        // Sem pedir float: alguns decodificadores (FLAC) entregavam float sem avisar no formato de
        // saída, o app lia como 16 bits e saía um "trovão". Em 16 bits todos concordam.
        fun format(@Suppress("UNUSED_PARAMETER") float: Boolean) = MediaFormat.createAudioFormat(cfg.mime, cfg.sampleRate, cfg.channels).apply {
            cfg.csd.forEachIndexed { k, bytes -> setByteBuffer("csd-$k", ByteBuffer.wrap(bytes)) }
        }
        val codec = try {
            MediaCodec.createDecoderByType(cfg.mime)
        } catch (e: Exception) {
            throw UnsupportedOperationException("Este aparelho não toca ${cfg.label} ao vivo")
        }
        try {
            codec.configure(format(true), null, null, 0)
        } catch (e: Exception) {
            try {
                codec.reset()
                codec.configure(format(false), null, null, 0)
            } catch (e2: Exception) {
                codec.release()
                throw UnsupportedOperationException("Este aparelho não toca ${cfg.label} ao vivo")
            }
        }
        codec.start()
        return codec
    }

    /** Põe o PCM na fila; espera se ela estiver cheia (a rede segue o ritmo do alto-falante). */
    private fun push(rate: Int, pcm: ByteArray) {
        synchronized(lock) {
            val max = rate.toLong() * FRAME * MAX_BUFFER_MS / 1000
            while (!closed && bufferedBytes + pcm.size > max && chunks.isNotEmpty()) lock.wait(50)
            if (closed) return
            chunks.addLast(Chunk(rate, pcm))
            bufferedBytes += pcm.size
            lock.notifyAll()
        }
    }

    // ── Abrir o endereço: HTTP com ICY, HLS, ou playlists .m3u/.pls que apontam para o áudio ──

    private fun openInput(url: String, depth: Int): Pair<InputStream, String> {
        if (depth > 3) throw IOException("Playlists encadeadas demais")
        if (station.hls || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
            return HlsStream(url) to "application/vnd.apple.mpegurl"
        }
        val r = RadioHttp.open(url, icy = true)
        currentResponse = r
        val ct = r.contentType
        val path = url.substringBefore('?').lowercase()
        val playlist = ct.contains("mpegurl") || ct.contains("scpls") || ct == "text/plain" || ct == "text/html" ||
            path.endsWith(".m3u") || path.endsWith(".pls")
        if (playlist) {
            val text = r.use { with(RadioHttp) { String(it.body.readBounded(256 * 1024), Charsets.UTF_8) } }
            if (text.contains("#EXT-X-")) return HlsStream(r.url, text) to "application/vnd.apple.mpegurl"
            val next = text.lineSequence()
                .map { it.trim().substringAfter('=', it.trim()).trim() }
                .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
                ?: throw IOException("Playlist da rádio sem endereço de áudio")
            return openInput(next, depth + 1)
        }
        val metaInt = r.header("icy-metaint")?.trim()?.toIntOrNull() ?: 0
        val body = if (metaInt > 0) IcyStream(r.body, metaInt) { onTitle(it) } else r.body
        return body to ct
    }

    companion object {
        const val WAIT = -2
        const val FORMAT = -3
        const val ENDED = 0
        /** Float estéreo: 8 bytes por quadro. */
        const val FRAME = 8
        private const val PREBUFFER_MS = 1500L
        private const val MAX_BUFFER_MS = 6000L
        private const val MAX_RETRIES = 4

        /**
         * Confere com o próprio som se o formato informado bate: 16 bits que na verdade é float
         * vira barulho alto. Se todos os valores lidos como float forem números pequenos e
         * normais (e não for silêncio), é float.
         */
        fun guessEncoding(buf: ByteBuffer, channels: Int, said: Int): Int {
            if (said != AudioFormat.ENCODING_PCM_16BIT) return said
            val base = buf.position()
            val n = (buf.remaining() / 4).coerceAtMost(512)
            if (n < 16) return said
            var nonZero = 0
            for (k in 0 until n) {
                val v = buf.getFloat(base + k * 4)
                if (v.isNaN() || v.isInfinite() || kotlin.math.abs(v) > 2f) return said
                if (v != 0f) {
                    if (kotlin.math.abs(v) < 1e-9f) return said   // subnormal: era inteiro
                    nonZero++
                }
            }
            return if (nonZero > n / 4) AudioFormat.ENCODING_PCM_FLOAT else said
        }

        /** Converte a saída do MediaCodec (16, 24, 32 bits ou float; 1 a 8 canais) em float estéreo. */
        fun toFloatStereo(buf: ByteBuffer, channels: Int, encoding: Int): ByteArray {
            val ch = channels.coerceAtLeast(1)
            val bytesPerSample = when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
                AudioFormat.ENCODING_PCM_8BIT -> 1
                else -> 2
            }
            val frames = buf.remaining() / (bytesPerSample * ch)
            if (frames <= 0) return ByteArray(0)
            val out = ByteBuffer.allocate(frames * FRAME).order(ByteOrder.LITTLE_ENDIAN)
            val base = buf.position()
            fun sample(frame: Int, c: Int): Float {
                val at = base + (frame * ch + c) * bytesPerSample
                return when (bytesPerSample) {
                    4 -> if (encoding == AudioFormat.ENCODING_PCM_FLOAT) buf.getFloat(at) else buf.getInt(at) / 2147483648f
                    3 -> {
                        val v = (buf.get(at).toInt() and 0xFF) or (buf.get(at + 1).toInt() and 0xFF shl 8) or (buf.get(at + 2).toInt() shl 16)
                        v / 8388608f
                    }
                    1 -> ((buf.get(at).toInt() and 0xFF) - 128) / 128f
                    else -> buf.getShort(at) / 32768f
                }
            }
            for (f in 0 until frames) {
                var l: Float
                var r: Float
                if (ch == 1) {
                    l = sample(f, 0); r = l
                } else {
                    l = sample(f, 0); r = sample(f, 1)
                    if (ch >= 3) {
                        // Mais de dois canais: centro e traseiros entram nos dois lados, mais baixos.
                        val center = sample(f, 2) * 0.7071f
                        l += center; r += center
                        if (ch >= 5) { l += sample(f, ch - 2) * 0.5f; r += sample(f, ch - 1) * 0.5f }
                        l *= 0.6f; r *= 0.6f
                    }
                }
                out.putFloat(l)
                out.putFloat(r)
            }
            return out.array()
        }
    }
}
