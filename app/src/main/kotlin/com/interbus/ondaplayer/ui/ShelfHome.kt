package com.interbus.ondaplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Album
import com.interbus.ondaplayer.data.HomeSort
import com.interbus.ondaplayer.data.HomeView
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback

/** Capa quadrada com o disco de vinil espiando pela direita. */
@Composable
fun VinylBox(modifier: Modifier, cover: @Composable (Modifier) -> Unit) {
    Box(modifier.aspectRatio(1.3f)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.height * 0.45f
            val c = Offset(size.width - r, size.height / 2f)
            drawCircle(Color(0xFF17171A), r, c)
            for (k in 1..4) drawCircle(Color(0xFF55555C), r * (1f - k * 0.13f), c, style = Stroke(1f))
        }
        cover(Modifier.fillMaxWidth(1f / 1.3f).aspectRatio(1f))
    }
}

/** Início em estantes: a música como coleção, com abas de Álbuns, Artistas e Faixas. */
@Composable
fun ShelfHomeScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val look by OndaSettings.appearance.collectAsState()
    var tab by rememberSaveable { mutableStateOf(HomeView.Albuns) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val sort = look.homeSort
    val desc = look.homeSortDesc
    val albums = remember(lib, sort, desc) {
        val asc = when (sort) {
            HomeSort.Nome -> lib.albums.sortedBy { it.title.lowercase() }
            HomeSort.Recentes -> lib.albums.sortedBy { it.dateAdded }
            HomeSort.Ano -> lib.albums.sortedBy { it.year }
        }
        if (desc) asc.asReversed() else asc
    }
    val artists = remember(lib, sort, desc) {
        val asc = when (sort) {
            HomeSort.Nome -> lib.artists.sortedBy { it.name.lowercase() }
            HomeSort.Recentes -> lib.artists.sortedBy { a -> a.tracks.maxOfOrNull { it.dateAdded } ?: 0L }
            HomeSort.Ano -> lib.artists.sortedBy { a -> a.tracks.maxOfOrNull { it.year } ?: 0 }
        }
        if (desc) asc.asReversed() else asc
    }
    val tracks = remember(lib, sort, desc) {
        val asc = when (sort) {
            HomeSort.Nome -> lib.tracks.sortedBy { it.title.lowercase() }
            HomeSort.Recentes -> lib.tracks.sortedBy { it.dateAdded }
            HomeSort.Ano -> lib.tracks.sortedBy { it.year }
        }
        if (desc) asc.asReversed() else asc
    }
    val favorites = remember(lib, user.favoriteAlbums) {
        val byId = lib.albums.associateBy { it.id }
        user.favoriteAlbums.mapNotNull { byId[it] }
    }
    val recent = remember(lib) { lib.albums.sortedByDescending { it.dateAdded }.take(10) }
    // Esquecidos: álbuns que nunca tocaram (sem contar os recém-chegados).
    val forgotten = remember(lib, user.playCounts) {
        val fresh = recent.mapTo(HashSet()) { it.id }
        lib.albums.filter { a -> a.id !in fresh && a.tracks.none { it.id in user.playCounts } }.take(10)
    }
    val perRow = if (isLandscape) 6 else 3
    val albumRows = remember(albums, perRow) { albums.chunked(perRow) }
    val artistRows = remember(artists, perRow) { artists.chunked(perRow) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LocalBottomSpace.current),
    ) {
        item(key = "head") {
            Column {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LogoMark(Modifier.clip(RoundedCornerShape(12.dp)).combinedClickableCompat { nav.open(Route.Labs) })
                    Spacer(Modifier.weight(1f))
                    CircleButton(OndaIcons.Sliders, "Ajustes", { nav.open(Route.Settings) })
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sua estante", style = OndaType.Title, maxLines = 1)
                        Text(plural(lib.tracks.size, "música", "músicas"), style = OndaType.Small, maxLines = 1)
                    }
                    Box {
                        AccentChip("Personalizar", false) { menu = true }
                        OndaMenu(menu, { menu = false }) {
                            OndaMenuLabel("Ordenar por")
                            OndaMenuSegments(HomeSort.entries.map { it.label }, sort.ordinal) { i ->
                                val picked = HomeSort.entries[i]
                                OndaSettings.updateAppearance { it.copy(homeSort = picked, homeSortDesc = picked != HomeSort.Nome) }
                            }
                            Spacer(Modifier.height(6.dp))
                            OndaMenuSegments(listOf("Crescente", "Decrescente"), if (desc) 1 else 0) { i ->
                                OndaSettings.updateAppearance { it.copy(homeSortDesc = i == 1) }
                            }
                            OndaMenuDivider()
                            SectionSwitch("Favoritos", look.shelfFavorites) { v -> OndaSettings.updateAppearance { it.copy(shelfFavorites = v) } }
                            SectionSwitch("Recém-chegados", look.shelfRecent) { v -> OndaSettings.updateAppearance { it.copy(shelfRecent = v) } }
                            SectionSwitch("Esquecidos", look.shelfForgotten) { v -> OndaSettings.updateAppearance { it.copy(shelfForgotten = v) } }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    CircleButton(
                        OndaIcons.Shuffle, "Tocar aleatório",
                        { Playback.play(tracks, shuffle = true, from = "Todas as músicas") },
                        background = OndaColors.Accent, tint = OndaColors.AccentInk, border = false,
                    )
                }
                Row(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(HomeView.Albuns, HomeView.Artistas, HomeView.Faixas).forEach { v ->
                        AccentChip(v.label, v == tab) { tab = v }
                    }
                }
            }
        }
        if (lib.tracks.isEmpty()) {
            item(key = "empty") { EmptyLibrary() }
            return@LazyColumn
        }
        when (tab) {
            HomeView.Albuns -> {
                if (look.shelfFavorites) item(key = "favorites") {
                    Column {
                        SectionTitle("Favoritos")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(favorites, key = { it.id }) { ShelfAlbum(it, user, Modifier.width(104.dp), movable = true) }
                            item(key = "add") {
                                val shape = RoundedCornerShape(12.dp)
                                Box(
                                    Modifier.width(80.dp).aspectRatio(1f).clip(shape).border(2.dp, OndaColors.Line, shape)
                                        .clickable(role = Role.Button) { picking = true },
                                    contentAlignment = Alignment.Center,
                                ) { Text("+ Adicionar", style = OndaType.Tiny.copy(color = OndaColors.Text)) }
                            }
                        }
                        Plank()
                    }
                }
                if (look.shelfRecent) albumShelf("Recém-chegados", "recent", recent, user)
                if (look.shelfForgotten && forgotten.isNotEmpty()) albumShelf("Esquecidos", "forgotten", forgotten, user)
                item(key = "allTitle") { SectionTitle("Todos os álbuns") }
                items(albumRows, key = { "row" + it.first().id }) { row ->
                    Column(Modifier.padding(bottom = 12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { ShelfAlbum(it, user, Modifier.weight(1f)) }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Plank()
                    }
                }
            }
            HomeView.Artistas -> items(artistRows, key = { "artists" + it.first().name }) { row ->
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { a -> Box(Modifier.weight(1f)) { ArtistTile(a) } }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            HomeView.Faixas -> itemsIndexed(tracks, key = { _, t -> "t" + t.id }) { i, t ->
                TrackRow(t, tracks, i, origin = "Todas as músicas", vertical = 6.dp)
            }
        }
    }

    if (picking) AlbumPicker(albums, user.favoriteAlbums) { picking = false }
}

private fun androidx.compose.foundation.lazy.LazyListScope.albumShelf(title: String, key: String, albums: List<Album>, user: UserData) {
    item(key = key) {
        Column {
            SectionTitle(title)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(albums, key = { it.id }) { ShelfAlbum(it, user, Modifier.width(104.dp)) }
            }
            Plank()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = OndaType.Body, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
}

/** A tábua da prateleira. */
@Composable
private fun Plank() {
    Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(OndaColors.Line))
}

@Composable
private fun SectionSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = OndaType.Body, modifier = Modifier.weight(1f).padding(end = 10.dp))
        OndaSwitch(on, onChange)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onLong: () -> Unit): Modifier =
    combinedClickable(onClick = {}, onLongClick = onLong, onLongClickLabel = "Abrir o Audio Lab")

/** Álbum na prateleira: tocar abre; segurar favorita (e, nos favoritos, muda a ordem). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfAlbum(album: Album, user: UserData, modifier: Modifier, movable: Boolean = false) {
    val nav = LocalNav.current
    var menu by remember { mutableStateOf(false) }
    val favorite = album.id in user.favoriteAlbums
    Box(modifier) {
        Column(
            Modifier.combinedClickable(
                onClick = { nav.open(Route.AlbumR(album.id)) },
                onLongClick = { menu = true },
                onLongClickLabel = "Opções do álbum",
            ),
        ) {
            VinylBox(Modifier.fillMaxWidth()) { m -> Cover(album.id, m, RoundedCornerShape(10.dp), album.firstTrackId) }
            Text(album.title, style = OndaType.Tiny.copy(color = OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Text(album.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OndaMenu(menu, { menu = false }) {
            OndaMenuItem(if (favorite) "Tirar dos favoritos" else "Favoritar", OndaIcons.StarFilled, { menu = false; UserStore.toggleFavoriteAlbum(album.id) })
            if (movable) {
                OndaMenuItem("Mover para a esquerda", null, { menu = false; UserStore.moveFavoriteAlbum(album.id, -1) })
                OndaMenuItem("Mover para a direita", null, { menu = false; UserStore.moveFavoriteAlbum(album.id, 1) })
            }
        }
    }
}

@Composable
private fun AlbumPicker(albums: List<Album>, favorites: List<Long>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Pronto", color = OndaColors.AccentOnBg) } },
        containerColor = OndaColors.Float,
        title = { Text("Álbuns favoritos", style = OndaType.Body) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(albums, key = { it.id }) { a ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Checkbox) { UserStore.toggleFavoriteAlbum(a.id) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(a.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(if (a.id in favorites) "★" else "☆", style = OndaType.Title.copy(color = OndaColors.AccentOnBg))
                    }
                }
            }
        },
    )
}
