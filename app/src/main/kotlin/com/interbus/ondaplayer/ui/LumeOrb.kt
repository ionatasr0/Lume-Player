package com.interbus.ondaplayer.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform

private val LumeOuter = Color(0xFF3D2A9A)
private val LumeMid = Color(0xFF6D4AE0)
private val LumeCore = Color(0xFFE6DDFF)
private val LumeInk = Color(0xFF2A1B6B)

/**
 * Marca do Lume: o orbe de luz com a nota musical. Os três anéis crescem de dentro pra fora (com um
 * leve quique), a nota aparece no miolo e, no [pulse], anéis de luz saem do centro. Com [t] = 1 está pronto.
 * (Era do Splash.kt; a abertura agora é a saída animada do splash do sistema, ver [playLaunchExit].)
 */
internal fun DrawScope.drawLumeOrb(center: Offset, radius: Float, t: Float = 1f, pulse: Boolean = false) {
    val u = radius / 42f
    if (pulse) {
        for (i in 0..2) {
            val p = ph(t, 0.50f + i * 0.07f, 0.80f + i * 0.07f)
            if (p > 0f && p < 1f) {
                drawCircle(LumeMid.copy(alpha = 0.55f * (1f - p)), radius = (44f + 40f * easeOut(p)) * u, center = center, style = Stroke(width = 1.6f * u))
            }
        }
    }
    listOf(42f to LumeOuter, 33f to LumeMid, 24f to LumeCore).forEachIndexed { i, (r, c) ->
        val s = easeOutBack(ph(t, 0.02f + i * 0.08f, 0.30f + i * 0.08f))
        if (s > 0f) drawCircle(c, r * u * s, center)
    }
    val n = easeOutBack(ph(t, 0.34f, 0.58f))
    if (n <= 0f) return
    withTransform({
        translate(center.x, center.y)
        scale(n, n, pivot = Offset.Zero)
        translate(-13f * u, -15f * u)
        scale(0.65f * u, 0.65f * u, pivot = Offset.Zero)
    }) {
        rotate(-22f, pivot = Offset(13f, 37f)) { drawOval(LumeInk, Offset(4f, 30f), Size(18f, 14f)) }
        drawRoundRect(LumeInk, Offset(19.5f, 6f), Size(5f, 31f), CornerRadius(2.5f))
        val flag = Path().apply {
            moveTo(22f, 6f)
            cubicTo(30f, 8f, 36f, 14f, 35f, 24f)
            cubicTo(32f, 17f, 28f, 16f, 22f, 15f)
            close()
        }
        drawPath(flag, LumeInk)
    }
}

/** Parte de [a] a [b] do caminho 0..1 da animação, limitada a 0..1. */
private fun ph(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float {
    val y = 1f - x
    return 1f - y * y * y
}

/** Passa um pouco do ponto e volta: o quique do orbe. */
private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}
