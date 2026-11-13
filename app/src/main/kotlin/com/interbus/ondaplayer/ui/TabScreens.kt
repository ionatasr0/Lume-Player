package com.interbus.ondaplayer.ui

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

@Composable
fun HomeScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val labs by OndaSettings.labs.collectAsState()
    val look by OndaSettings.appearance.collectAsState()
    val last: Track? = user.recent.firstNotNullOfOrNull { lib.byId[it] } ?: lib.albums.firstOrNull()?.tracks?.firstOrNull()
    val folders = lib.folders.filter { it.path in user.favoriteFolders }.ifEmpty { lib.folders.sortedByDescending { it.tracks.size }.take(6) }
    val recentAlbums = user.recent.mapNotNull { lib.byId[it]?.albumId }.distinct().mapNotNull { lib.albumById[it] }.take(12)

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Toque longo no logo abre direto o Audio Lab.
                LogoMark(Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = {}, onLongClick = { nav.open(Route.Labs) }, onLongClickLabel = "Abrir o Audio Lab"))
                Spacer(Modifier.weight(1f))
                CircleButton(OndaIcons.Search, "Pesquisar", { nav.open(Route.Search) })
                Spacer(Modifier.width(8.dp))
                CircleButton(OndaIcons.Sliders, "Ajustes", { nav.open(Route.Settings) })
            }
            if (look.welcome && look.name.isNotBlank()) {
                Text(
                    "${greeting()}, ${look.name.trim()}",
                    style = OndaType.Title,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
                )
            }
        }
        // Com música tocando o miniplayer já mostra a atual: aqui entra o que vem a seguir.
        val now = Playback.now
        if (now == null) {
            if (last != null) enterItem(1) { ContinueCard(last, lib) }
        } else if (now.upcoming.isNotEmpty()) {
            enterItem(2) { UpNextCard() }
        }
        if (folders.isNotEmpty()) {
            enterItem(3) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp), verticalAlignment = Alignment.Bottom) {
                    Text("Pastas", style = OndaType.Title, modifier = Modifier.weight(1f))
                    Text("Ver todas", style = OndaType.Small.copy(color = OndaColors.Soft), modifier = Modifier.clickable { nav.openTab(OndaTab.Pastas) })
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 14.dp)) {
                    items(folders, key = { it.path }) { f ->
                        Column(
                            Modifier.size(128.dp, 100.dp).clip(RoundedCornerShape(20.dp)).background(OndaColors.Surface)
                                .border(1.dp, OndaColors.Line, RoundedCornerShape(20.dp))
                                .clickable { nav.open(Route.FolderR(f.path)) }.padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(OndaIcons.Folder, null, Modifier.size(20.dp), tint = OndaColors.Accent)
                            Column {
                                Text(f.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(plural(f.tracks.size, "música", "músicas"), style = OndaType.Tiny)
                            }
                        }
                    }
                }
            }
        }
        enterItem(4) {
            Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp), onClick = { nav.open(Route.Labs) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(OndaColors.Accent), contentAlignment = Alignment.Center) {
                        Icon(OndaIcons.Flask, null, Modifier.size(22.dp), tint = OndaColors.AccentInk)
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("Onda Labs", style = OndaType.CardTitle)
                        val parts = buildList {
                            add(if (labs.eqEnabled) "EQ ${labs.preset}" else "EQ desligado")
                            if (labs.fadeOut) add("Fade ${labs.fadeSeconds} s")
                            if (labs.bass > 0) add("Graves +${labs.bass / 100}")
                            if (labs.skipSilence) add("Sem silêncios")
                        }
                        Text(parts.joinToString(" · "), style = OndaType.Small, modifier = Modifier.padding(top = 2.dp))
                    }
                    Icon(OndaIcons.ChevronRight, null, Modifier.size(20.dp), tint = OndaColors.Soft)
                }
            }
        }
        if (recentAlbums.isNotEmpty()) {
            enterItem(5) {
                Text("Tocadas recentemente", style = OndaType.Title, modifier = Modifier.padding(start = 20.dp, top = 26.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 14.dp)) {
                    items(recentAlbums, key = { it.id }) { a -> AlbumTile(a, Modifier.width(112.dp)) { nav.open(Route.AlbumR(a.id)) } }
                }
            }
        }
        if (lib.tracks.isEmpty()) {
            enterItem(6) { EmptyLibrary() }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

@Composable
private fun ContinueCard(track: Track, lib: Library) {
    val nav = LocalNav.current
    val now = Playback.now
    val album = lib.albumById[track.albumId]
    Box(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp).height(188.dp).clip(RoundedCornerShape(26.dp))
            .clickable { nav.open(Route.AlbumR(track.albumId)) },
    ) {
        BlurredBackdrop(track.albumId, track.id, Modifier.matchParentSizeCompat(), radius = 50.dp)
        Box(Modifier.matchParentSizeCompat().background(Color(0x590A0806)))
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.albumId, Modifier.size(128.dp), RoundedCornerShape(18.dp), track.id)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                SectionLabel("Continuar ouvindo")
                Text(track.title, style = OndaType.Title.copy(fontSize = OndaType.Title.fontSize * 1.1f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Text(track.artist, style = OndaType.Small.copy(color = Color(0xD1FFF4E6)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(
                        if (now?.isPlaying == true) OndaIcons.Pause else OndaIcons.Play,
                        "Tocar",
                        {
                            if (now != null) Playback.toggle()
                            else {
                                val list = album?.tracks ?: listOf(track)
                                Playback.play(list, list.indexOfFirst { it.id == track.id }.coerceAtLeast(0), from = album?.title ?: track.album)
                            }
                        },
                        background = OndaColors.Text, tint = OndaColors.Bg, border = false, iconSize = 18.dp,
                    )
                    if (album != null) Text(album.title, style = OndaType.Small.copy(color = Color(0xD1FFF4E6)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()

/** "A seguir": as próximas da fila, que o miniplayer não mostra. */
@Composable
private fun UpNextCard() {
    val nav = LocalNav.current
    val now = Playback.now ?: return
    val next = now.upcoming.take(3).mapNotNull { i -> now.queue.getOrNull(i)?.let { i to it } }
    Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp), padding = PaddingValues(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionLabel("A seguir")
                    if (Playback.origin.isNotBlank()) {
                        Text("de ${Playback.origin}", style = OndaType.Small.copy(color = OndaColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Text(
                    "Ver fila",
                    style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = OndaColors.Accent),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { nav.openQueue() }.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            next.forEachIndexed { pos, (index, e) ->
                Row(
                    Modifier.fillMaxWidth().padding(top = if (pos == 0) 8.dp else 0.dp).clip(RoundedCornerShape(14.dp))
                        .clickable { Playback.jumpTo(index) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${pos + 1}", style = OndaType.Small.copy(color = OndaColors.Faint), modifier = Modifier.width(18.dp))
                    Cover(e.albumId, Modifier.size(44.dp), RoundedCornerShape(12.dp), e.id ?: 0L)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(e.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(e.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(OndaIcons.Play, "Tocar agora", Modifier.padding(end = 8.dp).size(16.dp), tint = OndaColors.Soft)
                }
            }
        }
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
                                f.tracks.map { it.albumId }.distinct().take(3).forEach { a ->
                                    Cover(a, Modifier.size(34.dp).padding(end = 0.dp), RoundedCornerShape(10.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                Icon(OndaIcons.StarFilled, "Favoritada", Modifier.size(18.dp), tint = OndaColors.Accent)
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
        items(lib.folders, key = { it.path }) { f ->
            val starred = f.path in user.favoriteFolders
            Row(
                Modifier.fillMaxWidth().clickable { nav.open(Route.FolderR(f.path)) }.padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
                    Icon(OndaIcons.Folder, null, Modifier.size(20.dp), tint = OndaColors.Soft)
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(f.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${f.path} · ${plural(f.tracks.size, "música", "músicas")}", style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CircleButton(
                    if (starred) OndaIcons.StarFilled else OndaIcons.Star,
                    if (starred) "Tirar dos favoritos" else "Favoritar pasta",
                    { UserStore.toggleFolder(f.path) },
                    background = Color.Transparent, border = false,
                    tint = if (starred) OndaColors.Accent else OndaColors.Soft,
                )
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

// ───────────────────────── Álbuns ─────────────────────────

@Composable
fun AlbumsScreen(lib: Library) {
    val nav = LocalNav.current
    var sort by rememberSaveable { mutableStateOf(0) }
    val albums = when (sort) {
        1 -> lib.albums.sortedByDescending { it.dateAdded }
        2 -> lib.albums.sortedByDescending { it.year }
        else -> lib.albums
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LocalBottomSpace.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ScreenTitle("Álbuns", plural(lib.albums.size, "álbum", "álbuns"), inset = 0.dp) {
                    CircleButton(OndaIcons.Search, "Pesquisar", { nav.open(Route.Search) })
                }
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("A–Z", sort == 0) { sort = 0 }
                    Chip("Recentes", sort == 1) { sort = 1 }
                    Chip("Ano", sort == 2) { sort = 2 }
                }
            }
        }
        items(albums, key = { it.id }) { a -> AlbumTile(a) { nav.open(Route.AlbumR(a.id)) } }
    }
}

// ───────────────────────── Artistas ─────────────────────────

@Composable
fun ArtistsScreen(lib: Library, user: UserData) {
    val nav = LocalNav.current
    val top = lib.artists.map { a -> a to a.tracks.sumOf { user.playCounts[it.id] ?: 0 } }
        .filter { it.second > 0 }.sortedByDescending { it.second }.take(10).map { it.first }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            ScreenTitle("Artistas", plural(lib.artists.size, "artista", "artistas")) {
                CircleButton(OndaIcons.Search, "Pesquisar", { nav.open(Route.Search) })
            }
        }
        if (top.isNotEmpty()) {
            enterItem(1) {
                SectionLabel("Mais ouvidos", Modifier.padding(start = 20.dp, top = 22.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 12.dp)) {
                    items(top, key = { it.name }) { a ->
                        Column(Modifier.width(78.dp).clickable { nav.open(Route.ArtistR(a.name)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Cover(a.coverAlbum?.id ?: 0L, Modifier.size(78.dp), CircleShape, a.tracks.first().id)
                            Text(a.name, style = OndaType.Small.copy(color = OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
        enterItem(2) { SectionLabel("Todos", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 4.dp)) }
        items(lib.artists, key = { it.name }) { a ->
            Row(
                Modifier.fillMaxWidth().clickable { nav.open(Route.ArtistR(a.name)) }.padding(horizontal = 20.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(a.coverAlbum?.id ?: 0L, Modifier.size(46.dp), CircleShape, a.tracks.first().id)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(a.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${plural(a.albums.size, "álbum", "álbuns")} · ${plural(a.tracks.size, "música", "músicas")}", style = OndaType.Tiny)
                }
                Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
}

// ───────────────────────── Playlists ─────────────────────────

data class SmartList(val key: String, val name: String, val tracks: List<Track>)

fun smartLists(lib: Library, user: UserData): List<SmartList> {
    val monthAgo = System.currentTimeMillis() / 1000 - 30L * 24 * 3600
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
    var creating by remember { mutableStateOf(false) }
    val smart = smartLists(lib, user)
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) {
            ScreenTitle("Playlists", null) {
                PillButton("Nova", OndaIcons.Plus, { creating = true }, background = OndaColors.Accent, content = OndaColors.AccentInk, height = 44.dp)
            }
        }
        items(smart.chunked(2)) { pair ->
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
                            Icon(icon, null, Modifier.size(20.dp), tint = OndaColors.Accent)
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
            enterItem(2) { Text("Crie uma playlist com o botão Nova ou pelo menu ⋮ de qualquer música.", style = OndaType.Small, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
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
                Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
            }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
    if (creating) NameDialog("Nova playlist", "", { creating = false }) { name ->
        val id = UserStore.createPlaylist(name)
        creating = false
        nav.open(Route.PlaylistR("u:$id"))
    }
}

@Composable
fun Mosaic(tracks: List<Track>, modifier: Modifier) {
    val albums = tracks.map { it.albumId }.distinct().take(4)
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
        if (albums.size < 4) {
            if (albums.isNotEmpty()) Cover(albums.first(), Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            else Icon(OndaIcons.Playlist, null, Modifier.size(22.dp), tint = OndaColors.Muted)
        } else {
            Column {
                Row(Modifier.weight(1f)) {
                    Cover(albums[0], Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(0.dp))
                    Cover(albums[1], Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(0.dp))
                }
                Row(Modifier.weight(1f)) {
                    Cover(albums[2], Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(0.dp))
                    Cover(albums[3], Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(0.dp))
                }
            }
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
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text("Salvar", color = OndaColors.Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = OndaColors.Soft) } },
    )
}

