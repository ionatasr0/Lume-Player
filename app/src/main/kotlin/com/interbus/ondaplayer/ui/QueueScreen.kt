package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueEntry

/** A fila de volta: tocando agora, "A seguir" com origem e duração, arrastar para reordenar. */
@Composable
fun QueueScreen(lib: Library?, onClose: () -> Unit) {
    val now = Playback.now ?: return
    val order = now.upcoming
    val upcomingEntries = order.mapNotNull { idx -> now.queue.getOrNull(idx)?.let { idx to it } }
    val totalMs = upcomingEntries.sumOf { (_, e) -> e.id?.let { lib?.byId?.get(it)?.durationMs } ?: 0L }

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

            QueueUpcomingList(upcomingEntries, Modifier.weight(1f), Playback::jumpTo, Playback::removeAt) { from, to, expected ->
                Playback.reorderUpcoming(from, to, expected)
            }
        }
    }
}

@Composable
internal fun QueueUpcomingList(
    entries: List<Pair<Int, QueueEntry>>,
    modifier: Modifier = Modifier,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onReorder: (Int, Int, List<String>) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val rowHeight = 68.dp
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }

    // A lista não muda durante o arraste: só a linha arrastada e as vizinhas se deslocam.
    // A mudança vai para o player uma vez, ao soltar — assim nenhuma música some.
    val order = entries
    val keys = entries.map { it.second.key }
    var dragFrom by remember(keys) { mutableIntStateOf(-1) }
    var dragOffset by remember(keys) { mutableFloatStateOf(0f) }
    val dragTarget = if (dragFrom < 0) -1 else (dragFrom + (dragOffset / rowPx).roundToInt()).coerceIn(0, (order.size - 1).coerceAtLeast(0))

    LazyColumn(modifier.testTag("queue_list"), contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(entries, key = { _, (_, e) -> e.key }) { pos, (idx, entry) ->
            val isDragged = pos == dragFrom
            val shift = when {
                dragFrom < 0 || isDragged -> 0f
                dragFrom < dragTarget && pos in (dragFrom + 1)..dragTarget -> -rowPx
                dragTarget < dragFrom && pos in dragTarget until dragFrom -> rowPx
                else -> 0f
            }
            val animatedShift by animateFloatAsState(shift, tween(160), label = "shift")
            QueueRow(
                entry = entry,
                height = rowHeight,
                dragging = isDragged,
                modifier = Modifier
                    .animateItem()
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragged) dragOffset else if (dragFrom >= 0) animatedShift else 0f
                        shadowElevation = if (isDragged) 18f else 0f
                    }.testTag("queue_row_${entry.key}"),
                onClick = { onJump(idx) },
                onLongClick = {
                    if (pos > 0) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onReorder(pos, 0, keys)
                    }
                },
                onRemove = { onRemove(idx) },
                handle = Modifier.testTag("queue_grip_${entry.key}").pointerInput(entry.key, keys) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            dragFrom = pos
                            dragOffset = 0f
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = {
                            val from = dragFrom
                            val to = (from + (dragOffset / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
                            if (from >= 0 && to != from) onReorder(from, to, keys)
                            dragFrom = -1
                            dragOffset = 0f
                        },
                        onDragCancel = {
                            dragFrom = -1
                            dragOffset = 0f
                        },
                    ) { change, amount ->
                        change.consume()
                        val before = (dragOffset / rowPx).roundToInt()
                        val min = -pos * rowPx
                        val max = (order.lastIndex - pos) * rowPx
                        dragOffset = (dragOffset + amount.y).coerceIn(min, max)
                        if ((dragOffset / rowPx).roundToInt() != before) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
                showHandle = true,
            )
        }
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
    handle: Modifier,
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
        // Only the song body owns the play-next shortcut. A long press on the
        // grip must not also reorder the queue before its drag has finished.
        Row(Modifier.weight(1f).fillMaxHeight()
            .combinedClickable(onClick = onClick, onLongClickLabel = "Tocar a seguir", onLongClick = onLongClick),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(entry.albumId, Modifier.size(48.dp), RoundedCornerShape(12.dp), entry.id ?: 0L)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(entry.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CircleButton(OndaIcons.Close, "Tirar da fila", onRemove, background = Color.Transparent, border = false, tint = OndaColors.Muted, iconSize = 16.dp)
        if (showHandle) {
            Box(handle.size(44.dp), contentAlignment = Alignment.Center) {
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

