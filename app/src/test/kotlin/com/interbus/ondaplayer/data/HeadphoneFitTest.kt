package com.interbus.ondaplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O neutro do app é a JM-1; "soar como" outro fone não depende do neutro. */
class HeadphoneFitTest {
    private val n = HeadphoneFit.POINTS
    private fun idx(hz: Double) = HeadphoneFit.pointHz.indices.minBy { kotlin.math.abs(HeadphoneFit.pointHz[it] - hz) }

    @Test fun foneJaNaHarmanRecebeSoADiferencaAteJm1() {
        val c = HeadphoneFit.curve(FloatArray(n), null, 1f)
        for (i in 0 until n) assertEquals("ponto $i", HeadphoneFit.JM1_FROM_HARMAN[i], c[i], 0.15f)
        // JM-1 tem menos grave e mais agudo que a Harman.
        assertTrue(c[idx(30.0)] < -4f)
        assertTrue(c[idx(15000.0)] > 3f)
    }

    @Test fun diferencaJaVemCentradaNosMedios() {
        var sum = 0f; var k = 0
        for (i in 0 until n) if (HeadphoneFit.pointHz[i] in 300.0..3000.0) { sum += HeadphoneFit.JM1_FROM_HARMAN[i]; k++ }
        assertEquals(0f, sum / k, 0.1f)
        assertTrue(HeadphoneFit.JM1_FROM_HARMAN.all { it in -6f..6f })
    }

    @Test fun soarComoNaoDependeDoNeutro() {
        val mine = FloatArray(n) { (it % 7 - 3).toFloat() }
        val other = FloatArray(n) { (it % 5 - 2).toFloat() * 0.5f }
        val c = HeadphoneFit.curve(mine, other, 1f)
        val raw = FloatArray(n) { mine[it] - other[it] }
        var sum = 0f; var k = 0
        for (i in 0 until n) if (HeadphoneFit.pointHz[i] in 300.0..3000.0) { sum += raw[i]; k++ }
        for (i in 0 until n) assertEquals(raw[i] - sum / k, c[i], 1e-4f)
    }

    @Test fun intensidadeZeroDesliga() {
        val c = HeadphoneFit.curve(FloatArray(n) { 3f }, null, 0f)
        assertTrue(c.all { it == 0f })
    }
}
