package com.interbus.ondaplayer.ui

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
import com.interbus.ondaplayer.data.UserData
import com.interbus.ondaplayer.data.UserStore

@Composable
fun AlbumDetail(lib: Library, id: Long) {
    val nav = LocalNav.current
    val album = lib.albumById[id] ?: return MissingScreen()
    val formats = album.tracks.map { it.format }.distinct().joinToString("/")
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
    )
}

@Composable
fun ArtistDetail(lib: Library, name: String) {
    val artist = lib.artistByName[name] ?: return MissingScreen()
    val cover = artist.coverAlbum
    CollectionScreen(
        title = artist.name,
        link = null,
        onLink = null,
        meta = "${plural(artist.albums.size, "álbum", "álbuns")} · ${plural(artist.tracks.size, "música", "músicas")}",
        albumId = cover?.id ?: 0L,
        trackId = artist.tracks.firstOrNull()?.id ?: 0L,
        tracks = artist.tracks,
        leading = TrackLeading.Cover,
        albums = artist.albums,
    )
}

@Composable
fun FolderDetail(lib: Library, user: UserData, path: String) {
    val folder = lib.folderByPath[path] ?: return MissingScreen()
    val first = folder.tracks.firstOrNull()
    val starred = path in user.favoriteFolders
    CollectionScreen(
        title = folder.name,
        link = folder.path,
        onLink = null,
        meta = "${plural(folder.tracks.size, "música", "músicas")} · ${formatLong(folder.tracks.sumOf { it.durationMs })}",
        albumId = first?.albumId ?: 0L,
        trackId = first?.id ?: 0L,
        tracks = folder.tracks,
        leading = TrackLeading.Cover,
        menu = listOf((if (starred) "Tirar dos favoritos" else "Favoritar pasta") to { UserStore.toggleFolder(path) }),
    )
}

@Composable
fun PlaylistDetail(lib: Library, user: UserData, key: String) {
    val nav = LocalNav.current
    var renaming by remember { mutableStateOf(false) }
    if (key.startsWith("u:")) {
        val id = key.removePrefix("u:").toLongOrNull()
        val p = user.playlists.firstOrNull { it.id == id } ?: return MissingScreen()
        val tracks = p.trackIds.mapNotNull { lib.byId[it] }
        val first = tracks.firstOrNull()
        CollectionScreen(
            title = p.name,
            link = "Playlist",
            onLink = null,
            meta = "${plural(tracks.size, "música", "músicas")} · ${formatLong(tracks.sumOf { it.durationMs })}",
            albumId = first?.albumId ?: p.id,
            trackId = first?.id ?: 0L,
            tracks = tracks,
            leading = TrackLeading.Cover,
            menu = listOf(
                "Editar playlist" to { nav.open(Route.PlaylistEdit(p.id)) },
                "Renomear" to { renaming = true },
                "Apagar playlist" to {
                    UserStore.deletePlaylist(p.id)
                    nav.back()
                },
            ),
            trackExtraMenu = { t -> listOf("Remover da playlist" to { UserStore.removeFromPlaylist(p.id, t.id) }) },
            emptyText = "Playlist vazia. Use o menu ⋮ de qualquer música para adicionar.",
        )
        if (renaming) NameDialog("Renomear playlist", p.name, { renaming = false }) {
            UserStore.renamePlaylist(p.id, it)
            renaming = false
        }
    } else {
        val s = smartLists(lib, user).firstOrNull { it.key == key } ?: return MissingScreen()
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
