import 'package:flutter/material.dart';

import 'dock.dart';
import 'icons.dart';
import 'landscape.dart';
import 'look.dart';
import 'order.dart';
import 'player.dart';
import 'shell.dart';
import 'shelves.dart';
import 'song.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tiles.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

/// Coleção: álbuns e artistas numa página só. Lembra o último escolhido.
class CollectionTab extends StatefulWidget {
  const CollectionTab({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  @override
  State<CollectionTab> createState() => _CollectionTabState();
}

class _CollectionTabState extends State<CollectionTab> with AutomaticKeepAliveClientMixin, SingleTickerProviderStateMixin {
  /// Trocar entre álbuns e artistas: a parede nova surge num instante.
  late final _swap = AnimationController(vsync: this, duration: const Duration(milliseconds: 200), value: 1);

  @override
  bool get wantKeepAlive => true;

  @override
  void dispose() {
    _swap.dispose();
    super.dispose();
  }

  // As listas prontas ficam guardadas: só são refeitas quando muda a biblioteca ou a ordem.
  Object? _madeFrom;
  List<Object> _made = const [];

  List<Object> _arranged() {
    final Look(:sort, :descending, :artists) = Look.now;
    final shelves = widget.store.shelves;
    final from = (shelves, sort, descending, artists);
    if (from == _madeFrom) return _made;
    _madeFrom = from;
    return _made = artists ? arrangeArtists(shelves.artists, sort, descending: descending) : arrangeAlbums(shelves.albums, sort, descending: descending);
  }

  void _show({required bool artists}) {
    if (Look.now.artists == artists) return;
    Look.now.change(artists: artists);
    _swap.forward(from: 0);
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    return ListenableBuilder(
      listenable: Listenable.merge([widget.store, Look.now]),
      builder: (context, _) {
        final c = context.c;
        final look = Look.now;
        final artists = look.artists;
        final list = _arranged();
        int columns() => Look.now.artists ? Look.now.artistColumns : Look.now.albumColumns;
        final n = columnsFor(context, columns());
        final width = (MediaQuery.sizeOf(context).width - 40 - 14 * (n - 1)) / n;
        return Rolling(
          builder: (context, physics) => CustomScrollView(
            physics: physics,
            slivers: [
              SliverSafeArea(
                bottom: false,
                sliver: SliverToBoxAdapter(child: TabHeader('Coleção', actions: [Btn(Glyphs.search, 'Buscar', Shell.of(context).openSearch, iconSize: 22)])),
              ),
              if (widget.store.state == StoreState.ready && widget.store.songs.isEmpty)
                const SliverToBoxAdapter(child: EmptyLibrary())
              else ...[
                SliverToBoxAdapter(
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(20, 12, 20, 14),
                    child: Column(
                      children: [
                        Container(
                          padding: const EdgeInsets.all(4),
                          decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.segment),
                          child: Row(
                            spacing: 4,
                            children: [
                              for (final (label, on, pick) in [('Álbuns', !artists, false), ('Artistas', artists, true)])
                                Expanded(
                                  child: Semantics(
                                    selected: on,
                                    child: AnimatedContainer(
                                      duration: const Duration(milliseconds: 180),
                                      height: 44,
                                      decoration: BoxDecoration(color: c.accent.withValues(alpha: on ? 1 : 0), borderRadius: Corner.segmentItem),
                                      child: Tap(
                                        onTap: () => _show(artists: pick),
                                        label: label,
                                        radius: Corner.segmentItem,
                                        child: Center(child: Text(label, style: c.body.weight(500).copyWith(color: on ? c.accentInk : c.text))),
                                      ),
                                    ),
                                  ),
                                ),
                            ],
                          ),
                        ),
                        const SizedBox(height: 4),
                        Row(
                          children: [
                            Expanded(
                              child: Text(artists ? plural(list.length, 'artista', 'artistas') : plural(list.length, 'álbum', 'álbuns'), maxLines: 1, style: c.small),
                            ),
                            Builder(
                              builder: (context) => TextAction(
                                'Organizar',
                                () => organizeMenu(
                                  context,
                                  from: 2,
                                  columns: columns,
                                  onColumns: (n) => artists ? look.change(artistColumns: n) : look.change(albumColumns: n),
                                ),
                                glyph: Glyphs.grid,
                              ),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ),
                SliverFadeTransition(
                  opacity: _swap,
                  sliver: SliverPadding(
                    padding: const EdgeInsets.symmetric(horizontal: 20),
                    sliver: SliverGrid.builder(
                      gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                        crossAxisCount: n,
                        crossAxisSpacing: 14,
                        mainAxisSpacing: 18,
                        mainAxisExtent: width + (artists ? ArtistTile.textHeight(context) : WallTile.textHeight(context)),
                      ),
                      itemCount: list.length,
                      itemBuilder: (context, i) => switch (list[i]) {
                        final Artist a => ArtistTile(artist: a),
                        final Album a => WallTile(player: widget.player, album: a),
                        _ => null,
                      },
                    ),
                  ),
                ),
              ],
              SliverToBoxAdapter(child: SizedBox(height: Dock.space(context, withTabs: true))),
            ],
          ),
        );
      },
    );
  }
}
