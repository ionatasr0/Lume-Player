package com.interbus.ondaplayer.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.StringReader

class LyricRowsTest {
    private fun ttml(body: String): Lyrics {
        val p = KXmlParser().apply { setInput(StringReader("<tt><body><div>$body</div></body></tt>")) }
        return TtmlParser.read(p, "teste")!!
    }

    @Test fun vozDeFundoSaiSeparadaEATraducaoFicaDeFora() {
        val line = ttml(
            """<p begin="1.0" end="3.0"><span begin="1.0" end="1.5">um</span> <span begin="1.5" end="2.0">dois</span> """ +
                """<span ttm:role="x-bg"><span begin="2.0" end="2.5">(la</span> <span begin="2.5" end="3.5">la)</span></span>""" +
                """<span ttm:role="x-translation">one two</span></p>""",
        ).synced.single()
        assertEquals("um dois", line.text)
        assertEquals("(la la)", line.backgroundText)
        assertEquals(3_500L, line.endMs)
    }

    @Test fun introducaoEPausaViramBolinha() {
        val rows = LyricRows.build(
            listOf(LyricLine(5_000, "a", endMs = 7_000), LyricLine(12_000, "b", endMs = 13_000), LyricLine(14_000, "c")),
        )
        assertEquals(LyricRow.Pause(0, 5_000), rows[0])
        assertEquals(LyricRow.Pause(7_000, 12_000), rows[2])
        assertEquals(5, rows.size)
    }

    @Test fun linhaVaziaDoLrcMarcaOFimDaVoz() {
        val rows = LyricRows.build(LrcParser.parse("[00:00.00]a\n[00:02.00]\n[00:09.00]b\n[00:20.00]c", "teste").synced)
        assertEquals(LyricRow.Pause(2_000, 9_000), rows[1])
        // Sem marca de fim em "b": não dá para saber, então não há pausa antes de "c".
        assertEquals(4, rows.size)
    }
}
