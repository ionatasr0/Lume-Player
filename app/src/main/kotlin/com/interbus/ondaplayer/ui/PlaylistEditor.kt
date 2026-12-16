package com.interbus.ondaplayer.ui

import com.interbus.ondaplayer.playback.Playback
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore

private enum class EditTab { NaPlaylist, Adicionar }
private enum class AddMode(val label: String) { Musicas("Músicas"), Albuns("Álbuns"), Pastas("Pastas"), Artistas("Artistas") }

/**
 * Criar ou editar uma playlist em tela cheia: capa em mosaico que se monta sozinha, nome,
 * as músicas da playlist (arraste pela alça para reordenar) e uma aba para adicionar por
 * música, álbum, pasta ou artista. [id] 0 = nova.
 */
@Composable
fun PlaylistEditorScreen(lib: Library, user: UserData, id: Long) {
    val nav = LocalNav.current
    val existing = user.playlists.firstOrNull { it.id == id }
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    val chosen = remember { mutableStateListOf<Long>().apply { addAll(existing?.trackIds.orEmpty().filter { it in lib.byId }) } }
    var tab by rememberSaveable { mutableStateOf(if (existing == null) EditTab.Adicionar else EditTab.NaPlaylist) }
    var mode by rememberSaveable { mutableStateOf(AddMode.Musicas) }
    var query by rememberSaveable { mutableStateOf("") }
    val tracks = chosen.mapNotNull { lib.byId[it] }
    val chosenSet = chosen.toSet()

    fun toggle(t: Track) { if (t.id in chosenSet) chosen.remove(t.id) else chosen.add(t.id) }
    fun toggleAll(list: List<Track>) {
        if (list.all { it.id in chosenSet }) chosen.removeAll(list.map { it.id }.toSet())
        else list.forEach { if (it.id !in chosen) chosen.add(it.id) }
    }

    // Reordenar arrastando: as linhas têm altura fixa, então dá para saber quando trocar.
    val rowH = 64.dp
    val rowPx = with(LocalDensity.current) { rowH.toPx() }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }

    val land = isLandscape
    // Com música, o miniplayer fica embaixo desta tela: o botão sobe o tamanho dele.
    val miniSpace = if (Playback.now != null) MiniPlayerSpace else 0.dp
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && existing != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = OndaColors.Surface2,
        title = { Text("Apagar \"${existing.name}\"?", style = OndaType.CardTitle, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        text = { Text("Só a playlist some. As músicas continuam no aparelho e no Onda Player.", style = OndaType.Small) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                confirmDelete = false
                UserStore.deletePlaylist(existing.id)
                nav.back(); nav.back()
            }) { Text("Apagar", style = OndaType.Button.copy(color = DangerRed)) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", style = OndaType.Button) } },
    )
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
                }
                            Row(Modifier.padding(horizontal = 20.dp, vertical = 18.dp).enter(0), verticalAlignment = Alignment.CenterVertically) {
                    Mosaic(tracks, Modifier.size(104.dp).shadow(10.dp, RoundedCornerShape(14.dp)))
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
                    }
                }
                            Row(Modifier.padding(horizontal = 20.dp).enter(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Na playlist · ${tracks.size}", tab == EditTab.NaPlaylist) { tab = EditTab.NaPlaylist }
                    Chip("Adicionar", tab == EditTab.Adicionar) { tab = EditTab.Adicionar }
                }
                }
    Box(Modifier.fillMaxSize()) {
        // Deitado: capa, nome e abas à esquerda; as músicas rolam à direita (como no artefato).
        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().statusBarsPadding()) {
        if (land) Column(Modifier.weight(0.42f).fillMaxHeight().then(StartInsets).verticalScroll(rememberScrollState())) { editorHead() }
        LazyColumn(Modifier.weight(if (land) 0.58f else 1f).fillMaxHeight()) {
            if (!land) item { Column { editorHead() } }

            if (tab == EditTab.NaPlaylist) {
                item {
                    Row(
                        Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Ordenar:", style = OndaType.Tiny, modifier = Modifier.align(Alignment.CenterVertically))
                        Chip("Título", false) { val s = tracks.sortedBy { it.title.lowercase() }.map { it.id }; chosen.clear(); chosen.addAll(s) }
                        Chip("Artista", false) { val s = tracks.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.trackNumber })).map { it.id }; chosen.clear(); chosen.addAll(s) }
                        Chip("Inverter", false) { val s = chosen.reversed(); chosen.clear(); chosen.addAll(s) }
                    }
                }
                if (tracks.isEmpty()) item {
                    Text(
                        "Nenhuma música ainda. Toque em \"Adicionar\".",
                        style = OndaType.Small, modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                }
                items(tracks, key = { it.id }) { t ->
                    val isDragging = dragging == t.id
                    Row(
                        Modifier
                            .then(if (isDragging) Modifier.zIndex(1f) else Modifier.animateItem())
                            .graphicsLayer {
                                translationY = if (isDragging) dragDy else 0f
                                val k = if (isDragging) 1.02f else 1f
                                scaleX = k; scaleY = k
                            }
                            .fillMaxWidth().height(rowH)
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isDragging) OndaColors.Surface2 else Color.Transparent)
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
                        Cover(t.albumId, Modifier.size(44.dp), RoundedCornerShape(10.dp), t.id)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(t.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        CircleButton(OndaIcons.Close, "Tirar da playlist", { chosen.remove(t.id) }, size = 36.dp, iconSize = 16.dp, background = Color.Transparent, border = false, tint = OndaColors.Muted)
                    }
                }
            } else {
                item {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(OndaColors.Surface2).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Muted)
                            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                                if (query.isEmpty()) Text("Buscar na biblioteca", style = OndaType.Small)
                                BasicTextField(query, { query = it }, singleLine = true, textStyle = OndaType.Body, cursorBrush = SolidColor(OndaColors.AccentOnBg), modifier = Modifier.fillMaxWidth())
                            }
                            if (query.isNotEmpty()) CircleButton(OndaIcons.Close, "Limpar", { query = "" }, size = 30.dp, iconSize = 14.dp, background = Color.Transparent, border = false)
                        }
                        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AddMode.entries.forEach { m -> Chip(m.label, mode == m) { mode = m } }
                        }
                    }
                }
                val q = query.trim().lowercase()
                fun hit(vararg s: String) = q.isEmpty() || s.any { it.lowercase().contains(q) }
                when (mode) {
                    AddMode.Musicas -> {
                        val list = lib.tracks.filter { hit(it.title, it.artist, it.album) }.sortedBy { it.title.lowercase() }
                        items(list, key = { "t${it.id}" }) { t ->
                            PickRow(
                                title = t.title, subtitle = "${t.artist} · ${t.album}",
                                checked = t.id in chosenSet, onClick = { toggle(t) },
                            ) { Cover(t.albumId, Modifier.size(44.dp), RoundedCornerShape(10.dp), t.id) }
                        }
                    }
                    AddMode.Albuns -> {
                        val list = lib.albums.filter { hit(it.title, it.artist) }.sortedBy { it.title.lowercase() }
                        items(list, key = { "a${it.id}" }) { a ->
                            val n = a.tracks.count { it.id in chosenSet }
                            PickRow(
                                title = a.title, subtitle = "${a.artist} · ${if (n > 0) "$n de ${a.tracks.size}" else plural(a.tracks.size, "música", "músicas")}",
                                checked = n == a.tracks.size && n > 0, partial = n in 1 until a.tracks.size, onClick = { toggleAll(a.tracks) },
                            ) { Cover(a.id, Modifier.size(44.dp), RoundedCornerShape(10.dp), a.firstTrackId) }
                        }
                    }
                    AddMode.Pastas -> {
                        val list = lib.tracks.groupBy { it.folderPath }.entries.filter { (_, ts) -> hit(ts.first().folderName) }.sortedBy { it.value.first().folderName.lowercase() }
                        items(list, key = { "f${it.key}" }) { (_, ts) ->
                            val n = ts.count { it.id in chosenSet }
                            PickRow(
                                title = ts.first().folderName, subtitle = if (n > 0) "$n de ${ts.size}" else plural(ts.size, "música", "músicas"),
                                checked = n == ts.size, partial = n in 1 until ts.size, onClick = { toggleAll(ts) },
                            ) {
                                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
                                    Icon(OndaIcons.Folder, null, Modifier.size(20.dp), tint = OndaColors.AccentOnBg)
                                }
                            }
                        }
                    }
                    AddMode.Artistas -> {
                        val list = lib.tracks.groupBy { it.artist }.entries.filter { (a, _) -> hit(a) }.sortedBy { it.key.lowercase() }
                        items(list, key = { "r${it.key}" }) { (artist, ts) ->
                            val n = ts.count { it.id in chosenSet }
                            PickRow(
                                title = artist, subtitle = if (n > 0) "$n de ${ts.size}" else plural(ts.size, "música", "músicas"),
                                checked = n == ts.size, partial = n in 1 until ts.size, onClick = { toggleAll(ts) },
                            ) {
                                Box(Modifier.size(44.dp).clip(CircleShape).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
                                    Icon(OndaIcons.Mic, null, Modifier.size(20.dp), tint = OndaColors.AccentOnBg)
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(LocalBottomSpace.current + 80.dp)) }
        }
        }

        // Botão fixo embaixo, por cima de um degradê.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to OndaColors.Bg))
                .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 14.dp + miniSpace),
        ) {
            val label = (if (existing == null) "Criar playlist" else "Salvar") + " · " + plural(tracks.size, "música", "músicas")
            PillButton(
                label, if (existing == null) OndaIcons.Plus else null,
                {
                    val newId = UserStore.savePlaylist(existing?.id, name, chosen.toList())
                    nav.back()
                    if (existing == null) nav.open(Route.PlaylistR("u:$newId"))
                },
                Modifier.fillMaxWidth(), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 54.dp,
            )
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
    leading: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Checkbox, onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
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
