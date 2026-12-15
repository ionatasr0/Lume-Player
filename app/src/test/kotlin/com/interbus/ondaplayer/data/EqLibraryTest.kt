package com.interbus.ondaplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class EqLibraryTest {
    private val g10 = List(10) { it - 5f }
    private val g32 = List(32) { (it % 9 - 4) * 1.5f }

    @Test fun salvaLeEAtualizaPeloNome() {
        var lib = EqLibrary().saved(false, "Rock do Jooj", g10).saved(true, "Fone novo", g32)
        assertEquals(listOf("Rock do Jooj"), lib.simple.map { it.name })
        assertEquals(listOf("Fone novo"), lib.pro.map { it.name })
        // Mesmo nome (sem ligar para maiúsculas): atualiza no lugar, não duplica.
        lib = lib.saved(false, "rock do jooj", EqPresets.flat)
        assertEquals(1, lib.simple.size)
        assertEquals(EqPresets.flat, lib.find(false, "ROCK DO JOOJ")?.gains)
    }

    @Test fun gravaEVoltaIgual() {
        val lib = EqLibrary().saved(false, "Ação, ônibus", g10).saved(false, "Noite", g10.reversed())
        val back = EqLibrary.decode(EqLibrary.encode(lib.simple), 10)
        assertEquals(lib.simple, back)
        val pro = EqLibrary.decode(EqLibrary.encode(EqLibrary().saved(true, "Pro", g32).pro), 32)
        assertEquals(g32, pro.single().gains)
    }

    @Test fun ignoraLinhasEstragadas() {
        val text = "Boa\t" + g10.joinToString(",") + "\nsem ganhos\n\t1,2\nPoucas\t1,2,3\nBoa\t" + EqPresets.flat.joinToString(",")
        val list = EqLibrary.decode(text, 10)
        assertEquals(listOf("Boa"), list.map { it.name })
        assertEquals(g10, list.single().gains)
        assertEquals(emptyList<SavedEq>(), EqLibrary.decode(null, 10))
    }

    @Test fun renomeiaEApaga() {
        var lib = EqLibrary().saved(false, "A", g10).saved(false, "B", g10)
        lib = lib.renamed(false, "a", "Academia")
        assertEquals(listOf("Academia", "B"), lib.simple.map { it.name })
        lib = lib.removed(false, "b")
        assertEquals(listOf("Academia"), lib.simple.map { it.name })
    }

    @Test fun nomesProibidos() {
        val lib = EqLibrary().saved(false, "Minha", g10)
        assertNotNull(EqLibrary.nameProblem(lib, false, "   "))
        assertNotNull(EqLibrary.nameProblem(lib, false, "x".repeat(31)))
        assertNotNull(EqLibrary.nameProblem(lib, false, "mais graves"))
        assertNotNull(EqLibrary.nameProblem(lib, false, EqPresets.CUSTOM))
        assertNull("estilo do EQ simples vale no Pro", EqLibrary.nameProblem(lib, true, "Mais graves"))
        assertNull("mesmo nome atualiza", EqLibrary.nameProblem(lib, false, "minha"))
        val two = lib.saved(false, "Outra", g10)
        assertNotNull("renomear para nome de outra", EqLibrary.nameProblem(two, false, "Minha", renaming = "Outra"))
        assertNull("renomear para o próprio nome", EqLibrary.nameProblem(two, false, "MINHA", renaming = "Minha"))
    }

    @Test fun limiteDeSalvas() {
        var lib = EqLibrary()
        repeat(EqLibrary.MAX_ITEMS) { lib = lib.saved(false, "EQ $it", g10) }
        assertNotNull(EqLibrary.nameProblem(lib, false, "Mais uma"))
        assertNull(EqLibrary.nameProblem(lib, false, "EQ 3"))
    }

    @Test fun sugereNomeLivre() {
        val lib = EqLibrary().saved(false, "Minha EQ 1", g10).saved(false, "Minha EQ 2", g10)
        assertEquals("Minha EQ 3", EqLibrary.suggestName(lib, false))
        assertEquals("Minha EQ Pro 1", EqLibrary.suggestName(lib, true))
    }
}
