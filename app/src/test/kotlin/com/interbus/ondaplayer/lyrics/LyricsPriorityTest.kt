package com.interbus.ondaplayer.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Caso de teste: "Na Sombra de uma Árvore" (Hyldon). Só um verso curto, de exemplo. */
class LyricsPriorityTest {
    private val rank: (Lyrics) -> Int = { if (it.isSynced) 1 else 0 }

    private val onlineSynced = LrcParser.parse("[00:12.40]Na sombra de uma árvore", "LRCLIB (online)")
    private val onlinePlain = LrcParser.parse("Na sombra de uma árvore", "LRCLIB (online)")
    private val embeddedPlain = LrcParser.parse("Na sombra de uma árvore", "Letra no arquivo")
    private val lrcSynced = LrcParser.parse("[00:12.00]Na sombra de uma árvore", "Arquivo .lrc da pasta")

    @Test fun comInternetALetraOnlineGanhaDaEmbutida() {
        val l = LyricsPriority.choose(onlineSynced, { embeddedPlain }, rank)!!
        assertEquals(LyricsOrigin.Online, l.origin)
        assertEquals("Letra automática", l.origin.label)
        assertTrue(l.isSynced)
    }

    @Test fun comInternetALetraOnlineGanhaAtéDoLrcSincronizado() {
        val l = LyricsPriority.choose(onlineSynced, { lrcSynced }, rank)!!
        assertEquals(LyricsOrigin.Online, l.origin)
        assertEquals(12_400L, l.synced.first().timeMs)
    }

    @Test fun onlineSincronizadaNemLêOArquivo() {
        var read = false
        LyricsPriority.choose(onlineSynced, { read = true; embeddedPlain }, rank)
        assertFalse(read)
    }

    @Test fun modoAviaoSemCopiaSalvaUsaOArquivo() {
        val l = LyricsPriority.choose(null, { embeddedPlain }, rank)!!
        assertEquals(LyricsOrigin.File, l.origin)
        assertEquals("Arquivo", l.origin.label)
    }

    @Test fun modoAviaoComCopiaSalvaUsaAOnlineAntesDoArquivo() {
        // No modo avião, "online" aqui é a cópia guardada no aparelho.
        val l = LyricsPriority.choose(onlineSynced, { lrcSynced }, rank)!!
        assertEquals(LyricsOrigin.Online, l.origin)
    }

    @Test fun onlineSoEmTextoNaoTrocaLetraSincronizadaDoArquivo() {
        val l = LyricsPriority.choose(onlinePlain, { lrcSynced }, rank)!!
        assertEquals(LyricsOrigin.File, l.origin)
        assertTrue(l.isSynced)
    }

    @Test fun onlineSoEmTextoGanhaDeTextoDoArquivo() {
        assertEquals(LyricsOrigin.Online, LyricsPriority.choose(onlinePlain, { embeddedPlain }, rank)!!.origin)
        assertEquals(LyricsOrigin.Online, LyricsPriority.choose(onlinePlain, { null }, rank)!!.origin)
    }

    @Test fun semNadaNaoHaLetra() {
        assertNull(LyricsPriority.choose(null, { null }, rank))
        assertNull(LyricsPriority.choose(LrcParser.parse("", "x"), { null }, rank))
    }

    @Test fun demoraPassaDoPrazoEAOnlineChegaDepois() {
        val pool = Executors.newCachedThreadPool()
        val arrived = AtomicReference<Lyrics?>()
        val done = CountDownLatch(1)
        var timedOut = false
        val start = System.nanoTime()
        val now = Deadline.run(
            pool, 200,
            block = { Thread.sleep(600); onlineSynced },
            onTimeout = { timedOut = true },
            late = { arrived.set(it); done.countDown() },
        )
        val waitedMs = (System.nanoTime() - start) / 1_000_000
        assertNull(now) // a tela fica com o arquivo…
        assertTrue(timedOut)
        assertTrue("esperou $waitedMs ms", waitedMs < 500)
        assertTrue(done.await(2, TimeUnit.SECONDS)) // …e a online entra quando chega
        assertEquals(onlineSynced, arrived.get())
        pool.shutdown()
    }

    @Test fun respostaRapidaVemNaHora() {
        val pool = Executors.newCachedThreadPool()
        assertEquals(onlineSynced, Deadline.run(pool, 2_000, block = { onlineSynced }))
        pool.shutdown()
    }

    @Test fun erroNaBuscaViraNull() {
        val pool = Executors.newCachedThreadPool()
        assertNull(Deadline.run<Lyrics>(pool, 2_000, block = { error("sem rede") }))
        pool.shutdown()
    }

    @Test fun lrcEscolhidoPassaEBinarioNao() {
        assertTrue(LyricsPriority.looksLikeText("[ti:Na Sombra de uma Árvore]\n[ar:Hyldon]\n[00:22.86]Na sombra de uma árvore\n"))
        assertTrue(LyricsPriority.looksLikeText("Na sombra de uma árvore\r\n\tsó texto"))
        val png = String(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D), Charsets.ISO_8859_1)
        assertFalse(LyricsPriority.looksLikeText(png))
        assertFalse(LyricsPriority.looksLikeText("\uFFFD\uFFFD\uFFFDabc"))
    }

    @Test fun arquivoEscolhidoTemOrigemPropria() {
        assertEquals("Arquivo escolhido", LyricsOrigin.Chosen.label)
    }

    @Test fun sincroniaDeslocaLinhasPalavrasEVozDeFundo() {
        val word = LrcParser.parse("[00:12.40]<00:12.40>Na <00:12.90>sombra", "x")
        val cedo = word.shifted(-LYRICS_SHIFT_STEP_MS)
        assertEquals(11_900L, cedo.synced.first().timeMs)
        assertEquals(listOf(11_900L, 12_400L), cedo.synced.first().words.map { it.timeMs })
        val tarde = word.shifted(1_000)
        assertEquals(13_400L, tarde.synced.first().timeMs)
        // Ida e volta dá no mesmo.
        assertEquals(word.synced, word.shifted(-500).shifted(500).synced)
        // Tempo "não informado" (-1) continua -1; nunca fica negativo.
        assertEquals(-1L, cedo.synced.first().endMs)
        assertEquals(0L, LrcParser.parse("[00:00.20]oi", "x").shifted(-500).synced.first().timeMs)
        // Texto parado não muda.
        assertEquals(embeddedPlain, embeddedPlain.shifted(500))
    }

    @Test fun rotuloDaSincronia() {
        assertEquals("0 s", shiftLabel(0))
        assertEquals("+0,5 s", shiftLabel(500))
        assertEquals("−1,5 s", shiftLabel(-1_500))
    }

    @Test fun opcoesDoMenu() {
        assertEquals(listOf("Letra automática", "Da faixa", "Arquivo escolhido"), LyricsChoice.entries.map { it.label })
    }
}
