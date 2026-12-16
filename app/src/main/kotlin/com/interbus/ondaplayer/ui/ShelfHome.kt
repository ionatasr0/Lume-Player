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
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.Artist
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.layout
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
    val favoriteArtists = remember(lib, user.favoriteArtists) { user.favoriteArtists.mapNotNull { lib.artistByName[it] } }
    val favoriteTracks = remember(tracks, user.favorites) { tracks.filter { it.id in user.favorites } }
    val topAlbums = remember(lib, user.playCounts) { mostPlayed(lib.albums) { a -> a.tracks.sumOf { user.playCounts[it.id] ?: 0 } } }
    val topArtists = remember(lib, user.playCounts) { mostPlayed(lib.artists) { a -> a.tracks.sumOf { user.playCounts[it.id] ?: 0 } } }
    val topTracks = remember(lib, user.playCounts) { mostPlayed(lib.tracks) { user.playCounts[it.id] ?: 0 } }

    val land = isLandscape
    val albumPerRow = look.shelfAlbumCols + if (land) 3 else 0
    val artistPerRow = look.artistCols + if (land) 3 else 0
    // Faixas: 1 é lista (2 colunas deitado); de 2 em diante é grade de capas.
    val trackList = look.trackCols == 1
    val trackPerRow = if (trackList) (if (land) 2 else 1) else look.trackCols + if (land) 2 else 0
    val albumRows = remember(albums, albumPerRow) { albums.chunked(albumPerRow) }
    val artistRows = remember(artists, artistPerRow) { artists.chunked(artistPerRow) }
    val trackRows = remember(tracks, trackPerRow) { tracks.indices.chunked(trackPerRow) }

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
                            OndaMenuLabel("Visual")
                            when (tab) {
                                HomeView.Albuns -> OndaMenuGrids(listOf(2, 3, 4), look.shelfAlbumCols) { n -> OndaSettings.updateAppearance { it.copy(shelfAlbumCols = n) } }
                                HomeView.Artistas -> OndaMenuGrids(listOf(2, 3, 4), look.artistCols) { n -> OndaSettings.updateAppearance { it.copy(artistCols = n) } }
                                HomeView.Faixas -> OndaMenuGrids(listOf(1, 2, 3, 4), look.trackCols, label = { n -> if (n == 1) "Lista" else "$n×$n" }) { n -> OndaSettings.updateAppearance { it.copy(trackCols = n) } }
                            }
                            OndaMenuDivider()
                            SectionSwitch("Favoritos", look.shelfFavorites) { v -> OndaSettings.updateAppearance { it.copy(shelfFavorites = v) } }
                            SectionSwitch("Mais escutados", look.shelfTop) { v -> OndaSettings.updateAppearance { it.copy(shelfTop = v) } }
                            if (tab == HomeView.Albuns) {
                                SectionSwitch("Recém-chegados", look.shelfRecent) { v -> OndaSettings.updateAppearance { it.copy(shelfRecent = v) } }
                                SectionSwitch("Esquecidos", look.shelfForgotten) { v -> OndaSettings.updateAppearance { it.copy(shelfForgotten = v) } }
                            }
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
                            item(key = "add") { AddButton { picking = true } }
                        }
                        Plank()
                    }
                }
                if (look.shelfTop && topAlbums.isNotEmpty()) albumShelf("Mais escutados", "top", topAlbums, user)
                if (look.shelfRecent) albumShelf("Recém-chegados", "recent", recent, user)
                if (look.shelfForgotten && forgotten.isNotEmpty()) albumShelf("Esquecidos", "forgotten", forgotten, user)
                item(key = "allTitle") { SectionTitle("Todos os álbuns") }
                items(albumRows, key = { "row" + it.first().id }) { row ->
                    Column(Modifier.padding(bottom = 12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { ShelfAlbum(it, user, Modifier.weight(1f)) }
                            repeat(albumPerRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        Plank()
                    }
                }
            }
            HomeView.Artistas -> {
                if (look.shelfFavorites) item(key = "favArtists") {
                    Column {
                        SectionTitle("Favoritos")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(favoriteArtists, key = { it.name }) { ShelfArtist(it, user, Modifier.width(92.dp), movable = true) }
                            item(key = "add") { AddButton { picking = true } }
                        }
                        Plank()
                    }
                }
                if (look.shelfTop && topArtists.isNotEmpty()) item(key = "topArtists") {
                    Column {
                        SectionTitle("Mais escutados")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(topArtists, key = { it.name }) { ShelfArtist(it, user, Modifier.width(92.dp)) }
                        }
                        Plank()
                    }
                }
                item(key = "allArtists") { SectionTitle("Todos os artistas") }
                items(artistRows, key = { "artists" + it.first().name }) { row ->
                    Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { ShelfArtist(it, user, Modifier.weight(1f)) }
                        repeat(artistPerRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            HomeView.Faixas -> {
                if (look.shelfFavorites) item(key = "favTracks") {
                    Column {
                        SectionTitle("Favoritas")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(favoriteTracks, key = { _, t -> t.id }) { i, t -> ShelfTrack(t, favoriteTracks, i, "Favoritas", user, Modifier.width(104.dp)) }
                            item(key = "add") { AddButton { picking = true } }
                        }
                        Plank()
                    }
                }
                if (look.shelfTop && topTracks.isNotEmpty()) item(key = "topTracks") {
                    Column {
                        SectionTitle("Mais escutadas")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(topTracks, key = { _, t -> t.id }) { i, t -> ShelfTrack(t, topTracks, i, "Mais escutadas", user, Modifier.width(104.dp)) }
                        }
                        Plank()
                    }
                }
                item(key = "allTracks") { SectionTitle("Todas as faixas") }
                items(trackRows, key = { "tracks" + tracks[it.first()].id }) { row ->
                    if (trackList) {
                        // A TrackRow já tem margem própria: a linha vai até a borda, sem margem dobrada.
                        Row(Modifier.bleed(20.dp)) {
                            row.forEach { i -> Box(Modifier.weight(1f)) { TrackRow(tracks[i], tracks, i, origin = "Todas as músicas", vertical = 6.dp) } }
                            repeat(trackPerRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    } else {
                        Row(Modifier.padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { i -> ShelfTrack(tracks[i], tracks, i, "Todas as músicas", user, Modifier.weight(1f), small = look.trackCols >= 4) }
                            repeat(trackPerRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    if (picking) when (tab) {
        HomeView.Albuns -> Picker("Álbuns favoritos", albums, { it.id }, { picking = false }) { a ->
            PickerRow(a.title, a.artist, a.id in user.favoriteAlbums, { UserStore.toggleFavoriteAlbum(a.id) }) { m ->
                Cover(a.id, m, RoundedCornerShape(8.dp), a.firstTrackId)
            }
        }
        HomeView.Artistas -> Picker("Artistas favoritos", artists, { it.name }, { picking = false }) { a ->
            PickerRow(a.name, plural(a.tracks.size, "música", "músicas"), a.name in user.favoriteArtists, { UserStore.toggleFavoriteArtist(a.name) }) { m ->
                Cover(a.coverAlbum?.id ?: 0L, m, CircleShape, a.coverAlbum?.firstTrackId ?: 0L)
            }
        }
        HomeView.Faixas -> Picker("Faixas favoritas", tracks, { it.id }, { picking = false }) { t ->
            PickerRow(t.title, t.artist, t.id in user.favorites, { UserStore.toggleFavorite(t.id) }) { m ->
                Cover(t.albumId, m, RoundedCornerShape(8.dp), t.id)
            }
        }
    }
}

/** Os 10 mais tocados; quem nunca tocou fica de fora. */
private fun <T> mostPlayed(list: List<T>, plays: (T) -> Int): List<T> =
    list.map { it to plays(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(10).map { it.first }

/** Estica até a borda da tela, por cima da margem da lista. */
private fun Modifier.bleed(margin: androidx.compose.ui.unit.Dp): Modifier = layout { m, c ->
    val extra = (margin * 2).roundToPx()
    val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.width(80.dp).aspectRatio(1f).clip(shape).border(2.dp, OndaColors.Line, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("+ Adicionar", style = OndaType.Tiny.copy(color = OndaColors.Text)) }
}

@Composable
private fun ShelfArtist(artist: Artist, user: UserData, modifier: Modifier, movable: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    val favorite = artist.name in user.favoriteArtists
    Box(modifier) {
        ArtistTile(artist, onLongClick = { menu = true })
        OndaMenu(menu, { menu = false }) {
            OndaMenuItem(if (favorite) "Tirar dos favoritos" else "Favoritar", OndaIcons.StarFilled, { menu = false; UserStore.toggleFavoriteArtist(artist.name) })
            if (movable) {
                OndaMenuItem("Mover para a esquerda", null, { menu = false; UserStore.moveFavoriteArtist(artist.name, -1) })
                OndaMenuItem("Mover para a direita", null, { menu = false; UserStore.moveFavoriteArtist(artist.name, 1) })
            }
        }
    }
}

@Composable
private fun ShelfTrack(t: Track, queue: List<Track>, index: Int, origin: String, user: UserData, modifier: Modifier, small: Boolean = true) {
    var menu by remember { mutableStateOf(false) }
    val favorite = t.id in user.favorites
    Box(modifier) {
        TrackTile(t, queue, index, origin, small, onLongClick = { menu = true })
        OndaMenu(menu, { menu = false }) {
            OndaMenuItem(if (favorite) "Tirar dos favoritos" else "Favoritar", OndaIcons.HeartFilled, { menu = false; UserStore.toggleFavorite(t.id) })
            OndaMenuItem("Tocar a seguir", OndaIcons.PlayNext, { menu = false; Playback.playNext(t) })
            OndaMenuItem("Adicionar à fila", OndaIcons.AddQueue, { menu = false; Playback.addToQueue(t) })
        }
    }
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
private fun <T> Picker(title: String, list: List<T>, key: (T) -> Any, onClose: () -> Unit, row: @Composable (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Pronto", color = OndaColors.AccentOnBg) } },
        containerColor = OndaColors.Float,
        title = { Text(title, style = OndaType.Body) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(list, key = { key(it) }) { row(it) }
            }
        },
    )
}

@Composable
private fun PickerRow(title: String, subtitle: String, selected: Boolean, onToggle: () -> Unit, cover: @Composable (Modifier) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(role = Role.Checkbox, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover(Modifier.size(46.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (selected) "★" else "☆", style = OndaType.Title.copy(color = OndaColors.AccentOnBg))
    }
}
