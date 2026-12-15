package com.interbus.ondaplayer.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Edição de etiquetas em arquivos reais (gerados com o FFmpeg, 1,5 s de seno): o que foi gravado
 * volta igual na leitura e os dados de áudio continuam byte a byte os mesmos.
 */
class TagEditorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun resource(name: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/tags/$name")) { "falta o arquivo de teste $name" }.readBytes()

    private fun copy(name: String): File = tmp.newFile(name).apply { writeBytes(resource(name)) }

    private val novos = TagEditor.Fields("Ação & Ilusão", "Zé Ramalho", "Álbum Novo — 2026")

    private fun roundTrip(name: String, audioOf: (ByteArray) -> Any) {
        val original = resource(name)
        val f = copy(name)
        val capa = resource("capa.jpg")
        TagEditor.write(f, novos, TagEditor.Cover.Set(capa, "image/jpeg"))
        assertEquals(novos, TagEditor.read(f))
        assertArrayEquals("capa de $name", capa, TagEditor.readCover(f))
        assertEquals("áudio de $name mudou", audioOf(original), audioOf(f.readBytes()))

        // Segunda edição: tira a capa e apaga o álbum.
        TagEditor.write(f, novos.copy(album = ""), TagEditor.Cover.Remove)
        assertEquals("", TagEditor.read(f).album)
        assertEquals(novos.title, TagEditor.read(f).title)
        assertNull(TagEditor.readCover(f))
        assertEquals("áudio de $name mudou na 2ª edição", audioOf(original), audioOf(f.readBytes()))
    }

    @Test fun flac() = roundTrip("musica.flac", ::flacFrames)

    @Test fun mp3() = roundTrip("musica.mp3", ::mp3Frames)

    @Test fun m4a() = roundTrip("musica.m4a", ::mp4Mdat)

    @Test fun ogg() = roundTrip("musica.ogg", ::oggAudioPackets)

    @Test fun capaPngNoFlac() {
        val f = copy("musica.flac")
        val png = resource("capa.png")
        TagEditor.write(f, novos, TagEditor.Cover.Set(png, "image/png"))
        assertArrayEquals(png, TagEditor.readCover(f))
        assertEquals(flacFrames(resource("musica.flac")), flacFrames(f.readBytes()))
    }

    @Test fun manterCapaNaoMexeNela() {
        val f = copy("musica.mp3")
        val capa = resource("capa.jpg")
        TagEditor.write(f, novos, TagEditor.Cover.Set(capa, "image/jpeg"))
        TagEditor.write(f, novos.copy(title = "Outro"), TagEditor.Cover.Keep)
        assertArrayEquals(capa, TagEditor.readCover(f))
        assertEquals("Outro", TagEditor.read(f).title)
    }

    @Test fun formatosSemSuporteAvisam() {
        for (n in listOf("a.wma", "a.ape", "a.wav", "a.opus", "a.aac", "a.xyz")) {
            assertFalse(n, TagEditor.canWrite(n))
            assertNotNull(n, TagEditor.unsupportedReason(n))
        }
        for (n in listOf("a.mp3", "A.FLAC", "a.m4a", "a.ogg")) {
            assertTrue(n, TagEditor.canWrite(n))
            assertNull(n, TagEditor.unsupportedReason(n))
        }
    }

    @Test fun tamanhoDaImagem() {
        assertEquals(64 to 48, TagEditor.imageSize(resource("capa.jpg")))
        assertEquals(40 to 40, TagEditor.imageSize(resource("capa.png")))
        assertEquals("image/jpeg", TagEditor.imageMime(resource("capa.jpg")))
        assertEquals("image/png", TagEditor.imageMime(resource("capa.png")))
        assertNull(TagEditor.imageMime(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)))
    }

    // ── Onde está o áudio em cada formato ──

    /** FLAC: tudo depois do último bloco de metadados ("fLaC" + blocos). */
    private fun flacFrames(b: ByteArray): String {
        var i = if (b[0] == 'I'.code.toByte()) 10 + syncsafe(b, 6) else 0
        assertEquals("fLaC", String(b, i, 4, Charsets.US_ASCII))
        i += 4
        while (true) {
            val last = b[i].toInt() and 0x80 != 0
            val len = u24(b, i + 1)
            i += 4 + len
            if (last) break
        }
        return b.copyOfRange(i, b.size).contentHashString()
    }

    /** MP3: sem a ID3v2 do começo e sem a ID3v1 ("TAG", 128 bytes) do fim. */
    private fun mp3Frames(b: ByteArray): String {
        var start = 0
        while (start + 10 <= b.size && b[start] == 'I'.code.toByte() && b[start + 1] == 'D'.code.toByte() && b[start + 2] == '3'.code.toByte()) {
            val footer = if (b[start + 5].toInt() and 0x10 != 0) 10 else 0
            start += 10 + syncsafe(b, start + 6) + footer
        }
        // Preenchimento de zeros que algumas ferramentas deixam depois da etiqueta.
        while (start < b.size && b[start] == 0.toByte()) start++
        var end = b.size
        if (end - 128 >= start && String(b, end - 128, 3, Charsets.ISO_8859_1) == "TAG") end -= 128
        return b.copyOfRange(start, end).contentHashString()
    }

    /** MP4/M4A: o conteúdo da caixa mdat de primeiro nível. */
    private fun mp4Mdat(b: ByteArray): String {
        var i = 0
        while (i + 8 <= b.size) {
            var size = u32(b, i).toLong()
            val type = String(b, i + 4, 4, Charsets.US_ASCII)
            var header = 8
            if (size == 1L) { size = u64(b, i + 8); header = 16 }
            if (size == 0L) size = (b.size - i).toLong()
            if (type == "mdat") return b.copyOfRange(i + header, (i + size).toInt()).contentHashString()
            i += size.toInt()
        }
        error("sem mdat")
    }

    /** OGG: os pacotes depois dos três cabeçalhos do Vorbis (as páginas podem ser renumeradas). */
    private fun oggAudioPackets(b: ByteArray): String {
        val packets = ArrayList<ByteArray>()
        val cur = ByteArrayOutputStream()
        var i = 0
        while (i + 27 <= b.size) {
            assertEquals("OggS", String(b, i, 4, Charsets.US_ASCII))
            val segs = b[i + 26].toInt() and 0xFF
            var data = i + 27 + segs
            for (s in 0 until segs) {
                val len = b[i + 27 + s].toInt() and 0xFF
                cur.write(b, data, len)
                data += len
                if (len < 255) { packets += cur.toByteArray(); cur.reset() }
            }
            i = data
        }
        assertTrue("poucos pacotes", packets.size > 3)
        return packets.drop(3).joinToString("|") { it.contentHashString() }
    }

    private fun ByteArray.contentHashString(): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) } + ":$size"

    private fun syncsafe(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0x7F) shl 21) or ((b[i + 1].toInt() and 0x7F) shl 14) or ((b[i + 2].toInt() and 0x7F) shl 7) or (b[i + 3].toInt() and 0x7F)

    private fun u24(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 16) or ((b[i + 1].toInt() and 0xFF) shl 8) or (b[i + 2].toInt() and 0xFF)

    private fun u32(b: ByteArray, i: Int) = (u24(b, i) shl 8) or (b[i + 3].toInt() and 0xFF)

    private fun u64(b: ByteArray, i: Int) = (u32(b, i).toLong() and 0xFFFFFFFFL shl 32) or (u32(b, i + 4).toLong() and 0xFFFFFFFFL)
}
