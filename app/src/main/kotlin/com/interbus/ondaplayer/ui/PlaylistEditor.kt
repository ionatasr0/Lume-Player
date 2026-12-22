package com.interbus.ondaplayer.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.interbus.ondaplayer.data.PlaylistCovers
import com.interbus.ondaplayer.data.PlaylistFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore
import kotlin.math.roundToInt

private enum class AddMode(val label: String) { Musicas("Músicas"), Albuns("Álbuns"), Pastas("Pastas"), Artistas("Artistas") }

/** Uma linha (ou quadradinho) da gaveta: uma música, um álbum, uma pasta ou um artista. */
private class Pick(
    val key: String,
    val title: String,
    val sub: String?,
    val albumId: Long,
    val coverTrack: Long,
    val ids: List<Long>,
    val icon: ImageVector?,
    val round: Boolean = false,
)

/**
 * Estado e regras do arraste dentro do editor: da gaveta para a playlist (adiciona onde soltar),
 * dentro da playlist (reordena) e da playlist para a gaveta (tira). Posições em coordenadas da janela.
 */
private class EditorController(val chosen: SnapshotStateList<Long>) {
    var ids by mutableStateOf<List<Long>>(emptyList())
    var from by mutableIntStateOf(-1)
    var albumId by mutableLongStateOf(0L)
    var coverTrack by mutableLongStateOf(0L)
    var label by mutableStateOf("")
    var square by mutableStateOf(false)
    var w by mutableFloatStateOf(0f)
    var h by mutableFloatStateOf(0f)
    var pos by mutableStateOf(Offset.Zero)
    var line by mutableStateOf<Rect?>(null)
    var overDrawer by mutableStateOf(false)
    var origin by mutableStateOf(Offset.Zero)
    var insertAt = -1

    var listBounds: Rect? = null
    var drawerBounds: Rect? = null
    var grid = false
    var density = 1f
    var listState: LazyListState? = null
    var gridState: LazyGridState? = null

    val active: Boolean get() = ids.isNotEmpty()

    fun reset() {
        ids = emptyList()
        from = -1
        line = null
        overDrawer = false
        insertAt = -1
    }

    fun remove(i: Int) {
        if (i !in chosen.indices) return
        val id = chosen.removeAt(i)
        Notice.show("Tirada da playlist.", "Desfazer") {
            if (id !in chosen) chosen.add(i.coerceIn(0, chosen.size), id)
        }
    }

    private fun hover(p: Offset) {
        pos = p
        val dr = drawerBounds
        overDrawer = dr != null && dr.contains(p)
        line = null
        insertAt = -1
        val lb = listBounds
        if (overDrawer || lb == null || !lb.contains(p)) return
        val local = p - lb.topLeft
        val d = 2f * density
        if (!grid) {
            val st = listState ?: return
            val infos = st.layoutInfo.visibleItemsInfo.filter { it.key is Long }
            var idx = chosen.size
            var y: Float? = infos.lastOrNull()?.let { (it.offset + it.size).toFloat() }
            for (info in infos) {
                val top = info.offset.toFloat()
                val bottom = top + info.size
                if (local.y < bottom) {
                    val i = chosen.indexOf(info.key as Long)
                    if (i < 0) continue
                    if (local.y < (top + bottom) / 2) { idx = i; y = top } else { idx = i + 1; y = bottom }
                    break
                }
            }
            insertAt = idx
            if (y != null) line = Rect(lb.left + 16f * density, lb.top + y - d, lb.right - 16f * density, lb.top + y + d)
        } else {
            val st = gridState ?: return
            val infos = st.layoutInfo.visibleItemsInfo.filter { it.key is Long }
            var idx = chosen.size
            for (info in infos) {
                val l = info.offset.x.toFloat()
                val t = info.offset.y.toFloat()
                val r = l + info.size.width
                val b = t + info.size.height
                if (local.x in l..r && local.y in t..b) {
                    val i = chosen.indexOf(info.key as Long)
                    if (i < 0) continue
                    val before = local.x < (l + r) / 2
                    idx = if (before) i else i + 1
                    val x = if (before) l else r
                    line = Rect(lb.left + x - d, lb.top + t, lb.left + x + d, lb.top + b)
                    break
                }
            }
            insertAt = idx
        }
    }

    private fun finish() {
        val moved = ids
        val at = insertAt
        val over = overDrawer
        val src = from
        reset()
        if (moved.isEmpty()) return
        if (src >= 0) {
            if (over) {
                remove(src)
            } else if (at >= 0) {
                val to = if (at > src) at - 1 else at
                if (to != src && src in chosen.indices) chosen.add(to.coerceIn(0, chosen.size - 1), chosen.removeAt(src))
            }
        } else if (at >= 0) {
            val fresh = moved.filter { it !in chosen }
            if (fresh.isEmpty()) {
                Notice.show("Já está na playlist.")
            } else {
                chosen.addAll(at.coerceIn(0, chosen.size), fresh)
            }
        }
    }

    /** Arraste (e, ao segurar sem mexer, [onHold]) para um item da gaveta ([fromIndex] = -1) ou da playlist. */
    fun source(
        itemIds: List<Long>, fromIndex: Int, cover: Long, coverTrackId: Long, name: String, asSquare: Boolean,
        onHold: () -> Unit = {},
    ): Modifier = Modifier.longPressDragSource(
        key = Pair(itemIds.firstOrNull(), fromIndex), square = asSquare,
        onStart = { at, gw, gh ->
            ids = itemIds
            from = fromIndex
            albumId = cover
            coverTrack = coverTrackId
            label = name
            square = asSquare
            w = gw
            h = gh
            hover(at)
        },
        onMove = { hover(it) },
        onDrop = { finish() },
        onCancel = { reset() },
        onHold = onHold,
    )
}

/**
 * Criar ou editar uma playlist em tela cheia. A playlist fica sempre à vista (em lista ou 4×4) e a
 * gaveta de baixo traz a biblioteca: toque para adicionar ou tirar, ou segure e arraste até o lugar
 * da playlist. Arrastar dentro da playlist reordena; arrastar de volta para a gaveta tira. [id] 0 = nova.
 */
@Composable
fun PlaylistEditorScreen(lib: Library, user: UserData, id: Long) {
    val nav = LocalNav.current
    val existing = user.playlists.firstOrNull { it.id == id }
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    val chosen = remember { mutableStateListOf<Long>().apply { addAll(existing?.trackIds.orEmpty().filter { it in lib.byId }) } }
    var gridView by rememberSaveable { mutableStateOf(false) }
    var drawerGrid by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(existing == null || existing.trackIds.isEmpty()) }
    var mode by rememberSaveable { mutableStateOf(AddMode.Musicas) }
    var query by rememberSaveable { mutableStateOf("") }
    var cover by rememberSaveable { mutableStateOf(existing?.cover) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val path = withContext(Dispatchers.IO) { PlaylistCovers.import(context, uri) }
            if (path == null) {
                Notice.show("Não consegui usar essa foto.")
            } else {
                // Uma foto escolhida agora e trocada de novo antes de salvar não fica sobrando.
                if (cover != existing?.cover) PlaylistCovers.delete(cover)
                cover = path
            }
        }
    }
    val fileSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = PlaylistFiles.toM3u8(
                com.interbus.ondaplayer.data.Playlist(existing?.id ?: 0L, name.trim().ifEmpty { "Playlist" }, chosen.toList(), existing?.missing.orEmpty()),
                lib,
            )
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
            }
            Notice.show(if (ok) "Playlist salva no arquivo." else "Não deu para salvar o arquivo.")
        }
    }
    val tracks = chosen.mapNotNull { lib.byId[it] }
    val chosenSet = chosen.toSet()

    val ctl = remember { EditorController(chosen) }
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    ctl.density = density.density
    ctl.grid = gridView
    ctl.listState = listState
    ctl.gridState = gridState

    // Reordenar pela alça: as linhas têm altura fixa, então dá para saber quando trocar.
    val rowH = 64.dp
    val rowPx = with(density) { rowH.toPx() }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }

    val land = isLandscape
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && existing != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = OndaColors.Surface2,
        title = { Text("Apagar \"${existing.name}\"?", style = OndaType.CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = { Text("Só a playlist some. As músicas continuam no aparelho e no Lume.", style = OndaType.Small) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                confirmDelete = false
                UserStore.deletePlaylist(existing.id)
                nav.back(); nav.back()
            }) { Text("Apagar", style = OndaType.Button.copy(color = DangerRed)) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", style = OndaType.Button) } },
    )

    val save = {
        val newId = UserStore.savePlaylist(existing?.id, name, chosen.toList(), cover)
        if (existing?.cover != null && existing.cover != cover) PlaylistCovers.delete(existing.cover)
        nav.back()
        if (existing == null) nav.open(Route.PlaylistR("u:$newId"))
    }

    val editorHead: @Composable () -> Unit = {
        BackHeader(if (existing == null) "Nova playlist" else "Editar playlist", nav.back) {
            if (existing != null) {
                Text(
                    "Apagar",
                    style = OndaType.Button.copy(color = DangerRed),
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { confirmDelete = true }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            PillButton(
                if (existing == null) "Criar" else "Salvar", if (existing == null) OndaIcons.Plus else null, save,
                Modifier.padding(start = 4.dp), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 40.dp,
            )
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp).enter(0), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(88.dp)) {
                Mosaic(
                    tracks, Modifier.fillMaxSize().then(if (OndaShapes.flat) Modifier.clip(OndaShapes.card) else Modifier.shadow(10.dp, RoundedCornerShape(14.dp)))
                        .clickable(onClickLabel = "Escolher foto da playlist") { photoPicker.launch("image/*") },
                    cover,
                )
                // Lápis: escolher foto. X: voltar para a capa em mosaico.
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp).size(30.dp).clip(CircleShape)
                        .background(OndaColors.Accent).clickable(onClickLabel = "Escolher foto da playlist") { photoPicker.launch("image/*") },
                    contentAlignment = Alignment.Center,
                ) { Icon(OndaIcons.Pencil, null, Modifier.size(15.dp), tint = OndaColors.AccentInk) }
                if (cover != null) Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(26.dp).clip(CircleShape)
                        .background(OndaColors.Surface2).oldOutline(CircleShape)
                        .clickable(onClickLabel = "Tirar a foto") {
                            if (cover != existing?.cover) PlaylistCovers.delete(cover)
                            cover = null
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(OndaIcons.Close, null, Modifier.size(12.dp), tint = OndaColors.Text) }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Box {
                    if (name.isEmpty()) Text("Nome da playlist", style = OndaType.Title.copy(color = OndaColors.Faint))
                    BasicTextField(
                        name, { name = it }, singleLine = true,
                        textStyle = OndaType.Title,
                        cursorBrush = SolidColor(OndaColors.AccentOnBg),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(OndaColors.Line))
                Text(
                    "${plural(tracks.size, "música", "músicas")} · ${formatLong(tracks.sumOf { it.durationMs })}",
                    style = OndaType.Tiny, modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Salvar a playlist num arquivo") {
                            val base = name.trim().ifEmpty { "Playlist" }.replace(Regex("[\\\\/:*?\"<>|]"), "-")
                            fileSaver.launch("$base.m3u8")
                        }
                        .padding(end = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(OndaIcons.Download, null, Modifier.size(16.dp), tint = OndaColors.AccentOnBg)
                    Text("Salvar na memória", style = OndaType.Small.copy(color = OndaColors.AccentOnBg), modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp).enter(1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ordenar:", style = OndaType.Tiny)
                Chip("Título", false) { val s = tracks.sortedBy { it.title.lowercase() }.map { it.id }; chosen.clear(); chosen.addAll(s) }
                Chip("Artista", false) { val s = tracks.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.trackNumber })).map { it.id }; chosen.clear(); chosen.addAll(s) }
                Chip("Inverter", false) { val s = chosen.reversed(); chosen.clear(); chosen.addAll(s) }
            }
            CircleButton(
                if (gridView) OndaIcons.Rows else OndaIcons.Grid,
                if (gridView) "Ver a playlist em lista" else "Ver a playlist em 4 por linha",
                { gridView = !gridView }, size = 40.dp, iconSize = 18.dp, modifier = Modifier.padding(start = 8.dp),
            )
        }
    }

    val emptyHint: @Composable () -> Unit = {
        Text(
            "Nenhuma música ainda. Abra a gaveta, toque ou arraste as músicas para cá.",
            style = OndaType.Small, modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
        )
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { ctl.origin = it.positionInRoot() }) {
        Row(Modifier.fillMaxSize().statusBarsPadding()) {
            if (land) Column(Modifier.weight(0.42f).fillMaxHeight().then(StartInsets).verticalScroll(rememberScrollState())) { editorHead() }
            BoxWithConstraints(Modifier.weight(if (land) 0.58f else 1f).fillMaxHeight()) {
                // Em cima do miniplayer e da barra do Android, não por baixo deles.
                val navBottom = maxOf(LocalDockSpace.current, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
                val closedH = 52.dp
                val openH = maxHeight * 0.6f
                val drawerH by animateDpAsState(if (open) openH else closedH, label = "drawerH")
                val bottomPad = drawerH + navBottom + 12.dp

                if (!gridView) {
                    LazyColumn(
                        Modifier.fillMaxSize().onGloballyPositioned { ctl.listBounds = it.boundsInRoot() },
                        state = listState,
                        contentPadding = PaddingValues(bottom = bottomPad),
                    ) {
                        if (!land) item(key = "head") { Column { editorHead() } }
                        if (tracks.isEmpty()) item(key = "empty") { emptyHint() }
                        items(tracks, key = { it.id }) { t ->
                            val idx = chosen.indexOf(t.id)
                            val isDragging = dragging == t.id
                            Row(
                                Modifier
                                    .then(if (isDragging) Modifier.zIndex(1f) else Modifier.animateItem())
                                    .graphicsLayer {
                                        translationY = if (isDragging) dragDy else 0f
                                        val k = if (isDragging) 1.02f else 1f
                                        scaleX = k; scaleY = k
                                        alpha = if (ctl.active && ctl.from == idx) 0.35f else 1f
                                    }
                                    .fillMaxWidth().height(rowH)
                                    .padding(horizontal = 12.dp, vertical = 3.dp)
                                    .clip(newCorner(OndaShapes.control, 16.dp))
                                    .background(if (isDragging) OndaColors.Surface2 else Color.Transparent)
                                    // Segurar e arrastar a linha: muda de lugar ou, solta na gaveta, sai da playlist.
                                    .then(ctl.source(listOf(t.id), idx, t.albumId, t.id, t.title, false))
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Alça: arraste para mudar a ordem.
                                Box(
                                    Modifier.size(36.dp).pointerInput(t.id) {
                                        detectVerticalDragGestures(
                                            onDragStart = { dragging = t.id; dragDy = 0f },
                                            onDragEnd = { dragging = null; dragDy = 0f },
                                            onDragCancel = { dragging = null; dragDy = 0f },
                                        ) { change, dy ->
                                            change.consume()
                                            dragDy += dy
                                            val i = chosen.indexOf(t.id)
                                            if (dragDy > rowPx / 2 && i < chosen.lastIndex) {
                                                chosen.add(i + 1, chosen.removeAt(i)); dragDy -= rowPx
                                            } else if (dragDy < -rowPx / 2 && i > 0) {
                                                chosen.add(i - 1, chosen.removeAt(i)); dragDy += rowPx
                                            }
                                        }
                                    },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(OndaIcons.Grip, "Arrastar para reordenar", Modifier.size(20.dp), tint = OndaColors.Muted) }
                                Cover(t.albumId, Modifier.size(44.dp), newCorner(OndaShapes.coverSmall, 10.dp), t.id)
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(t.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(t.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                CircleButton(OndaIcons.Close, "Tirar da playlist", { ctl.remove(chosen.indexOf(t.id)) }, size = 36.dp, iconSize = 16.dp, background = Color.Transparent, border = false, tint = OndaColors.Muted)
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.Fixed(4),
                        Modifier.fillMaxSize().onGloballyPositioned { ctl.listBounds = it.boundsInRoot() },
                        state = gridState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!land) item(key = "head", span = { GridItemSpan(maxLineSpan) }) { Column(Modifier.offsetOutdent()) { editorHead() } }
                        if (tracks.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { emptyHint() }
                        items(tracks, key = { it.id }) { t ->
                            val idx = chosen.indexOf(t.id)
                            Column(
                                Modifier.animateItem()
                                    .graphicsLayer { alpha = if (ctl.active && ctl.from == idx) 0.35f else 1f }
                                    .clip(RoundedCornerShape(12.dp))
                                    // Tocar tira da playlist; segurar e arrastar reordena ou devolve à gaveta.
                                    .clickable(onClickLabel = "Tirar da playlist") { ctl.remove(chosen.indexOf(t.id)) }
                                    .then(ctl.source(listOf(t.id), idx, t.albumId, t.id, t.title, true)),
                            ) {
                                Cover(t.albumId, Modifier.fillMaxWidth().aspectRatio(1f), OndaShapes.coverSmall, t.id)
                                Text(t.title, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
                            }
                        }
                    }
                }

                AddDrawer(
                    open = open, onOpen = { open = it }, height = drawerH, navBottom = navBottom,
                    lib = lib, chosenSet = chosenSet, mode = mode, onMode = { mode = it },
                    query = query, onQuery = { query = it }, grid = drawerGrid, onGrid = { drawerGrid = it },
                    ctl = ctl, count = tracks.size,
                    onTap = { p ->
                        val allIn = p.ids.all { it in chosenSet }
                        if (allIn) chosen.removeAll(p.ids.toSet())
                        else p.ids.forEach { if (it !in chosen) chosen.add(it) }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        // Linha de onde a faixa vai entrar, e a sombra da faixa no dedo (quadradinha nas grades).
        ctl.line?.let { r ->
            Box(
                Modifier
                    .offset { IntOffset((r.left - ctl.origin.x).roundToInt(), (r.top - ctl.origin.y).roundToInt()) }
                    .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    .clip(RoundedCornerShape(50)).background(OndaColors.Accent),
            )
        }
        if (ctl.active) {
            val gw = with(density) { ctl.w.toDp() }
            val gh = with(density) { ctl.h.toDp() }
            Box(
                Modifier
                    .offset { IntOffset((ctl.pos.x - ctl.origin.x - ctl.w / 2).roundToInt(), (ctl.pos.y - ctl.origin.y - ctl.h / 2).roundToInt()) }
                    .size(gw, gh)
                    .graphicsLayer { scaleX = 1.06f; scaleY = 1.06f; alpha = 0.96f },
            ) {
                if (ctl.square) {
                    Cover(ctl.albumId, Modifier.fillMaxSize(), newCorner(OndaShapes.coverSmall, if (gw < 100.dp) 12.dp else 18.dp), ctl.coverTrack)
                } else {
                    val shape = newCorner(OndaShapes.control, 16.dp)
                    Row(
                        Modifier.fillMaxSize().clip(shape).background(OndaColors.Surface2).oldOutline(shape).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(ctl.albumId, Modifier.size(42.dp), newCorner(OndaShapes.coverSmall, 10.dp), ctl.coverTrack)
                        Text(
                            if (ctl.ids.size > 1) "${ctl.label} · ${ctl.ids.size}" else ctl.label,
                            style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A grade que ocupa a largura toda mesmo dentro do espaçamento lateral do 4×4. */
private fun Modifier.offsetOutdent(): Modifier = this.layout { measurable, constraints ->
    val extra = 32.dp.roundToPx()
    val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, p.height) { p.placeRelative(-extra / 2, 0) }
}

/** A gaveta de baixo: puxe a alça para abrir ou fechar; dentro, busca, tipo (músicas, álbuns...) e lista ou 4×4. */
@Composable
private fun AddDrawer(
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    height: androidx.compose.ui.unit.Dp,
    navBottom: androidx.compose.ui.unit.Dp,
    lib: Library,
    chosenSet: Set<Long>,
    mode: AddMode,
    onMode: (AddMode) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    grid: Boolean,
    onGrid: (Boolean) -> Unit,
    ctl: EditorController,
    count: Int,
    onTap: (Pick) -> Unit,
    modifier: Modifier = Modifier,
) {
    val q = query.trim().lowercase()
    val picks = remember(lib, mode, q) {
        fun hit(vararg s: String) = q.isEmpty() || s.any { it.lowercase().contains(q) }
        when (mode) {
            AddMode.Musicas -> lib.tracks.filter { hit(it.title, it.artist, it.album) }.sortedBy { it.title.lowercase() }
                .map { Pick("t${it.id}", it.title, "${it.artist} · ${it.album}", it.albumId, it.id, listOf(it.id), null) }
            AddMode.Albuns -> lib.albums.filter { hit(it.title, it.artist) }.sortedBy { it.title.lowercase() }
                .map { Pick("a${it.id}", it.title, null, it.id, it.firstTrackId, it.tracks.map { t -> t.id }, null) }
            AddMode.Pastas -> lib.tracks.groupBy { it.folderPath }.entries.filter { (_, ts) -> hit(ts.first().folderName) }
                .sortedBy { it.value.first().folderName.lowercase() }
                .map { (path, ts) -> Pick("f$path", ts.first().folderName, null, ts.first().albumId, ts.first().id, ts.map { it.id }, OndaIcons.Folder) }
            AddMode.Artistas -> lib.tracks.groupBy { it.artist }.entries.filter { (a, _) -> hit(a) }.sortedBy { it.key.lowercase() }
                .map { (artist, ts) -> Pick("r$artist", artist, null, ts.first().albumId, ts.first().id, ts.map { it.id }, OndaIcons.Mic, round = true) }
        }
    }
    val canGrid = mode == AddMode.Musicas || mode == AddMode.Albuns
    val asGrid = grid && canGrid
    val removing = ctl.active && ctl.from >= 0 && ctl.overDrawer
    val top = if (OndaShapes.flat) 14.dp else 28.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top)

    Column(
        modifier.fillMaxWidth()
            .padding(bottom = navBottom)
            .onGloballyPositioned { ctl.drawerBounds = it.boundsInRoot() }
            .clip(shape).background(OndaColors.Surface)
            // Interface nova: o contorno só aparece ao soltar para tirar (e no Claro, para separar do fundo).
            .border(1.dp, if (removing) OndaColors.Accent else if (OndaShapes.flat && !OndaColors.isLight) Color.Transparent else OndaColors.Line, shape)
            .height(height),
    ) {
        // Alça: toque ou deslize para abrir e fechar.
        var acc by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier.fillMaxWidth().height(52.dp)
                .clickable(onClickLabel = if (open) "Fechar a gaveta" else "Abrir a gaveta") { onOpen(!open) }
                .pointerInput(open) {
                    detectVerticalDragGestures(
                        onDragStart = { acc = 0f },
                        onDragEnd = {
                            if (acc < -24.dp.toPx()) onOpen(true) else if (acc > 24.dp.toPx()) onOpen(false)
                            acc = 0f
                        },
                        onDragCancel = { acc = 0f },
                    ) { change, dy -> change.consume(); acc += dy }
                },
        ) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(width = 38.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(OndaColors.Faint))
            Row(Modifier.align(Alignment.Center).padding(start = 22.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (removing) "Solte aqui para tirar da playlist" else "Adicionar músicas",
                    style = OndaType.Body.copy(color = if (removing) OndaColors.AccentOnBg else OndaColors.Text),
                    modifier = Modifier.weight(1f),
                )
                Text("$count na playlist", style = OndaType.Tiny, modifier = Modifier.padding(end = 8.dp))
                Icon(OndaIcons.ChevronDown, null, Modifier.size(20.dp).rotate(if (open) 0f else 180f), tint = OndaColors.Muted)
            }
        }
        if (height > 140.dp) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).height(44.dp).clip(newCorner(OndaShapes.control, 22.dp)).background(OndaColors.Surface2).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Muted)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (query.isEmpty()) Text("Buscar na biblioteca", style = OndaType.Small)
                        BasicTextField(query, onQuery, singleLine = true, textStyle = OndaType.Body, cursorBrush = SolidColor(OndaColors.AccentOnBg), modifier = Modifier.fillMaxWidth())
                    }
                    if (query.isNotEmpty()) CircleButton(OndaIcons.Close, "Limpar", { onQuery("") }, size = 30.dp, iconSize = 14.dp, background = Color.Transparent, border = false)
                }
                if (canGrid) CircleButton(
                    if (asGrid) OndaIcons.Rows else OndaIcons.Grid,
                    if (asGrid) "Ver a gaveta em lista" else "Ver a gaveta em 4 por linha",
                    { onGrid(!grid) }, size = 44.dp, iconSize = 18.dp, modifier = Modifier.padding(start = 8.dp),
                )
            }
            Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddMode.entries.forEach { m -> Chip(m.label, mode == m) { onMode(m) } }
            }
            if (asGrid) {
                LazyVerticalGrid(
                    GridCells.Fixed(4), Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(picks, key = { it.key }) { p ->
                        val n = p.ids.count { it in chosenSet }
                        val full = n == p.ids.size && n > 0
                        Column(
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Checkbox) { onTap(p) }
                                .then(ctl.source(p.ids, -1, p.albumId, p.coverTrack, p.title, true)),
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(OndaShapes.coverSmall)) {
                                Cover(p.albumId, Modifier.fillMaxSize(), OndaShapes.coverSmall, p.coverTrack)
                                if (n > 0) Box(
                                    Modifier.fillMaxSize().background(OndaColors.Accent.copy(alpha = if (full) 0.55f else 0.3f)),
                                    contentAlignment = Alignment.Center,
                                ) { if (full) Icon(OndaIcons.Check, null, Modifier.size(22.dp), tint = OndaColors.AccentInk) }
                            }
                            Text(p.title, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(picks, key = { it.key }) { p ->
                        val n = p.ids.count { it in chosenSet }
                        val sub = p.sub ?: if (n > 0) "$n de ${p.ids.size}" else plural(p.ids.size, "música", "músicas")
                        PickRow(
                            title = p.title, subtitle = sub,
                            checked = n == p.ids.size && n > 0, partial = n in 1 until p.ids.size, onClick = { onTap(p) },
                            modifier = ctl.source(p.ids, -1, p.albumId, p.coverTrack, p.title, false),
                        ) {
                            if (p.icon == null) {
                                Cover(p.albumId, Modifier.size(44.dp), newCorner(OndaShapes.coverSmall, 10.dp), p.coverTrack)
                            } else {
                                Box(
                                    Modifier.size(44.dp).clip(if (p.round) CircleShape else newCorner(OndaShapes.coverSmall, 10.dp)).background(OndaColors.Surface2),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(p.icon, null, Modifier.size(20.dp), tint = OndaColors.AccentOnBg) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Linha da aba "Adicionar": capa à esquerda, nome e o marcador redondo à direita. */
@Composable
private fun PickRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onClick: () -> Unit,
    partial: Boolean = false,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Checkbox, onClick = onClick).then(modifier).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CheckDot(checked, partial)
    }
}

@Composable
private fun CheckDot(checked: Boolean, partial: Boolean) {
    val bg by animateColorAsState(if (checked || partial) OndaColors.Accent else Color.Transparent, label = "check")
    val ink = OndaColors.AccentInk
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(bg)
            .border(2.dp, if (checked || partial) Color.Transparent else OndaColors.Faint, CircleShape),
    ) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val w = 2.4.dp.toPx()
            if (checked) {
                drawLine(ink, Offset(size.width * 0.08f, size.height * 0.52f), Offset(size.width * 0.4f, size.height * 0.82f), w, StrokeCap.Round)
                drawLine(ink, Offset(size.width * 0.4f, size.height * 0.82f), Offset(size.width * 0.94f, size.height * 0.2f), w, StrokeCap.Round)
            } else if (partial) {
                drawLine(ink, Offset(size.width * 0.15f, size.height / 2), Offset(size.width * 0.85f, size.height / 2), w, StrokeCap.Round)
            }
        }
    }
}
