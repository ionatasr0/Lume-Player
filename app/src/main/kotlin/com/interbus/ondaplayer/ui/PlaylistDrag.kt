package com.interbus.ondaplayer.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import kotlin.math.roundToInt

/** O que está sendo arrastado (uma faixa da biblioteca). */
class DragItem(val id: Long, val title: String, val artist: String, val albumId: Long) {
    constructor(t: Track) : this(t.id, t.title, t.artist, t.albumId)
}

/**
 * Arrastar uma faixa até a aba Playlists: segurar e mexer o dedo solta uma "sombra" da faixa no dedo
 * (quadradinha nas grades, em linha nas listas); ao chegar na aba Playlists abre uma bandeja com as
 * playlists e "Nova playlist"; soltar em cima de uma delas adiciona. Segurar sem mexer continua
 * abrindo o menu da faixa, como antes.
 */
object PlaylistDrag {
    const val NEW = -1L

    var item by mutableStateOf<DragItem?>(null)
    var square by mutableStateOf(false)
    var pos by mutableStateOf(Offset.Zero)
    var ghostW by mutableFloatStateOf(0f)
    var ghostH by mutableFloatStateOf(0f)
    var trayOpen by mutableStateOf(false)
    var hoverId by mutableStateOf<Long?>(null)
    var pendingNew by mutableStateOf<DragItem?>(null)

    /** Área da aba Playlists na janela. Nulo quando a aba não existe: a bandeja abre direto. */
    var tabBounds: Rect? = null
    var trayBounds: Rect? = null
    val chipBounds = HashMap<Long, Rect>()

    fun begin(i: DragItem, asSquare: Boolean, at: Offset, w: Float, h: Float) {
        item = i
        square = asSquare
        ghostW = w
        ghostH = h
        trayOpen = false
        hoverId = null
        move(at)
    }

    fun move(p: Offset) {
        pos = p
        val tab = tabBounds
        if (tab == null || tab.contains(p)) {
            trayOpen = true
        } else if (trayOpen) {
            // A zona da bandeja vai até a aba, para o dedo poder subir sem a bandeja fechar no caminho.
            val t = trayBounds
            val zone = t?.let { Rect(it.left - 24f, it.top - 24f, it.right + 24f, maxOf(it.bottom, tab.top)) }
            if (zone == null || !zone.contains(p)) trayOpen = false
        }
        hoverId = if (trayOpen) chipBounds.entries.firstOrNull { it.value.contains(p) }?.key else null
    }

    private fun reset() {
        item = null
        trayOpen = false
        hoverId = null
        chipBounds.clear()
        trayBounds = null
    }

    fun cancel() = reset()

    fun drop() {
        val i = item
        val target = hoverId
        reset()
        if (i == null || target == null) return
        if (target == NEW) {
            pendingNew = i
            return
        }
        val p = UserStore.data.value.playlists.firstOrNull { it.id == target } ?: return
        if (i.id in p.trackIds) {
            Notice.show("“${i.title}” já está em “${p.name}”.")
        } else {
            UserStore.addToPlaylist(target, i.id)
            Notice.show("Adicionada a “${p.name}”.")
        }
    }
}

/**
 * Faz o elemento começar um arraste de playlist ao segurar e mexer. [onHold] roda quando a pessoa
 * segura e solta sem mexer (abrir o menu da faixa). Deve vir DEPOIS do clickable do elemento.
 */
fun Modifier.playlistDragSource(item: DragItem?, square: Boolean, onHold: () -> Unit = {}): Modifier {
    if (item == null) return this
    return longPressDragSource(
        key = item.id, square = square,
        onStart = { at, w, h -> PlaylistDrag.begin(item, square, at, w, h) },
        onMove = { PlaylistDrag.move(it) },
        onDrop = { PlaylistDrag.drop() },
        onCancel = { PlaylistDrag.cancel() },
        onHold = onHold,
    )
}

/**
 * Segurar e mexer começa o arraste ([onStart] já com a posição na janela e o tamanho da sombra);
 * segurar e soltar sem mexer chama [onHold]. As posições são sempre em coordenadas da janela.
 */
fun Modifier.longPressDragSource(
    key: Any,
    square: Boolean,
    onStart: (at: Offset, w: Float, h: Float) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onHold: () -> Unit = {},
): Modifier = composed {
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    val cancel by rememberUpdatedState(onCancel)
    val hold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    // Guardado fora do estado do Compose: isto muda a cada quadro da rolagem e ninguém redesenha por causa dele.
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    this
        .onPlaced { coords[0] = it }
        .pointerInput(key, square) {
            var moved = 0f
            var started = false
            val slop = viewConfiguration.touchSlop * 1.5f
            val maxRow = 340.dp.toPx()
            val maxSquare = 150.dp.toPx()
            detectDragGesturesAfterLongPress(
                onDragStart = {
                    moved = 0f
                    started = false
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDrag = { change, amount ->
                    change.consume()
                    moved += amount.getDistance()
                    val c = coords[0]
                    if (c != null && c.isAttached) {
                        val root = c.localToRoot(change.position)
                        if (!started && moved > slop) {
                            started = true
                            val w = if (square) size.width.toFloat().coerceAtMost(maxSquare) else size.width.toFloat().coerceAtMost(maxRow)
                            val h = if (square) w else size.height.toFloat()
                            start(root, w, h)
                        } else if (started) {
                            move(root)
                        }
                    }
                },
                onDragEnd = {
                    if (started) drop() else hold()
                    started = false
                },
                onDragCancel = {
                    if (started) cancel()
                    started = false
                },
            )
        }
}

/** Camada por cima de tudo: a sombra da faixa no dedo, a bandeja de playlists e o nome da nova. */
@Composable
fun PlaylistDragOverlay() {
    val user by UserStore.data.collectAsState()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val item = PlaylistDrag.item

    LaunchedEffect(PlaylistDrag.hoverId) {
        if (PlaylistDrag.hoverId != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    if (item != null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val rootW = constraints.maxWidth.toFloat()
            val rootH = constraints.maxHeight.toFloat()

            if (PlaylistDrag.trayOpen) {
                val trayW = 236.dp
                val widthPx = with(density) { trayW.toPx() }
                val gap = with(density) { 8.dp.toPx() }
                val tab = PlaylistDrag.tabBounds
                val cx = (tab?.center?.x ?: (rootW / 2)).coerceIn(widthPx / 2 + gap, rootW - widthPx / 2 - gap)
                val lift = if (tab != null) rootH - tab.top + gap else with(density) { 200.dp.toPx() }
                val shape = RoundedCornerShape(24.dp)
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset { IntOffset((cx - widthPx / 2).roundToInt(), -lift.roundToInt()) }
                        .width(trayW)
                        .onGloballyPositioned { PlaylistDrag.trayBounds = it.boundsInRoot() }
                        .clip(shape).background(OndaColors.Float).border(1.dp, OndaColors.Line, shape)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Soltar numa playlist", style = OndaType.Tiny, modifier = Modifier.padding(start = 8.dp, bottom = 2.dp))
                    user.playlists.takeLast(5).forEach { p ->
                        TrayChip(p.id, p.name, null, if (item.id in p.trackIds) "já está" else "${p.trackIds.size}")
                    }
                    TrayChip(PlaylistDrag.NEW, "Nova playlist", OndaIcons.Plus, null)
                }
            }

            // A sombra da faixa: quadradinha nas grades, em linha nas listas, centrada no dedo.
            val gw = with(density) { PlaylistDrag.ghostW.toDp() }
            val gh = with(density) { PlaylistDrag.ghostH.toDp() }
            Column(
                Modifier
                    .offset { IntOffset((PlaylistDrag.pos.x - PlaylistDrag.ghostW / 2).roundToInt(), (PlaylistDrag.pos.y - PlaylistDrag.ghostH / 2).roundToInt()) }
                    .size(gw, gh)
                    .graphicsLayer { scaleX = 1.06f; scaleY = 1.06f; alpha = 0.96f },
            ) {
                if (PlaylistDrag.square) {
                    Cover(item.albumId, Modifier.fillMaxSize(), RoundedCornerShape(if (gw < 100.dp) 12.dp else 18.dp), item.id)
                } else {
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        Modifier.fillMaxSize().clip(shape).background(OndaColors.Surface2).border(1.dp, OndaColors.Line, shape).padding(start = 8.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Cover(item.albumId, Modifier.size(42.dp), RoundedCornerShape(12.dp), item.id)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }

    PlaylistDrag.pendingNew?.let { i ->
        NameDialog(
            "Nova playlist", "",
            onDismiss = { PlaylistDrag.pendingNew = null },
            onConfirm = { name ->
                val id = UserStore.createPlaylist(name, i.id)
                val made = UserStore.data.value.playlists.firstOrNull { it.id == id }?.name ?: name.trim().ifEmpty { "Nova playlist" }
                Notice.show("Criada “$made” com “${i.title}”.")
                PlaylistDrag.pendingNew = null
            },
        )
    }
}

@Composable
private fun TrayChip(id: Long, name: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, note: String?) {
    val hover = PlaylistDrag.hoverId == id
    val shape = RoundedCornerShape(16.dp)
    DisposableEffect(id) { onDispose { PlaylistDrag.chipBounds.remove(id) } }
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(shape)
            .background(if (hover) OndaColors.Accent else OndaColors.Surface2)
            .onGloballyPositioned { PlaylistDrag.chipBounds[id] = it.boundsInRoot() }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (hover) OndaColors.AccentInk else OndaColors.AccentOnBg)
            androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
        }
        Text(
            name, style = OndaType.Body.copy(color = if (hover) OndaColors.AccentInk else OndaColors.Text),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (note != null) Text(note, style = OndaType.Tiny.copy(color = if (hover) OndaColors.AccentInk else OndaColors.Muted), modifier = Modifier.padding(start = 8.dp))
    }
}
