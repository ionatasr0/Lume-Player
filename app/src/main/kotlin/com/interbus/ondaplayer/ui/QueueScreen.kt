package com.interbus.ondaplayer.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.playback.OndaPlayer
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueEntry

/** A fila de volta: tocando agora, "A seguir" com origem e duração, arrastar para reordenar. */
@Composable
fun QueueScreen(lib: Library?, onClose: () -> Unit) {
    val now = Playback.now ?: return
    val listState = rememberLazyListState()
    val order = now.upcoming
    val upcomingEntries = order.mapNotNull { idx -> now.queue.getOrNull(idx)?.let { idx to it } }
    val totalMs = upcomingEntries.sumOf { (_, e) -> e.id?.let { lib?.byId?.get(it)?.durationMs } ?: 0L }

    var dragging by remember { mutableStateOf(false) }
    var dropHot by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(DarkColors.Bg)) {
        BlurredBackdrop(now.albumId, now.id ?: 0L, Modifier.fillMaxSize(), radius = 110.dp, alpha = 0.7f)
        Box(Modifier.fillMaxSize().background(if (PlayerInk.retro) SolidColor(DarkColors.Bg) else Brush.verticalGradient(0f to Color(0x990B0B0A), 0.4f to Color(0xE60B0B0A), 1f to DarkColors.Bg)))

        // Deitado: o "Tocando agora" e os controles à esquerda, a lista "A seguir" à direita (como no artefato).
        val land = isLandscape
        val panel: @Composable ColumnScope.() -> Unit = {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                if (PlayerInk.retro) GlassCircle(OndaIcons.ChevronDown, "Voltar ao player", onClose)
                else IconAction(OndaIcons.ChevronDown, "Voltar ao player", onClose, tint = DarkColors.Text)
                Text("Fila", style = PlayerType.Title.copy(fontSize = 26.sp), modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Box(
                    Modifier.height(44.dp).clip(newCorner(OndaShapes.control, 22.dp)).background(PlayerInk.on(0.08f))
                        .then(if (PlayerInk.retro) Modifier.border(1.dp, PlayerInk.on(0.1f), RoundedCornerShape(22.dp)) else Modifier)
                        .clickable(enabled = order.isNotEmpty(), role = Role.Button, onClickLabel = "Tirar da fila as músicas que vêm a seguir") { Playback.clearUpcoming() }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Limpar", style = PlayerType.Button.copy(fontSize = PlayerType.Small.fontSize, color = if (order.isNotEmpty()) DarkColors.Text else DarkColors.Faint))
                }
            }

            // Tocando agora. Também é alvo de soltar: arrastar uma música da fila até aqui toca ela na hora.
            val cardBg by androidx.compose.animation.animateColorAsState(if (dropHot) DarkColors.Accent.copy(alpha = 0.16f) else PlayerInk.on(0.12f), label = "nowBg")
            val cardLine by androidx.compose.animation.animateColorAsState(
                when { dropHot -> DarkColors.Accent; dragging -> PlayerInk.on(0.25f); else -> Color.Transparent }, label = "nowLine",
            )
            val cardScale by androidx.compose.animation.core.animateFloatAsState(if (dropHot) 1.02f else 1f, label = "nowScale")
            val cardShape = newCorner(OndaShapes.card, 24.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 88.dp)
                    .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
                    .clip(cardShape).background(cardBg)
                    .border(1.dp, cardLine, cardShape)
                    .padding(start = 12.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(now.albumId, Modifier.size(62.dp), newCorner(OndaShapes.coverSmall, 16.dp), now.id ?: 0L)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    val state = when { dropHot -> "Solte para tocar agora"; dragging -> "Arraste até aqui"; else -> "Tocando agora" }
                    Text(
                        if (PlayerInk.retro) state.uppercase() else state,
                        style = (if (PlayerInk.retro) PlayerType.Label else PlayerType.Tiny).copy(fontSize = PlayerType.Tiny.fontSize * 0.92f, color = if (dropHot || !dragging) DarkColors.Accent else PlayerInk.on(0.78f)),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(now.title, style = PlayerType.CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(now.artist, style = PlayerType.Small.copy(color = PlayerInk.on(0.78f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(if (now.isPlaying) OndaIcons.Wave else OndaIcons.Pause, null, Modifier.size(20.dp), tint = DarkColors.Accent)
            }

            // A seguir
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("A seguir", style = PlayerType.Title.copy(fontSize = 21.sp))
                    val meta = listOfNotNull(
                        Playback.origin.takeIf { it.isNotBlank() }?.let { "de $it" },
                        plural(order.size, "faixa", "faixas"),
                        totalMs.takeIf { it > 0 }?.let { formatLong(it) },
                    ).joinToString(" · ")
                    Text(meta, style = PlayerType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                QueueToggle(OndaIcons.Shuffle, "Aleatório", now.shuffle) { Playback.toggleShuffle() }
                Spacer(Modifier.width(8.dp))
                QueueToggle(
                    if (now.repeatMode == OndaPlayer.REPEAT_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                    if (now.repeatMode == OndaPlayer.REPEAT_ONE) "Repetir faixa" else "Repetir fila",
                    now.repeatMode != OndaPlayer.REPEAT_OFF,
                ) { Playback.cycleRepeat() }
            }
            if (order.size > 1) {
                Text("Segure ⠿ e arraste para mudar a ordem, ou até Tocando agora para tocar na hora. Toque longo: tocar a seguir.", style = PlayerType.Tiny, modifier = Modifier.padding(bottom = 6.dp))
            }

            if (order.isEmpty()) {
                Text(
                    "A fila está vazia. Use “Tocar a seguir” ou “Adicionar à fila” no menu ⋮ de qualquer música.",
                    style = PlayerType.Small, modifier = Modifier.padding(vertical = 24.dp),
                )
            }

        }
        val list: @Composable (Modifier) -> Unit = { m ->
            QueueDragList(
                upcomingEntries, m, Playback::jumpTo, Playback::removeAt,
                currentKey = null, reorderableKeys = null, listState = listState,
                showRemove = true, playable = true, footer = null,
                onReorder = { from, to, expected -> Playback.reorderUpcoming(from, to, expected) },
                onDropPlay = { pos -> Playback.playUpcomingNow(pos) },
                onOverNowPlaying = { dropHot = it },
                onDraggingChange = { dragging = it },
            )
        }
        if (land) {
            Row(Modifier.fillMaxSize().statusBarsPadding().then(SideInsets).padding(horizontal = 16.dp)) {
                Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).navigationBarsPadding()) { panel() }
                Spacer(Modifier.width(18.dp))
                list(Modifier.weight(0.58f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
                panel()
                list(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun QueueRow(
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
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(newCorner(OndaShapes.control, 16.dp))
            .background(if (dragging) DarkColors.Surface2 else Color.Transparent)
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight().then(
                if (playable) Modifier.combinedClickable(
                    onClick = onClick, onLongClickLabel = "Tocar a seguir", onLongClick = onLongClick,
                ) else Modifier,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(entry.albumId, Modifier.size(48.dp), OndaShapes.coverSmall, entry.id ?: 0L)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(entry.title, style = PlayerType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.artist, style = PlayerType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (current) Icon(OndaIcons.Wave, "Música atual", Modifier.size(18.dp), tint = DarkColors.Accent)
        }
        if (showRemove) CircleButton(OndaIcons.Close, "Tirar da fila", onRemove, background = Color.Transparent, border = false, tint = DarkColors.Muted, iconSize = 16.dp)
        if (showHandle) {
            Box(handle.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(OndaIcons.Grip, "Segure e arraste para mudar a ordem", Modifier.size(18.dp), tint = DarkColors.Soft)
            }
        }
    }
}

@Composable
private fun QueueToggle(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    CircleButton(
        icon, label, onClick,
        size = if (PlayerInk.retro) 40.dp else 44.dp, iconSize = 18.dp,
        background = if (on) DarkColors.Accent.copy(alpha = 0.18f) else PlayerInk.on(0.08f),
        tint = if (on) DarkColors.Accent else DarkColors.Soft,
    )
}
