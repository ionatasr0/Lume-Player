package com.interbus.ondaplayer

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Operação Labs 29/10 — Etapa 1 no serviço: aleatório da notificação/Compose sem perder histórico nem ordem. */
class ShuffleHistoryPolicyTest {
    private val ids = (0 until 10).map { "t$it" }

    @Test fun ligarMantemOQueTocouAntesDaAtualESemPerderFaixas() {
        val mixed = PlayerModesPolicy.shuffleKeepingHistory(ids, "t3", listOf("t0", "t1", "t2", "t3"), Random(5))
        assertEquals(listOf("t0", "t1", "t2", "t3"), mixed.subList(0, 4))
        assertEquals(ids.toSet(), mixed.toSet())
        assertEquals(10, mixed.size)
        assertEquals(ids, PlayerModesPolicy.restore(mixed, ids))
    }

    @Test fun historicoUsaAOrdemEmQueTocouEIgnoraForaDaFila() {
        val mixed = PlayerModesPolicy.shuffleKeepingHistory(ids, "t5", listOf("t9", "x", "t2", "t9", "t5"), Random(1))
        assertEquals(listOf("t2", "t9", "t5"), mixed.subList(0, 3))
        assertEquals(10, PlayerModesPolicy.shuffleKeepingHistory(ids, "zz", emptyList(), Random(1)).size)
        assertEquals(listOf("a"), PlayerModesPolicy.shuffleKeepingHistory(listOf("a", "a"), "a", listOf("a"), Random(1)))
    }

    @Test fun anteriorNoComecoDoAleatorioRecomecaEmVezDeSaltarParaOFim() {
        val queue = listOf("a", "b", "c", "d")
        assertEquals(-1, PlayerModesPolicy.shufflePreviousIndex(queue, "a", false, null))
        assertEquals(-1, PlayerModesPolicy.shufflePreviousIndex(queue, "a", true, "c"))
        assertEquals(3, PlayerModesPolicy.shufflePreviousIndex(queue, "a", true, "d"))
        assertEquals(1, PlayerModesPolicy.shufflePreviousIndex(queue, "c", false, "b"))
        assertEquals(-1, PlayerModesPolicy.shufflePreviousIndex(listOf("solo"), "solo", true, "solo"))
        assertEquals(-1, PlayerModesPolicy.shufflePreviousIndex(emptyList(), "a", false, null))
    }

    @Test fun pularAdianteTrazAEscolhidaParaDepoisDaAtual() {
        val queue = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("a", "d", "b", "c", "e"), PlayerModesPolicy.follow(queue, "a", "d"))
        assertEquals(queue, PlayerModesPolicy.follow(queue, "a", "b"))
        assertEquals(queue, PlayerModesPolicy.follow(queue, "d", "a"))
        assertEquals(queue, PlayerModesPolicy.follow(queue, "x", "c"))
        assertTrue(PlayerModesPolicy.follow(queue, "a", "e").size == 5)
    }
}
