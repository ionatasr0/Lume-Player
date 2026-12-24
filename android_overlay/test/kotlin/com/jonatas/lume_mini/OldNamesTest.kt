package com.jonatas.lume_mini

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OldNamesTest {
    @get:Rule val temp = TemporaryFolder()
    private fun file(name: String) = File(temp.root, name)

    @Test fun `os dados passam inteiros para o nome novo, uma vez so`() {
        val names = listOf("user", "settings", "lyrics", "resume", "folder_sort")
        names.forEach { file("onda_$it.xml").writeText("dados de $it") }
        file("lume_fotos.xml").writeText("fotos")
        assertTrue(OldNames.move(temp.root))
        names.forEach {
            assertEquals("dados de $it", file("lume_$it.xml").readText())
            assertFalse(file("onda_$it.xml").exists())
        }
        assertEquals("fotos", file("lume_fotos.xml").readText())
        assertFalse(OldNames.move(temp.root))
    }

    @Test fun `nunca passa por cima do que ja e novo`() {
        file("onda_user.xml").writeText("velho")
        file("lume_user.xml").writeText("novo")
        assertFalse(OldNames.move(temp.root))
        assertEquals("novo", file("lume_user.xml").readText())
    }

    @Test fun `gravacao interrompida vale a copia`() {
        file("onda_user.xml").writeText("pela metade")
        file("onda_user.xml.bak").writeText("inteiro")
        assertTrue(OldNames.move(temp.root))
        assertEquals("inteiro", file("lume_user.xml").readText())
        assertFalse(file("onda_user.xml").exists())
    }

    @Test fun `instalacao nova nao tem o que mudar`() = assertFalse(OldNames.move(File(temp.root, "nao-existe")))
}
