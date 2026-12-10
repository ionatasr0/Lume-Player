package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.playback.QueueEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private class QueueDrag(
    val plan: QueueDragPlan,
    val from: Int,
    val entry: QueueEntry,
    val initialTop: Float,
    val initialPointer: Float,
    val rowPx: Float,
    private var pin: PinnableContainer.PinnedHandle?,
) {
    var pointerTravel by mutableFloatStateOf(0f)
    var scrollTravel by mutableFloatStateOf(0f)
    val displacement get() = pointerTravel + scrollTravel
    val pointerY get() = initialPointer + pointerTravel
    val top get() = initialTop + pointerTravel
    val target get() = plan.target(from, displacement, rowPx)
    /** O dedo saiu da lista por cima: em cima de "Tocando agora". */
    val overNowPlaying get() = pointerY < 0f

    fun release() {
        val handle = pin
        pin = null
        handle?.release()
    }
}

private data class QueueDrop(val before: QueueDragPlan, val after: List<String>)
private data class QueueLanding(val entry: QueueEntry, val top: Float)

@Composable
internal fun QueueDragList(
    entries: List<Pair<Int, QueueEntry>>,
    modifier: Modifier,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    currentKey: String?,
    reorderableKeys: Set<String>?,
    listState: LazyListState,
    showRemove: Boolean,
    playable: Boolean,
    footer: (LazyListScope.() -> Unit)?,
    onReorder: (Int, Int, List<String>) -> Unit,
    /** Soltar acima da lista (em "Tocando agora") toca a música na hora. Nulo: desligado. */
    onDropPlay: ((Int) -> Unit)? = null,
    onOverNowPlaying: (Boolean) -> Unit = {},
    onDraggingChange: (Boolean) -> Unit = {},
) {
    val latestDropPlay by rememberUpdatedState(onDropPlay)
    val rowHeight = 68.dp
    val rowPx = with(LocalDensity.current) { rowHeight.roundToPx().toFloat() }
    val gripPx = with(LocalDensity.current) { 44.dp.roundToPx().toFloat() }
    val haptics = LocalHapticFeedback.current
    val keys = remember(entries) { entries.map { it.second.key } }
    val plan = remember(keys, reorderableKeys) {
        QueueDragPlan(keys, keys.indices.filter { reorderableKeys == null || keys[it] in reorderableKeys })
    }
    val latestPlan by rememberUpdatedState(plan)
    val latestReorder by rememberUpdatedState(onReorder)
    var drag by remember(listState) { mutableStateOf<QueueDrag?>(null) }
    var pending by remember(listState) { mutableStateOf<QueueDrop?>(null) }
    var landing by remember(listState) { mutableStateOf<QueueLanding?>(null) }

    fun preserveViewport() {
        // LazyColumn normally follows the old first key, which can itself be moving.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }

    fun commit(snapshot: QueueDragPlan, from: Int, to: Int) {
        val expected = snapshot.moved(from, to) ?: return
        if (snapshot != latestPlan || pending != null) return
        preserveViewport()
        pending = QueueDrop(snapshot, expected)
        latestReorder(from, to, snapshot.keys)
    }

    fun finish(gesture: QueueDrag, commitDrop: Boolean) {
        if (drag !== gesture) return
        drag = null
        gesture.release()
        if (gesture.plan != latestPlan) return
        val dropPlay = latestDropPlay
        if (commitDrop && dropPlay != null && gesture.overNowPlaying) {
            dropPlay(gesture.from)
            return
        }
        landing = QueueLanding(gesture.entry, gesture.top)
        if (commitDrop) commit(gesture.plan, gesture.from, gesture.target)
    }

    DisposableEffect(listState) { onDispose { drag?.release() } }

    LaunchedEffect(plan, pending) {
        drag?.takeIf { it.plan != plan }?.let { finish(it, commitDrop = false) }
        val drop = pending ?: return@LaunchedEffect
        if (drop.before == plan) {
            // Keep the preview while the controller publishes the new order.
            delay(1000)
            preserveViewport()
        }
        pending = null
    }

    val landed = landing
    val landingProgress = remember(landed) { Animatable(0f) }
    LaunchedEffect(landed) {
        if (landed != null) {
            landingProgress.animateTo(1f, tween(180))
            landing = null
        }
    }

    val active = drag?.takeIf { it.plan == plan }
    val overNow by remember(active) { androidx.compose.runtime.derivedStateOf { onDropPlay != null && active?.overNowPlaying == true } }
    val latestOverNow by rememberUpdatedState(onOverNowPlaying)
    LaunchedEffect(overNow) { latestOverNow(overNow) }
    val latestDragging by rememberUpdatedState(onDraggingChange)
    LaunchedEffect(active != null) { latestDragging(active != null) }
    LaunchedEffect(active) {
        val gesture = active ?: return@LaunchedEffect
        fun edgeDelta(seconds: Float): Float {
            if (drag !== gesture || latestPlan != gesture.plan) return 0f
            val delta = gesture.plan.scrollDelta(
                gesture.from, gesture.displacement, gesture.pointerY,
                listState.layoutInfo.viewportSize.height, gesture.rowPx, seconds,
            )
            return when {
                delta < 0f && listState.canScrollBackward -> delta
                delta > 0f && listState.canScrollForward -> delta
                else -> 0f
            }
        }

        snapshotFlow { edgeDelta(1f).compareTo(0f) }.collectLatest { direction ->
            if (direction == 0) return@collectLatest
            var previous = withFrameNanos { it }
            while (edgeDelta(1f).compareTo(0f) == direction) {
                val frame = withFrameNanos { it }
                val dt = ((frame - previous) / 1_000_000_000f).coerceIn(0f, 0.05f)
                previous = frame
                val delta = edgeDelta(dt)
                if (delta.compareTo(0f) != direction) break
                val before = gesture.target
                val consumed = listState.scrollBy(delta)
                if (drag === gesture) {
                    gesture.scrollTravel += consumed
                    if (gesture.target != before) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
    }

    val preview = pending?.takeIf { it.before == plan }
    val displayed = remember(entries, preview) {
        if (preview == null) entries else {
            val byKey = entries.associateBy { it.second.key }
            preview.after.map(byKey::getValue)
        }
    }
    val overlay = active?.entry ?: landed?.entry
    // Only crossing a neighboring row changes the list's layout state.
    val target by remember(active) { androidx.compose.runtime.derivedStateOf { active?.target ?: -1 } }

    Box(modifier.fillMaxWidth().clipToBounds()) {
        LazyColumn(Modifier.matchParentSize().testTag("queue_list"), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(displayed, key = { _, (_, entry) -> entry.key }, contentType = { _, _ -> "queue_track" }) { pos, (idx, entry) ->
                val container = LocalPinnableContainer.current
                val latestContainer by rememberUpdatedState(container)
                val latestEntry by rememberUpdatedState(entry)
                val latestPosition by rememberUpdatedState(pos)
                val showHandle = reorderableKeys == null || entry.key in reorderableKeys
                val hidden = overlay?.key == entry.key
                val slot = if (active == null) pos else plan.previewPosition(pos, active.from, target)
                val absoluteY by animateFloatAsState(slot * rowPx, tween(160), label = "queue_slot")
                QueueRow(
                    entry = entry, height = rowHeight, dragging = hidden, current = entry.key == currentKey,
                    showRemove = showRemove, playable = playable,
                    modifier = Modifier.graphicsLayer {
                        translationY = absoluteY - pos * rowPx
                        alpha = if (hidden) 0f else 1f
                    }.then(
                        if (hidden) Modifier.clearAndSetSemantics {}
                        else Modifier.testTag("queue_row_${entry.key}"),
                    ),
                    onClick = { onJump(idx) },
                    onLongClick = if (playable && showHandle) ({
                        val first = plan.slots.firstOrNull()
                        if (drag == null && first != null && pos != first) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            commit(plan, pos, first)
                        }
                    }) else null,
                    onRemove = { onRemove(idx) },
                    handle = Modifier.testTag("queue_grip_${entry.key}").pointerInput(entry.key, listState, rowPx, gripPx, haptics) {
                        var gesture: QueueDrag? = null
                        try {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { down ->
                                    val snapshot = latestPlan
                                    val position = latestPosition
                                    val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.key }
                                    if (item != null && drag == null && pending == null && position in snapshot.slots &&
                                        snapshot.keys.getOrNull(position) == entry.key) {
                                        val top = (item.offset - listState.layoutInfo.viewportStartOffset).toFloat()
                                        val pointer = top + (item.size - gripPx) / 2f + down.y
                                        val next = QueueDrag(snapshot, position, latestEntry, top, pointer, rowPx, latestContainer?.pin())
                                        landing = null
                                        gesture = next
                                        drag = next
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDragEnd = { gesture?.let { finish(it, commitDrop = true) }; gesture = null },
                                onDragCancel = { gesture?.let { finish(it, commitDrop = false) }; gesture = null },
                            ) { change, amount ->
                                val live = gesture
                                if (live != null && drag === live && live.plan == latestPlan) {
                                    change.consume()
                                    val before = live.target
                                    live.pointerTravel += amount.y
                                    if (live.target != before) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        } finally {
                            gesture?.let { finish(it, commitDrop = false) }
                        }
                    },
                    showHandle = showHandle,
                )
            }
            footer?.invoke(this)
        }
        if (overlay != null) {
            val destination = displayed.indexOfFirst { it.second.key == overlay.key }
            if (destination >= 0) {
                QueueRow(
                    entry = overlay, height = rowHeight, dragging = true, current = overlay.key == currentKey,
                    showRemove = showRemove, playable = false,
                    modifier = Modifier.graphicsLayer {
                        // Acima da lista a linha fica presa no topo, à vista, enquanto "Tocando agora" acende.
                        translationY = if (active != null) active.top.coerceAtLeast(0f) else {
                            val info = listState.layoutInfo
                            val first = info.visibleItemsInfo.firstOrNull()
                            val targetTop = if (first == null) landed?.top ?: 0f else {
                                first.offset - info.viewportStartOffset + (destination - first.index) * rowPx
                            }
                            val progress = landingProgress.value
                            (landed?.top ?: targetTop) * (1f - progress) + targetTop * progress
                        }
                        shadowElevation = 18f
                    }.clearAndSetSemantics {
                        semanticsTestTag = "queue_row_${overlay.key}"
                        selected = true
                    },
                    onClick = {}, onLongClick = null, onRemove = {}, handle = Modifier, showHandle = true,
                )
            }
        }
    }
}
