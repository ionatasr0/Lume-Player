package com.interbus.ondaplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Os estilos prontos do equalizador: 10 bandas cada, dentro do limite, e os nomes que a pessoa espera. */
class EqPresetsTest {
    @Test fun todosTemDezBandasDentroDoLimite() {
        for ((name, gains) in EqPresets.all) {
            assertEquals("bandas de $name", 10, gains.size)
            assertTrue("limite de $name", gains.all { it in -EqPresets.MAX_DB..EqPresets.MAX_DB })
        }
    }

    @Test fun temOsEstilosClassicosEAJm1() {
        for (n in listOf("V", "U", "M", "W", "Mais graves", "Mais médios", "Mais agudos", "JM-1")) {
            assertTrue("falta $n", n in EqPresets.all)
        }
    }

    @Test fun formasBasicas() {
        val v = EqPresets.all.getValue("V")
        assertTrue(v.first() > 0f && v.last() > 0f && v[4] < 0f)
        val w = EqPresets.all.getValue("W")
        assertTrue(w.first() > 0f && w.last() > 0f && w[3] < 0f && w[5] > 0f && w[7] < 0f)
        val m = EqPresets.all.getValue("M")
        assertTrue(m[3] > 0f && m[7] > 0f && m[5] < m[3])
        val medios = EqPresets.all.getValue("Mais médios")
        assertTrue(medios[5] > medios.first() && medios[5] > medios.last())
    }

    @Test fun jm1VemDaDiferencaEntreAHarmanEAJm1() {
        val jm = EqPresets.all.getValue("JM-1")
        // Menos grave profundo e mais agudo, como a curva do neutro do app.
        assertTrue(jm.first() < -4f)
        assertTrue(jm.last() > 3f)
    }
}
