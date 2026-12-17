package com.interbus.ondaplayer.playback

import android.content.Context
import android.net.Uri
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.interbus.ondaplayer.engine.EngineStatus
import com.interbus.ondaplayer.engine.LumeNative
import com.interbus.ondaplayer.engine.OndaEngine
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Não publicar o status no open: o Media3 pode estar preparando a próxima faixa.
internal object LumeRoutes {
    private val routes = LruCache<Uri, EngineStatus>(128)
    private val failed = LruCache<Uri, Boolean>(64)
    fun active(uri: Uri) = routes.get(uri) != null
    fun avoid(uri: Uri) = failed.get(uri) == true
    fun reject(uri: Uri) { failed.put(uri, true) }
    fun remember(uri: Uri, status: EngineStatus) { routes.put(uri, status) }
    fun clear(uri: Uri) { routes.remove(uri) }
    private var displayed: EngineStatus? = null
    fun display(uri: Uri?) {
        val previous = displayed
        val next = uri?.let { routes.get(it) }
        displayed = next
        if (next != null) {
            OndaEngine.report(next.codec, next.bitsPerSample, next.sampleRate, next.channels, next.floatOutput)
        } else if (previous != null && previous == OndaEngine.status.value) OndaEngine.clear()
    }
}

internal class LumeReadFailure(val sourceUri: Uri) : IOException("Erro na leitura PCM do Lume")

/**
 * Ponte de fluxo. O Lume abre e decodifica o arquivo local no thread de carga.
 * Somente um cabeçalho RIFF virtual e um bloco de PCM são mantidos aqui.
 * Media3 conserva a sessão, a linha do tempo, os efeitos e a saída do Onda.
 */
@OptIn(UnstableApi::class)
internal class LumeSource private constructor(
    private val app: Context, private val fallback: DataSource,
) : DataSource {
    class Factory(context: Context) : DataSource.Factory {
        private val app = context.applicationContext
        private val original = OndaDataSource.Factory(app)
        override fun createDataSource(): DataSource = LumeSource(app, original.createDataSource())
    }

    private var source: Uri? = null
    private var handle = 0L
    private var legacy = false
    private var wide = false
    private var header = ByteArray(0)
    private val pcm = ByteArray(32768)
    private var cursor = 0L
    private var remaining = 0L
    private var at = 0
    private var end = 0
    private var discard = 0

    override fun addTransferListener(transferListener: TransferListener) = fallback.addTransferListener(transferListener)
    override fun getUri(): Uri? = if (legacy) fallback.uri else source
    override fun getResponseHeaders(): Map<String, List<String>> = if (legacy) fallback.responseHeaders else emptyMap()

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if ((uri.scheme == "content" || uri.scheme == "file") &&
            OndaEngine.enabled && !LumeRoutes.avoid(uri) && LumeNative.available) {
            handle = runCatching {
                app.contentResolver.openFileDescriptor(uri,"r")?.use { LumeNative.open(it.fd) } ?: 0L
            }.getOrDefault(0L)
            if (handle != 0L) {
                try {
                    if (prepare(dataSpec)) return remaining
                } finally {
                    if (source == null) releaseHandle()
                }
            }
        }
        legacy = true
        LumeRoutes.clear(uri)
        return fallback.open(dataSpec)
    }

    private fun prepare(spec: DataSpec): Boolean {
        val meta = LumeNative.info(handle)
        val rate = meta[0].toInt()
        val bits = meta[2].toInt()
        val codec = LumeNative.codec(handle)
        // A duração de ASF é arredondada. Aceitar até um bloco adicional,
        // parando no EOF real do decoder, sem acrescentar silêncio.
        val frames = meta[3] + if (codec.startsWith("WMA")) 2048L else 0L
        wide = bits > 16 || bits == 0
        val block = if (wide) 8 else 4 // saída estéreo do Lume
        if (frames <= 0 || frames > 0xffff0000L / block) return false
        val bytes = frames * block
        val size = bytes + 44
        cursor = spec.position
        if (cursor > size) throw IOException("Posição PCM fora da faixa")
        remaining = if (spec.length == C.LENGTH_UNSET.toLong()) size-cursor else minOf(spec.length,size-cursor)
        val offset = (cursor-44).coerceAtLeast(0)
        at = 0
        end = 0
        discard = (offset % block).toInt()
        if (offset >= block && remaining > 0 && !LumeNative.seek(handle, offset/block))
            throw LumeReadFailure(spec.uri)
        header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt((36+bytes).toInt())
            put("WAVEfmt ".toByteArray())
            putInt(16)
            putShort(if (wide) 3 else 1)
            putShort(2)
            putInt(rate)
            putInt(rate*block)
            putShort(block.toShort())
            putShort(if (wide) 32 else 16)
            put("data".toByteArray())
            putInt(bytes.toInt())
        }.array()
        LumeRoutes.remember(spec.uri,EngineStatus(true,bits,rate,2,wide,codec))
        source = spec.uri
        return true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (legacy) return fallback.read(buffer,offset,length)
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val limit = minOf(remaining,length.toLong()).toInt()
        val copied: Int
        if (cursor < header.size) {
            copied = minOf(limit,header.size-cursor.toInt())
            header.copyInto(buffer,offset,cursor.toInt(),cursor.toInt()+copied)
        } else {
            if (at == end) {
                val got = LumeNative.read(handle,pcm,wide)
                if (got < 0) throw LumeReadFailure(checkNotNull(source))
                if (got == 0) { remaining = 0; return C.RESULT_END_OF_INPUT }
                end = got
                at = discard
                discard = 0
            }
            copied = minOf(limit,end-at)
            pcm.copyInto(buffer,offset,at,at+copied)
            at += copied
        }
        remaining -= copied
        cursor += copied
        return copied
    }

    private fun releaseHandle() {
        if (handle != 0L) LumeNative.close(handle)
        handle = 0L
    }

    override fun close() {
        releaseHandle()
        source = null
        remaining = 0
        if (legacy) { legacy = false; fallback.close() }
    }
}
