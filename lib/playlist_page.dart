import 'package:flutter/material.dart';

import 'collection_page.dart';
import 'dialogs.dart';
import 'icons.dart';
import 'look.dart';
import 'player.dart';
import 'playlist_dialogs.dart';
import 'playlists.dart';
import 'shell.dart';
import 'song.dart';
import 'song_store.dart';
import 'widgets.dart';

/// Quem empresta a capa quando não há música nenhuma: o desenho colorido, sempre o mesmo para a mesma lista.
Song _nobody(int seed) => Song(id: 0, title: '', artist: '', albumId: seed, durationMs: 0, uri: '');

String _meta(List<Song> songs) => '${plural(songs.length, 'música', 'músicas')} · ${long(total(songs))}';

class PlaylistPage extends StatelessWidget {
  const PlaylistPage({super.key, required this.player, required this.store, required this.id});

  final LumePlayer player;
  final SongStore store;
  final int id;

  Future<void> _rename(BuildContext context, Playlist p) async {
    final name = await askName(context, 'Renomear playlist', initial: p.name);
    if (name != null) await Playlists.rename(id, name);
  }

  Future<void> _delete(BuildContext context, Playlist p) async {
    if (!await confirmDeletePlaylist(context, p.name) || !context.mounted) return;
    Navigator.pop(context);
    await Playlists.delete(id);
  }

  Future<void> _remove(BuildContext context, Playlist p, Song song) async {
    await Playlists.remove(id, [song.id]);
    if (!context.mounted) return;
    say(context, 'Tirada da playlist.', undo: () {
      final now = Playlists.find(id);
      if (now == null || now.ids.contains(song.id)) return;
      final ids = [...now.ids];
      Playlists.save(id: id, name: now.name, ids: ids..insert(p.ids.indexOf(song.id).clamp(0, ids.length), song.id), cover: now.cover);
    });
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([store, Playlists.all, Playlists.starred, Look.now]),
        builder: (context, _) {
          final p = Playlists.find(id);
          if (p == null) return const MissingPage();
          final songs = p.songs(store.shelves);
          final starred = Playlists.starred.value.contains(id);
          return CollectionPage(
            player: player,
            title: p.name,
            link: 'Playlist',
            meta: _meta(songs),
            face: songs.firstOrNull ?? _nobody(id),
            coverFile: p.cover,
            songs: songs,
            mosaic: songs.isNotEmpty,
            grid: true,
            empty: 'Playlist vazia. Use o menu de qualquer música para adicionar, ou abra Editar playlist.',
            menu: [
              (starred ? 'Tirar dos favoritos' : 'Favoritar playlist', starred ? Glyphs.starFilled : Glyphs.star, () => Playlists.star(id)),
              ('Editar playlist', Glyphs.pencil, () => Shell.of(context).editPlaylist(id)),
              ('Renomear', Glyphs.pencil, () => _rename(context, p)),
              ('Apagar playlist', Glyphs.trash, () => _delete(context, p)),
            ],
            extra: (song) => [('Remover da playlist', Glyphs.close, () => _remove(context, p, song))],
          );
        },
      );
}

class SmartPage extends StatelessWidget {
  const SmartPage({super.key, required this.player, required this.store, required this.list});

  final LumePlayer player;
  final SongStore store;
  final SmartList list;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([store, player.favorites, Playlists.history, Look.now]),
        builder: (context, _) {
          final songs = list.songs(store.shelves, player.favorites.value);
          return CollectionPage(
            player: player,
            title: list.label,
            link: 'Playlist automática',
            meta: _meta(songs),
            face: songs.firstOrNull ?? _nobody(list.index),
            songs: songs,
            grid: true,
            empty: list.empty,
          );
        },
      );
}
