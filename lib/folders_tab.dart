import 'package:flutter/material.dart';

import 'dock.dart';
import 'folder_info.dart';
import 'icons.dart';
import 'player.dart';
import 'shell.dart';
import 'shelves.dart';
import 'song.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

/// Pastas, separadas por onde estão guardadas. Em cada lugar, as favoritas vêm primeiro.
class FoldersTab extends StatefulWidget {
  const FoldersTab({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  @override
  State<FoldersTab> createState() => _FoldersTabState();
}

class _FoldersTabState extends State<FoldersTab> with AutomaticKeepAliveClientMixin {
  @override
  bool get wantKeepAlive => true;

  @override
  Widget build(BuildContext context) {
    super.build(context);
    return ListenableBuilder(
      listenable: Listenable.merge([widget.store, widget.player.starred]),
      builder: (context, _) {
        final starred = widget.player.starred.value;
        final folders = widget.store.shelves.folders;
        // Só entra lugar que tem pasta: sem cabeçalho vazio.
        final sections = [
          for (final place in const [sdCard, internal])
            if (folders.where((f) => f.where.place == place).toList() case final here when here.isNotEmpty)
              (place, [...here.where((f) => starred.contains(f.path)), ...here.where((f) => !starred.contains(f.path))]),
        ];
        return Rolling(
          builder: (context, physics) => CustomScrollView(
            physics: physics,
            slivers: [
              SliverSafeArea(
                bottom: false,
                sliver: SliverToBoxAdapter(child: TabHeader('Pastas', actions: [Btn(Glyphs.search, 'Buscar', Shell.of(context).openSearch, iconSize: 22)])),
              ),
              if (widget.store.state == StoreState.ready && folders.isEmpty) const SliverToBoxAdapter(child: EmptyLibrary()),
              for (final (i, (place, here)) in sections.indexed) ...[
                SliverToBoxAdapter(child: _SectionHeader(place, plural(here.length, 'pasta', 'pastas'), top: i == 0 ? 14 : 22)),
                SliverList.builder(
                  itemCount: here.length,
                  itemBuilder: (context, j) => _FolderRow(key: ValueKey(here[j].path), player: widget.player, store: widget.store, folder: here[j], starred: starred.contains(here[j].path)),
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

class _SectionHeader extends StatelessWidget {
  const _SectionHeader(this.title, this.count, {required this.top});

  final String title;
  final String count;
  final double top;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Container(
      margin: EdgeInsets.fromLTRB(20, top, 20, 0),
      padding: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(border: Border(bottom: BorderSide(color: c.surface3))),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.baseline,
        textBaseline: TextBaseline.alphabetic,
        children: [Expanded(child: Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.button)), Text(count, style: c.tiny)],
      ),
    );
  }
}

/// Tocar abre; segurar mostra os detalhes; a estrela favorita.
class _FolderRow extends StatelessWidget {
  const _FolderRow({super.key, required this.player, required this.store, required this.folder, required this.starred});

  final LumePlayer player;
  final SongStore store;
  final Folder folder;
  final bool starred;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final count = plural(folder.songs.length, 'música', 'músicas');
    final parents = folder.parents;
    final single = folder.single;
    final icon = Container(
      alignment: Alignment.center,
      decoration: BoxDecoration(color: c.surface2, borderRadius: BorderRadius.circular(8)),
      child: Drawn(Glyphs.folder, size: 22, color: c.muted),
    );
    return Tap(
      onTap: () => Shell.of(context).openFolder(folder.path),
      onLongPress: () => showFolderInfo(context, player, store, folder),
      radius: BorderRadius.zero,
      child: Padding(
        // A estrela tem 12 de folga por dentro: o desenho dela para na mesma margem de 20.
        padding: const EdgeInsets.fromLTRB(20, 8, 8, 8),
        child: Row(
          children: [
            SizedBox.square(dimension: 48, child: single == null ? icon : Cover(single, blank: icon)),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(folder.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                  const SizedBox(height: 2),
                  Text(parents.isEmpty ? count : '$count, em ${parents.join(' › ')}', maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
                ],
              ),
            ),
            StarButton(player: player, folder: folder, starred: starred),
          ],
        ),
      ),
    );
  }
}

class StarButton extends StatelessWidget {
  const StarButton({super.key, required this.player, required this.folder, required this.starred, this.size = 44, this.bg});

  final LumePlayer player;
  final Folder folder;
  final bool starred;
  final double size;
  final Color? bg;

  @override
  Widget build(BuildContext context) => Btn(
        starred ? Glyphs.starFilled : Glyphs.star,
        starred ? 'Tirar ${folder.name} das favoritas' : 'Favoritar ${folder.name}',
        () => player.star(folder),
        color: starred ? context.c.accentOnBg : context.c.muted,
        size: size,
        bg: bg,
      );
}
