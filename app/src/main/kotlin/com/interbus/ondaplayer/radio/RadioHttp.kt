package com.interbus.ondaplayer.radio

import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.charset.Charset
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Cliente HTTP mínimo para as rádios. O HttpURLConnection do Android recusa servidores Shoutcast
 * antigos (respondem "ICY 200 OK" em vez de "HTTP/1.1 200 OK"), então a conversa é feita à mão:
 * pedido HTTP/1.0 (sem "chunked"), redirecionamentos seguidos, TLS com checagem do nome do servidor.
 */
internal object RadioHttp {
    class Response(
        val url: String,
        val code: Int,
        /** Cabeçalhos com o nome em minúsculas. */
        val headers: Map<String, String>,
        val body: InputStream,
        private val socket: Socket,
    ) : AutoCloseable {
        fun header(name: String): String? = headers[name.lowercase()]
        val contentType: String get() = header("content-type").orEmpty().substringBefore(';').trim().lowercase()
        val contentLength: Long get() = header("content-length")?.trim()?.toLongOrNull() ?: -1L
        override fun close() { runCatching { socket.close() } }
    }

    private const val CONNECT_TIMEOUT = 10_000
    const val READ_TIMEOUT = 15_000
    private const val USER_AGENT = "LumeFM/1.0 (Android)"

    /** Abre [url] e devolve o corpo pronto para ler. [icy]: pede os títulos das músicas no meio do áudio. */
    fun open(url: String, icy: Boolean = false, timeout: Int = READ_TIMEOUT): Response {
        var current = url
        repeat(6) {
            val r = request(current, icy, timeout)
            if (r.code in 300..399) {
                val location = r.header("location")
                r.close()
                if (location.isNullOrBlank()) throw IOException("Redirecionamento sem destino")
                current = URI(current).resolve(location.trim()).toString()
                return@repeat
            }
            if (r.code !in 200..299) {
                r.close()
                throw IOException("O servidor da rádio respondeu ${r.code}")
            }
            return r
        }
        throw IOException("Redirecionamentos demais")
    }

    /** Baixa um texto curto (playlist HLS, .m3u, .pls). */
    fun text(url: String, limit: Int = 512 * 1024): Pair<String, String> {
        open(url).use { r ->
            val bytes = r.body.readBounded(limit)
            return r.url to String(bytes, Charsets.UTF_8)
        }
    }

    private fun request(url: String, icy: Boolean, timeout: Int): Response {
        val uri = URI(url)
        val https = when (uri.scheme?.lowercase()) {
            "https" -> true
            "http" -> false
            else -> throw IOException("Endereço não suportado")
        }
        val host = uri.host ?: throw IOException("Endereço sem servidor")
        val port = if (uri.port > 0) uri.port else if (https) 443 else 80
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT)
            raw.soTimeout = timeout
            val socket: Socket = if (https) {
                val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, port, true) as SSLSocket
                ssl.startHandshake()
                // O SSLSocket não confere o nome no certificado: sem isso qualquer certificado valeria.
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.session)) {
                    ssl.close()
                    throw IOException("Certificado da rádio não confere com $host")
                }
                ssl
            } else raw
            val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
            val hostHeader = if (uri.port > 0) "$host:$port" else host
            val req = buildString {
                append("GET ").append(path).append(" HTTP/1.0\r\n")
                append("Host: ").append(hostHeader).append("\r\n")
                append("User-Agent: ").append(USER_AGENT).append("\r\n")
                append("Accept: */*\r\n")
                append("Connection: close\r\n")
                if (icy) append("Icy-MetaData: 1\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply { write(req.toByteArray(Charsets.ISO_8859_1)); flush() }
            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val status = input.readLine() ?: throw IOException("A rádio não respondeu")
            // "HTTP/1.1 200 OK" ou "ICY 200 OK"
            val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Resposta estranha: $status")
            val headers = HashMap<String, String>()
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                val c = line.indexOf(':')
                if (c > 0) headers[line.substring(0, c).trim().lowercase()] = line.substring(c + 1).trim()
            }
            return Response(url, code, headers, input, socket)
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw if (e is IOException) e else IOException(e.message ?: "Falha na conexão", e)
        }
    }

    private fun InputStream.readLine(): String? {
        val sb = StringBuilder()
        while (true) {
            val b = read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) throw IOException("Cabeçalho grande demais")
            sb.append(b.toChar())
        }
    }

    fun InputStream.readBounded(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/**
 * Tira do áudio os blocos de título que o servidor ICY intercala a cada [metaInt] bytes e avisa
 * a música nova por [onTitle] (já sem aspas, ou "" quando o servidor limpa o título).
 */
internal class IcyStream(input: InputStream, private val metaInt: Int, private val onTitle: (String) -> Unit) : FilterInputStream(input) {
    private var untilMeta = metaInt

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (untilMeta == 0) {
            readMeta()
            untilMeta = metaInt
        }
        val n = super.read(b, off, minOf(len, untilMeta))
        if (n > 0) untilMeta -= n
        return n
    }

    override fun skip(n: Long): Long {
        val tmp = ByteArray(minOf(n, 8192L).toInt())
        return read(tmp, 0, tmp.size).toLong().coerceAtLeast(0L)
    }

    private fun readMeta() {
        val len = `in`.read()
        if (len < 0) throw IOException("A transmissão terminou")
        if (len == 0) return
        val bytes = ByteArray(len * 16)
        var got = 0
        while (got < bytes.size) {
            val n = `in`.read(bytes, got, bytes.size - got)
            if (n < 0) throw IOException("A transmissão terminou")
            got += n
        }
        val text = decode(bytes).trimEnd('\u0000')
        val key = "StreamTitle='"
        val start = text.indexOf(key)
        if (start < 0) return
        val from = start + key.length
        val end = text.indexOf("';", from).let { if (it < 0) text.lastIndexOf('\'') else it }
        if (end < from) return
        onTitle(text.substring(from, end).trim())
    }

    /** UTF-8 quando é válido; senão Latin-1 (servidores antigos). */
    private fun decode(bytes: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
        return runCatching { decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, Charset.forName("ISO-8859-1")) }
    }
}
