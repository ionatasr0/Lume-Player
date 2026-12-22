package com.interbus.ondaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ripple
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.HomeSort
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.OndaTab
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback

// ───────────────────────── Peças da interface nova ─────────────────────────

/** Topo das abas na interface nova: título à esquerda e ações só com ícone à direita. */
@Composable
private fun TabHeader(title: String, modifier: Modifier = Modifier, titleModifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Text(title, style = OndaType.PageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = titleModifier)
        }
        actions()
    }
}

/** Buscar no topo da aba. Deitado não aparece: a barra lateral já tem a lupa. */
@Composable
internal fun SearchAction() {
    val nav = LocalNav.current
    if (!isLandscape) IconAction(OndaIcons.Search, "Buscar", { nav.open(Route.Search) })
}

/** Ação principal da tela, na cor de destaque (Tocar, Nova). Sem [text], vira só o ícone. */
@Composable
private fun MainAction(label: String, icon: ImageVector?, text: String?, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier
            .pressScale(source, 0.97f)
            .height(44.dp)
            .widthIn(min = 44.dp)
            .clip(OndaShapes.control)
            .background(OndaColors.Accent)
            .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(start = if (text == null) 0.dp else if (icon != null) 14.dp else 12.dp, end = if (text == null) 0.dp else if (icon != null) 18.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, if (text == null) label else null, Modifier.size(18.dp), tint = OndaColors.AccentInk)
        if (text != null) Text(text, style = OndaType.Button.copy(color = OndaColors.AccentInk), maxLines = 1, softWrap = false)
    }
}

/** Linha fina embaixo do elemento, de ponta a ponta. */
private fun Modifier.bottomLine(color: Color): Modifier = drawBehind {
    val h = 1.dp.toPx()
    drawRect(color, Offset(0f, size.height - h), Size(size.width, h))
}

/** Cabeçalho de seção: nome à esquerda, contagem à direita e uma linha fina embaixo. */
@Composable
private fun SectionHeader(title: String, count: String?, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = OndaType.Button) {
    Row(modifier.fillMaxWidth().bottomLine(OndaColors.Surface3).padding(bottom = 8.dp)) {
        Text(title, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).alignByBaseline())
        if (count != null) Text(count, style = OndaType.Tiny, maxLines = 1, modifier = Modifier.padding(start = 12.dp).alignByBaseline())
    }
}

/** Filtros de pasta em abas de texto: rolam de lado, com um traço de 2dp embaixo da escolhida. */
@Composable
private fun FilterTabs(filters: List<HomeFilter>, current: HomeFilter, onPick: (String?) -> Unit) {
    LazyRow(
        Modifier.padding(top = 8.dp).fillMaxWidth().layout { m, c ->
            // Vai de ponta a ponta da tela, além da margem da grade.
            val extra = 40.dp.roundToPx()
            val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
        }.bottomLine(OndaColors.Surface3),
        // A folga de cada aba (11dp) completa a margem de 20dp e aumenta a área de toque.
        contentPadding = PaddingValues(horizontal = 9.dp),
    ) {
        items(filters, key = { it.path ?: "" }, contentType = { "filterTab" }) { f ->
            val on = f.path == current.path
            val fg by animateColorAsState(if (on) OndaColors.Text else OndaColors.Muted, label = "tabText")
            val mark by animateColorAsState(if (on) OndaColors.AccentOnBg else Color.Transparent, label = "tabMark")
            Box(
                Modifier
                    .height(44.dp)
                    .selectable(selected = on, role = Role.Tab, onClick = { onPick(f.path) })
                    .drawBehind {
                        val side = 11.dp.toPx()
                        val h = 2.dp.toPx()
                        drawRect(mark, Offset(side, size.height - h), Size(size.width - side * 2, h))
                    }
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    f.label, style = OndaType.Button.copy(fontWeight = FontWeight.SemiBold, color = fg),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp),
                )
            }
        }
    }
}

// ───────────────────────── Início ─────────────────────────

/** Item de lista que entra suave, em cascata. */
fun androidx.compose.foundation.lazy.LazyListScope.enterItem(index: Int, content: @Composable () -> Unit) =
    item { Box(Modifier.enter(index)) { Column { content() } } }

/** "Bom dia", "Boa tarde" ou "Boa noite" pela hora do aparelho. */
private fun greeting(): String = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Bom dia"
    in 12..17 -> "Boa tarde"
    else -> "Boa noite"
}

/** O que a parede do Início mostra: tudo ou só uma pasta. */

private data class HomeFilter(val path: String?, val label: String)

/**
 * Início: as faixas. Em cima, filtros por pasta e o botão "Tocar aleatório"; em "Organizar",
 * o usuário escolhe a ordem e o visual (lista, 2×2, 3×3 ou 4×4).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val look by OndaSettings.appearance.collectAsState()
    val folders = remember(lib, user.favoriteFolders) {
        val favs = lib.folders.filter { it.path in user.favoriteFolders }
        (favs + lib.folders.sortedByDescending { it.tracks.size }).distinctBy { it.path }.take(6)
    }
    var filterPath by rememberSaveable { mutableStateOf<String?>(null) }
    val filters = remember(folders) { listOf(HomeFilter(null, "Tudo")) + folders.map { HomeFilter(it.path, it.name) } }
    val current = filters.firstOrNull { it.path == filterPath } ?: filters.first()
    val tracks = remember(lib, current.path) {
        if (current.path == null) lib.tracks else lib.tracks.filter { it.folderPath == current.path }
    }
    val sort = look.homeSort
    val desc = look.homeSortDesc
    val trackList = remember(tracks, sort, desc) {
        ordered(
            when (sort) {
                HomeSort.Nome -> tracks.sortedBy { sortName(it.title) }
                HomeSort.Recentes -> tracks.sortedBy { it.dateAdded }
                HomeSort.Ano -> tracks.sortedBy { it.year }
            },
            desc,
        )
    }
    // Lista é 1 por linha (2 colunas deitado); a grade ganha 2 colunas deitado.
    val perRow = look.trackCols
    val asList = perRow == 1
    val cols = if (asList) (if (isLandscape) 2 else 1) else perRow + if (isLandscape) 2 else 0
    val origin = if (current.path == null) "Todas as músicas" else current.label
    val flat = OndaShapes.flat

    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LocalBottomSpace.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        // Na lista a própria linha já dá o respiro.
        verticalArrangement = Arrangement.spacedBy(if (asList) 0.dp else 18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
            Column(Modifier.enter(0)) {
                if (flat) {
                    val hold = remember { MutableInteractionSource() }
                    // Toque longo no título abre direto o Labs (antes era no logo).
                    TabHeader(
                        "Faixas",
                        titleModifier = Modifier.combinedClickable(
                            interactionSource = hold, indication = null, onClick = {},
                            onLongClick = { nav.open(Route.Labs) }, onLongClickLabel = "Abrir o Labs",
                        ),
                    ) {
                        SearchAction()
                        IconAction(OndaIcons.Sliders, "Ajustes", { nav.open(Route.Settings) })
                    }
                } else Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Toque longo no logo abre direto o Audio Lab.
                    LogoIcon(Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = {}, onLongClick = { nav.open(Route.Labs) }, onLongClickLabel = "Abrir o Audio Lab"))
                    // O nome do app saiu daqui: a Início é a biblioteca de faixas e o título é o dela.
                    Text("Faixas", style = OndaType.PageTitle, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    // A pesquisa fica só no botão de baixo, ao lado da barra (mais perto do dedão).
                    CircleButton(OndaIcons.Sliders, "Ajustes", { nav.open(Route.Settings) })
                }
                if (look.welcome && look.name.isNotBlank()) {
                    Text("${greeting()}, ${look.name.trim()}", style = OndaType.Title, modifier = Modifier.padding(top = 14.dp))
                }
            }
        }
        if (lib.tracks.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") { EmptyLibrary() }
            return@LazyVerticalGrid
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
            if (flat) Column(Modifier.enter(1)) {
                if (filters.size > 2) FilterTabs(filters, current) { filterPath = it }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = if (asList) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    MainAction("Tocar", OndaIcons.Play, "Tocar") { Playback.play(trackList, from = origin) }
                    Spacer(Modifier.width(8.dp))
                    CircleButton(OndaIcons.Shuffle, "Aleatório", { Playback.play(trackList, shuffle = true, from = origin) }, background = OndaColors.Surface2)
                    Spacer(Modifier.weight(1f))
                    OrganizeButton(look, com.interbus.ondaplayer.data.HomeView.Faixas)
                }
            } else Column(Modifier.enter(1)) {
                if (filters.size > 2) {
                    LazyRow(
                        Modifier.padding(top = 14.dp).fillMaxWidth().layout { m, c ->
                            // A fileira de filtros vai de ponta a ponta da tela, além da margem da grade.
                            val extra = 40.dp.roundToPx()
                            val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
                            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
                        },
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filters, key = { it.path ?: "" }) { f ->
                            AccentChip(f.label, f.path == current.path) { filterPath = f.path }
                        }
                    }
                }
                PlayButtons(
                    Modifier.padding(top = 14.dp),
                    onPlay = { Playback.play(trackList, from = origin) },
                    onShuffle = { Playback.play(trackList, shuffle = true, from = origin) },
                )
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    OrganizeButton(look, com.interbus.ondaplayer.data.HomeView.Faixas)
                }
            }
        }
        itemsIndexed(trackList, key = { _, t -> "t${t.id}" }, contentType = { _, _ -> if (asList) "trackRow" else "trackTile" }) { i, t ->
            if (asList) {
                // A TrackRow já tem margem própria: em 1 coluna ela vai até a borda, sem margem dobrada.
                Box(if (cols == 1) Modifier.layout { m, c ->
                    val extra = 40.dp.roundToPx()
                    val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
                    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
                } else Modifier) {
                    TrackRow(t, trackList, i, origin = origin, vertical = 6.dp)
                }
            } else {
                Box(if (i < 8) Modifier.enter(2 + i / 2) else Modifier) { TrackTile(t, trackList, i, origin, small = perRow >= 4) }
            }
        }
    }
}

/** Retrô: os dois botões do topo da Início, "Tocar" (na ordem em que as faixas aparecem) e "Aleatório". */
@Composable
private fun PlayButtons(modifier: Modifier = Modifier, onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HomeActionButton("Tocar", OndaIcons.Play, filled = true, Modifier.weight(1f), onPlay)
        HomeActionButton("Aleatório", OndaIcons.Shuffle, filled = false, Modifier.weight(1f), onShuffle)
    }
}

@Composable
private fun HomeActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, filled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    val fg = if (filled) OndaColors.AccentInk else OndaColors.Text
    Row(
        modifier
            .pressScale(source, 0.97f)
            .height(52.dp)
            .clip(shape)
            .background(if (filled) OndaColors.Accent else OndaColors.Surface2)
            .then(if (filled) Modifier else Modifier.border(1.dp, OndaColors.Line, shape))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = fg)
        Text(label, style = OndaType.Button.copy(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = fg), modifier = Modifier.padding(start = 8.dp))
    }
}

/**
 * Botão "Organizar" da Início e da Coleção: ordem e quantos por linha. O menu fica aberto enquanto se escolhe, para combinar as duas coisas de uma vez.
 */
@Composable
private fun OrganizeButton(
    look: com.interbus.ondaplayer.data.AppearanceConfig,
    view: com.interbus.ondaplayer.data.HomeView,
) {
    var open by remember { mutableStateOf(false) }
    val icon = if (view == com.interbus.ondaplayer.data.HomeView.Faixas && look.trackCols == 1) OndaIcons.Rows else OndaIcons.Grid
    Box {
        if (OndaShapes.flat) TextAction("Organizar", { open = true }, icon = icon)
        else Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(OndaColors.Surface)
                .border(1.dp, OndaColors.Line, RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Organizar") { open = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                null, Modifier.size(15.dp), tint = OndaColors.Text,
            )
            Text(
                "Organizar",
                style = OndaType.Button.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OndaColors.Text),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        OndaMenu(open, { open = false }) {
            OndaMenuLabel("Ordenar por")
            OndaMenuSegments(HomeSort.entries.map { it.label }, look.homeSort.ordinal) { i ->
                val picked = HomeSort.entries[i]
                // Nome começa em A→Z; datas começam pelo mais novo.
                OndaSettings.updateAppearance { it.copy(homeSort = picked, homeSortDesc = picked != HomeSort.Nome) }
            }
            Spacer(Modifier.height(6.dp))
            OndaMenuSegments(listOf("Crescente", "Decrescente"), if (look.homeSortDesc) 1 else 0) { i ->
                OndaSettings.updateAppearance { it.copy(homeSortDesc = i == 1) }
            }
            OndaMenuLabel("Visual")
            val faixas = view == com.interbus.ondaplayer.data.HomeView.Faixas
            val options = if (faixas) listOf(1, 2, 3, 4) else listOf(2, 3, 4)
            OndaMenuGrids(options, look.colsFor(view), label = { n -> if (n == 1) "Lista" else "$n×$n" }) { n ->
                OndaSettings.updateAppearance {
                    when (view) {
                        com.interbus.ondaplayer.data.HomeView.Albuns -> it.copy(albumCols = n)
                        com.interbus.ondaplayer.data.HomeView.Faixas -> it.copy(trackCols = n)
                        com.interbus.ondaplayer.data.HomeView.Artistas -> it.copy(artistCols = n)
                    }
                }
            }
        }
    }
}

/** A lista já vem em ordem crescente; decrescente só inverte. */
private fun <T> ordered(ascending: List<T>, desc: Boolean): List<T> = if (desc) ascending.asReversed() else ascending

private fun sortAlbums(list: List<com.interbus.ondaplayer.data.Album>, sort: HomeSort, desc: Boolean) = ordered(
    when (sort) {
        HomeSort.Nome -> list.sortedBy { sortName(it.title) }
        HomeSort.Recentes -> list.sortedBy { it.dateAdded }
        HomeSort.Ano -> list.sortedBy { it.year }
    },
    desc,
)

private fun sortArtists(list: List<com.interbus.ondaplayer.data.Artist>, sort: HomeSort, desc: Boolean) = ordered(
    when (sort) {
        HomeSort.Nome -> list.sortedBy { sortName(it.name) }
        HomeSort.Recentes -> list.sortedBy { a -> a.tracks.maxOfOrNull { it.dateAdded } ?: 0L }
        HomeSort.Ano -> list.sortedBy { a -> a.tracks.maxOfOrNull { it.year } ?: 0 }
    },
    desc,
)

/** Aba "Coleção": Álbuns e Artistas numa página só, com um seletor no topo (lembra o último modo). */
@Composable
fun ColecaoScreen(lib: Library) {
    val look by OndaSettings.appearance.collectAsState()
    val view = look.colecaoView
    LibraryGridScreen(lib, view, titleText = "Coleção") {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).clip(OndaShapes.segment).background(OndaColors.Surface2).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(com.interbus.ondaplayer.data.HomeView.Albuns, com.interbus.ondaplayer.data.HomeView.Artistas).forEach { v ->
                val on = v == view
                Box(
                    Modifier.weight(1f).height(if (OndaShapes.flat) 44.dp else 40.dp).clip(OndaShapes.segmentItem)
                        .background(if (on) OndaColors.Accent else Color.Transparent)
                        .clickable(onClickLabel = v.label, role = Role.Tab) { OndaSettings.updateAppearance { it.copy(colecaoView = v) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(v.label, style = OndaType.Body.copy(fontWeight = FontWeight.Medium, color = if (on) OndaColors.AccentInk else OndaColors.Text))
                }
            }
        }
    }
}

/** Grade de álbuns ou artistas. Na Coleção, [switcher] põe o seletor Álbuns | Artistas logo abaixo do título. */
@Composable
fun LibraryGridScreen(
    lib: Library,
    view: com.interbus.ondaplayer.data.HomeView,
    titleText: String = view.label,
    switcher: (@Composable () -> Unit)? = null,
) {
    val nav = LocalNav.current
    val look by OndaSettings.appearance.collectAsState()
    val isAlbums = view == com.interbus.ondaplayer.data.HomeView.Albuns
    val albums = remember(lib, look.homeSort, look.homeSortDesc) { sortAlbums(lib.albums, look.homeSort, look.homeSortDesc) }
    val artists = remember(lib, look.homeSort, look.homeSortDesc) { sortArtists(lib.artists, look.homeSort, look.homeSortDesc) }
    val playingAlbum by remember { derivedStateOf { Playback.now?.albumId } }
    val cols = look.colsFor(view) + if (isLandscape) 3 else 0
    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LocalBottomSpace.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
            if (OndaShapes.flat) TabHeader(titleText) { SearchAction() }
            else Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(titleText, style = OndaType.PageTitle, maxLines = 1, modifier = Modifier.weight(1f))
                OrganizeButton(look, view)
            }
        }
        if (OndaShapes.flat) item(span = { GridItemSpan(maxLineSpan) }, key = "switcher") {
            Column {
                switcher?.invoke()
                // A mesma linha da Início: contagem à esquerda, Organizar à direita.
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isAlbums) plural(albums.size, "álbum", "álbuns") else plural(artists.size, "artista", "artistas"),
                        style = OndaType.Small, maxLines = 1, modifier = Modifier.weight(1f),
                    )
                    OrganizeButton(look, view)
                }
            }
        } else if (switcher != null) item(span = { GridItemSpan(maxLineSpan) }, key = "switcher") { switcher() }
        if (isAlbums) items(albums, key = { it.id }, contentType = { "album" }) { a ->
            WallTile(a, playing = a.id == playingAlbum) { nav.open(Route.AlbumR(a.id)) }
        } else items(artists, key = { it.name }, contentType = { "artist" }) { a -> ArtistTile(a) }
    }
}

/** Nome para ordenar de A a Z, ignorando símbolos no começo. */
private fun sortName(s: String) = s.lowercase().trimStart('-', ' ', '"', '\'', '(')

private val tile8 = RoundedCornerShape(8.dp)
private val tile12 = RoundedCornerShape(12.dp)
private val tile18 = RoundedCornerShape(18.dp)
private val tile20 = RoundedCornerShape(20.dp)

/** Canto da capa nas grades: discreto na interface nova, mais redondo no Retrô. */
private fun tileShape(small: Boolean): RoundedCornerShape =
    if (OndaShapes.flat) (if (small) tile8 else tile12) else (if (small) tile12 else tile18)

/** Faixa em grade (2×2 ou mais): capa, título e artista. Tocar toca a partir dela. */
@Composable
internal fun TrackTile(t: Track, queue: List<Track>, index: Int, origin: String, small: Boolean, onLongClick: (() -> Unit)? = null) {
    val playing by remember(t.id) { derivedStateOf { Playback.now?.id == t.id } }
    val source = remember { MutableInteractionSource() }
    // Sem um [onLongClick] de fora, segurar a capa abre o menu da faixa (informações, editar, playlist...).
    val ownMenu = remember(t.id) { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // O menu só passa a existir depois do primeiro toque longo: montar um por capa pesava na rolagem.
    var menuUsed by remember(t.id) { mutableStateOf(false) }
    val longClick = onLongClick ?: { menuUsed = true; ownMenu.value = true }
    if (onLongClick == null && menuUsed) TrackMenu(t, external = ownMenu)
    // Segurar e soltar abre o menu; segurar e arrastar leva a capa (quadradinha no dedo) até a aba Playlists.
    Column(
        Modifier.pressScale(source, 0.96f)
            .combinedClickable(interactionSource = source, indication = null) { Playback.play(queue, index, from = origin) }
            .playlistDragSource(remember(t.id) { DragItem(t) }, square = true, onHold = longClick),
    ) {
        Cover(t.albumId, Modifier.fillMaxWidth().aspectRatio(1f), tileShape(small), t.id)
        Text(
            t.title,
            style = OndaType.Body.copy(fontSize = if (small) 12.sp else 14.sp, color = if (playing) OndaColors.AccentOnBg else OndaColors.Text),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
        )
        Text(t.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Artista na parede do Início: foto redonda (capa de um álbum dele), nome e quantas músicas. */
@Composable
private fun ArtistTile(a: com.interbus.ondaplayer.data.Artist) {
    val nav = LocalNav.current
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier.pressScale(source, 0.96f).clickable(interactionSource = source, indication = null) { nav.open(Route.ArtistR(a.name)) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Cover(a.coverAlbum?.id ?: 0L, Modifier.fillMaxWidth().aspectRatio(1f), CircleShape, a.coverAlbum?.firstTrackId ?: 0L)
        Text(a.name, style = OndaType.Body.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(plural(a.tracks.size, "música", "músicas"), style = OndaType.Tiny, maxLines = 1)
    }
}

/** Filtro: o escolhido fica na cor de destaque. Pílula com contorno só no Retrô. */
@Composable
fun AccentChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) OndaColors.Accent else if (OndaShapes.flat) OndaColors.Surface3 else OndaColors.Surface, label = "achip")
    val fg by animateColorAsState(if (selected) OndaColors.AccentInk else OndaColors.Text, label = "achipText")
    Box(
        Modifier
            .height(if (OndaShapes.flat) 44.dp else 36.dp)
            .clip(OndaShapes.control)
            .background(bg)
            .then(if (OndaShapes.flat) Modifier else Modifier.border(1.dp, if (selected) Color.Transparent else OndaColors.Line, OndaShapes.control))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OndaType.Button.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Capa grande da parede, com a etiqueta "Tocando" quando é o álbum atual. */
@Composable
private fun WallTile(album: com.interbus.ondaplayer.data.Album, playing: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.pressScale(source, 0.96f).clickable(interactionSource = source, indication = null, onClick = onClick)) {
        Box {
            Cover(album.id, Modifier.fillMaxWidth().aspectRatio(1f), if (OndaShapes.flat) tile12 else tile20, album.firstTrackId)
            androidx.compose.animation.AnimatedVisibility(
                playing,
                Modifier.align(Alignment.TopEnd).padding(10.dp),
                enter = androidx.compose.animation.scaleIn(OndaMotion.snappy()) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.fadeOut(),
            ) { PlayingBadge() }
        }
        Text(album.title, style = OndaType.Body.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        Text(album.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Etiqueta verde com três barrinhas que pulam enquanto a música toca. */
@Composable
fun PlayingBadge() {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lifecycleState by owner.lifecycle.currentStateAsState()
    val isPlaying by remember { derivedStateOf { Playback.now?.isPlaying == true } }
    val playing = lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
        isPlaying && OndaLook.animations
    val phase = if (playing) {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
        transition.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "eqPhase")
    } else null
    val ink = OndaColors.AccentInk
    Row(
        Modifier.height(28.dp).clip(if (OndaShapes.flat) tile8 else RoundedCornerShape(50)).background(OndaColors.Accent).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(width = 10.dp, height = 11.dp)) {
            val current = phase?.value
            repeat(3) { i ->
                val fraction = if (current == null) 0.45f else 0.3f + 0.7f * kotlin.math.abs(kotlin.math.sin((current + i * 0.33f) * Math.PI.toFloat()))
                val height = size.height * fraction
                drawRect(ink, Offset(i * 4.dp.toPx(), size.height - height), Size(2.dp.toPx(), height))
            }
        }
        Text("Tocando", style = OndaType.Button.copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = OndaColors.AccentInk), modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
fun EmptyLibrary() {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(OndaIcons.Note, null, Modifier.size(40.dp), tint = OndaColors.Muted)
        Text("Nenhuma música encontrada no aparelho.", style = OndaType.Body, modifier = Modifier.padding(top = 12.dp))
        Text("Coloque músicas na pasta Música ou Download e elas aparecem aqui.", style = OndaType.Small, modifier = Modifier.padding(top = 6.dp))
    }
}

// ───────────────────────── Pastas ─────────────────────────

@Composable
fun FoldersScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val favs = remember(lib, user.favoriteFolders) { lib.folders.filter { it.path in user.favoriteFolders } }
    var infoFor by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val land = isLandscape
    infoFor?.let { p -> lib.folderByPath[p]?.let { f -> FolderInfoSheet(f) { infoFor = null } } }
    if (OndaShapes.flat) {
        FoldersByPlace(lib, user) { infoFor = it }
        return
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) { ScreenTitle("Pastas", "${plural(lib.folders.size, "pasta", "pastas")} · ${plural(lib.tracks.size, "música", "músicas")}") }
        if (favs.isNotEmpty()) {
            enterItem(1) { SectionLabel("Favoritadas", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 12.dp)) }
            items(favs.chunked(2)) { pair ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { f ->
                        Column(
                            Modifier.weight(1f).height(112.dp).clip(RoundedCornerShape(22.dp)).background(OndaColors.Surface)
                                .border(1.dp, OndaColors.Line, RoundedCornerShape(22.dp))
                                .clickable { nav.open(Route.FolderR(f.path)) }.padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row {
                                f.tracks.take(3).forEach { t ->
                                    Cover(t.albumId, Modifier.size(34.dp).padding(end = 0.dp), RoundedCornerShape(10.dp), t.id)
                                    Spacer(Modifier.width(4.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                Icon(OndaIcons.StarFilled, "Favoritada", Modifier.size(18.dp), tint = OndaColors.AccentOnBg)
                            }
                            Column {
                                Text(f.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(plural(f.tracks.size, "música", "músicas"), style = OndaType.Tiny)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        enterItem(2) { SectionLabel("Todas as pastas", Modifier.padding(start = 20.dp, top = 26.dp, bottom = 4.dp)) }
        // Deitado: duas pastas por linha, como no artefato.
        if (land) items(lib.folders.chunked(2), key = { it.first().path }, contentType = { "folderPair" }) { pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEach { f -> Box(Modifier.weight(1f)) { FolderLine(f, f.path in user.favoriteFolders) { infoFor = f.path } } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        } else items(lib.folders, key = { it.path }, contentType = { "folder" }) { f -> FolderLine(f, f.path in user.favoriteFolders) { infoFor = f.path } }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

private class PlaceSection(val place: String, val folders: List<com.interbus.ondaplayer.data.Folder>)

/** Pastas separadas por onde estão guardadas; em cada lugar, as favoritas vêm primeiro. */
@Composable
private fun FoldersByPlace(lib: Library, user: UserData, onInfo: (String) -> Unit) {
    val land = isLandscape
    val sections = remember(lib, user.favoriteFolders) {
        val byPlace = lib.folders.groupBy { folderPlace(it.path).first }
        // Só entra lugar que tem pasta: sem cabeçalho vazio.
        listOf(SD_CARD, INTERNAL).mapNotNull { place ->
            byPlace[place]?.let { list -> PlaceSection(place, list.sortedByDescending { it.path in user.favoriteFolders }) }
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item(key = "head") { TabHeader("Pastas", Modifier.enter(0).padding(horizontal = 20.dp)) { SearchAction() } }
        if (sections.isEmpty()) item(key = "empty") { EmptyLibrary() }
        sections.forEachIndexed { i, sec ->
            item(key = "place:${sec.place}", contentType = "place") {
                SectionHeader(
                    sec.place, plural(sec.folders.size, "pasta", "pastas"),
                    Modifier.enter(i + 1).padding(start = 20.dp, end = 20.dp, top = if (i == 0) 14.dp else 22.dp),
                )
            }
            // Deitado: duas pastas por linha.
            if (land) items(sec.folders.chunked(2), key = { it.first().path }, contentType = { "folderPair" }) { pair ->
                Row(Modifier.fillMaxWidth()) {
                    pair.forEach { f -> Box(Modifier.weight(1f)) { FolderRow(f, f.path in user.favoriteFolders) { onInfo(f.path) } } }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            } else items(sec.folders, key = { it.path }, contentType = { "folder" }) { f ->
                FolderRow(f, f.path in user.favoriteFolders) { onInfo(f.path) }
            }
        }
        item(key = "end") { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

/** Uma pasta na interface nova: tocar abre, segurar mostra os detalhes e a estrela favorita. */
@Composable
private fun FolderRow(f: com.interbus.ondaplayer.data.Folder, starred: Boolean, onInfo: () -> Unit) {
    val nav = LocalNav.current
    val detail = remember(f) {
        val parent = folderPlace(f.path).second.dropLast(1)
        val count = plural(f.tracks.size, "música", "músicas")
        if (parent.isEmpty()) count else "$count, em ${parent.joinToString(" › ")}"
    }
    // Capa só quando a pasta é de um álbum ou artista só; misturada, fica o ícone de pasta.
    val single = remember(f) {
        f.tracks.firstOrNull()?.takeIf { t ->
            f.tracks.all { it.albumId == t.albumId } || (t.artist != Library.UNKNOWN_ARTIST && f.tracks.all { it.artist == t.artist })
        }
    }
    val hasArt = single != null && rememberArt(single.albumId, single.id) != null
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onClickLabel = "Abrir pasta", role = Role.Button,
                onLongClickLabel = "Detalhes da pasta", onLongClick = onInfo,
                onClick = { nav.open(Route.FolderR(f.path)) },
            )
            // A estrela tem 12dp de folga por dentro: o desenho dela para nos mesmos 20dp da margem.
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (single != null && hasArt) Cover(single.albumId, Modifier.size(48.dp), OndaShapes.coverSmall, single.id)
        else Box(Modifier.size(48.dp).clip(OndaShapes.coverSmall).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
            Icon(OndaIcons.Folder, null, Modifier.size(22.dp), tint = OndaColors.Muted)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(f.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        IconAction(
            if (starred) OndaIcons.StarFilled else OndaIcons.Star,
            if (starred) "Tirar ${f.name} das favoritas" else "Favoritar ${f.name}",
            { UserStore.toggleFolder(f.path) },
            tint = if (starred) OndaColors.AccentOnBg else OndaColors.Muted,
        )
    }
}

/** Retrô: uma pasta na lista, com ícone, nome, onde está, detalhes e favoritar. */
@Composable
private fun FolderLine(f: com.interbus.ondaplayer.data.Folder, starred: Boolean, onInfo: () -> Unit) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().clickable { nav.open(Route.FolderR(f.path)) }.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (starred) OndaColors.Accent else OndaColors.Surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(OndaIcons.Folder, null, Modifier.size(20.dp), tint = if (starred) OndaColors.AccentInk else OndaColors.Soft)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(f.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${humanPlace(f.path)} · ${plural(f.tracks.size, "música", "músicas")}", style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleButton(
            OndaIcons.Info, "Detalhes da pasta", onInfo,
            background = Color.Transparent, border = false, tint = OndaColors.Soft,
        )
        CircleButton(
            if (starred) OndaIcons.StarFilled else OndaIcons.Star,
            if (starred) "Tirar dos favoritos" else "Favoritar pasta",
            { UserStore.toggleFolder(f.path) },
            background = Color.Transparent, border = false,
            tint = if (starred) OndaColors.AccentOnBg else OndaColors.Soft,
        )
    }
}

private const val SD_CARD = "Cartão SD"
private const val INTERNAL = "Memória interna"

/**
 * Lugar onde a pasta está guardada e o caminho dentro dele. O caminho da memória interna vem sem a
 * raiz ("/Download"); o do cartão vem inteiro ("/storage/1A2B-3C4D/Música"), com qualquer nome de volume.
 */
private fun folderPlace(path: String): Pair<String, List<String>> {
    val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
    return if (path.startsWith("/storage/") && parts.size >= 2 && parts[1] != "emulated") {
        SD_CARD to parts.drop(2)
    } else {
        INTERNAL to parts.dropWhile { it == "storage" || it == "emulated" || it.all(Char::isDigit) }
    }
}

/**
 * Onde a pasta mora, em linguagem de gente: "Memória interna · Download"
 * ou "Cartão SD · Música", em vez do caminho cru.
 */
fun humanPlace(path: String): String {
    val (place, rest) = folderPlace(path)
    val parent = rest.dropLast(1)
    return if (parent.isEmpty()) place else "$place · ${parent.joinToString(" › ")}"
}

// ───────────────────────── Playlists ─────────────────────────

data class SmartList(val key: String, val name: String, val tracks: List<Track>)

private const val RECENT_SECONDS = 30L * 24 * 3600

fun smartLists(lib: Library, user: UserData, nowSeconds: Long = System.currentTimeMillis() / 1000): List<SmartList> {
    val monthAgo = nowSeconds - RECENT_SECONDS
    return listOf(
        SmartList("fav", "Favoritas", user.favorites.mapNotNull { lib.byId[it] }),
        SmartList("new", "Adicionadas", lib.tracks.filter { it.dateAdded >= monthAgo }.sortedByDescending { it.dateAdded }),
        SmartList("top", "Mais tocadas", user.playCounts.entries.sortedByDescending { it.value }.take(50).mapNotNull { lib.byId[it.key] }),
        SmartList("recent", "Recentes", user.recent.mapNotNull { lib.byId[it] }),
    )
}

@Composable
fun PlaylistsScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val land = isLandscape
    var nowSeconds by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    val smart = remember(lib, user, nowSeconds, land) { smartLists(lib, user, nowSeconds).chunked(if (land) 4 else 2) }
    LaunchedWhileStarted(lib.tracks) {
        while (true) {
            val nowMs = System.currentTimeMillis()
            nowSeconds = nowMs / 1000
            val expiresAt = lib.tracks.asSequence().map { it.dateAdded + RECENT_SECONDS + 1 }
                .filter { it > nowSeconds }.minOrNull() ?: break
            kotlinx.coroutines.delay((expiresAt * 1000 - nowMs).coerceAtLeast(1))
        }
    }
    val loader = rememberPlaylistLoader(lib)
    val flat = OndaShapes.flat
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            if (flat) TabHeader("Playlists", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                SearchAction()
                IconAction(OndaIcons.Upload, "Carregar playlist de um arquivo", { loader.launch() })
                // Tela estreita ou letra grande: "Nova" perde o ícone e, no aperto maior, vira só o "+".
                val room = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
                MainAction("Nova playlist", if (room >= 380f || room < 320f) OndaIcons.Plus else null, if (room >= 320f) "Nova" else null) {
                    nav.open(Route.PlaylistEdit(0L))
                }
            } else ScreenTitle("Playlists", null) {
                CircleButton(OndaIcons.Upload, "Carregar playlist de um arquivo", { loader.launch() }, size = 44.dp, iconSize = 20.dp)
                PillButton("Nova", OndaIcons.Plus, { nav.open(Route.PlaylistEdit(0L)) }, background = OndaColors.Accent, content = OndaColors.AccentInk, height = 44.dp)
            }
        }
        items(smart) { pair ->
            if (flat) SmartRow(pair) { nav.open(Route.PlaylistR(it)) } else Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { s ->
                    Row(
                        Modifier.weight(1f).height(76.dp).clip(RoundedCornerShape(20.dp)).background(OndaColors.Surface)
                            .border(1.dp, OndaColors.Line, RoundedCornerShape(20.dp))
                            .clickable { nav.open(Route.PlaylistR(s.key)) }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface3), contentAlignment = Alignment.Center) {
                            Icon(smartIcon(s.key), null, Modifier.size(20.dp), tint = OndaColors.AccentOnBg)
                        }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(s.name, style = OndaType.Body.copy(fontSize = OndaType.Button.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plural(s.tracks.size, "música", "músicas"), style = OndaType.Tiny)
                        }
                    }
                }
            }
        }
        enterItem(1) {
            if (flat) SectionHeader(
                "Suas playlists", if (user.playlists.isEmpty()) null else user.playlists.size.toString(),
                Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp), style = OndaType.Title,
            )
            else SectionLabel("Suas playlists", Modifier.padding(start = 20.dp, top = 26.dp, bottom = 6.dp))
        }
        if (user.playlists.isEmpty()) {
            enterItem(2) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                        .then(if (flat) Modifier.clip(OndaShapes.card).background(OndaColors.Surface) else Modifier.clip(RoundedCornerShape(24.dp)).drawBehind {
                            drawRoundRect(
                                OndaColors.Line.copy(alpha = 0.3f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24.dp.toPx()),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    1.5.dp.toPx(),
                                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                                ),
                            )
                        })
                        .padding(horizontal = 20.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(OndaIcons.Playlist, null, Modifier.size(34.dp), tint = OndaColors.AccentOnBg)
                    Text("Sua primeira playlist começa aqui", style = OndaType.CardTitle, modifier = Modifier.padding(top = 14.dp))
                    Text(
                        "Junte músicas de pastas diferentes num só lugar. Também dá pelo menu ⋮ de qualquer música.",
                        style = OndaType.Small, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    PillButton("Criar playlist", OndaIcons.Plus, { nav.open(Route.PlaylistEdit(0L)) }, Modifier.padding(top = 16.dp), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 44.dp)
                }
            }
        }
        items(user.playlists, key = { it.id }, contentType = { "playlist" }) { p ->
            val tracks = remember(p.trackIds, lib) { p.trackIds.mapNotNull { lib.byId[it] } }
            Row(
                Modifier.fillMaxWidth().clickable { nav.open(Route.PlaylistR("u:${p.id}")) }.padding(horizontal = 20.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Mosaic(tracks, Modifier.size(54.dp), p.cover, if (flat) OndaShapes.coverSmall else RoundedCornerShape(14.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(p.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${plural(tracks.size, "música", "músicas")} · ${formatLong(tracks.sumOf { it.durationMs })}", style = OndaType.Tiny)
                    if (p.missing.isNotEmpty()) {
                        Text(plural(p.missing.size, "ausente", "ausentes"), style = OndaType.Tiny.copy(color = OndaColors.AccentOnBg))
                    }
                }
                if (p.id in user.favoritePlaylists) Icon(OndaIcons.StarFilled, "Favoritada", Modifier.padding(end = 10.dp).size(18.dp), tint = OndaColors.AccentOnBg)
                Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

private fun smartIcon(key: String): ImageVector = when (key) {
    "fav" -> OndaIcons.HeartFilled
    "new" -> OndaIcons.Plus
    "top" -> OndaIcons.Wave
    else -> OndaIcons.Timer
}

/** Listas automáticas lado a lado: compactas e sem contorno, para as playlists da pessoa aparecerem mais. */
@Composable
private fun SmartRow(lists: List<SmartList>, onOpen: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        lists.forEach { s ->
            Row(
                Modifier.weight(1f).heightIn(min = 60.dp).clip(OndaShapes.control).background(OndaColors.Surface)
                    .clickable(role = Role.Button) { onOpen(s.key) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(smartIcon(s.key), null, Modifier.size(20.dp), tint = OndaColors.Soft)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(s.name, style = OndaType.Button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(plural(s.tracks.size, "música", "músicas"), style = OndaType.Tiny, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun Mosaic(tracks: List<Track>, modifier: Modifier, file: String? = null, shape: RoundedCornerShape = RoundedCornerShape(14.dp)) {
    Box(modifier.clip(shape).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
        if (file != null) {
            Cover(0L, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), file = file)
        } else if (tracks.isNotEmpty()) {
            val first = tracks.first()
            val ids = remember(tracks) { tracks.take(24).map { it.id } }
            Cover(first.albumId, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), first.id, mosaic = ids)
        } else {
            Icon(OndaIcons.Playlist, null, Modifier.size(22.dp), tint = OndaColors.Muted)
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OndaColors.Surface2,
        title = { Text(title, style = OndaType.CardTitle) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nome") }) },
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text("Salvar", color = OndaColors.AccentOnBg) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = OndaColors.Soft) } },
    )
}

