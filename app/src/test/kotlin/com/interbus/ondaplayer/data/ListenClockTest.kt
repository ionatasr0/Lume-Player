package com.interbus.ondaplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenClockTest {
    private val c = ListenClock()

    @Test fun pausaNaoConta() {
        assertNull(c.update(0, 1, "a", 200_000, true))
        val t = c.update(10_000, 1, "a", 200_000, false)!!
        assertEquals(10_000L, t.heard.ms)
        assertEquals(0, t.heard.plays)
        assertNull(c.update(70_000, 1, "a", 200_000, true))
        assertEquals(5_000L, c.update(75_000, 1, "a", 200_000, true)!!.heard.ms)
    }

    @Test fun trinta_segundos_valem_uma_vez_so() {
        c.update(0, 1, "a", 200_000, true)
        assertEquals(1, c.update(30_000, 1, "a", 200_000, true)!!.heard.plays)
        assertEquals(0, c.update(60_000, 1, "a", 200_000, true)!!.heard.plays)
    }

    @Test fun pularRapidoNaoConta() {
        c.update(0, 1, "a", 200_000, true)
        val t = c.update(4_000, 2, "b", 200_000, true)!!
        assertEquals(1L, t.id)
        assertEquals(0, t.heard.plays)
        assertEquals(2L, c.update(9_000, 2, "b", 200_000, true)!!.id)
    }

    @Test fun repetirContaCadaVolta() {
        c.update(0, 1, "a", 60_000, true)
        var plays = 0
        for (s in 1..4) plays += c.update(s * 30_000L, 1, "a", 60_000, true)!!.heard.plays
        assertEquals(2, plays)
    }
}
