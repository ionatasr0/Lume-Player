package com.interbus.ondaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** .lrc com o "mesmo nome" da faixa: regra pura de escolha, e arquivo escolhido à mão aceito pelo conteúdo. */
class LyricsSidecarMatchTest {
    @Test fun nomeDoAudioContinuaSendoAPrimeiraRegra() {
        assertEquals("Song.LRC", LyricsSidecarMatch.pick(listOf("other.lrc", "Song.LRC", "song.txt"), "song.flac"))
        assertEquals("a.b.lrc", LyricsSidecarMatch.pick(listOf("a.b.lrc", "a.lrc"), "a.b.mp3"))
        assertNull(LyricsSidecarMatch.pick(listOf("song.txt"), "song.flac"))
        assertNull(LyricsSidecarMatch.pick(emptyList(), "song.flac"))
    }

    @Test fun nomeParecidoIgnoraAcentosEspacosEPontuacao() {
        assertEquals("01_Minha_Musica.lrc", LyricsSidecarMatch.pick(listOf("01_Minha_Musica.lrc", "02 Outra.lrc"), "01 - Minha Música.flac"))
        assertEquals("Canção  do Mar.lrc", LyricsSidecarMatch.pick(listOf("Canção  do Mar.lrc"), "cancao do mar.m4a"))
    }

    @Test fun tituloOuArtistaTituloQuandoONomeDoArquivoEOutro() {
        val pasta = listOf("Track 03.lrc", "Djavan - Oceano.lrc", "Flor de Lis.lrc")
        assertEquals("Djavan - Oceano.lrc", LyricsSidecarMatch.pick(pasta, "03.flac", "Oceano", "Djavan"))
        assertEquals("Flor de Lis.lrc", LyricsSidecarMatch.pick(pasta, "track04.flac", "Flor de Lis", "Djavan"))
        assertNull("sem título, não chuta", LyricsSidecarMatch.pick(pasta, "05.flac"))
    }

    @Test fun empateNuncaEscolhe() {
        assertNull(LyricsSidecarMatch.pick(listOf("song.lrc", "SONG.lrc"), "song.flac"))
        assertNull(LyricsSidecarMatch.pick(listOf("Oceano.lrc", "Djavan - Oceano.lrc"), "x.flac", "Oceano", "Djavan"))
        assertEquals("o nome exato vence o parecido", "song.lrc", LyricsSidecarMatch.pick(listOf("song.lrc", "Song!.lrc"), "song.flac"))
    }

    @Test fun arquivoEscolhidoValePeloConteudo() {
        assertTrue(LyricsFileCheck.looksLikeText("[00:01.00]Verso\r\n[00:02.00]Outro"))
        assertTrue(LyricsFileCheck.looksLikeText("Letra sem tempo\nsegunda linha"))
        assertFalse(LyricsFileCheck.looksLikeText("   "))
        assertFalse(LyricsFileCheck.looksLikeText("ID3\u0003\u0000\u0000\u0000\u0001fLaC"))
        val binary = String(ByteArray(400) { (it % 32).toByte() }, Charsets.ISO_8859_1)
        assertFalse(LyricsFileCheck.looksLikeText(binary))
    }
}
