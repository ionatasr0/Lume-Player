package com.interbus.ondaplayer.data

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture
import org.jaudiotagger.audio.mp3.MP3File
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentFieldKey
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.jaudiotagger.tag.images.ArtworkFactory
import org.jaudiotagger.tag.reference.PictureTypes
import java.io.File
import java.util.Base64
import java.util.Locale
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Lê e grava título, artista, álbum e capa dentro do arquivo de música (JAudioTagger).
 *
 * Só mexe nas etiquetas: os quadros de áudio são copiados como estão. Trabalha sempre numa cópia
 * (quem chama cuida de levar o resultado de volta ao arquivo original). Sem nada do Android aqui,
 * para os testes de unidade rodarem no computador com arquivos de verdade.
 */
object TagEditor {

    data class Fields(val title: String, val artist: String, val album: String)

    /** O que fazer com a capa embutida. */
    sealed interface Cover {
        data object Keep : Cover
        data object Remove : Cover
        class Set(val bytes: ByteArray, val mime: String) : Cover
    }

    /** Formatos em que o Onda sabe gravar etiquetas com segurança. */
    private val writable = setOf("mp3", "flac", "m4a", "mp4", "m4b", "ogg", "oga")

    init {
        // Sem java.awt no Android: as capas entram como bytes, sem abrir a imagem.
        TagOptionSingleton.getInstance().isAndroid = true
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun canWrite(name: String): Boolean = extension(name) in writable

    /**
     * Por que não dá para editar as etiquetas deste formato (null = dá). O nome do arquivo
     * continua podendo mudar em qualquer formato.
     */
    fun unsupportedReason(name: String): String? = when (extension(name)) {
        in writable -> null
        "wma" -> "WMA: o Lume Player ainda não grava etiquetas nesse formato sem risco de estragar o arquivo."
        "ape" -> "APE: esse formato não tem um jeito seguro de gravar etiquetas pelo Lume Player."
        "wav" -> "WAV: as etiquetas nesse formato quase não são lidas pelos players, então o Lume Player não mexe."
        "opus" -> "Opus: o Lume Player ainda não grava etiquetas nesse formato."
        "aac" -> "AAC solto (.aac) não guarda etiquetas. Em .m4a dá."
        else -> "Esse formato não permite editar as etiquetas pelo Lume Player."
    }

    fun read(file: File): Fields {
        val tag = AudioFileIO.read(file).tag
        return Fields(tag.value(FieldKey.TITLE), tag.value(FieldKey.ARTIST), tag.value(FieldKey.ALBUM))
    }

    /** Bytes da capa embutida, ou null. */
    fun readCover(file: File): ByteArray? = AudioFileIO.read(file).tag?.firstArtwork?.binaryData

    /**
     * Grava [fields] e [cover] em [file] (que precisa ter a extensão certa). Campo vazio apaga a
     * etiqueta. Lança exceção se o formato não deixar.
     */
    fun write(file: File, fields: Fields, cover: Cover) {
        require(canWrite(file.name)) { unsupportedReason(file.name) ?: "Formato não suportado" }
        val audio = AudioFileIO.read(file)
        val tag = audio.tagOrCreateAndSetDefault
        tag.put(FieldKey.TITLE, fields.title)
        tag.put(FieldKey.ARTIST, fields.artist)
        tag.put(FieldKey.ALBUM, fields.album)
        when (cover) {
            Cover.Keep -> Unit
            Cover.Remove -> tag.deleteArtworkField()
            is Cover.Set -> {
                tag.deleteArtworkField()
                val (w, h) = imageSize(cover.bytes) ?: (0 to 0)
                when (tag) {
                    // FLAC e OGG: o JAudioTagger abriria a imagem com java.awt, que o Android não tem.
                    // O bloco de imagem é montado direto, como manda o formato FLAC.
                    is FlacTag -> tag.setField(
                        MetadataBlockDataPicture(cover.bytes, PictureTypes.DEFAULT_ID, cover.mime, "", w, h, 0, 0),
                    )
                    is VorbisCommentTag -> tag.setField(
                        tag.createField(
                            VorbisCommentFieldKey.METADATA_BLOCK_PICTURE,
                            Base64.getEncoder().encodeToString(pictureBlock(cover.bytes, cover.mime, w, h)),
                        ),
                    )
                    else -> tag.setField(
                        ArtworkFactory.getNew().apply {
                            binaryData = cover.bytes
                            mimeType = cover.mime
                            description = ""
                            pictureType = PictureTypes.DEFAULT_ID
                            width = w
                            height = h
                        },
                    )
                }
            }
        }
        // MP3 com a etiqueta antiga (ID3v1) também: alguns players leem só ela.
        if (audio is MP3File && audio.hasID3v1Tag()) {
            val v1 = audio.iD3v1Tag
            v1.put(FieldKey.TITLE, fields.title)
            v1.put(FieldKey.ARTIST, fields.artist)
            v1.put(FieldKey.ALBUM, fields.album)
        }
        audio.commit()
    }

    private fun Tag?.value(key: FieldKey): String = runCatching { this?.getFirst(key) }.getOrNull().orEmpty().trim()

    private fun Tag.put(key: FieldKey, value: String) {
        val v = value.trim()
        if (v.isEmpty()) deleteField(key) else setField(key, v)
    }

    /** Bloco PICTURE do FLAC (também usado, em base64, no METADATA_BLOCK_PICTURE do OGG). */
    fun pictureBlock(data: ByteArray, mime: String, width: Int, height: Int): ByteArray {
        val m = mime.toByteArray(Charsets.US_ASCII)
        return java.nio.ByteBuffer.allocate(32 + m.size + data.size)
            .putInt(PictureTypes.DEFAULT_ID)
            .putInt(m.size).put(m)
            .putInt(0) // descrição vazia
            .putInt(width).putInt(height)
            .putInt(0).putInt(0) // profundidade de cor e cores indexadas: desconhecidas
            .putInt(data.size).put(data)
            .array()
    }

    /** Largura e altura de um JPEG ou PNG, lidas do cabeçalho (sem decodificar a imagem). */
    fun imageSize(b: ByteArray): Pair<Int, Int>? {
        fun u16(i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
        fun u32(i: Int) = (u16(i) shl 16) or u16(i + 2)
        if (b.size > 24 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte()) {
            return u32(16) to u32(20)
        }
        if (b.size > 4 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) {
            var i = 2
            while (i + 9 < b.size) {
                if (b[i] != 0xFF.toByte()) return null
                val marker = b[i + 1].toInt() and 0xFF
                val len = u16(i + 2)
                // SOF0..SOF15, menos DHT (C4), JPG (C8) e DAC (CC).
                if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                    return u16(i + 7) to u16(i + 5)
                }
                i += 2 + len
            }
        }
        return null
    }

    /** "image/png" ou "image/jpeg" pelo começo do arquivo; null se não for nenhum dos dois. */
    fun imageMime(b: ByteArray): String? = when {
        b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() -> "image/png"
        b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "image/jpeg"
        else -> null
    }
}
