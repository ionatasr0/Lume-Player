package com.interbus.ondaplayer

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Objetivo 3: etiquetas dentro do arquivo (FLAC e MP3) sem tocar no áudio. Também conferido com o ffprobe. */
class AudioTagsTest {
    private val fixtures = File(System.getProperty("onda.projectDir") ?: "..", "tests/fixtures/flac")

    private class Raf(val f: RandomAccessFile) : ByteSource {
        override val size: Long get() = f.length()
        override fun read(position: Long, length: Int): ByteArray { val b = ByteArray(length); f.seek(position); f.readFully(b); return b }
    }

    private fun copy(name: String): File = File.createTempFile("onda", "-$name").also { fixtures.resolve(name).copyTo(it, overwrite = true); it.deleteOnExit() }

    private fun apply(file: File, values: TagValues): TagEdit {
        val edit = RandomAccessFile(file, "r").use { AudioTags.plan(Raf(it), values) }
        when (edit) {
            is TagEdit.InPlace -> RandomAccessFile(file, "rw").use { f -> TagEditApplier.inPlace(edit, f.length()) { p, b -> f.seek(p); f.write(b) } }
            is TagEdit.Rewrite -> {
                val tmp = File(file.path + ".new")
                RandomAccessFile(file, "r").use { f -> tmp.outputStream().use { TagEditApplier.rewrite(edit, Raf(f), it) } }
                tmp.copyTo(file, overwrite = true); tmp.delete()
            }
        }
        return edit
    }

    private fun read(file: File): TagValues = RandomAccessFile(file, "r").use { AudioTags.read(Raf(it))!! }

    /** Bytes do áudio (depois dos metadados). */
    private fun audio(file: File): ByteArray = RandomAccessFile(file, "r").use { f ->
        val src = Raf(f)
        val start = when (AudioTags.detect(src)) {
            TagFormat.FLAC -> AudioTags.Flac.blocks(src).second
            else -> (AudioTags.Id3.tag(src)?.totalSize ?: 0).toLong()
        }
        val end = if (AudioTags.Id3.v1(src) != null) f.length() - 128 else f.length()
        src.read(start, (end - start).toInt())
    }

    @Test fun flacEditsKeepAudioAndOtherTags() {
        for (name in listOf("flac-16-44100.flac", "flac-24-48000.flac", "flac-24-96000.flac")) {
            val file = copy(name)
            val before = audio(file)
            val values = TagValues("Água de março", "Elis & Tom", "Elis & Tom", "Vários", "3/12", "1974", "MPB")
            apply(file, values)
            assertEquals(values, read(file))
            assertArrayEquals("áudio de $name intacto", before, audio(file))
            assertEquals(TagFormat.FLAC, RandomAccessFile(file, "r").use { AudioTags.detect(Raf(it)) })
            // Título enorme: não cabe no padding, o arquivo é refeito e o áudio continua igual.
            val long = values.copy(title = "x".repeat(200), genre = "é".repeat(80))
            apply(file, long)
            assertEquals(long.clean(), read(file))
            assertArrayEquals(before, audio(file))
            apply(file, TagValues(title = "Só o título"))
            assertEquals(TagValues(title = "Só o título"), read(file))
            assertArrayEquals(before, audio(file))
        }
    }

    @Test fun mp3EditsKeepAudio() {
        val file = copy("mp3-44100.mp3")
        val before = audio(file)
        val values = TagValues("Ñandú", "Artista", "Álbum", "", "7", "2020", "Rock")
        apply(file, values)
        assertEquals(values, read(file))
        assertArrayEquals(before, audio(file))
        val second = apply(file, values.copy(title = "Curto"))
        assertTrue("segunda edição cabe no espaço reservado", second is TagEdit.InPlace)
        assertEquals("Curto", read(file).title)
        assertArrayEquals(before, audio(file))
    }

    @Test fun cleanRemovesControlCharactersAndLimits() {
        assertEquals(TagValues("a b", track = "1"), TagValues("  a\n\tb ", track = " 1 ").clean())
        assertEquals(200, TagValues("y".repeat(500)).clean().title.length)
    }

    @Test fun otherFormatsAreRefusedWithAMessage() {
        val file = copy("aac-44100.m4a")
        RandomAccessFile(file, "r").use {
            assertEquals(TagFormat.OTHER, AudioTags.detect(Raf(it)))
            try { AudioTags.plan(Raf(it), TagValues("x")); fail() } catch (e: TagException) { assertTrue(e.message!!.contains("formato")) }
        }
    }
}
