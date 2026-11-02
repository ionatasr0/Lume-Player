package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.motionEventSpy
import android.view.MotionEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import kotlin.math.min
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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

            QueueUpcomingList(upcomingEntries,Modifier.weight(1f),Playback::jumpTo,Playback::removeAt) {from,to,keys->
                Playback.reorderUpcoming(from,to,keys)
            }
        }
    }
}

private data class QueueDrag(
    val from:Int,val entry:QueueEntry,val startY:Float,val fingerY:Float,val grab:Float,val scroll:Float=0f,
) {val delta get()=fingerY-startY+scroll}

/** Stable viewport gesture detector + independent dragged row: scrolling never disposes the gesture. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun QueueUpcomingList(
    entries:List<Pair<Int,QueueEntry>>,
    modifier:Modifier=Modifier,
    onJump:(Int)->Unit,
    onRemove:(Int)->Unit,
    onReorder:(Int,Int,List<String>)->Unit,
) {
    val haptics=LocalHapticFeedback.current
    val density=LocalDensity.current
    val rowHeight=68.dp
    val rowPx=with(density){rowHeight.toPx()}
    val gripPx=with(density){44.dp.toPx()}
    val edgePx=with(density){64.dp.toPx()}
    val maxSpeed=with(density){480.dp.toPx()}
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
    val keys=remember(entries){entries.map{it.second.key}}
    val state=rememberLazyListState()
    var drag by remember(keys){mutableStateOf<QueueDrag?>(null)}
    val target=drag?.let{QueueDragGeometry.target(it.from,it.delta,rowPx,entries.size)} ?: -1
    val velocity=drag?.let{QueueDragGeometry.edgeVelocity(it.fingerY,state.layoutInfo.viewportSize.height.toFloat(),edgePx,maxSpeed)} ?: 0f
    LaunchedEffect(drag?.entry?.key,velocity) {
        if(drag==null || velocity==0f)return@LaunchedEffect
        var previous=withFrameNanos{it}
        while(drag!=null) {
            val now=withFrameNanos{it}
            val seconds=((now-previous).coerceIn(0,32_000_000))/1_000_000_000f
            previous=now
            val moved=state.scrollBy(velocity*seconds)
            if(moved==0f)break
            drag=drag?.let{it.copy(scroll=it.scroll+moved)}
        }
    }
    LaunchedEffect(drag?.entry?.key,target) {
        if(drag!=null && target!=drag?.from)haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    Box(modifier.clipToBounds().testTag("queue_list")
        .motionEventSpy {if(it.actionMasked==MotionEvent.ACTION_CANCEL)drag=null}
        .pointerInput(keys,rowPx,rtl) {
        if(entries.size<2)return@pointerInput
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false)
            if(if(rtl)down.position.x>gripPx else down.position.x<size.width-gripPx)return@awaitEachGesture
            val item=state.layoutInfo.visibleItemsInfo.firstOrNull{down.position.y>=it.offset && down.position.y<it.offset+it.size} ?: return@awaitEachGesture
            val held=awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val entry=entries.getOrNull(item.index)?.second ?: return@awaitEachGesture
            drag=QueueDrag(item.index,entry,held.position.y,held.position.y,held.position.y-item.offset)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            try {
                while(true) {
                    // Consume before LazyColumn's scrolling detector; its normal scroll remains available outside a drag.
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    val change=event.changes.firstOrNull{it.id==held.id} ?: break
                    if(!change.pressed) {
                        // A cancellation can surface as a consumed release: only a real Main-pass up commits.
                        val release=awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull{it.id==held.id}
                        if(release==null || release.isConsumed){drag=null;break}
                        release.consume()
                        val drop=drag;drag=null
                        if(drop!=null) {
                            val to=QueueDragGeometry.target(drop.from,drop.delta,rowPx,entries.size)
                            if(to!=drop.from)onReorder(drop.from,to,keys)
                        }
                        break
                    }
                    change.consume()
                    drag=drag?.copy(fingerY=change.position.y)
                }
            } finally {drag=null}
        }
    }) {
        LazyColumn(Modifier.fillMaxSize().testTag("queue_rows"),state=state,userScrollEnabled=drag==null,contentPadding=PaddingValues(bottom=24.dp)) {
            itemsIndexed(entries,key={_,pair->pair.second.key}) {pos,(index,entry)->
                val active=entry.key==drag?.entry?.key
                val from=drag?.from ?: -1
                val shift=when {
                    from<0 || active -> 0f
                    from<target && pos in from+1..target -> -rowPx
                    target<from && pos in target until from -> rowPx
                    else -> 0f
                }
                val animated by animateFloatAsState(shift,tween(160),label="queue_shift")
                QueueRow(entry,rowHeight,false,Modifier.animateItem()
                    .graphicsLayer{translationY=if(drag==null)0f else animated}
                    .alpha(if(active)0f else 1f)
                    .testTag(if(active)"queue_placeholder_${entry.key}" else "queue_row_${entry.key}"),
                    {onJump(index)}, {if(pos>0)onReorder(pos,0,keys)}, {onRemove(index)},
                    Modifier.testTag("queue_grip_${entry.key}"),entries.size>1 && !active)
            }
        }
        drag?.let { active ->
            QueueRow(active.entry,rowHeight,true,Modifier.fillMaxWidth()
                .offset{IntOffset(0,(active.fingerY-active.grab).roundToInt())}
                .zIndex(2f).graphicsLayer{shadowElevation=18f}
                .clearAndSetSemantics{testTag="queue_row_${active.entry.key}"},
                {},{},{},Modifier.testTag("queue_grip_${active.entry.key}"),true)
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
