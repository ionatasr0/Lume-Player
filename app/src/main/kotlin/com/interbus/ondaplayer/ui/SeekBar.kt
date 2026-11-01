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
