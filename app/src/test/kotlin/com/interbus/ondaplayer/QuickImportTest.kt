package com.interbus.ondaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 1.0.3: regras da adição rápida (estrela na pasta). Robolectric só porque AudioArt usa LruCache do Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuickImportTest {
    @Test fun quickHashIsStableAndChangesWithTheFile() {
        val uri = "content://media/external_primary/audio/media/100"
        val a = QuickImport.quickHash(uri, 5_000_000, 1_700_000_000_000)
        assertEquals(a, QuickImport.quickHash(uri, 5_000_000, 1_700_000_000_000))
        assertTrue(a.matches(Regex("quick:[a-f0-9]{64}")))
        assertNotEquals(a, QuickImport.quickHash(uri, 5_000_001, 1_700_000_000_000))
        assertNotEquals(a, QuickImport.quickHash(uri, 5_000_000, 1_700_000_000_001))
        assertNotEquals(a, QuickImport.quickHash("$uri/1", 5_000_000, 1_700_000_000_000))
        assertTrue(QuickImport.isQuickHash(a))
        assertFalse(QuickImport.isQuickHash("sha256:" + "0".repeat(64)))
        assertFalse(QuickImport.isQuickHash(null))
    }

    @Test fun formatComesFromExtensionThenMime() {
        assertEquals("FLAC", QuickImport.format("01 Faixa.FLAC", "audio/mpeg"))
        assertEquals("MP3", QuickImport.format("a.mp3", null))
        assertEquals("M4A", QuickImport.format("sem extensao", "audio/mp4"))
        assertEquals("OPUS", QuickImport.format("voz.opus", ""))
        assertEquals("XYZ", QuickImport.format("raro.xyz", "application/octet-stream"))
        assertEquals("Áudio", QuickImport.format("", null))
    }

    @Test fun titleAndArtistFallbacks() {
        assertEquals("Vendavais", QuickImport.title("  Vendavais ", "x.mp3"))
        assertEquals("07 Vendavais", QuickImport.title("<unknown>", "07 Vendavais.mp3"))
        assertEquals("07 Vendavais", QuickImport.title(null, "07 Vendavais.mp3"))
        assertEquals(".hidden", QuickImport.title("", ".hidden"))
        assertEquals("Sem título", QuickImport.title("", ""))
        assertEquals("Artista desconhecido", QuickImport.artist("<unknown>"))
        assertEquals("Artista desconhecido", QuickImport.artist(" "))
        assertEquals("Shirley Carvalhaes", QuickImport.artist("Shirley Carvalhaes"))
    }

    @Test fun flacFilterUsesApparentFormat() {
        assertTrue(QuickImport.acceptsFlacFilter(false, "a.mp3", "audio/mpeg"))
        assertTrue(QuickImport.acceptsFlacFilter(true, "a.flac", null))
        assertFalse(QuickImport.acceptsFlacFilter(true, "a.mp3", "audio/mpeg"))
    }

    @Test fun thumbnailSampleSizeKeepsTheRequestedSide() {
        assertEquals(1, AudioArt.sampleSize(300, 300, 192))
        assertEquals(2, AudioArt.sampleSize(500, 400, 192))
        assertEquals(8, AudioArt.sampleSize(3000, 3000, 192))
        assertEquals(1, AudioArt.sampleSize(100, 100, 512))
        assertTrue(AudioArt.validVolume("external_primary"))
        assertTrue(AudioArt.validVolume("082c-dea0"))
        assertFalse(AudioArt.validVolume("../etc"))
        assertTrue(AudioArt.validMediaId("123"))
        assertFalse(AudioArt.validMediaId("12a"))
    }
}
