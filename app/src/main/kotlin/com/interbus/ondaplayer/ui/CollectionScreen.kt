package com.interbus.ondaplayer.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Album
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.playback.Playback

/**
 * Tela de coleção (álbum, artista, pasta, playlist): a capa ocupa o topo e se dissolve
 * num fundo feito dela mesma, desfocado.
 */
@Composable
fun CollectionScreen(
    title: String,
    link: String?,
    onLink: (() -> Unit)?,
    meta: String,
    albumId: Long,
    trackId: Long,
    tracks: List<Track>,
    leading: TrackLeading,
    menu: List<Pair<String, () -> Unit>> = emptyList(),
    sort: MenuSort? = null,
    trackExtraMenu: (Track) -> List<Pair<String, () -> Unit>> = { emptyList() },
    albums: List<Album> = emptyList(),
    emptyText: String = "Nada aqui ainda.",
    mosaic: List<Long> = emptyList(),
    coverFile: String? = null,
    /** Pastas e playlists: deixa escolher Lista, 2×2, 3×3 ou 4×4. */
    gridChoice: Boolean = false,
) {
    val nav = LocalNav.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val coverSize = if (landscape) Modifier.size((configuration.screenHeightDp * 0.52f).dp)
        else Modifier.fillMaxWidth().aspectRatio(1f)
    val listState = rememberLazyListState()
    // Pesquisa dentro da coleção (pasta, álbum, playlist…): filtra pelo nome, artista e álbum.
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val shown = remember(tracks, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) tracks.indices.toList()
        else tracks.indices.filter { i -> tracks[i].let { "${it.title} ${it.artist} ${it.album}".lowercase().contains(q) } }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.activity.compose.BackHandler(enabled = searching) { searching = false; query = "" }
    val trackKeys = remember(tracks) { tracks.keysById { "track:${it.id}" } }
    val heroShift by remember { derivedStateOf { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 2000 } }

    val land = isLandscape
    val look by com.interbus.ondaplayer.data.OndaSettings.appearance.collectAsState()
    val cols = if (gridChoice) look.collectionCols else 1
    val perRow = if (cols > 1 && land) cols + 1 else cols
    val gridRows = remember(shown, perRow) { shown.chunked(perRow) }
    val actions: @Composable () -> Unit = {
                Row(
                Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverAction(OndaIcons.Shuffle, "Aleatório", { Playback.play(tracks, shuffle = true, from = title) }, size = 52.dp)
                PillButton("Tocar", OndaIcons.Play, { Playback.play(tracks, 0, from = title) })
                if (tracks.isNotEmpty()) {
                    Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
                        QueueAllMenu(tracks)
                    }
                }
            }
    }
    Box(Modifier.fillMaxSize().ondaBackground()) {
        BlurredBackdrop(albumId, trackId, Modifier.fillMaxSize(), alpha = 0.85f)
        Box(
            Modifier.fillMaxSize().background(
                if (OndaColors.isLight) Brush.verticalGradient(
                    0f to OndaColors.Bg.copy(alpha = 0.15f), 0.45f to OndaColors.Bg.copy(alpha = 0.6f), 0.8f to OndaColors.Bg.copy(alpha = 0.95f), 1f to OndaColors.Bg,
                ) else Brush.verticalGradient(
                    0f to Color(0x1A0C0806), 0.45f to Color(0x8C0C0806), 0.8f to Color(0xF20B0B0A), 1f to OndaColors.Bg,
                ),
            ),
        )

        Row(Modifier.fillMaxSize()) {
        if (land) {
            // Deitado: capa, título e botões à esquerda; as músicas rolam à direita.
            Column(
                Modifier.weight(0.4f).fillMaxHeight().then(StartInsets).statusBarsPadding()
                    .padding(start = 20.dp, end = 12.dp, top = 60.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Cover(albumId, Modifier.weight(1f, fill = false).aspectRatio(1f), RoundedCornerShape(if (OndaShapes.flat) 12.dp else 22.dp), trackId, mosaic = mosaic, file = coverFile)
                Text(title, style = OndaType.Title, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                if (link != null) {
                    Text(
                        link, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = OndaType.Small.copy(color = if (OndaColors.isLight) Color(0xFF9A5A14) else Color(0xFFF6CFA0), textDecoration = if (onLink != null) TextDecoration.Underline else null),
                        modifier = Modifier.then(if (onLink != null) Modifier.clickable(onClick = onLink) else Modifier),
                    )
                }
                Text(meta, style = OndaType.Tiny, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(if (land) 0.6f else 1f).fillMaxHeight().then(if (land) Modifier.statusBarsPadding() else Modifier),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = if (land) 60.dp else 0.dp),
        ) {
            if (!land) item(key = "hero") {
                // Como no YouTube Music: a capa ganha o espaço dela, inteira até quase o fim, e só a
                // borda de baixo se dissolve. O título vem logo abaixo, sem cobrir a arte.
                Column(Modifier.fillMaxWidth()) {
                    FadingCover(
                        albumId, trackId,
                        coverSize.align(Alignment.CenterHorizontally).graphicsLayer { translationY = heroShift * 0.4f },
                        fadeFrom = 0.8f,
                        mosaic = mosaic,
                        file = coverFile,
                    )
                    Column(
                        Modifier.fillMaxWidth().offset(y = (-24).dp).padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(title, style = OndaType.Hero, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (link != null) {
                            Text(
                                link,
                                style = OndaType.Body.copy(color = if (OndaColors.isLight) Color(0xFF9A5A14) else Color(0xFFF6CFA0), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, textDecoration = if (onLink != null) TextDecoration.Underline else null),
                                modifier = Modifier.padding(top = 10.dp).then(if (onLink != null) Modifier.clickable(onClick = onLink) else Modifier),
                            )
                        }
                        Text(meta, style = OndaType.Small.copy(color = if (OndaColors.isLight) OndaColors.Soft else Color(0xB8F4F3EE)), modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center)
                    }
                }
            }
            if (!land) item(key = "actions") { actions() }
            if (albums.size > 1) {
                item(key = "albums") {
                    Column(Modifier.padding(bottom = 18.dp)) {
                        SectionLabel("Álbuns", Modifier.padding(horizontal = 20.dp))
                        LazyRow(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            items(albums, key = { it.id }) { a -> AlbumTile(a, Modifier.width(132.dp)) { nav.open(Route.AlbumR(a.id)) } }
                        }
                    }
                }
            }
            if (tracks.isEmpty()) {
                item { Text(emptyText, style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp)) }
            }
            if (searching && query.isNotBlank() && shown.isEmpty()) {
                item(key = "nofind") { Text("Nada com \"${query.trim()}\" aqui.", style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp)) }
            }
            // Tocar um resultado toca a coleção inteira a partir dele.
            if (cols == 1) items(shown, key = { i -> trackKeys[i] }, contentType = { "track" }) { i ->
                val t = tracks[i]
                TrackRow(t, tracks, i, leading, trackExtraMenu(t), origin = title)
            } else items(gridRows, key = { row -> "grid:" + trackKeys[row.first()] }, contentType = { "tiles" }) { row ->
                Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { i ->
                        val t = tracks[i]
                        val menu = remember(t.id) { mutableStateOf(false) }
                        Box(Modifier.weight(1f)) {
                            TrackTile(t, tracks, i, title, small = cols >= 4, onLongClick = { menu.value = true })
                            TrackMenu(t, trackExtraMenu(t), external = menu)
                        }
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            item { Spacer(Modifier.height(LocalBottomSpace.current)) }
        }

        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            CoverAction(OndaIcons.Back, "Voltar", { if (searching) { searching = false; query = "" } else nav.back() })
            if (searching) {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Row(
                    Modifier.weight(1f).padding(horizontal = 10.dp).height(44.dp).clip(OndaShapes.control)
                        .background(Color(0xB3000000)).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = DarkType.Body,
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(OndaColors.Accent),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) Text("Pesquisar em $title", style = DarkType.Body.copy(color = Color(0x99F4F3EE)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                inner()
                            }
                        },
                    )
                    if (query.isNotEmpty()) {
                        Icon(OndaIcons.Close, "Limpar", Modifier.size(18.dp).clickable { query = "" }, tint = Color(0xFFF4F3EE))
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            // Deitado, a lupa do app fica na barra lateral.
            if (OndaShapes.flat && !searching && !isLandscape) {
                CoverAction(OndaIcons.Search, "Buscar", { nav.open(Route.Search) })
                Spacer(Modifier.width(8.dp))
            }
            // A lupa do app busca em tudo: "Pesquisar aqui" mora no menu ⋯.
            val fullMenu = if (tracks.size > 1) listOf<Pair<String, () -> Unit>>("Pesquisar aqui" to {
                searching = true
                // Rola até os botões, para os resultados aparecerem logo abaixo.
                scope.launch { listState.animateScrollToItem(1) }
            }) + menu else menu
            if ((fullMenu.isNotEmpty() || sort != null || gridChoice) && !searching) CollectionMenu(fullMenu, sort, gridChoice)
        }
    }
}

/** Botão por cima da capa: canto discreto e sem contorno na interface nova, vidro redondo no Retrô. */
@Composable
private fun CoverAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, size: androidx.compose.ui.unit.Dp = 44.dp) {
    // No tema claro o véu é mais escuro, para o ícone branco continuar legível.
    if (OndaShapes.flat) CircleButton(icon, label, onClick, size = size, background = if (OndaColors.isLight) Color(0x99000000) else Color(0x59000000), tint = Color(0xFFF4F3EE))
    else GlassCircle(icon, label, onClick, size = size)
}

@Composable
private fun QueueAllMenu(tracks: List<Track>) {
    var open by remember { mutableStateOf(false) }
    Box {
        CoverAction(OndaIcons.Plus, "Adicionar tudo à fila", { open = true }, size = 52.dp)
        OndaMenu(open, { open = false }) {
            OndaMenuItem("Tocar tudo a seguir", OndaIcons.PlayNext, {
                open = false
                Playback.playNextAll(tracks)
            })
            OndaMenuItem("Adicionar tudo à fila", OndaIcons.AddQueue, {
                open = false
                Playback.addAllToQueue(tracks)
            })
        }
    }
}

@Composable
private fun CollectionMenu(items: List<Pair<String, () -> Unit>>, sort: MenuSort? = null, gridChoice: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    // "Ordenar" abre e fecha dentro do próprio menu, para não virar uma lista comprida.
    var sorting by remember { mutableStateOf(false) }
    Box {
        CoverAction(OndaIcons.More, "Mais opções", { open = true })
        OndaMenu(open, { open = false; sorting = false }) {
            items.forEach { (label, action) ->
                OndaMenuItem(label, menuIconFor(label), {
                    open = false
                    action()
                }, danger = label.startsWith("Apagar"))
            }
            if (gridChoice) {
                val look by com.interbus.ondaplayer.data.OndaSettings.appearance.collectAsState()
                if (items.isNotEmpty()) OndaMenuDivider()
                OndaMenuLabel("Visual")
                OndaMenuGrids(listOf(1, 2, 3, 4), look.collectionCols, label = { n -> if (n == 1) "Lista" else "$n×$n" }) { n ->
                    com.interbus.ondaplayer.data.OndaSettings.updateAppearance { it.copy(collectionCols = n) }
                }
            }
            if (sort != null) {
                if (items.isNotEmpty() || gridChoice) OndaMenuDivider()
                OndaMenuItem(
                    "Ordenar", OndaIcons.Rows, { sorting = !sorting },
                    trailing = sort.options.getOrNull(sort.selected).orEmpty() + (if (sort.descending) " ↓" else " ↑") + if (sorting) "  ▴" else "  ▾",
                )
                if (sorting) {
                    OndaMenuChoices(sort.options, sort.selected) { i ->
                        sort.onPick(i)
                        open = false
                        sorting = false
                    }
                    Spacer(Modifier.height(6.dp))
                    OndaMenuSegments(listOf("Crescente", "Decrescente"), if (sort.descending) 1 else 0) { i ->
                        sort.onDirection(i == 1)
                        open = false
                        sorting = false
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
fun AlbumTile(album: Album, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Cover(album.id, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(if (OndaShapes.flat) 12.dp else 18.dp), album.firstTrackId)
        Text(album.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        Text(
            if (album.year > 0) "${album.artist} · ${album.year}" else album.artist,
            style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
