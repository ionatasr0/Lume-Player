package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Entrada animada do Lume, uma por tema:
 * - Preto e Claro: o orbe de luz acende (três anéis e a nota), anéis de pulso saem dele e o "lume." sobe letra por letra.
 * - Retrô: o rádio cai com um quique, a antena abre, a ondinha se desenha no visor e saem ondas de rádio.
 *
 * Fica por cima do app enquanto ele carrega por baixo. Toque para pular.
 * Quem desliga "Animação de entrada" (ou está no modo leve) nem chega a vê-la.
 */
@Composable
fun OndaSplash(onDone: () -> Unit) {
    val retro = OndaColors.isRetro
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(2300, easing = LinearEasing))
        delay(220)
        fade.animateTo(0f, tween(320, easing = LinearEasing))
        onDone()
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(OndaColors.Bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() }
            .semantics { contentDescription = "Lume" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Canvas(Modifier.size(if (retro) 176.dp else 200.dp)) {
                if (retro) drawRadio(progress.value)
                else drawLumeOrb(Offset(size.width / 2f, size.height / 2f), size.minDimension * 0.34f, progress.value, pulse = true)
            }
            Wordmark { progress.value }
            Text(
                if (retro) "player retrô · by JoojDevs" else "sua música, do seu jeito",
                style = OndaType.Small,
                modifier = Modifier.graphicsLayer {
                    val p = easeOut(ph(progress.value, 0.62f, 0.8f))
                    alpha = p
                    translationY = (1f - p) * 8.dp.toPx()
                },
            )
        }
    }
}

@Composable
private fun Wordmark(t: () -> Float) {
    val retro = OndaColors.isRetro
    Row {
        "lume.".forEachIndexed { i, ch ->
            Text(
                ch.toString(),
                style = OndaType.Display.copy(
                    fontSize = if (retro) 56.sp else 56.sp,
                    lineHeight = TextUnit.Unspecified,
                    color = if (ch == '.') OndaColors.AccentOnBg else OndaColors.Text,
                ),
                modifier = Modifier.graphicsLayer {
                    val p = easeOut(ph(t(), 0.42f + i * 0.035f, 0.64f + i * 0.035f))
                    alpha = p
                    translationY = (1f - p) * 26.dp.toPx()
                },
            )
        }
    }
}

private val LumeOuter = Color(0xFF3D2A9A)
private val LumeMid = Color(0xFF6D4AE0)
private val LumeCore = Color(0xFFE6DDFF)
private val LumeInk = Color(0xFF2A1B6B)

/**
 * Marca do Lume: o orbe de luz com a nota musical. Os três anéis crescem de dentro pra fora (com um
 * leve quique), a nota aparece no miolo e, no [pulse], anéis de luz saem do centro. Com [t] = 1 está pronto.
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

/** Marca antiga do Onda: o fone com onda se desenha e três anéis de pulso saem do centro. */
private fun DrawScope.drawWave(t: Float, color: Color) {
    val u = size.minDimension / 120f
    for (i in 0..2) {
        val p = ph(t, 0.34f + i * 0.06f, 0.62f + i * 0.06f)
        if (p > 0f && p < 1f) {
            drawCircle(
                color = color.copy(alpha = 0.55f * (1f - p)),
                radius = (30f + 66f * easeOut(p)) * u,
                center = Offset(60f * u, 60f * u),
                style = Stroke(width = 1.6f * u),
            )
        }
    }
    // O logo se desenha: arco, conchas e por fim a onda.
    val inicio = floatArrayOf(0.02f, 0.10f, 0.10f, 0.18f)
    val k = 100f * u / 24f
    val margem = 10f * u
    OndaIcons.LogoPaths.forEachIndexed { i, d ->
        val frac = easeOut(ph(t, inicio[i], inicio[i] + 0.22f))
        if (frac <= 0f) return@forEachIndexed
        val path = androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath()
        val measure = PathMeasure()
        measure.setPath(path, false)
        val trecho = Path()
        measure.getSegment(0f, measure.length * frac, trecho, true)
        withTransform({
            translate(margem, margem)
            scale(k, k, pivot = Offset.Zero)
        }) {
            drawPath(trecho, color, style = Stroke(width = 1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Rádio retrô: cai com quique, a antena abre, a ondinha se desenha no visor, os botões estouram. */
private fun DrawScope.drawRadio(t: Float) {
    val u = size.minDimension / 96f
    val corpo = OndaColors.Text
    val papel = OndaColors.Bg
    val ferrugem = OndaColors.Accent
    val ambar = Color(0xFFF2B84B)
    val botao = Color(0xFFC4532D)

    // Ondas de rádio saindo da ponta da antena (depois que o rádio assentou).
    for (i in 0..2) {
        val p = ph(t, 0.44f + i * 0.07f, 0.70f + i * 0.07f)
        if (p > 0f && p < 1f) {
            drawCircle(
                color = ambar.copy(alpha = 0.9f * (1f - p)),
                radius = (4f + 28f * easeOut(p)) * u,
                center = Offset(81f * u, 9f * u),
                style = Stroke(width = 1.6f * u),
            )
        }
    }

    val a = ph(t, 0.02f, 0.1f)
    val queda = easeOutBack(ph(t, 0.02f, 0.2f))
    translate(top = -(1f - queda) * 50f * u) {
        // Antena: abre girando em torno da base.
        val antena = easeOutBack(ph(t, 0.1f, 0.3f))
        rotate(degrees = -80f * (1f - antena), pivot = Offset(66f * u, 28f * u)) {
            drawLine(
                color = corpo.copy(alpha = a),
                start = Offset(66f * u, 28f * u),
                end = Offset(80f * u, 10f * u),
                strokeWidth = 3f * u,
                cap = StrokeCap.Round,
            )
            drawCircle(corpo.copy(alpha = a), 3.5f * u, Offset(81f * u, 9f * u))
        }
        // Corpo e visor.
        drawRoundRect(corpo.copy(alpha = a), Offset(12f * u, 26f * u), Size(72f * u, 58f * u), CornerRadius(11f * u))
        drawRoundRect(papel.copy(alpha = a), Offset(20f * u, 34f * u), Size(56f * u, 18f * u), CornerRadius(5f * u))

        // A ondinha se desenha dentro do visor.
        val frac = easeOut(ph(t, 0.26f, 0.5f))
        if (frac > 0f) {
            val path = Path().apply {
                moveTo(25f * u, 43f * u)
                lineTo(31f * u, 43f * u)
                lineTo(35f * u, 37f * u)
                lineTo(40f * u, 49f * u)
                lineTo(45f * u, 38f * u)
                lineTo(50f * u, 48f * u)
                lineTo(55f * u, 40f * u)
                lineTo(58f * u, 43f * u)
                lineTo(71f * u, 43f * u)
            }
            val measure = PathMeasure()
            measure.setPath(path, false)
            val trecho = Path()
            measure.getSegment(0f, measure.length * frac, trecho, true)
            drawPath(trecho, ferrugem, style = Stroke(width = 2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Alto-falante: o disco já está lá, os furinhos aparecem.
        drawCircle(papel.copy(alpha = a), 10f * u, Offset(35f * u, 68f * u))
        val furos = ph(t, 0.32f, 0.46f)
        if (furos > 0f) {
            for ((dx, dy) in listOf(0f to 0f, 0f to -4.5f, 0f to 4.5f, -4.5f to 0f, 4.5f to 0f)) {
                drawCircle(corpo.copy(alpha = furos), 1.5f * u, Offset((35f + dx) * u, (68f + dy) * u))
            }
        }

        // Os dois botões estouram, um depois do outro.
        for ((i, cx) in listOf(62f, 74f).withIndex()) {
            val k = easeOutBack(ph(t, 0.38f + i * 0.04f, 0.5f + i * 0.04f))
            if (k > 0f) drawCircle(botao, 5f * u * k, Offset(cx * u, 68f * u))
        }
    }
}

/** Parte de [a] a [b] do caminho 0..1 da animação, limitada a 0..1. */
private fun ph(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float {
    val y = 1f - x
    return 1f - y * y * y
}

/** Passa um pouco do ponto e volta: o quique do rádio e o estouro dos botões. */
private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}
