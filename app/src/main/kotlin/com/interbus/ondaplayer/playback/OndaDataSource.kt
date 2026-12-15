package com.interbus.ondaplayer.playback

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import com.interbus.ondaplayer.engine.WmaNative
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Entrega os arquivos como estão, menos WMA e APE: esses são decodificados na hora pelo FFmpeg e
 * chegam ao Media3 como um WAV. Assim fila, efeitos, salto e notificação continuam iguais.
 */
@OptIn(UnstableApi::class)
class OndaDataSource private constructor(
    private val context: Context,
    private val regular: DataSource,
) : DataSource {

    class Factory(context: Context) : DataSource.Factory {
        private val app = context.applicationContext
        private val regular = DefaultDataSource.Factory(app)
        override fun createDataSource(): DataSource = OndaDataSource(app, regular.createDataSource())
    }

    private var file: ParcelFileDescriptor? = null
    private var handle = 0L
    private var uri: Uri? = null
    private var header = ByteArray(0)
    private var position = 0L
    private var remaining = 0L
    private var chunk = ByteArray(0)
    private var chunkAt = 0
    private var chunkEnd = 0
    private var skip = 0

    override fun addTransferListener(transferListener: TransferListener) = regular.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val source = asfFile(dataSpec.uri) ?: return regular.open(dataSpec)
        file = source
        uri = dataSpec.uri
        if (!WmaNative.available) throw IOException("Este aparelho não toca WMA/APE")
        handle = WmaNative.open(source.fd)
        if (handle == 0L) throw IOException("WMA/APE não reconhecido")
        val (rate, channels, float, durationUs) = WmaNative.info(handle)
        val block = (channels * if (float == 1L) 4 else 2).toInt()
        val frames = durationUs * rate / 1_000_000
        if (frames <= 0) throw IOException("WMA/APE sem duração")
        val dataSize = (frames * block).coerceAtMost(0xFFFF_0000L / block * block)
        header = wavHeader(rate.toInt(), channels.toInt(), float == 1L, block, dataSize)
        position = dataSpec.position
        val total = header.size + dataSize
        if (position > total) throw IOException("Posição além do fim")
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) total - position else minOf(dataSpec.length, total - position)
        chunk = ByteArray(block * 4096)
        chunkAt = 0
        chunkEnd = 0
        val offset = (position - header.size).coerceAtLeast(0)
        skip = (offset % block).toInt()
        if (offset >= block && WmaNative.seek(handle, offset / block) < 0) throw IOException("Não consegui saltar no WMA/APE")
        return remaining
    }

    /** O arquivo, se for ASF (WMA) ou APE; null para todo o resto. */
    private fun asfFile(target: Uri): ParcelFileDescriptor? {
        if (target.scheme != "content" && target.scheme != "file") return null
        val source = runCatching { context.contentResolver.openFileDescriptor(target, "r") }.getOrNull() ?: return null
        val start = ByteArray(ASF_ID.size)
        val read = runCatching { Os.pread(source.fileDescriptor, start, 0, start.size, 0L) }.getOrDefault(0)
        if (read == start.size && start.contentEquals(ASF_ID)) return source
        // Monkey's Audio (.ape) começa com "MAC " ou "MACF".
        if (read >= 4 && String(start, 0, 4, Charsets.US_ASCII).let { it == "MAC " || it == "MACF" }) return source
        source.close()
        return null
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (file == null) return regular.read(buffer, offset, length)
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val wanted = minOf(length.toLong(), remaining).toInt()
        val count: Int
        if (position < header.size) {
            count = minOf(wanted, header.size - position.toInt())
            header.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
        } else {
            if (chunkAt >= chunkEnd) {
                var got = WmaNative.read(handle, chunk, 0, chunk.size)
                // A duração do ASF é aproximada: o que faltar no fim vira silêncio.
                if (got <= 0) {
                    chunk.fill(0)
                    got = chunk.size
                }
                chunkAt = skip
                chunkEnd = got
                skip = 0
            }
            count = minOf(wanted, chunkEnd - chunkAt)
            chunk.copyInto(buffer, offset, chunkAt, chunkAt + count)
            chunkAt += count
        }
        position += count
        remaining -= count
        return count
    }

    override fun getUri(): Uri? = if (file == null) regular.uri else uri

    override fun getResponseHeaders(): Map<String, List<String>> = if (file == null) regular.responseHeaders else emptyMap()

    override fun close() {
        val source = file
        if (source == null) {
            regular.close()
            return
        }
        if (handle != 0L) WmaNative.close(handle)
        handle = 0L
        file = null
        uri = null
        source.close()
    }

    private fun wavHeader(rate: Int, channels: Int, float: Boolean, block: Int, dataSize: Long): ByteArray =
        ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt((36 + dataSize).toInt())
            put("WAVEfmt ".toByteArray())
            putInt(16)
            putShort(if (float) 3 else 1)
            putShort(channels.toShort())
            putInt(rate)
            putInt(rate * block)
            putShort(block.toShort())
            putShort(if (float) 32 else 16)
            put("data".toByteArray())
            putInt(dataSize.toInt())
        }.array()

    private companion object {
        val ASF_ID = intArrayOf(0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11, 0xA6, 0xD9, 0x00, 0xAA, 0x00, 0x62, 0xCE, 0x6C)
            .map { it.toByte() }.toByteArray()
    }
}
