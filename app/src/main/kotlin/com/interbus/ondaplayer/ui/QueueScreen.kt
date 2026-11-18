package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueEntry
import kotlin.math.roundToInt

/** A fila de volta: tocando agora, "A seguir" com origem e duração, arrastar para reordenar. */
@Composable
fun QueueScreen(lib: Library?, onClose: () -> Unit) {
    val now = Playback.now ?: return
    val haptics = LocalHapticFeedback.current
    val rowHeight = 68.dp
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx().toFloat() }

    val order = now.upcoming
    val upcomingEntries = remember(order, now.queue) {
        order.mapNotNull { idx -> now.queue.getOrNull(idx)?.let { idx to it } }
    }
    val totalMs = remember(upcomingEntries, lib) {
        upcomingEntries.sumOf { (_, e) -> e.id?.let { lib?.byId?.get(it)?.durationMs } ?: 0L }
    }
    val listState = rememberLazyListState()
    val handleWidth = 44.dp
    val rightHandle = LocalLayoutDirection.current == LayoutDirection.Ltr
    val canReorder = upcomingEntries.size > 1
    var drag by remember { mutableStateOf<QueueDrag?>(null) }
    val dragTarget by remember(listState, rowPx) {
        derivedStateOf { drag?.target(listState.layoutInfo, rowPx) ?: -1 }
    }

    LaunchedEffect(drag) {
        val active = drag ?: return@LaunchedEffect
        var previousFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val seconds = (frame - previousFrame).coerceAtMost(32_000_000L) / 1_000_000_000f
            previousFrame = frame
            val viewportHeight = listState.layoutInfo.viewportSize.height.toFloat()
            val edge = (rowPx * 0.8f).coerceAtMost(viewportHeight / 2f)
            if (edge <= 0f || !active.hasMoved) continue
            val top = ((edge - active.fingerY) / edge).coerceIn(0f, 1f)
            val bottom = ((active.fingerY - (viewportHeight - edge)) / edge).coerceIn(0f, 1f)
            val scroll = (bottom - top) * rowPx * 9f * seconds
            if (scroll != 0f) listState.scrollBy(scroll)
        }
    }

    LaunchedEffect(dragTarget) {
        if (drag != null && dragTarget >= 0 && dragTarget != drag?.from) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Box(Modifier.fillMaxSize().background(OndaColors.Bg)) {
        BlurredBackdrop(now.albumId, now.id ?: 0L, Modifier.fillMaxSize(), radius = 110.dp, alpha = 0.7f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x990B0B0A), 0.4f to Color(0xE60B0B0A), 1f to OndaColors.Bg)))

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassCircle(OndaIcons.ChevronDown, "Voltar ao player", onClose)
                Text("Fila", style = OndaType.Title, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Box(
                    Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(22.dp))
                        .clickable(enabled = order.isNotEmpty(), role = Role.Button, onClickLabel = "Tirar da fila as músicas que vêm a seguir") { Playback.clearUpcoming() }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Limpar", style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (order.isNotEmpty()) OndaColors.Text else OndaColors.Faint))
                }
            }

            // Tocando agora
            Row(
                Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x1FFFFFFF)).padding(start = 12.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(now.albumId, Modifier.size(56.dp), RoundedCornerShape(14.dp), now.id ?: 0L)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("TOCANDO AGORA", style = OndaType.Label.copy(fontSize = OndaType.Tiny.fontSize * 0.92f, color = Color(0xC7FFFFFF)))
                    Text(now.title, style = OndaType.Body.copy(fontSize = OndaType.Body.fontSize * 1.07f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.artist, style = OndaType.Small.copy(color = Color(0xC7FFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(if (now.isPlaying) OndaIcons.Wave else OndaIcons.Pause, null, Modifier.size(20.dp), tint = OndaColors.Accent)
            }

            // A seguir
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("A seguir", style = OndaType.CardTitle)
                    val meta = listOfNotNull(
                        Playback.origin.takeIf { it.isNotBlank() }?.let { "de $it" },
                        plural(order.size, "faixa", "faixas"),
                        totalMs.takeIf { it > 0 }?.let { formatLong(it) },
                    ).joinToString(" · ")
                    Text(meta, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                QueueToggle(OndaIcons.Shuffle, "Aleatório", now.shuffle) { Playback.toggleShuffle() }
                Spacer(Modifier.width(8.dp))
                QueueToggle(
                    if (now.repeatMode == Player.REPEAT_MODE_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                    if (now.repeatMode == Player.REPEAT_MODE_ONE) "Repetir faixa" else "Repetir fila",
                    now.repeatMode != Player.REPEAT_MODE_OFF,
                ) { Playback.cycleRepeat() }
            }
            if (order.size > 1) {
                Text("Segure ⠿ e arraste para mudar a ordem · toque longo na música para ela tocar a seguir.", style = OndaType.Tiny, modifier = Modifier.padding(bottom = 6.dp))
            }

            if (order.isEmpty()) {
                Text(
                    "A fila está vazia. Use “Tocar a seguir” ou “Adicionar à fila” no menu ⋮ de qualquer música.",
                    style = OndaType.Small, modifier = Modifier.padding(vertical = 24.dp),
                )
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .pointerInput(upcomingEntries, now.index, rightHandle, haptics) {
                        if (!canReorder) return@pointerInput
                        val gripPx = handleWidth.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val inGrip = if (rightHandle) down.position.x >= size.width - gripPx
                                else down.position.x <= gripPx
                            if (!inGrip) return@awaitEachGesture
                            val row = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                down.position.y >= it.offset && down.position.y < it.offset + it.size
                            } ?: return@awaitEachGesture
                            val entry = upcomingEntries.getOrNull(row.index)?.second ?: return@awaitEachGesture
                            val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            longPress.consume()
                            val active = QueueDrag(row.index, entry, longPress.position.y, down.position.y - row.offset)
                            drag = active
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)

                            try {
                                // A lista mantém o gesto mesmo quando a linha original sai da tela.
                                while (true) {
                                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                        .firstOrNull { it.id == longPress.id } ?: break
                                    if (change.isConsumed) break
                                    if (change.position.y != active.fingerY) active.hasMoved = true
                                    active.fingerY = change.position.y
                                    change.consume()
                                    if (!change.pressed) {
                                        val current = Playback.now
                                        if (active.hasMoved && current != null && current.index == now.index &&
                                            current.upcoming == order && current.queue == now.queue
                                        ) {
                                            Playback.reorderUpcoming(active.from, active.target(listState.layoutInfo, rowPx))
                                        }
                                        break
                                    }
                                }
                            } finally {
                                drag = null
                            }
                        }
                    },
            ) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    itemsIndexed(upcomingEntries, key = { _, (idx, e) -> "$idx-${e.id}" }) { pos, (idx, entry) ->
                        val from = drag?.from ?: -1
                        val target = dragTarget
                        val shift = when {
                            target < 0 -> 0f
                            from < target && pos in (from + 1)..target -> -rowPx
                            target < from && pos in target until from -> rowPx
                            else -> 0f
                        }
                        val animatedShift by animateFloatAsState(shift, tween(160), label = "queueRowShift")
                        if (from == pos) {
                            Spacer(Modifier.fillMaxWidth().height(rowHeight))
                        } else {
                            QueueRow(
                                entry = entry,
                                height = rowHeight,
                                dragging = false,
                                modifier = Modifier.graphicsLayer { translationY = if (from >= 0) animatedShift else 0f },
                                onClick = { Playback.jumpTo(idx) },
                                onLongClick = {
                                    if (pos > 0) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        Playback.reorderUpcoming(pos, 0)
                                    }
                                },
                                onRemove = { Playback.removeAt(idx) },
                                showHandle = canReorder,
                            )
                        }
                    }
                }
                drag?.let { active ->
                    QueueRow(
                        entry = active.entry,
                        height = rowHeight,
                        dragging = true,
                        modifier = Modifier.offset {
                            IntOffset(0, (active.fingerY - active.grabY).roundToInt())
                        }.clearAndSetSemantics {},
                        onClick = {},
                        onLongClick = {},
                        onRemove = {},
                        showHandle = true,
                    )
                }
            }
        }
    }
}

private class QueueDrag(
    val from: Int,
    val entry: QueueEntry,
    initialFingerY: Float,
    val grabY: Float,
) {
    var fingerY by mutableFloatStateOf(initialFingerY)
    var hasMoved by mutableStateOf(false)

    fun target(layout: LazyListLayoutInfo, rowPx: Float): Int {
        val first = layout.visibleItemsInfo.firstOrNull() ?: return from
        val top = fingerY - grabY
        return (first.index + ((top - first.offset) / rowPx).roundToInt())
            .coerceIn(0, layout.totalItemsCount - 1)
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    height: androidx.compose.ui.unit.Dp,
    dragging: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    showHandle: Boolean,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(if (dragging) OndaColors.Surface2 else Color.Transparent)
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().combinedClickable(
                enabled = !dragging,
                onClick = onClick,
                onLongClickLabel = "Tocar a seguir",
                onLongClick = onLongClick,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(entry.albumId, Modifier.size(48.dp), RoundedCornerShape(12.dp), entry.id ?: 0L)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(entry.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CircleButton(OndaIcons.Close, "Tirar da fila", onRemove, background = Color.Transparent, border = false, tint = OndaColors.Muted, iconSize = 16.dp)
        if (showHandle) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(OndaIcons.Grip, "Segure e arraste para mudar a ordem", Modifier.size(18.dp), tint = OndaColors.Soft)
            }
        }
    }
}

@Composable
private fun QueueToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    CircleButton(
        icon, label, onClick,
        size = 40.dp, iconSize = 18.dp,
        background = if (on) OndaColors.Accent.copy(alpha = 0.18f) else Color(0x14FFFFFF),
        tint = if (on) OndaColors.Accent else OndaColors.Soft,
    )
}
