import 'package:flutter/material.dart';

import 'dock.dart';
import 'icons.dart';
import 'player.dart';
import 'playlist_cover.dart';
import 'playlist_dialogs.dart';
import 'playlists.dart';
import 'shell.dart';
import 'song.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

/// Playlists: as automáticas, compactas, e as da pessoa.
class PlaylistsTab extends StatefulWidget {
  const PlaylistsTab({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  @override
  State<PlaylistsTab> createState() => _PlaylistsTabState();
}

class _PlaylistsTabState extends State<PlaylistsTab> with AutomaticKeepAliveClientMixin {
  @override
  bool get wantKeepAlive => true;

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final shell = Shell.of(context);
    return ListenableBuilder(
      listenable: Listenable.merge([widget.store, widget.player.favorites, Playlists.all, Playlists.starred, Playlists.history]),
      builder: (context, _) {
        final c = context.c;
        final mine = Playlists.all.value;
        // Tela estreita ou letra grande: "Nova" perde o ícone e, no aperto maior, vira só o "+".
        final room = MediaQuery.sizeOf(context).width / MediaQuery.textScalerOf(context).scale(1);
        return Rolling(
          builder: (context, physics) => CustomScrollView(
            physics: physics,
            slivers: [
              SliverSafeArea(
                bottom: false,
                sliver: SliverToBoxAdapter(
                  child: TabHeader('Playlists', actions: [
                    Btn(Glyphs.search, 'Buscar', shell.openSearch, iconSize: 22),
                    Btn(Glyphs.upload, 'Carregar playlist de um arquivo', () => loadPlaylist(this.context), iconSize: 22),
                    const SizedBox(width: 4),
                    if (room < 320)
                      Btn(Glyphs.plus, 'Nova playlist', shell.newPlaylist, bg: c.accent, color: c.accentInk)
                    else
                      MainAction('Nova', room >= 380 ? Glyphs.plus : null, shell.newPlaylist, label: 'Nova playlist'),
                  ]),
                ),
              ),
              SliverPadding(
                padding: const EdgeInsets.fromLTRB(20, 14, 20, 0),
                sliver: SliverToBoxAdapter(
                  child: Column(
                    spacing: 8,
                    children: [
                      for (final pair in [SmartList.values.sublist(0, 2), SmartList.values.sublist(2)])
                        IntrinsicHeight(
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            spacing: 8,
                            children: [for (final s in pair) Expanded(child: _SmartTile(s, s.songs(widget.store.shelves, widget.player.favorites.value).length))],
                          ),
                        ),
                    ],
                  ),
                ),
              ),
              SliverToBoxAdapter(
                child: Container(
                  margin: const EdgeInsets.fromLTRB(20, 24, 20, 6),
                  padding: const EdgeInsets.only(bottom: 8),
                  decoration: BoxDecoration(border: Border(bottom: BorderSide(color: c.surface3))),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.baseline,
                    textBaseline: TextBaseline.alphabetic,
                    children: [
                      Expanded(child: Text('Suas playlists', maxLines: 1, overflow: TextOverflow.ellipsis, style: c.title)),
                      if (mine.isNotEmpty) Text('${mine.length}', style: c.tiny),
                    ],
                  ),
                ),
              ),
              if (mine.isEmpty)
                SliverToBoxAdapter(child: _Start(shell.newPlaylist))
              else
                SliverList.builder(
                  itemCount: mine.length,
                  itemBuilder: (context, i) =>
                      _PlaylistRow(key: ValueKey(mine[i].id), playlist: mine[i], songs: mine[i].songs(widget.store.shelves), starred: Playlists.starred.value.contains(mine[i].id)),
                ),
              SliverToBoxAdapter(child: SizedBox(height: Dock.space(context, withTabs: true))),
            ],
          ),
        );
      },
    );
  }
}

class _SmartTile extends StatelessWidget {
  const _SmartTile(this.list, this.count);

  final SmartList list;
  final int count;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final songs = plural(count, 'música', 'músicas');
    return Tap(
      onTap: () => Shell.of(context).openSmart(list),
      label: '${list.label}, $songs',
      color: c.surface,
      press: 0.97,
      child: ConstrainedBox(
        constraints: const BoxConstraints(minHeight: 60),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
          child: Row(
            children: [
              Drawn(list.glyph, size: 20, color: c.soft),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(list.label, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.button),
                    Text(songs, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Start extends StatelessWidget {
  const _Start(this.onCreate);

  final VoidCallback onCreate;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 20, vertical: 8),
      padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 26),
      decoration: BoxDecoration(color: c.surface, borderRadius: Corner.card),
      child: Column(
        children: [
          Drawn(Glyphs.playlist, size: 34, color: c.accentOnBg),
          const SizedBox(height: 14),
          Text('Sua primeira playlist começa aqui', textAlign: TextAlign.center, style: c.cardTitle),
          const SizedBox(height: 6),
          Text('Junte músicas de pastas diferentes num só lugar. Também dá pelo menu de qualquer música.', textAlign: TextAlign.center, style: c.small),
          const SizedBox(height: 16),
          MainAction('Criar playlist', Glyphs.plus, onCreate),
        ],
      ),
    );
  }
}

class _PlaylistRow extends StatelessWidget {
  const _PlaylistRow({super.key, required this.playlist, required this.songs, required this.starred});

  final Playlist playlist;
  final List<Song> songs;
  final bool starred;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final meta = '${plural(songs.length, 'música', 'músicas')} · ${long(total(songs))}';
    final missing = playlist.missing == 0 ? null : plural(playlist.missing, 'ausente', 'ausentes');
    return Tap(
      onTap: () => Shell.of(context).openPlaylist(playlist.id),
      label: [playlist.name, meta, ?missing, if (starred) 'favoritada'].join(', '),
      radius: BorderRadius.zero,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 9),
        child: Row(
          children: [
            SizedBox.square(dimension: 54, child: PlaylistCover(songs: songs, file: playlist.cover)),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(playlist.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                  Text(meta, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
                  if (missing != null) Text(missing, style: c.tiny.copyWith(color: c.accentOnBg)),
                ],
              ),
            ),
            if (starred) Padding(padding: const EdgeInsets.only(left: 10), child: Drawn(Glyphs.starFilled, size: 18, color: c.accentOnBg)),
            const SizedBox(width: 10),
            Drawn(Glyphs.chevronRight, size: 18, color: c.faint),
          ],
        ),
      ),
    );
  }
}
