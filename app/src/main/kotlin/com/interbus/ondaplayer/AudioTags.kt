package com.interbus.ondaplayer

import java.io.IOException
import java.nio.charset.Charset

/** Informações editáveis dentro do arquivo. Texto vazio = remover a etiqueta. */
data class TagValues(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val track: String = "",
    val year: String = "",
    val genre: String = ""
) {
    /** Remove quebras de linha e caracteres de controle; limita o tamanho como o editor da biblioteca. */
    fun clean(): TagValues = TagValues(
        text(title, 200), text(artist, 160), text(album, 200), text(albumArtist, 160),
        text(track, 9), text(year, 10), text(genre, 80)
    )

    companion object {
        private fun text(value: String, max: Int): String {
            val plain = buildString { for (c in value) append(if (c < ' ' || c == '\u007f') ' ' else c) }
            return plain.replace(Regex("\\s+"), " ").trim().take(max)
        }
    }
}

enum class TagFormat { FLAC, MP3, OTHER }

/** Leitura posicional de um arquivo (no Android, o FileChannel de um ParcelFileDescriptor). */
interface ByteSource {
    val size: Long
    @Throws(IOException::class) fun read(position: Long, length: Int): ByteArray
}

/** Como aplicar uma edição de etiquetas sem tocar no áudio. */
sealed class TagEdit {
    /** Sobrescreve só trechos do começo/fim do arquivo; o tamanho não muda. */
    data class InPlace(val writes: List<Write>) : TagEdit()
    /** Arquivo novo = [prefix] + bytes originais a partir de [skip]; depois [writes] contados a partir do novo começo. */
    data class Rewrite(val prefix: ByteArray, val skip: Long, val writes: List<Write>) : TagEdit() {
        override fun equals(other: Any?): Boolean = other is Rewrite && prefix.contentEquals(other.prefix) && skip == other.skip && writes == other.writes
        override fun hashCode(): Int = prefix.contentHashCode() * 31 + skip.hashCode()
    }
    class Write(val position: Long, val bytes: ByteArray) {
        override fun equals(other: Any?): Boolean = other is Write && position == other.position && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = position.hashCode() * 31 + bytes.contentHashCode()
    }
}

class TagException(message: String) : IOException(message)

/**
 * Objetivo 3 — editar título, artista, álbum, artista do álbum, faixa, ano e gênero dentro do
 * próprio arquivo, em FLAC (Vorbis comment) e MP3 (ID3v2.3/2.4 e ID3v1). O áudio nunca é
 * reescrito: só a área de metadados muda. Etiquetas que o Onda não edita (capa, letra, ReplayGain,
 * compositor…) são copiadas byte a byte. Regra pura, sem Android; testada contra o ffprobe.
 */
object AudioTags {
    const val MAX_METADATA_BYTES = 32 * 1024 * 1024
    const val REWRITE_PADDING = 4096
    private val LATIN1: Charset = Charsets.ISO_8859_1

    @JvmStatic
    @Throws(IOException::class)
    fun detect(source: ByteSource): TagFormat {
        if (source.size < 4) return TagFormat.OTHER
        val start = flacStart(source)
        if (start >= 0) return TagFormat.FLAC
        val head = source.read(0, minOf(10L, source.size).toInt())
        if (head.size >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) return TagFormat.MP3
        return if (head.size >= 2 && (head[0].toInt() and 0xff) == 0xff && (head[1].toInt() and 0xe0) == 0xe0) TagFormat.MP3 else TagFormat.OTHER
    }

    @JvmStatic
    @Throws(IOException::class)
    fun read(source: ByteSource): TagValues? = when (detect(source)) {
        TagFormat.FLAC -> Flac.read(source)
        TagFormat.MP3 -> Id3.read(source)
        TagFormat.OTHER -> null
    }

    @JvmStatic
    @Throws(IOException::class)
    fun plan(source: ByteSource, values: TagValues): TagEdit = when (detect(source)) {
        TagFormat.FLAC -> Flac.plan(source, values.clean())
        TagFormat.MP3 -> Id3.plan(source, values.clean())
        TagFormat.OTHER -> throw TagException("Este formato não aceita edição dentro do arquivo pelo Onda.")
    }

    /** Começo do "fLaC" (pode vir depois de uma etiqueta ID3 colada no início), ou −1. */
    internal fun flacStart(source: ByteSource): Long {
        var at = 0L
        val head = source.read(0, minOf(10L, source.size).toInt())
        if (head.size == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            at = 10L + syncsafe(head, 6) + if ((head[5].toInt() and 0x10) != 0) 10 else 0
        }
        if (at + 4 > source.size) return -1
        val magic = source.read(at, 4)
        return if (String(magic, LATIN1) == "fLaC") at else -1
    }

    internal fun syncsafe(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0x7f) shl 21) or ((b[at + 1].toInt() and 0x7f) shl 14) or ((b[at + 2].toInt() and 0x7f) shl 7) or (b[at + 3].toInt() and 0x7f)

    internal fun syncsafeBytes(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7f).toByte(), ((value shr 14) and 0x7f).toByte(), ((value shr 7) and 0x7f).toByte(), (value and 0x7f).toByte()
    )

    internal fun int32(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0xff) shl 24) or ((b[at + 1].toInt() and 0xff) shl 16) or ((b[at + 2].toInt() and 0xff) shl 8) or (b[at + 3].toInt() and 0xff)

    internal fun int32Bytes(value: Int): ByteArray = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())

    /** FLAC: blocos de metadados; o VORBIS_COMMENT é trocado e o PADDING absorve a diferença. */
    internal object Flac {
        private const val STREAMINFO = 0
        private const val PADDING = 1
        private const val VORBIS_COMMENT = 4
        private val MANAGED = mapOf(
            "TITLE" to TagValues::title, "ARTIST" to TagValues::artist, "ALBUM" to TagValues::album,
            "ALBUMARTIST" to TagValues::albumArtist, "TRACKNUMBER" to TagValues::track, "DATE" to TagValues::year,
            "GENRE" to TagValues::genre
        )
        private val ALIASES = setOf("ALBUM ARTIST", "ALBUM_ARTIST", "YEAR")

        class Block(val type: Int, val data: ByteArray)

        /** Blocos e o fim da área de metadados (início do áudio). */
        fun blocks(source: ByteSource): Pair<List<Block>, Long> {
            val start = flacStart(source)
            if (start < 0) throw TagException("Arquivo FLAC inválido.")
            var at = start + 4
            val result = ArrayList<Block>()
            var total = 0L
            while (true) {
                if (at + 4 > source.size) throw TagException("Metadados FLAC cortados.")
                val header = source.read(at, 4)
                val last = (header[0].toInt() and 0x80) != 0
                val type = header[0].toInt() and 0x7f
                val length = ((header[1].toInt() and 0xff) shl 16) or ((header[2].toInt() and 0xff) shl 8) or (header[3].toInt() and 0xff)
                if (type == 127 || at + 4 + length > source.size) throw TagException("Metadados FLAC inválidos.")
                total += 4 + length
                if (total > MAX_METADATA_BYTES) throw TagException("Metadados grandes demais para editar com segurança.")
                result.add(Block(type, source.read(at + 4, length)))
                at += 4 + length
                if (last) break
            }
            if (result.isEmpty() || result[0].type != STREAMINFO) throw TagException("FLAC sem STREAMINFO.")
            return result to at
        }

        fun comments(data: ByteArray): Pair<String, List<String>> {
            var at = 0
            fun le32(): Int {
                if (at + 4 > data.size) throw TagException("Comentário Vorbis inválido.")
                val v = (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8) or ((data[at + 2].toInt() and 0xff) shl 16) or ((data[at + 3].toInt() and 0xff) shl 24)
                at += 4; return v
            }
            fun string(): String {
                val n = le32()
                if (n < 0 || at + n > data.size) throw TagException("Comentário Vorbis inválido.")
                val s = String(data, at, n, Charsets.UTF_8); at += n; return s
            }
            val vendor = string()
            val count = le32()
            if (count < 0 || count > 100_000) throw TagException("Comentário Vorbis inválido.")
            return vendor to List(count) { string() }
        }

        fun read(source: ByteSource): TagValues {
            val block = blocks(source).first.firstOrNull { it.type == VORBIS_COMMENT } ?: return TagValues()
            val entries = comments(block.data).second
            fun get(vararg keys: String): String {
                for (key in keys) for (e in entries) {
                    val eq = e.indexOf('=')
                    if (eq > 0 && e.substring(0, eq).equals(key, ignoreCase = true)) return e.substring(eq + 1)
                }
                return ""
            }
            return TagValues(get("TITLE"), get("ARTIST"), get("ALBUM"), get("ALBUMARTIST", "ALBUM ARTIST"), get("TRACKNUMBER"), get("DATE", "YEAR"), get("GENRE"))
        }

        fun commentBlock(vendor: String, kept: List<String>, values: TagValues): ByteArray {
            val entries = ArrayList<String>()
            for ((key, field) in MANAGED) { val v = field.get(values); if (v.isNotEmpty()) entries.add("$key=$v") }
            entries.addAll(kept)
            val out = java.io.ByteArrayOutputStream()
            fun le32(v: Int) { out.write(v and 0xff); out.write((v shr 8) and 0xff); out.write((v shr 16) and 0xff); out.write((v ushr 24) and 0xff) }
            fun string(s: String) { val b = s.toByteArray(Charsets.UTF_8); le32(b.size); out.write(b) }
            string(vendor); le32(entries.size); entries.forEach { string(it) }
            return out.toByteArray()
        }

        fun plan(source: ByteSource, values: TagValues): TagEdit {
            val start = flacStart(source)
            val (blocks, audioStart) = blocks(source)
            val oldComment = blocks.firstOrNull { it.type == VORBIS_COMMENT }
            val (vendor, entries) = if (oldComment != null) comments(oldComment.data) else ("Onda Player" to emptyList())
            val kept = entries.filter { e ->
                val eq = e.indexOf('='); val key = if (eq > 0) e.substring(0, eq).uppercase() else ""
                key !in MANAGED.keys && key !in ALIASES
            }
            val comment = Block(VORBIS_COMMENT, commentBlock(vendor, kept, values))
            val ordered = ArrayList<Block>()
            var placed = false
            for (b in blocks) when (b.type) {
                PADDING -> {}
                VORBIS_COMMENT -> if (!placed) { ordered.add(comment); placed = true }
                else -> { ordered.add(b); if (b.type == STREAMINFO && oldComment == null && !placed) { ordered.add(comment); placed = true } }
            }
            if (comment.data.size > 0xffffff) throw TagException("Etiquetas grandes demais.")
            val region = audioStart - (start + 4)
            val used = ordered.sumOf { 4L + it.data.size }
            val padding: Int; val inPlace: Boolean
            when {
                used == region -> { padding = -1; inPlace = true }
                used + 4 <= region -> { padding = (region - used - 4).toInt(); inPlace = true }
                else -> { padding = REWRITE_PADDING; inPlace = false }
            }
            val out = java.io.ByteArrayOutputStream()
            val all = if (padding >= 0) ordered + Block(PADDING, ByteArray(padding)) else ordered
            all.forEachIndexed { i, b ->
                out.write((if (i == all.lastIndex) 0x80 else 0) or b.type)
                out.write((b.data.size shr 16) and 0xff); out.write((b.data.size shr 8) and 0xff); out.write(b.data.size and 0xff)
                out.write(b.data)
            }
            val metadata = out.toByteArray()
            return if (inPlace) TagEdit.InPlace(listOf(TagEdit.Write(start + 4, metadata)))
            else TagEdit.Rewrite(source.read(0, (start + 4).toInt()) + metadata, audioStart, emptyList())
        }
    }

    /** MP3: ID3v2.3/2.4 no começo (quadros não editados são copiados) e ID3v1 no fim, se existir. */
    internal object Id3 {
        private const val YEAR3 = "TYER"
        private const val YEAR4 = "TDRC"
        private val MANAGED = setOf("TIT2", "TPE1", "TALB", "TPE2", "TRCK", "TCON", YEAR3, YEAR4, "TDAT", "TIME")

        class Tag(val major: Int, val frames: List<Pair<String, ByteArray>>, val rawFrames: List<ByteArray>, val totalSize: Int)

        /** null = arquivo sem ID3v2. */
        fun tag(source: ByteSource): Tag? {
            if (source.size < 10) return null
            val head = source.read(0, 10)
            if (String(head, 0, 3, LATIN1) != "ID3") return null
            val major = head[3].toInt()
            val flags = head[5].toInt() and 0xff
            if (major != 3 && major != 4) throw TagException("Etiqueta ID3v2.$major antiga; o Onda só edita ID3v2.3 e 2.4.")
            if ((flags and 0x80) != 0) throw TagException("Etiqueta ID3 com dessincronização; não dá para editar com segurança.")
            val size = syncsafe(head, 6)
            val total = 10 + size + if ((flags and 0x10) != 0) 10 else 0
            if (size > MAX_METADATA_BYTES || total > source.size) throw TagException("Etiqueta ID3 inválida.")
            val body = source.read(10, size)
            var at = 0
            if ((flags and 0x40) != 0) {
                if (body.size < 4) throw TagException("Etiqueta ID3 inválida.")
                at = if (major == 4) syncsafe(body, 0) else int32(body, 0) + 4
                if (at < 0 || at > body.size) throw TagException("Etiqueta ID3 inválida.")
            }
            val frames = ArrayList<Pair<String, ByteArray>>()
            val raw = ArrayList<ByteArray>()
            while (at + 10 <= body.size) {
                if (body[at].toInt() == 0) break
                val id = String(body, at, 4, LATIN1)
                if (!id.matches(Regex("[A-Z0-9]{4}"))) break
                val length = if (major == 4) syncsafe(body, at + 4) else int32(body, at + 4)
                if (length < 0 || at + 10 + length > body.size) throw TagException("Quadro ID3 inválido.")
                frames.add(id to body.copyOfRange(at + 10, at + 10 + length))
                raw.add(body.copyOfRange(at, at + 10 + length))
                at += 10 + length
            }
            return Tag(major, frames, raw, total)
        }

        fun decodeText(data: ByteArray): String {
            if (data.isEmpty()) return ""
            val charset = when (data[0].toInt()) {
                0 -> LATIN1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> return ""
            }
            return String(data, 1, data.size - 1, charset).replace('\u0000', '/').trimEnd('/').trim()
        }

        fun read(source: ByteSource): TagValues {
            val tag = tag(source)
            val v1 = v1(source)
            if (tag == null) return v1 ?: TagValues()
            fun text(vararg ids: String): String {
                for (id in ids) tag.frames.firstOrNull { it.first == id }?.let { return decodeText(it.second) }
                return ""
            }
            return TagValues(text("TIT2"), text("TPE1"), text("TALB"), text("TPE2"), text("TRCK"), text(YEAR4, YEAR3).take(10), text("TCON"))
        }

        fun v1(source: ByteSource): TagValues? {
            if (source.size < 128) return null
            val b = source.read(source.size - 128, 128)
            if (String(b, 0, 3, LATIN1) != "TAG") return null
            fun field(at: Int, n: Int) = String(b, at, n, LATIN1).substringBefore('\u0000').trim()
            val track = if (b[125].toInt() == 0 && b[126].toInt() != 0) (b[126].toInt() and 0xff).toString() else ""
            return TagValues(field(3, 30), field(33, 30), field(63, 30), "", track, field(93, 4), "")
        }

        private fun frame(major: Int, id: String, value: String): ByteArray {
            val ascii = value.all { it.code < 0x80 }
            val payload = when {
                major == 4 -> byteArrayOf(3) + value.toByteArray(Charsets.UTF_8)
                ascii -> byteArrayOf(0) + value.toByteArray(LATIN1)
                else -> byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) + value.toByteArray(Charsets.UTF_16LE)
            }
            val size = if (major == 4) syncsafeBytes(payload.size) else int32Bytes(payload.size)
            return id.toByteArray(LATIN1) + size + byteArrayOf(0, 0) + payload
        }

        fun plan(source: ByteSource, values: TagValues): TagEdit {
            val old = tag(source)
            val major = old?.major ?: 3
            val out = java.io.ByteArrayOutputStream()
            val year = if (major == 4) YEAR4 else YEAR3
            for ((id, v) in listOf("TIT2" to values.title, "TPE1" to values.artist, "TALB" to values.album, "TPE2" to values.albumArtist,
                "TRCK" to values.track, year to values.year, "TCON" to values.genre)) if (v.isNotEmpty()) out.write(frame(major, id, v))
            old?.let { tag -> tag.frames.forEachIndexed { i, (id, _) -> if (id !in MANAGED) out.write(tag.rawFrames[i]) } }
            val frames = out.toByteArray()
            val oldTotal = old?.totalSize ?: 0
            val writes = ArrayList<TagEdit.Write>()
            val v1 = v1(source)
            val inPlace = old != null && 10 + frames.size <= oldTotal
            val bodySize = if (inPlace) oldTotal - 10 else frames.size + REWRITE_PADDING
            val header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), major.toByte(), 0, 0) + syncsafeBytes(bodySize)
            val tag = header + frames + ByteArray(bodySize - frames.size)
            if (v1 != null) {
                val newSize = if (inPlace) source.size else tag.size + source.size - oldTotal
                writes.add(TagEdit.Write(newSize - 128, v1Bytes(source.read(source.size - 128, 128), values)))
            }
            return if (inPlace) TagEdit.InPlace(listOf(TagEdit.Write(0, tag)) + writes)
            else TagEdit.Rewrite(tag, oldTotal.toLong(), writes)
        }

        private fun v1Bytes(old: ByteArray, values: TagValues): ByteArray {
            val b = old.copyOf()
            fun put(at: Int, n: Int, text: String) {
                val bytes = text.map { if (it.code < 256) it.code.toByte() else '?'.code.toByte() }.toByteArray()
                for (i in 0 until n) b[at + i] = if (i < bytes.size) bytes[i] else 0
            }
            put(3, 30, values.title); put(33, 30, values.artist); put(63, 30, values.album); put(93, 4, values.year)
            val track = values.track.substringBefore('/').trim().toIntOrNull()
            if (track != null && track in 1..255 && b[125].toInt() == 0) b[126] = track.toByte()
            return b
        }
    }
}

/** Aplica um [TagEdit]: no próprio arquivo (InPlace) ou gerando o arquivo novo num fluxo (Rewrite). */
object TagEditApplier {
    fun interface PositionalWriter { @Throws(IOException::class) fun write(position: Long, bytes: ByteArray) }

    @JvmStatic
    @Throws(IOException::class)
    fun inPlace(edit: TagEdit.InPlace, size: Long, writer: PositionalWriter) {
        for (w in edit.writes) {
            if (w.position < 0 || w.position + w.bytes.size > size) throw TagException("Edição fora do arquivo.")
            writer.write(w.position, w.bytes)
        }
    }

    /** Escreve o arquivo novo em [out]; devolve o tamanho final. */
    @JvmStatic
    @Throws(IOException::class)
    fun rewrite(edit: TagEdit.Rewrite, source: ByteSource, out: java.io.OutputStream): Long {
        if (edit.skip < 0 || edit.skip > source.size) throw TagException("Edição fora do arquivo.")
        val total = edit.prefix.size + (source.size - edit.skip)
        var written = 0L
        fun emit(chunk: ByteArray) {
            for (w in edit.writes) {
                val from = maxOf(w.position, written); val to = minOf(w.position + w.bytes.size, written + chunk.size)
                for (p in from until to) chunk[(p - written).toInt()] = w.bytes[(p - w.position).toInt()]
            }
            out.write(chunk); written += chunk.size
        }
        emit(edit.prefix.copyOf())
        var at = edit.skip
        while (at < source.size) {
            val n = minOf(1L shl 16, source.size - at).toInt()
            val chunk = source.read(at, n)
            if (chunk.size != n) throw IOException("Leitura incompleta")
            emit(chunk); at += n
        }
        if (written != total) throw IOException("Tamanho inesperado")
        for (w in edit.writes) if (w.position < 0 || w.position + w.bytes.size > total) throw TagException("Edição fora do arquivo.")
        return total
    }
}
