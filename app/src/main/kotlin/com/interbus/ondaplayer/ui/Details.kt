package com.interbus.ondaplayer.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore

@Composable
fun AlbumDetail(lib: Library, id: Long) {
    val nav = LocalNav.current
    val user by UserStore.data.collectAsState()
    val album = lib.albumById[id] ?: return MissingScreen()
    val formats = remember(album) { album.tracks.map { it.format }.distinct().joinToString("/") }
    val meta = listOfNotNull(
        album.year.takeIf { it > 0 }?.toString(),
        plural(album.tracks.size, "música", "músicas"),
        formatLong(album.durationMs),
        formats.ifEmpty { null },
    ).joinToString(" · ")
    CollectionScreen(
        title = album.title,
        link = album.artist,
        onLink = { nav.open(Route.ArtistR(album.artist)) },
        meta = meta,
        albumId = album.id,
        trackId = album.firstTrackId,
        tracks = album.tracks,
        leading = TrackLeading.Number,
        menu = listOf("Ir para o artista" to { nav.open(Route.ArtistR(album.artist)) }),
        favorite = album.id in user.favoriteAlbums,
        onFavorite = { UserStore.toggleFavoriteAlbum(album.id) },
    )
}

@Composable
fun ArtistDetail(lib: Library, name: String) {
    val user by UserStore.data.collectAsState()
    val artist = lib.artistByName[name] ?: return MissingScreen()
    val cover = artist.coverAlbum
    CollectionScreen(
        title = artist.name,
        link = null,
        onLink = null,
        meta = "${plural(artist.albums.size, "álbum", "álbuns")} · ${plural(artist.tracks.size, "música", "músicas")}",
        albumId = cover?.id ?: 0L,
        trackId = cover?.firstTrackId ?: 0L,
        tracks = artist.tracks,
        leading = TrackLeading.Cover,
        albums = artist.albums,
        favorite = artist.name in user.favoriteArtists,
        onFavorite = { UserStore.toggleFavoriteArtist(artist.name) },
    )
}

@Composable
fun FolderDetail(lib: Library, user: UserData, path: String) {
    val folder = lib.folderByPath[path] ?: return MissingScreen()
    val starred = path in user.favoriteFolders
    val sort = FolderSort.of(path)
    val desc = FolderSort.isDescending(path, sort)
    val sorted = androidx.compose.runtime.remember(folder.tracks, sort, desc) { sort.apply(folder.tracks, desc) }
    // A capa acompanha a ordem escolhida: é sempre a da primeira música da lista ordenada.
    val first = sorted.firstOrNull()
    var details by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    CollectionScreen(
        title = folder.name,
        link = folder.path,
        onLink = null,
        meta = "${plural(folder.tracks.size, "música", "músicas")} · ${formatLong(folder.tracks.sumOf { it.durationMs })}",
        albumId = first?.albumId ?: 0L,
        trackId = first?.id ?: 0L,
        tracks = sorted,
        mosaic = remember(sorted) { sorted.take(24).map { it.id } },
        leading = TrackLeading.Cover,
            gridChoice = true,
        menu = listOf(
            "Detalhes da pasta" to { details = true },
            (if (starred) "Tirar dos favoritos" else "Favoritar pasta") to { UserStore.toggleFolder(path) },
        ),
        sort = MenuSort(
            SortMode.entries.map { m -> m.label.replaceFirstChar { it.uppercase() } },
            SortMode.entries.indexOf(sort),
            descending = desc,
            onDirection = { FolderSort.setDescending(path, it) },
        ) { i -> FolderSort.set(path, SortMode.entries[i]) },
    )
    if (details) FolderInfoSheet(folder) { details = false }
}

@Composable
fun PlaylistDetail(lib: Library, user: UserData, key: String) {
    val nav = LocalNav.current
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (key.startsWith("u:")) {
        val id = key.removePrefix("u:").toLongOrNull()
        val p = user.playlists.firstOrNull { it.id == id } ?: return MissingScreen()
        val tracks = remember(p.trackIds, lib) { p.trackIds.mapNotNull { lib.byId[it] } }
        val first = tracks.firstOrNull()
        CollectionScreen(
            title = p.name,
            link = "Playlist",
            onLink = null,
            meta = "${plural(tracks.size, "música", "músicas")} · ${formatLong(tracks.sumOf { it.durationMs })}",
            albumId = first?.albumId ?: 0L,
            trackId = first?.id ?: 0L,
            tracks = tracks,
            leading = TrackLeading.Cover,
            gridChoice = true,
            menu = listOf(
                (if (p.id in user.favoritePlaylists) "Tirar dos favoritos" else "Favoritar playlist") to { UserStore.toggleFavoritePlaylist(p.id) },
                "Editar playlist" to { nav.open(Route.PlaylistEdit(p.id)) },
                "Renomear" to { renaming = true },
                // Antes apagava num toque, sem volta.
                "Apagar playlist" to { confirmDelete = true },
            ),
            trackExtraMenu = { t -> listOf("Remover da playlist" to { UserStore.removeFromPlaylist(p.id, t.id) }) },
            emptyText = "Playlist vazia. Use o menu ⋮ de qualquer música para adicionar.",
        )
        if (renaming) NameDialog("Renomear playlist", p.name, { renaming = false }) {
            UserStore.renamePlaylist(p.id, it)
            renaming = false
        }
        if (confirmDelete) androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = OndaColors.Surface2,
            title = { Text("Apagar \"${p.name}\"?", style = OndaType.CardTitle, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = { Text("Só a playlist some. As músicas continuam no aparelho e no Onda Player.", style = OndaType.Small) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmDelete = false
                    UserStore.deletePlaylist(p.id)
                    nav.back()
                }) { Text("Apagar", style = OndaType.Button.copy(color = DangerRed)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", style = OndaType.Button) }
            },
        )
    } else {
        val s = remember(lib, user, key) { smartLists(lib, user).firstOrNull { it.key == key } } ?: return MissingScreen()
        val first = s.tracks.firstOrNull()
        CollectionScreen(
            title = s.name,
            link = "Playlist automática",
            onLink = null,
            meta = "${plural(s.tracks.size, "música", "músicas")} · ${formatLong(s.tracks.sumOf { it.durationMs })}",
            albumId = first?.albumId ?: key.hashCode().toLong(),
            trackId = first?.id ?: 0L,
            tracks = s.tracks,
            leading = TrackLeading.Cover,
            gridChoice = true,
            emptyText = when (key) {
                "fav" -> "Toque no coração do player para guardar suas favoritas aqui."
                "top", "recent" -> "Comece a ouvir e esta lista se monta sozinha."
                else -> "Nenhuma música nova nos últimos 30 dias."
            },
        )
    }
}

@Composable
fun MissingScreen() {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackHeader(null, nav.back)
        Text("Isto não está mais no aparelho.", style = OndaType.Body, modifier = Modifier.padding(24.dp))
    }
}

/** Ordens possíveis dentro de uma pasta. */
enum class SortMode(val key: String, val label: String) {
    Titulo("titulo", "título (A–Z)"),
    Artista("artista", "artista"),
    Album("album", "álbum"),
    Recentes("recentes", "mais recentes"),
    Duracao("duracao", "duração");

    /** Datas e duração começam do maior para o menor. */
    val startsDescending: Boolean get() = this == Recentes || this == Duracao

    fun apply(list: List<Track>, desc: Boolean): List<Track> = ascending(list).let { if (desc) it.asReversed() else it }

    private fun ascending(list: List<Track>): List<Track> = when (this) {
        Titulo -> list.sortedBy { it.title.lowercase().trimStart('-', ' ', '"', '\'', '(') }
        Artista -> list.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.trackNumber }))
        Album -> list.sortedWith(compareBy({ it.album.lowercase() }, { it.trackNumber }, { it.title.lowercase() }))
        Recentes -> list.sortedBy { it.dateAdded }
        Duracao -> list.sortedBy { it.durationMs }
    }
}

/** Ordem escolhida em cada pasta; fica guardada entre aberturas do app. */
object FolderSort {
    private val modes = androidx.compose.runtime.mutableStateMapOf<String, SortMode>()
    private var prefs: android.content.SharedPreferences? = null

    @Composable
    fun of(path: String): SortMode {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("onda_folder_sort", android.content.Context.MODE_PRIVATE)
        return modes[path] ?: (prefs?.getString(path, null)?.let { k -> SortMode.entries.firstOrNull { it.key == k } } ?: SortMode.Titulo)
    }

    /** Escolher outra ordem volta ao sentido natural dela. */
    fun set(path: String, mode: SortMode) {
        modes[path] = mode
        directions[path] = mode.startsDescending
        prefs?.edit()?.putString(path, mode.key)?.remove("desc:$path")?.apply()
    }

    private val directions = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()

    /** Chamar depois de [of], que abre as preferências. */
    fun isDescending(path: String, mode: SortMode): Boolean =
        directions[path] ?: (prefs?.getBoolean("desc:$path", mode.startsDescending) ?: mode.startsDescending)

    fun setDescending(path: String, desc: Boolean) {
        directions[path] = desc
        prefs?.edit()?.putBoolean("desc:$path", desc)?.apply()
    }
}
