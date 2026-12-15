package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/** Toque e arraste em comum às duas barras: tocar ou arrastar pula na música. */
@Composable
private fun Modifier.seekInput(onChange: (Float) -> Unit, onCommit: () -> Unit, v: Float): Modifier {
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    return this
        .semantics {
            contentDescription = "Posição da música"
            progressBarRangeInfo = ProgressBarRangeInfo(v, 0f..1f)
            setProgress { p -> change(p.coerceIn(0f, 1f)); commit(); true }
        }
        .pointerInput(Unit) {
            detectTapGestures { o ->
                change((o.x / size.width).coerceIn(0f, 1f))
                commit()
            }
        }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = { commit() },
                onDragCancel = { commit() },
            ) { c, _ -> change((c.position.x / size.width).coerceIn(0f, 1f)) }
        }
}

/**
 * Barra simples (a antiga): um fio fino, verde até onde a música tocou, e uma bolinha no ponto
 * atual que cresce enquanto o dedo arrasta.
 */
@Composable
fun SimpleSeekBar(
    value: Float,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    active: Color = OndaColors.Accent,
    inactive: Color = Color(0x38FFFFFF),
    thumb: Color = Color(0xFFF4F3EE),
    dragging: Boolean = false,
) {
    val v = value.coerceIn(0f, 1f)
    val k by animateFloatAsState(if (dragging) 1f else 0f, tween(160), label = "seekThumb")
    androidx.compose.foundation.Canvas(
        modifier.fillMaxWidth().height(36.dp).seekInput(onChange, onCommit, v),
    ) {
        val r = 7.dp.toPx() + 3.dp.toPx() * k
        val h = 4.dp.toPx() + 2.dp.toPx() * k
        val left = r
        val w = size.width - 2 * r
        val y = size.height / 2f
        val cr = CornerRadius(h / 2f)
        drawRoundRect(inactive, Offset(left, y - h / 2f), Size(w, h), cr)
        drawRoundRect(active, Offset(left, y - h / 2f), Size(w * v, h), cr)
        drawCircle(thumb, r, Offset(left + w * v, y))
    }
}

/**
 * Barra "ondinha": barrinhas verticais com a forma da própria música ([heights], vindas de
 * [com.interbus.ondaplayer.data.Waveforms]). O verde vai pintando as barras conforme o tempo
 * anda, cortando no ponto exato (não salta de barra em barra), com uma agulha no ponto atual.
 * Enquanto a forma real ainda está sendo lida, mostra um desenho de reserva fixo por música.
 */
@Composable
fun WaveSeekBar(
    value: Float,
    seed: Long,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    heights: FloatArray? = null,
    active: Color = OndaColors.Accent,
    inactive: Color = Color(0x38FFFFFF),
    needle: Color = Color(0xFFF4F3EE),
    dragging: Boolean = false,
) {
    val fallback = androidx.compose.runtime.remember(seed) { waveHeights(seed, com.interbus.ondaplayer.data.Waveforms.BARS) }
    val hs = heights ?: fallback
    // A forma real entra crescendo de leve em vez de trocar de uma vez.
    val grow by animateFloatAsState(if (heights != null) 1f else 0.85f, tween(420), label = "waveIn")
    val v = value.coerceIn(0f, 1f)
    androidx.compose.foundation.Canvas(
        modifier.fillMaxWidth().height(if (dragging) 48.dp else 44.dp).seekInput(onChange, onCommit, v),
    ) {
        val bars = hs.size
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1f)
        val r = CornerRadius(w / 2f)
        fun drawBars(color: Color) {
            hs.forEachIndexed { i, h ->
                val x = i * (w + gap)
                val bh = (size.height * h * grow).coerceAtLeast(w)
                drawRoundRect(color, Offset(x, (size.height - bh) / 2f), Size(w, bh), r)
            }
        }
        drawBars(inactive)
        val px = size.width * v
        clipRect(right = px) { drawBars(active) }
        // Agulha: um traço fino no ponto atual.
        val nw = 2.dp.toPx()
        drawRoundRect(needle, Offset((px - nw / 2f).coerceIn(0f, size.width - nw), 0f), Size(nw, size.height), CornerRadius(nw / 2f))
    }
}

/** Desenho de reserva (enquanto a forma real carrega ou se o formato não abre): fixo por música. */
private fun waveHeights(seed: Long, bars: Int): FloatArray {
    val rnd = java.util.Random(seed * 2654435761L + 17)
    val a = 0.6f + rnd.nextFloat() * 0.6f
    val b = 1.6f + rnd.nextFloat() * 1.2f
    return FloatArray(bars) { i ->
        val x = i.toFloat()
        val slow = kotlin.math.abs(kotlin.math.sin(x * 0.11f * a)) * 0.45f
        val mid = kotlin.math.abs(kotlin.math.sin(x * 0.37f * b + 1.3f)) * 0.3f
        (0.2f + slow + mid + rnd.nextFloat() * 0.25f).coerceIn(0.2f, 1f)
    }
}
