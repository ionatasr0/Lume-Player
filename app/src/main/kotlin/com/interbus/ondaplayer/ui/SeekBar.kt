package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/** Barra de progresso fina, com bolinha — sem os enfeites do Material 3. */
@Composable
fun SeekBar(
    value: Float,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    active: Color = OndaColors.Text,
    inactive: Color = Color(0x33FFFFFF),
    dragging: Boolean = false,
) {
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                contentDescription = "Posição da música"
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { v -> change(v.coerceIn(0f, 1f)); commit(); true }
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
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val v = value.coerceIn(0f, 1f)
        val trackH = if (dragging) 6.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(trackH).clip(RoundedCornerShape(50)).background(inactive))
        Box(Modifier.fillMaxWidth(v).height(trackH).clip(RoundedCornerShape(50)).background(active))
        val knob = if (dragging) 18.dp else 14.dp
        Box(
            Modifier
                .offset(x = (maxWidth - knob) * v)
                .size(knob)
                .clip(CircleShape)
                .background(active),
        )
    }
}

/**
 * Barra de progresso em forma de onda: barrinhas verticais, verdes até onde a música já tocou.
 * O desenho é fixo por música (sai do [seed]), então não pula ao trocar de tela.
 * Tocar ou arrastar pula na música, como na [SeekBar].
 */
@Composable
fun WaveSeekBar(
    value: Float,
    seed: Long,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    active: Color = OndaColors.Accent,
    inactive: Color = Color(0x38FFFFFF),
    dragging: Boolean = false,
    bars: Int = 56,
) {
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val heights = androidx.compose.runtime.remember(seed, bars) { waveHeights(seed, bars) }
    val v = value.coerceIn(0f, 1f)
    androidx.compose.foundation.Canvas(
        modifier
            .fillMaxWidth()
            .height(if (dragging) 48.dp else 44.dp)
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
            },
    ) {
        val gap = 2.dp.toPx()
        val w = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1f)
        val r = androidx.compose.ui.geometry.CornerRadius(w / 2f)
        heights.forEachIndexed { i, h ->
            val x = i * (w + gap)
            val bh = (size.height * h).coerceAtLeast(w)
            val played = (i + 0.5f) / bars <= v
            drawRoundRect(
                if (played) active else inactive,
                topLeft = androidx.compose.ui.geometry.Offset(x, (size.height - bh) / 2f),
                size = androidx.compose.ui.geometry.Size(w, bh),
                cornerRadius = r,
            )
        }
    }
}

/** Alturas de 0,2 a 1 que lembram uma onda de áudio: ondas lentas somadas a um ruído fixo. */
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
