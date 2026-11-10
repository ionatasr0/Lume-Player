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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.flow.FlowSource
import com.interbus.ondaplayer.flow.FlowState
import com.interbus.ondaplayer.flow.OndaFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.lazy.LazyListScope
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueEntry

/** A fila de volta: tocando agora, "A seguir" com origem e duração, arrastar para reordenar. */
@Composable
fun QueueScreen(lib: Library?, listState: LazyListState = rememberLazyListState(), onClose: () -> Unit) {
    val now = Playback.now ?: return
    val nav = LocalNav.current
    val flow by OndaFlow.state.collectAsState()
    val order = now.upcoming
    val upcomingSet = order.toSet()
    val upcomingEntries = order.mapNotNull { idx -> now.queue.getOrNull(idx)?.let { idx to it } }
    // A lista arrastável: histórico, atual e as escolhas do usuário. As sugestões do Flow
    // pendentes vão para a seção própria, depois — nunca no meio da fila manual.
    val entries = now.playOrder.mapNotNull { idx -> now.queue.getOrNull(idx)?.let { idx to it } }
        .filterNot { (idx, e) -> e.auto && idx in upcomingSet }
    val flowEntries = upcomingEntries.filter { it.second.auto }
    val manualUpcoming = upcomingEntries.filterNot { it.second.auto }
    val reorderable = manualUpcoming.map { it.second.key }.toSet()
    val totalMs = upcomingEntries.sumOf { (_, e) -> e.id?.let { lib?.byId?.get(it)?.durationMs } ?: e.durationMs }
    val current = now.queue.getOrNull(now.index)
    val flowFooter: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = { flowQueueSection(flowEntries, flow) }
    val addMusic = {
        onClose()
        nav.open(if (now.isOnline) Route.OnlineSearch() else Route.Search)
    }

    Box(Modifier.fillMaxSize().background(OndaColors.Bg)) {
        BlurredBackdrop(now.cover, Modifier.fillMaxSize(), radius = 110.dp, alpha = 0.7f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x990B0B0A), 0.4f to Color(0xE60B0B0A), 1f to OndaColors.Bg)))

        val onReorder: (Int, Int, List<String>) -> Unit = { from, to, expected ->
            if (expected == entries.map { it.second.key }) {
                val first = order.indexOf(entries[from].first); val last = order.indexOf(entries[to].first)
                Playback.reorderUpcoming(first, last, upcomingEntries.map { it.second.key })
            }
        }
        val meta = listOfNotNull(
            Playback.origin.takeIf { it.isNotBlank() }?.let { "de $it" },
            "${plural(manualUpcoming.size, "escolhida", "escolhidas")} a seguir",
            totalMs.takeIf { it > 0 }?.let { formatLong(it) },
        ).joinToString(" · ")
        val originLabel = if (current?.auto == true) "TOCANDO AGORA · ONDA FLOW" else "TOCANDO AGORA"

        if (LocalLandscape.current) {
            // Deitado (V2 · Fila horizontal): o que toca e os controles ficam fixos à esquerda,
            // a lista ganha a altura toda à direita.
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Column(
                    Modifier.width(330.dp).fillMaxHeight().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassCircle(OndaIcons.ChevronDown, "Voltar ao player", onClose)
                        Text("Fila", style = OndaType.Title, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x1FFFFFFF)).padding(start = 10.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(now.cover, Modifier.size(52.dp), RoundedCornerShape(14.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(originLabel, style = OndaType.Label.copy(fontSize = OndaType.Tiny.fontSize * 0.92f, color = Color(0xC7FFFFFF)))
                            Text(now.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(now.artist, style = OndaType.Small.copy(color = Color(0xC7FFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Transport(now, compact = true)
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(end = 16.dp, top = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("A seguir", style = OndaType.CardTitle)
                            Text(meta, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(
                            Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x14FFFFFF))
                                .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(20.dp))
                                .clickable(enabled = manualUpcoming.isNotEmpty(), role = Role.Button, onClickLabel = "Tirar da fila as músicas escolhidas que vêm a seguir") { Playback.clearManualUpcoming() }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Limpar", style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (manualUpcoming.isNotEmpty()) OndaColors.Text else OndaColors.Faint))
                        }
                    }
                    if (entries.isEmpty()) {
                        Text("Nada na fila depois desta música.", style = OndaType.Small, modifier = Modifier.padding(8.dp))
                    }
                    QueueUpcomingList(entries, Modifier.weight(1f), Playback::jumpTo, Playback::removeAt,
                        currentKey = current?.key, reorderableKeys = reorderable, listState = listState,
                        footer = flowFooter, onReorder = onReorder)
                }
            }
        } else
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassCircle(OndaIcons.ChevronDown, "Voltar ao player", onClose)
                Text("Fila", style = OndaType.Title, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Box(
                    Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(22.dp))
                        .clickable(enabled = manualUpcoming.isNotEmpty(), role = Role.Button, onClickLabel = "Tirar da fila as músicas escolhidas que vêm a seguir") { Playback.clearManualUpcoming() }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Limpar", style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (manualUpcoming.isNotEmpty()) OndaColors.Text else OndaColors.Faint))
                }
            }

            // Tocando agora
            Row(
                Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x1FFFFFFF)).padding(start = 12.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(now.cover, Modifier.size(56.dp), RoundedCornerShape(14.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(originLabel, style = OndaType.Label.copy(fontSize = OndaType.Tiny.fontSize * 0.92f, color = Color(0xC7FFFFFF)))
                    Text(now.title, style = OndaType.Body.copy(fontSize = OndaType.Body.fontSize * 1.07f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(now.artist, style = OndaType.Small.copy(color = Color(0xC7FFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(if (now.isPlaying) OndaIcons.Wave else OndaIcons.Pause, null, Modifier.size(20.dp), tint = OndaColors.Accent)
            }

            // A seguir
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ordem de reprodução", style = OndaType.CardTitle)
                    Text(meta, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                QueueToggle(OndaIcons.Plus, "Adicionar músicas", false, addMusic)
                Spacer(Modifier.width(8.dp))
                QueueToggle(OndaIcons.Shuffle, "Aleatório", now.shuffle) { Playback.toggleShuffle() }
                Spacer(Modifier.width(8.dp))
                QueueToggle(
                    if (now.repeatMode == Player.REPEAT_MODE_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                    if (now.repeatMode == Player.REPEAT_MODE_ONE) "Repetir faixa" else "Repetir fila",
                    now.repeatMode != Player.REPEAT_MODE_OFF,
                ) { Playback.cycleRepeat() }
            }
            if (manualUpcoming.size > 1) {
                Text("Segure ⠿ e arraste para mudar a ordem · toque longo na música para ela tocar a seguir.", style = OndaType.Tiny, modifier = Modifier.padding(bottom = 6.dp))
            }

            if (entries.isEmpty()) {
                Text(
                    "A fila está vazia. Use “Tocar a seguir” ou “Adicionar à fila” no menu ⋮ de qualquer música.",
                    style = OndaType.Small, modifier = Modifier.padding(vertical = 24.dp),
                )
            }

            QueueUpcomingList(entries, Modifier.weight(1f), Playback::jumpTo, Playback::removeAt,
                currentKey = current?.key, reorderableKeys = reorderable, listState = listState,
                footer = flowFooter, onReorder = onReorder)
        }
    }
}

@Composable
internal fun QueueUpcomingList(
    entries: List<Pair<Int, QueueEntry>>,
    modifier: Modifier = Modifier,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    currentKey: String? = null,
    reorderableKeys: Set<String>? = null,
    listState: LazyListState = rememberLazyListState(),
    showRemove: Boolean = true,
    playable: Boolean = true,
    /** Itens depois das linhas arrastáveis (a seção do Onda Flow). Não entram no arraste. */
    footer: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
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
    var pointerY by remember(keys) { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf(false) }
    LaunchedEffect(settling) { if(settling) { delay(200);settling=false } }
    val latestAllowed by rememberUpdatedState(reorderableKeys)
    val latestReorder by rememberUpdatedState(onReorder)
    // Keep the row under the finger while a long playlist scrolls at either edge.
    LaunchedEffect(dragFrom, keys) {
        while(dragFrom>=0) {
            delay(16)
            if(dragFrom<0) break
            val end=listState.layoutInfo.viewportEndOffset
            val first=order.indexOfFirst { latestAllowed==null || it.second.key in latestAllowed!! }.takeIf{it>=0} ?: dragFrom
            val last=order.indexOfLast { latestAllowed==null || it.second.key in latestAllowed!! }.takeIf{it>=0} ?: dragFrom
            val minimum=(first-dragFrom)*rowPx;val maximum=(last-dragFrom)*rowPx
            val speed=when {
                pointerY<rowPx && listState.canScrollBackward && dragOffset>minimum->-rowPx/8f
                pointerY>end-rowPx && listState.canScrollForward && dragOffset<maximum->rowPx/8f
                else->0f
            }
            if(speed!=0f) dragOffset=(dragOffset+listState.scrollBy(speed)).coerceIn(minimum,maximum)
        }
    }
    val dragTarget = if (dragFrom < 0) -1 else (dragFrom + (dragOffset / rowPx).roundToInt()).coerceIn(0, (order.size - 1).coerceAtLeast(0))

    LazyColumn(modifier.testTag("queue_list"), state=listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(entries, key = { _, (_, e) -> e.key }) { pos, (idx, entry) ->
            val container=LocalPinnableContainer.current
            var pin by remember(entry.key) { mutableStateOf<PinnableContainer.PinnedHandle?>(null) }
            DisposableEffect(entry.key) { onDispose { pin?.release();pin=null } }
            val isDragged = pos == dragFrom
            val shift = when {
                dragFrom < 0 || isDragged -> 0f
                dragFrom < dragTarget && pos in (dragFrom + 1)..dragTarget -> -rowPx
                dragTarget < dragFrom && pos in dragTarget until dragFrom -> rowPx
                else -> 0f
            }
            // Animate absolute row coordinates only during a manual gesture.
            // On commit, the new layout position already equals the preview;
            // subtracting it avoids applying the movement twice.
            val absoluteY by animateFloatAsState(pos*rowPx+(if(isDragged) dragOffset else shift),
                if(isDragged || (dragFrom<0 && !settling)) snap() else tween(160),label="manual_row")
            QueueRow(
                entry = entry,
                height = rowHeight,
                dragging = isDragged,
                current = entry.key==currentKey,
                showRemove = showRemove,
                playable = playable,
                modifier = Modifier
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = absoluteY-pos*rowPx
                        shadowElevation = if (isDragged) 18f else 0f
                    }.testTag("queue_row_${entry.key}"),
                onClick = { onJump(idx) },
                onLongClick = if(!playable || (reorderableKeys!=null && entry.key !in reorderableKeys)) null else ({
                    if (pos > 0) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val first=entries.indexOfFirst { reorderableKeys==null || it.second.key in reorderableKeys }
                        if(first>=0 && pos!=first) onReorder(pos, first, keys)
                    }
                    Unit
                }),
                onRemove = { onRemove(idx) },
                handle = Modifier.testTag("queue_grip_${entry.key}").pointerInput(entry.key, keys) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            pin?.release();pin=container?.pin()
                            dragFrom = pos
                            settling = false
                            dragOffset = 0f
                            pointerY=(listState.layoutInfo.visibleItemsInfo.firstOrNull{it.key==entry.key}?.offset ?: 0)+rowPx/2f
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = {
                            pin?.release();pin=null
                            settling = true
                            val from = dragFrom
                            val to = (from + (dragOffset / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
                            if (from >= 0 && to != from && (latestAllowed==null ||
                                (entries[from].second.key in latestAllowed!! && entries[to].second.key in latestAllowed!!))) latestReorder(from, to, keys)
                            dragFrom = -1
                            dragOffset = 0f
                        },
                        onDragCancel = {
                            pin?.release();pin=null
                            settling = true
                            dragFrom = -1
                            dragOffset = 0f
                        },
                    ) { change, amount ->
                        change.consume()
                        pointerY+=amount.y
                        val before = (dragOffset / rowPx).roundToInt()
                        val allowed=order.indices.filter{latestAllowed==null || order[it].second.key in latestAllowed!!}
                        val min = ((allowed.firstOrNull() ?: pos)-pos) * rowPx
                        val max = ((allowed.lastOrNull() ?: pos)-pos) * rowPx
                        dragOffset = (dragOffset + amount.y).coerceIn(min, max)
                        if ((dragOffset / rowPx).roundToInt() != before) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
                showHandle = reorderableKeys==null || entry.key in reorderableKeys,
            )
        }
        footer?.invoke(this)
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    height: androidx.compose.ui.unit.Dp,
    dragging: Boolean,
    current: Boolean,
    showRemove: Boolean,
    playable: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onRemove: () -> Unit,
    handle: Modifier,
    showHandle: Boolean,
) {
    val background by animateColorAsState(if(dragging) OndaColors.Surface2 else if(current) OndaColors.Accent.copy(alpha=0.10f) else Color.Transparent,label="queue_current")
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .semantics { selected=current || dragging }
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Only the song body owns the play-next shortcut. A long press on the
        // grip must not also reorder the queue before its drag has finished.
        Row(Modifier.weight(1f).fillMaxHeight()
            .then(if(playable) Modifier.combinedClickable(onClick = onClick, onLongClickLabel = "Tocar a seguir", onLongClick = onLongClick) else Modifier),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(entry.cover, Modifier.size(48.dp), RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(entry.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if(current) Icon(OndaIcons.Wave,"Música atual",Modifier.size(18.dp),tint=OndaColors.Accent)
        }
        if(showRemove) CircleButton(OndaIcons.Close, "Tirar da fila", onRemove, background = Color.Transparent, border = false, tint = OndaColors.Muted, iconSize = 16.dp)
        if (showHandle) {
            Box(handle.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(OndaIcons.Grip, "Segure e arraste para mudar a ordem", Modifier.size(18.dp), tint = OndaColors.Soft)
            }
        } else Spacer(Modifier.width(44.dp))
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


// ───────────────────────── Onda Flow na fila ─────────────────────────

/** A seção das sugestões: separada, discreta, e com controle total do usuário. */
private fun LazyListScope.flowQueueSection(entries: List<Pair<Int, QueueEntry>>, flow: FlowState) {
    item(key = "flow_header") {
        Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp).testTag("flow_header")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(OndaColors.Accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(OndaIcons.Wave, null, Modifier.size(16.dp), tint = OndaColors.Accent)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Onda Flow", style = OndaType.CardTitle)
                    Text(flowStatus(flow, entries.size), style = OndaType.Tiny, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (flow.enabled) {
                    CircleButton(
                        OndaIcons.Refresh, "Trocar sugestões", { OndaFlow.refreshSuggestions() },
                        size = 40.dp, iconSize = 16.dp, background = Color(0x14FFFFFF),
                        tint = if (flow.generating) OndaColors.Faint else OndaColors.Soft,
                    )
                }
                OndaSwitch(flow.enabled, { OndaFlow.setEnabled(it) })
            }
        }
    }
    items(entries.size, key = { "flow_${entries[it].second.key}" }) { i ->
        val (idx, entry) = entries[i]
        FlowQueueRow(entry, onPlay = { Playback.jumpTo(idx) })
    }
    if (flow.enabled && flow.generating && entries.isEmpty()) {
        item(key = "flow_loading") {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                repeat(3) { FlowSkeletonRow() }
            }
        }
    }
}

private fun flowStatus(flow: FlowState, pending: Int): String = when {
    !flow.enabled -> "Desligado. A música para quando sua fila acabar."
    flow.generating && pending == 0 -> "Preparando sugestões a partir de “${flow.seedTitle.orEmpty()}”…"
    pending > 0 -> "${plural(pending, "sugestão", "sugestões")} depois das suas escolhas"
    flow.exhausted && (FlowSource.RELATED in flow.failedSources) -> "Sem conexão com o catálogo agora. Toque em trocar para tentar de novo."
    flow.exhausted -> "Nenhuma sugestão confiável para esta música."
    flow.pendingManual > 1 -> "As sugestões chegam quando suas escolhas estiverem acabando."
    else -> "Continua tocando músicas parecidas quando sua fila acabar."
}

@Composable
private fun FlowQueueRow(entry: QueueEntry, onPlay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onPlay)
            .testTag("flow_row_${entry.key}").padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Cover(entry.cover, Modifier.size(44.dp), RoundedCornerShape(12.dp))
            // Marca discreta: um ponto da cor do Onda no canto da capa.
            Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(RoundedCornerShape(50)).background(OndaColors.Bg).padding(2.dp)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(50)).background(OndaColors.Accent))
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(entry.title, style = OndaType.Body.copy(color = OndaColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleButton(OndaIcons.Plus, "Manter na fila", { OndaFlow.keepSuggestion(entry.key) }, background = Color.Transparent, border = false, tint = OndaColors.Soft, iconSize = 16.dp)
        CircleButton(OndaIcons.Close, "Remover sugestão", { OndaFlow.removeSuggestion(entry.key) }, background = Color.Transparent, border = false, tint = OndaColors.Muted, iconSize = 16.dp)
    }
}

@Composable
internal fun FlowSkeletonRow() {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x14FFFFFF)))
        Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(160.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x14FFFFFF)))
            Box(Modifier.width(96.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x0FFFFFFF)))
        }
    }
}
