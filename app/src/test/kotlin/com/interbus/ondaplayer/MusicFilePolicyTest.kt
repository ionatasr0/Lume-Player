package com.interbus.ondaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Objetivo 3: regras puras do gerenciador de arquivos e textos honestos da tela. */
class MusicFilePolicyTest {
    @Test fun splitsAndKeepsTheExtension() {
        assertEquals("Minha música" to "flac", MusicFilePolicy.split("Minha música.flac"))
        assertEquals("a.b" to "mp3", MusicFilePolicy.split("a.b.mp3"))
        assertEquals("semextensao" to "", MusicFilePolicy.split("semextensao"))
        assertEquals(".oculto" to "", MusicFilePolicy.split(".oculto"))
        assertEquals("ponto." to "", MusicFilePolicy.split("ponto."))
        assertEquals("Nova.flac", MusicFilePolicy.fileName("Nova", "flac"))
        assertEquals("Nova", MusicFilePolicy.fileName("Nova", ""))
    }

    @Test fun cleansUnsafeNames() {
        assertEquals("AC DC - Back in Black", MusicFilePolicy.cleanBase("AC/DC - Back in Black"))
        assertEquals("a b", MusicFilePolicy.cleanBase("  a\n\tb.. "))
        assertNull(MusicFilePolicy.cleanBase("   "))
        assertNull(MusicFilePolicy.cleanBase(".."))
        assertNull(MusicFilePolicy.cleanBase(".config"))
        assertNull(MusicFilePolicy.cleanBase("é".repeat(100)))
        assertEquals("Água de Março", MusicFilePolicy.cleanBase("Água de Março"))
    }

    @Test fun hashFollowsTheOldScheme() {
        val quick = QuickImport.quickHash("content://x", 1, 2)
        assertEquals(QuickImport.quickHash("content://x", 5, 6), MusicFilePolicy.nextHash(quick, "content://x", 5, 6) { "sha256:full" })
        assertEquals("sha256:full", MusicFilePolicy.nextHash("sha256:old", "content://x", 5, 6) { "sha256:full" })
        assertEquals("sha256:full", MusicFilePolicy.nextHash(null, "content://x", 5, 6) { "sha256:full" })
    }

    @Test fun screenTextsAreHonest() {
        assertTrue(MusicFileUiState(trash = true).deleteWarning().contains("lixeira"))
        assertTrue(MusicFileUiState(trash = false).deleteWarning().contains("para sempre"))
        assertTrue(MusicFileUiState(owned = true, trash = true).deleteWarning().contains("cópia guardada pelo Onda"))
        assertTrue(MusicFileUiState(inFile = true).tagsNote().contains("O áudio não é alterado"))
        assertTrue(MusicFileUiState(inFile = false).tagsNote().contains("biblioteca do Onda"))
        assertEquals("FLAC · 12,3 MB · Music/Álbum", MusicFileUiState.details(TagFormat.FLAC, "flac", (12.3 * 1048576).toLong(), "Music/Álbum/faixa.flac"))
        assertEquals("M4A", MusicFileUiState.details(TagFormat.OTHER, "m4a", -1, ""))
    }
}
