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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
 * Início: parede de álbuns. Em cima, filtros por pasta e o botão "Tocar aleatório"
 * (que toca o que o filtro mostra). O álbum que está tocando ganha a etiqueta "Tocando".
 */
@Composable
fun HomeScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val look by OndaSettings.appearance.collectAsState()
    val folders = remember(lib, user.favoriteFolders) {
        val favs = lib.folders.filter { it.path in user.favoriteFolders }
        (favs + lib.folders.sortedByDescending { it.tracks.size }).distinctBy { it.path }.take(6)
    }
    var filterPath by rememberSaveable { mutableStateOf<String?>(null) }
    val filters = listOf(HomeFilter(null, "Tudo")) + folders.map { HomeFilter(it.path, it.name) }
    // No Início simples não há filtros: sempre tudo.
    val current = if (look.simpleHome) filters.first() else filters.firstOrNull { it.path == filterPath } ?: filters.first()
    val favPlaylist = user.playlists.firstOrNull { it.id in user.favoritePlaylists }
    val favFolder = lib.folders.firstOrNull { it.path in user.favoriteFolders }
    val tracks = remember(lib, current.path) {
        if (current.path == null) lib.tracks else lib.tracks.filter { it.folderPath == current.path }
    }
    // No Início simples só faixas: álbuns e artistas têm aba própria.
    val view = if (look.simpleHome) com.interbus.ondaplayer.data.HomeView.Faixas else look.homeView
    val sort = look.homeSort
    val desc = look.homeSortDesc
    val albums = remember(lib, current.path, sort, desc) {
        val ids = tracks.mapTo(HashSet()) { it.albumId }
        sortAlbums(lib.albums.filter { it.id in ids }, sort, desc)
    }
    val playingAlbum by remember { derivedStateOf { Playback.now?.albumId } }
    val land = isLandscape
    val trackList = remember(tracks, view, sort, desc) {
        if (view != com.interbus.ondaplayer.data.HomeView.Faixas) emptyList()
        else ordered(
            when (sort) {
                HomeSort.Nome -> tracks.sortedBy { sortName(it.title) }
                HomeSort.Recentes -> tracks.sortedBy { it.dateAdded }
                HomeSort.Ano -> tracks.sortedBy { it.year }
            },
            desc,
        )
    }
    val artists = remember(lib, tracks, view, sort, desc) {
        if (view != com.interbus.ondaplayer.data.HomeView.Artistas) emptyList()
        else {
            val names = tracks.mapTo(HashSet()) { it.artist }
            sortArtists(lib.artists.filter { it.name in names }, sort, desc)
        }
    }
    val setView: (com.interbus.ondaplayer.data.HomeView) -> Unit = { v -> OndaSettings.updateAppearance { it.copy(homeView = v) } }

    // Quantos por linha vem do botão "Organizar" (número fixo: não muda com o tamanho da exibição).
    // Deitado cabe mais: álbuns e artistas ganham 3 colunas a mais; a lista de faixas vira 2 colunas.
    val cols = look.colsFor(view)
    val trackRows = view == com.interbus.ondaplayer.data.HomeView.Faixas && cols == 1
    val gridCols = when {
        trackRows -> if (land) 2 else 1
        view == com.interbus.ondaplayer.data.HomeView.Faixas -> if (land) cols + 2 else cols
        else -> if (land) cols + 3 else cols
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(gridCols),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LocalBottomSpace.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
            Column(Modifier.enter(0)) {
                Row(Modifier.fillMaxWidth().padding(top = if (land) 8.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Toque longo no logo abre direto o Audio Lab.
                    LogoMark(Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = {}, onLongClick = { nav.open(Route.Labs) }, onLongClickLabel = "Abrir o Audio Lab"))
                    Spacer(Modifier.weight(1f))
                    // A pesquisa fica só no botão de baixo, ao lado da barra (mais perto do dedão).
                    CircleButton(OndaIcons.Sliders, "Ajustes", { nav.open(Route.Settings) })
                }
                if (look.welcome && look.name.isNotBlank()) {
                    Text(
                        "${greeting()}, ${look.name.trim()}",
                        style = if (land) OndaType.Small else OndaType.Title,
                        modifier = Modifier.padding(top = if (land) 2.dp else 14.dp),
                    )
                }
            }
        }
        if (lib.tracks.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") { EmptyLibrary() }
            return@LazyVerticalGrid
        }
        if (look.simpleHome && (favPlaylist != null || favFolder != null)) item(span = { GridItemSpan(maxLineSpan) }, key = "favorites") {
            Column(Modifier.enter(1).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                favPlaylist?.let { p -> FavoritePlaylistCard(p, p.trackIds.mapNotNull { lib.byId[it] }) }
                favFolder?.let { f -> FavoriteFolderCard(f.name, f.path, f.tracks.size) }
            }
        }
        if (land && !look.simpleHome) item(span = { GridItemSpan(maxLineSpan) }, key = "filtersLand") {
            // Deitado: filtros e "Tocar aleatório" na mesma linha, para sobrar altura para as capas.
            Row(Modifier.enter(1).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters, key = { it.path ?: "" }) { f ->
                        AccentChip(f.label, f.path == current.path) { filterPath = f.path }
                    }
                }
                Spacer(Modifier.width(10.dp))
                PillButton("Tocar aleatório · ${tracks.size}", OndaIcons.Shuffle, {
                    Playback.play(tracks, shuffle = true, from = if (current.path == null) "Todas as músicas" else current.label)
                }, background = OndaColors.Accent, content = OndaColors.AccentInk, height = 44.dp)
            }
        }
        if (!land && !look.simpleHome) item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
            Column(Modifier.enter(1)) {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (filters.size > 2) {
                        LazyRow(
                            Modifier.weight(1f).layout { m, c ->
                                // A fileira de filtros sai pela margem esquerda da grade, até a borda da tela.
                                val extra = 20.dp.roundToPx()
                                val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
                                layout(c.maxWidth, p.height) { p.place(-extra, 0) }
                            },
                            contentPadding = PaddingValues(start = 20.dp, end = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(filters, key = { it.path ?: "" }) { f ->
                                AccentChip(f.label, f.path == current.path) { filterPath = f.path }
                            }
                        }
                    } else Spacer(Modifier.weight(1f))
                }
                ShuffleAllButton(tracks.size, Modifier.padding(top = 14.dp)) {
                    Playback.play(tracks, shuffle = true, from = if (current.path == null) "Todas as músicas" else current.label)
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
            Row(Modifier.enter(1).fillMaxWidth().padding(top = if (land) 6.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(view.label, style = OndaType.Title, maxLines = 1, modifier = Modifier.weight(1f))
                if (look.simpleHome) {
                    CircleButton(OndaIcons.Shuffle, "Tocar aleatório", { Playback.play(tracks, shuffle = true, from = "Todas as músicas") }, size = 36.dp, iconSize = 17.dp)
                    Spacer(Modifier.width(8.dp))
                }
                OrganizeButton(look, view, if (look.simpleHome) null else setView)
            }
        }
        when (view) {
            com.interbus.ondaplayer.data.HomeView.Albuns -> itemsIndexed(albums, key = { _, a -> "a${a.id}" }) { i, a ->
                Box(if (i < 8) Modifier.enter(2 + i / 2) else Modifier) {
                    WallTile(a, playing = a.id == playingAlbum) { nav.open(Route.AlbumR(a.id)) }
                }
            }
            com.interbus.ondaplayer.data.HomeView.Faixas -> itemsIndexed(trackList, key = { _, t -> "t${t.id}" }) { i, t ->
                val origin = if (current.path == null) "Todas as músicas" else current.label
                if (trackRows) {
                    // Lista (1 por linha): encosta nas bordas como nas outras telas (a TrackRow já tem margem).
                    Box(if (gridCols == 1) Modifier.layout { m, c ->
                        val extra = 16.dp.roundToPx()
                        val p = m.measure(c.copy(minWidth = c.minWidth + extra, maxWidth = c.maxWidth + extra))
                        layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
                    } else Modifier) {
                        TrackRow(t, trackList, i, origin = origin)
                    }
                } else {
                    Box(if (i < 8) Modifier.enter(2 + i / 2) else Modifier) { TrackTile(t, trackList, i, origin, small = gridCols >= 4) }
                }
            }
            com.interbus.ondaplayer.data.HomeView.Artistas -> itemsIndexed(artists, key = { _, a -> "r${a.name}" }) { i, a ->
                Box(if (i < 12) Modifier.enter(2 + i / 3) else Modifier) { ArtistTile(a) }
            }
        }
    }
}

/**
 * Botão pequeno "Organizar" do Início: escolhe o que aparece (Álbuns, Faixas ou Artistas) e quantos
 * por linha. O menu fica aberto enquanto se escolhe, para combinar as duas coisas de uma vez.
 */
@Composable
private fun OrganizeButton(
    look: com.interbus.ondaplayer.data.AppearanceConfig,
    view: com.interbus.ondaplayer.data.HomeView,
    /** Nulo esconde o "Mostrar" (abas e Início simples têm um conteúdo fixo). */
    onView: ((com.interbus.ondaplayer.data.HomeView) -> Unit)?,
    showSimpleSwitch: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(OndaColors.Surface)
                .border(1.dp, OndaColors.Line, RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Organizar") { open = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (view == com.interbus.ondaplayer.data.HomeView.Faixas && look.trackCols == 1) OndaIcons.Rows else OndaIcons.Grid,
                null, Modifier.size(15.dp), tint = OndaColors.Text,
            )
            Text(
                "Organizar",
                style = OndaType.Button.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OndaColors.Text),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        OndaMenu(open, { open = false }) {
            val views = com.interbus.ondaplayer.data.HomeView.entries
            if (onView != null) {
                OndaMenuLabel("Mostrar")
                OndaMenuSegments(views.map { it.label }, views.indexOf(view)) { onView(views[it]) }
            }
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
            OndaMenuGrids(options, look.colsFor(view), label = { n -> when (n) { 1 -> "Lista"; 2 -> "Grande"; 3 -> "Média"; else -> "Pequena" } }) { n ->
                OndaSettings.updateAppearance {
                    when (view) {
                        com.interbus.ondaplayer.data.HomeView.Albuns -> it.copy(albumCols = n)
                        com.interbus.ondaplayer.data.HomeView.Faixas -> it.copy(trackCols = n)
                        com.interbus.ondaplayer.data.HomeView.Artistas -> it.copy(artistCols = n)
                    }
                }
            }
            if (showSimpleSwitch) {
                OndaMenuDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text("Início simples", style = OndaType.Body.copy(fontSize = 13.5.sp))
                        Text("Álbuns e Artistas vão para a barra", style = OndaType.Tiny)
                    }
                    OndaSwitch(look.simpleHome, { v -> OndaSettings.updateAppearance { it.copy(simpleHome = v) } })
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

/** Abas "Álbuns" e "Artistas" da barra, no Início simples. */
@Composable
fun LibraryGridScreen(lib: Library, view: com.interbus.ondaplayer.data.HomeView) {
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
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(view.label, style = OndaType.Title, maxLines = 1, modifier = Modifier.weight(1f))
                OrganizeButton(look, view, null, showSimpleSwitch = false)
            }
        }
        if (isAlbums) items(albums, key = { it.id }) { a ->
            WallTile(a, playing = a.id == playingAlbum) { nav.open(Route.AlbumR(a.id)) }
        } else items(artists, key = { it.name }) { a -> ArtistTile(a) }
    }
}

/** Nome para ordenar de A a Z, ignorando símbolos no começo. */
private fun sortName(s: String) = s.lowercase().trimStart('-', ' ', '"', '\'', '(')

/** Início simples: a playlist favorita, em destaque. */
@Composable
private fun FavoritePlaylistCard(p: com.interbus.ondaplayer.data.Playlist, tracks: List<Track>) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(20.dp)).background(OndaColors.Accent)
            .clickable(role = Role.Button, onClickLabel = "Abrir a playlist") { nav.open(Route.PlaylistR("u:${p.id}")) }
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mosaic(tracks, Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.name, style = OndaType.Body.copy(color = OndaColors.AccentInk), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Playlist favorita · ${plural(tracks.size, "música", "músicas")}", style = OndaType.Tiny.copy(color = OndaColors.AccentInk), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleButton(OndaIcons.Play, "Tocar playlist favorita", { if (tracks.isNotEmpty()) Playback.play(tracks, 0, from = p.name) }, background = OndaColors.AccentInk, tint = OndaColors.Accent, border = false, iconSize = 18.dp)
    }
}

/** Início simples: a pasta favorita. */
@Composable
private fun FavoriteFolderCard(name: String, path: String, count: Int) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(20.dp)).background(OndaColors.Surface)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = "Abrir a pasta") { nav.open(Route.FolderR(path)) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Folder, null, Modifier.size(24.dp), tint = OndaColors.AccentOnBg)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Pasta favorita · ${plural(count, "música", "músicas")}", style = OndaType.Tiny, maxLines = 1)
        }
        Icon(OndaIcons.StarFilled, null, Modifier.size(18.dp), tint = OndaColors.AccentOnBg)
    }
}

/** Faixa em grade (2×2 ou mais): capa, título e artista. Tocar toca a partir dela. */
@Composable
private fun TrackTile(t: Track, queue: List<Track>, index: Int, origin: String, small: Boolean) {
    val playing by remember(t.id) { derivedStateOf { Playback.now?.id == t.id } }
    val source = remember { MutableInteractionSource() }
    Column(Modifier.pressScale(source, 0.96f).clickable(interactionSource = source, indication = null) { Playback.play(queue, index, from = origin) }) {
        Cover(t.albumId, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(if (small) 12.dp else 18.dp), t.id)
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

/** Filtro em pílula: o escolhido fica verde. */
@Composable
fun AccentChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) OndaColors.Accent else OndaColors.Surface, label = "achip")
    val fg by animateColorAsState(if (selected) OndaColors.AccentInk else OndaColors.Text, label = "achipText")
    Box(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, if (selected) Color.Transparent else OndaColors.Line, RoundedCornerShape(50))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OndaType.Button.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** O botão verde de largura total: "Tocar aleatório" e quantas músicas entram. */
@Composable
fun ShuffleAllButton(count: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressScale(source, 0.97f)
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(50))
            .background(OndaColors.Accent)
            .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClickLabel = "Tocar aleatório", onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Shuffle, null, Modifier.size(20.dp), tint = OndaColors.AccentInk)
        Text("Tocar aleatório", style = OndaType.Button.copy(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = OndaColors.AccentInk), modifier = Modifier.padding(start = 10.dp).weight(1f))
        Text(plural(count, "música", "músicas"), style = OndaType.Numbers.copy(color = OndaColors.AccentInk.copy(alpha = 0.7f), fontWeight = FontWeight.SemiBold))
    }
}

/** Capa grande da parede, com a etiqueta "Tocando" quando é o álbum atual. */
@Composable
private fun WallTile(album: com.interbus.ondaplayer.data.Album, playing: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.pressScale(source, 0.96f).clickable(interactionSource = source, indication = null, onClick = onClick)) {
        Box {
            Cover(album.id, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(20.dp), album.firstTrackId)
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
        Modifier.height(28.dp).clip(RoundedCornerShape(50)).background(OndaColors.Accent).padding(horizontal = 10.dp),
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
    val favs = lib.folders.filter { it.path in user.favoriteFolders }
    var infoFor by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val land = isLandscape
    infoFor?.let { p -> lib.folderByPath[p]?.let { f -> FolderInfoSheet(f) { infoFor = null } } }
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
        if (land) items(lib.folders.chunked(2), key = { it.first().path }) { pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEach { f -> Box(Modifier.weight(1f)) { FolderLine(f, user) { infoFor = f.path } } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        } else items(lib.folders, key = { it.path }) { f -> FolderLine(f, user) { infoFor = f.path } }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

/** Uma pasta na lista: ícone, nome, onde está, detalhes e favoritar. */
@Composable
private fun FolderLine(f: com.interbus.ondaplayer.data.Folder, user: UserData, onInfo: () -> Unit) {
    val nav = LocalNav.current
            val starred = f.path in user.favoriteFolders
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

/**
 * Onde a pasta mora, em linguagem de gente: "Memória interna · Download"
 * ou "Cartão SD · Música", em vez do caminho cru.
 */
fun humanPlace(path: String): String {
    val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
    val (place, rest) = if (path.startsWith("/storage/") && parts.size >= 2 && parts[1] != "emulated") {
        "Cartão SD" to parts.drop(2)
    } else {
        "Memória interna" to parts.dropWhile { it == "storage" || it == "emulated" || it.all(Char::isDigit) }
    }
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
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            ScreenTitle("Playlists", null) {
                PillButton("Nova", OndaIcons.Plus, { nav.open(Route.PlaylistEdit(0L)) }, background = OndaColors.Accent, content = OndaColors.AccentInk, height = 44.dp)
            }
        }
        items(smart) { pair ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { s ->
                    Row(
                        Modifier.weight(1f).height(76.dp).clip(RoundedCornerShape(20.dp)).background(OndaColors.Surface)
                            .border(1.dp, OndaColors.Line, RoundedCornerShape(20.dp))
                            .clickable { nav.open(Route.PlaylistR(s.key)) }.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface3), contentAlignment = Alignment.Center) {
                            val icon = when (s.key) {
                                "fav" -> OndaIcons.HeartFilled
                                "new" -> OndaIcons.Plus
                                "top" -> OndaIcons.Wave
                                else -> OndaIcons.Timer
                            }
                            Icon(icon, null, Modifier.size(20.dp), tint = OndaColors.AccentOnBg)
                        }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(s.name, style = OndaType.Body.copy(fontSize = OndaType.Button.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plural(s.tracks.size, "música", "músicas"), style = OndaType.Tiny)
                        }
                    }
                }
            }
        }
        enterItem(1) { SectionLabel("Suas playlists", Modifier.padding(start = 20.dp, top = 26.dp, bottom = 6.dp)) }
        if (user.playlists.isEmpty()) {
            enterItem(2) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .drawBehind {
                            drawRoundRect(
                                OndaColors.Line.copy(alpha = 0.3f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24.dp.toPx()),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    1.5.dp.toPx(),
                                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                                ),
                            )
                        }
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
        items(user.playlists, key = { it.id }) { p ->
            val tracks = p.trackIds.mapNotNull { lib.byId[it] }
            Row(
                Modifier.fillMaxWidth().clickable { nav.open(Route.PlaylistR("u:${p.id}")) }.padding(horizontal = 20.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Mosaic(tracks, Modifier.size(54.dp))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(p.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${plural(tracks.size, "música", "músicas")} · ${formatLong(tracks.sumOf { it.durationMs })}", style = OndaType.Tiny)
                }
                if (p.id in user.favoritePlaylists) Icon(OndaIcons.StarFilled, "Favoritada", Modifier.padding(end = 10.dp).size(18.dp), tint = OndaColors.AccentOnBg)
                Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

@Composable
fun Mosaic(tracks: List<Track>, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
        if (tracks.isNotEmpty()) {
            val first = tracks.first()
            Cover(first.albumId, Modifier.fillMaxSize(), RoundedCornerShape(0.dp), first.id, mosaic = tracks.map { it.id })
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

