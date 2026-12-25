import 'dart:math';

import 'package:flutter/material.dart';

import 'art.dart';
import 'dock.dart';
import 'folder_info.dart';
import 'icons.dart';
import 'landscape.dart';
import 'look.dart';
import 'menu.dart';
import 'pictures.dart';
import 'motion.dart';
import 'order.dart';
import 'player.dart';
import 'shell.dart';
import 'shelves.dart';
import 'song.dart';
import 'song_row.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tiles.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

class AlbumPage extends StatelessWidget {
  const AlbumPage({super.key, required this.player, required this.store, required this.id});

  final LumePlayer player;
  final SongStore store;
  final int id;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: store,
        builder: (context, _) {
          final album = store.shelves.album(id);
          if (album == null) return const MissingPage();
          void toArtist() => Shell.of(context).openArtist(album.artist);
          final formats = {for (final s in album.songs) if (s.format.isNotEmpty) s.format};
          return CollectionPage(
            player: player,
            title: album.title,
            link: album.artist,
            onLink: toArtist,
            meta: [
              if (album.year > 0) '${album.year}',
              plural(album.songs.length, 'música', 'músicas'),
              long(total(album.songs)),
              if (formats.isNotEmpty) formats.join('/'),
            ].join(' · '),
            face: album.songs.first,
            songs: album.songs,
            numbered: true,
            menu: [('Ir para o artista', Glyphs.person, toArtist), ...albumPicture(Shell.of(context), album)],
          );
        },
      );
}

class ArtistPage extends StatelessWidget {
  const ArtistPage({super.key, required this.player, required this.store, required this.name});

  final LumePlayer player;
  final SongStore store;
  final String name;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: store,
        builder: (context, _) {
          final artist = store.shelves.artist(name);
          if (artist == null) return const MissingPage();
          return CollectionPage(
            player: player,
            title: artist.name,
            meta: '${plural(artist.albums.length, 'álbum', 'álbuns')} · ${plural(artist.songs.length, 'música', 'músicas')}',
            face: artist.face,
            coverFile: artist.photo,
            songs: artist.songs,
            albums: artist.albums,
            menu: artistPicture(Shell.of(context), artist),
          );
        },
      );
}

class FolderPage extends StatefulWidget {
  const FolderPage({super.key, required this.player, required this.store, required this.path});

  final LumePlayer player;
  final SongStore store;
  final String path;

  @override
  State<FolderPage> createState() => _FolderPageState();
}

class _FolderPageState extends State<FolderPage> {
  Object? _madeFrom;
  List<Song> _made = const [];

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Listenable.merge([widget.store, widget.player.starred, Look.now]),
        builder: (context, _) {
          final folder = widget.store.shelves.folder(widget.path);
          if (folder == null) return const MissingPage();
          final order = Look.now.folderOrder(widget.path);
          if (_madeFrom != (folder, order)) {
            _madeFrom = (folder, order);
            _made = order.sort.apply(folder.songs, descending: order.descending);
          }
          final starred = widget.player.starred.value.contains(folder.path);
          return CollectionPage(
            player: widget.player,
            title: folder.name,
            link: folder.path,
            meta: '${plural(folder.songs.length, 'música', 'músicas')} · ${long(total(folder.songs))}',
            // A capa acompanha a ordem escolhida.
            face: _made.first,
            songs: _made,
            mosaic: true,
            grid: true,
            menu: [
              ('Detalhes da pasta', Glyphs.info, () => showFolderInfo(this.context, widget.player, widget.store, folder)),
              (starred ? 'Tirar dos favoritos' : 'Favoritar pasta', starred ? Glyphs.starFilled : Glyphs.star, () => widget.player.star(folder)),
            ],
            order: _FolderOrder(widget.path),
          );
        },
      );
}

class MissingPage extends StatelessWidget {
  const MissingPage({super.key});

  @override
  Widget build(BuildContext context) => SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const PageHeader(''),
            Padding(padding: const EdgeInsets.all(24), child: Text('Isto não está mais no aparelho.', style: context.c.body)),
          ],
        ),
      );
}

/// Álbum, artista, pasta ou playlist: a capa ocupa o topo e se dissolve num fundo feito dela mesma, desfocado.
class CollectionPage extends StatefulWidget {
  const CollectionPage({
    super.key,
    required this.player,
    required this.title,
    this.link,
    this.onLink,
    required this.meta,
    required this.face,
    required this.songs,
    this.numbered = false,
    this.albums = const [],
    this.menu = const [],
    this.mosaic = false,
    this.grid = false,
    this.order,
    this.coverFile,
    this.empty = 'Nada aqui ainda.',
    this.extra,
  });

  final LumePlayer player;
  final String title;
  final String? link;
  final VoidCallback? onLink;
  final String meta;

  /// A música que empresta a capa.
  final Song face;
  final List<Song> songs;
  final bool numbered;
  final List<Album> albums;
  final List<PageAction> menu;

  /// Capa feita de quatro capas.
  final bool mosaic;

  /// Deixa escolher Lista, 2×2, 3×3 ou 4×4.
  final bool grid;

  /// "Ordenar", dentro do menu ⋯.
  final Widget? order;

  /// A foto escolhida para a playlist.
  final String? coverFile;

  /// O que dizer sem nenhuma música.
  final String empty;

  /// O que entra a mais no menu de cada música.
  final List<PageAction> Function(Song)? extra;

  @override
  State<CollectionPage> createState() => _CollectionPageState();
}

class _CollectionPageState extends State<CollectionPage> with SingleTickerProviderStateMixin {
  static const _ink = Color(0xFFF4F3EE);

  late final _clock = AnimationController(vsync: this, duration: Duration(milliseconds: (Enter.seconds * 1000).round()))..forward();
  final _scroll = ScrollController();

  /// Quanto a lista rolou, inclusive quando ela encolhe e volta sozinha (aí o controlador não avisa).
  final _offset = ValueNotifier(0.0);
  final _text = TextEditingController();
  final _actionsKey = GlobalKey();
  bool _searching = false;
  String _query = '';

  @override
  void dispose() {
    _clock.dispose();
    _scroll.dispose();
    _offset.dispose();
    _text.dispose();
    super.dispose();
  }

  void _search() {
    setState(() => _searching = true);
    // Rola até os botões, para os resultados aparecerem logo abaixo.
    final box = _actionsKey.currentContext?.findRenderObject() as RenderBox?;
    if (box == null) return;
    final y = _scroll.offset + box.localToGlobal(Offset.zero).dy - MediaQuery.viewPaddingOf(context).top - 40;
    _scroll.animateTo(y.clamp(0, _scroll.position.maxScrollExtent), duration: const Duration(milliseconds: 320), curve: Curves.fastOutSlowIn);
  }

  void _stopSearch() {
    _text.clear();
    setState(() {
      _searching = false;
      _query = '';
    });
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final songs = widget.songs;
    final q = fold(_query.trim());
    final shown = [for (var i = 0; i < songs.length; i++) if (q.isEmpty || songs[i].words.contains(q)) i];
    final keyboard = MediaQuery.viewInsetsOf(context).bottom;
    final dock = Dock.space(context);
    final wide = landscape(context);
    // Pesquisando, sobra espaço embaixo para os botões subirem até o alto mesmo com um resultado só.
    final room = _searching ? MediaQuery.sizeOf(context).height * 0.75 : max(keyboard, dock);
    return PopScope(
      canPop: !_searching,
      onPopInvokedWithResult: (left, _) => left ? null : _stopSearch(),
      child: Stack(
        fit: StackFit.expand,
        clipBehavior: Clip.none,
        children: [
          Positioned(
            // Deitado, o fundo continua até a borda, atrás da câmera.
            left: -Sides.of(context).left,
            right: -Sides.of(context).right,
            top: 0,
            bottom: 0,
            child: RepaintBoundary(
            child: Stack(
              fit: StackFit.expand,
              children: [
                Opacity(
                  opacity: 0.85,
                  child: ClipRect(
                    child: Transform.scale(
                      scale: 1.35,
                      child: ArtFader(song: widget.face, token: widget.coverFile, load: (song) => Artwork.backdrop(song, file: widget.coverFile), duration: const Duration(milliseconds: 420), solid: true, appear: true),
                    ),
                  ),
                ),
                DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      stops: const [0, 0.45, 0.8, 1],
                      colors: c.light
                          ? [for (final a in const [0.15, 0.6, 0.95, 1.0]) c.bg.withValues(alpha: a)]
                          : [const Color(0x1A0C0806), const Color(0x8C0C0806), const Color(0xF20B0B0A), c.bg],
                    ),
                  ),
                ),
              ],
            ),
            ),
          ),
          Rolling(
            builder: (context, physics) => NotificationListener<Notification>(
              onNotification: (n) {
                if (n case ScrollUpdateNotification(depth: 0) || ScrollMetricsNotification(depth: 0)) _offset.value = _scroll.offset;
                return false;
              },
              child: CustomScrollView(
                // A capa desce atrás do que vem depois dela.
                paintOrder: SliverPaintOrder.lastIsTop,
                controller: _scroll,
                physics: physics,
                slivers: [
                  SliverToBoxAdapter(child: wide ? _besides(context) : _hero(context)),
                  if (songs.isEmpty)
                    SliverToBoxAdapter(child: Padding(padding: const EdgeInsets.all(32), child: Text(widget.empty, textAlign: TextAlign.center, style: c.small)))
                  else if (!wide)
                    SliverToBoxAdapter(child: _actions(c)),
                  if (widget.albums.length > 1)
                    SliverToBoxAdapter(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Padding(padding: const EdgeInsets.fromLTRB(20, 0, 20, 12), child: Text('Álbuns', style: c.button)),
                          AlbumStrip(widget.albums, width: 132),
                          const SizedBox(height: 18),
                        ],
                      ),
                    ),
                  if (shown.isEmpty && songs.isNotEmpty)
                    SliverToBoxAdapter(
                      child: Padding(padding: const EdgeInsets.all(32), child: Text('Nada com “${_query.trim()}” aqui.', textAlign: TextAlign.center, style: c.small)),
                    ),
                  _list(context, shown),
                  SliverToBoxAdapter(child: SizedBox(height: room)),
                ],
              ),
            ),
          ),
          Align(alignment: Alignment.topCenter, child: _topBar(context)),
        ],
      ),
    );
  }

  Widget _hero(BuildContext context) {
    final c = context.c;
    final side = MediaQuery.sizeOf(context).width;
    return Column(
      children: [
        AnimatedBuilder(
          animation: _offset,
          // A capa sobe mais devagar que a lista.
          builder: (context, child) => Transform.translate(offset: Offset(0, _offset.value.clamp(0, side) * 0.4), child: child),
          child: RepaintBoundary(
            child: SizedBox.square(
              dimension: side,
              child: _face(soft: true),
            ),
          ),
        ),
        Transform.translate(
          offset: const Offset(0, -24),
          child: Padding(padding: const EdgeInsets.symmetric(horizontal: 24), child: _names(c, TextAlign.center)),
        ),
      ],
    );
  }

  Widget _face({required bool soft}) => ArtFader(
        song: widget.face,
        token: (widget.coverFile ?? (widget.mosaic ? widget.songs : null), soft),
        load: (song) => Artwork.hero(song, mix: widget.mosaic ? widget.songs : null, file: widget.coverFile, soft: soft),
        duration: const Duration(milliseconds: 420),
        appear: true,
      );

  /// Com o celular deitado, a capa fica ao lado do nome e dos botões.
  Widget _besides(BuildContext context) {
    final screen = MediaQuery.sizeOf(context);
    final top = MediaQuery.viewPaddingOf(context).top + 60;
    return Padding(
      padding: EdgeInsets.fromLTRB(28, top, 28, 18),
      child: Row(
        children: [
          SizedBox.square(
            dimension: (screen.height - top - 90).clamp(120.0, screen.width * 0.36),
            child: ClipRRect(borderRadius: Corner.card, child: RepaintBoundary(child: _face(soft: false))),
          ),
          const SizedBox(width: 28),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _names(context.c, TextAlign.start),
                if (widget.songs.isNotEmpty) _actions(context.c, start: true),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _names(Palette c, TextAlign align) {
    final linkColor = c.light ? const Color(0xFF9A5A14) : const Color(0xFFF6CFA0);
    final link = widget.link;
    return Column(
              crossAxisAlignment: align == TextAlign.start ? CrossAxisAlignment.start : CrossAxisAlignment.center,
              children: [
                Text(widget.title, maxLines: 2, overflow: TextOverflow.ellipsis, textAlign: align, style: c.hero),
                if (link != null)
                  Padding(
                    padding: const EdgeInsets.only(top: 10),
                    child: GestureDetector(
                      onTap: widget.onLink,
                      child: Text(
                        link,
                        textAlign: align,
                        style: c.body.weight(500).copyWith(
                              color: linkColor,
                              decoration: widget.onLink == null ? null : TextDecoration.underline,
                              decorationColor: linkColor,
                            ),
                      ),
                    ),
                  ),
                const SizedBox(height: 8),
                Text(widget.meta, textAlign: align, style: c.small.copyWith(color: c.light ? c.soft : const Color(0xB8F4F3EE))),
              ],
            );
  }

  Widget _over(Glyph glyph, String label, VoidCallback onTap, {double size = 44}) =>
      // No tema claro o véu é mais escuro, para o ícone branco continuar legível.
      Btn(glyph, label, onTap, size: size, bg: Color(context.c.light ? 0x99000000 : 0x59000000), color: _ink);

  Widget _actions(Palette c, {bool start = false}) => Padding(
        key: _actionsKey,
        padding: EdgeInsets.only(top: 22, bottom: start ? 0 : 18),
        child: Row(
          mainAxisAlignment: start ? MainAxisAlignment.start : MainAxisAlignment.center,
          spacing: 12,
          children: [
            _over(Glyphs.shuffle, 'Aleatório', () => widget.player.playSongs(widget.songs, shuffle: true, from: widget.title), size: 52),
            Pill('Tocar', Glyphs.play, () => widget.player.playSongs(widget.songs, from: widget.title), bg: c.text, ink: c.bg),
            Builder(
              builder: (context) => _over(Glyphs.plus, 'Adicionar tudo à fila', () {
                showLumeMenu(context, (context) {
                  void run(VoidCallback action) {
                    Navigator.pop(context);
                    action();
                  }

                  return Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      MenuItem('Tocar tudo a seguir', Glyphs.playNext, () => run(() => widget.player.playNext(widget.songs))),
                      MenuItem('Adicionar tudo à fila', Glyphs.addQueue, () => run(() => widget.player.addToQueue(widget.songs))),
                    ],
                  );
                });
              }, size: 52),
            ),
          ],
        ),
      );

  Widget _list(BuildContext context, List<int> shown) {
    final songs = widget.songs;
    // Tocar um resultado toca a coleção inteira a partir dele.
    void play(int i) => widget.player.playSongs(songs, start: i, from: widget.title);
    Widget enter(int at, Widget child) => _clock.isCompleted ? child : Enter(clock: _clock, index: at, child: child);
    final chosen = widget.grid ? Look.now.insideColumns : 1;
    final columns = columnsFor(context, chosen);
    if (columns == 1) {
      return SliverFixedExtentList.builder(
        itemExtent: widget.numbered ? SongRow.heightOf(context, numbered: true) : SongRow.heightOf(context) + 4,
        itemCount: shown.length,
        itemBuilder: (context, at) {
          final i = shown[at];
          final song = songs[i];
          final row = SongRow(
            player: widget.player,
            song: song,
            number: widget.numbered ? (song.track > 0 ? song.track : i + 1) : null,
            onTap: () => play(i),
            extra: widget.extra,
          );
          return at < 14 ? enter(at, row) : row;
        },
      );
    }
    final width = (MediaQuery.sizeOf(context).width - 40 - 12 * (columns - 1)) / columns;
    return SliverPadding(
      padding: const EdgeInsets.symmetric(horizontal: 20),
      sliver: SliverGrid.builder(
        gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
          crossAxisCount: columns,
          crossAxisSpacing: 12,
          mainAxisSpacing: 16,
          mainAxisExtent: width + SongTile.textHeight(context, small: chosen == 4),
        ),
        itemCount: shown.length,
        itemBuilder: (context, at) => SongTile(player: widget.player, song: songs[shown[at]], small: chosen == 4, onTap: () => play(shown[at]), extra: widget.extra),
      ),
    );
  }

  Widget _topBar(BuildContext context) {
    final c = context.c;
    return Padding(
      padding: EdgeInsets.fromLTRB(16, MediaQuery.viewPaddingOf(context).top + 8, 16, 8),
      child: Row(
        children: [
          _over(Glyphs.back, 'Voltar', () => Navigator.maybePop(context)),
          if (_searching)
            Expanded(
              child: Container(
                height: 44,
                margin: const EdgeInsets.only(left: 10),
                padding: const EdgeInsets.only(left: 16),
                decoration: const BoxDecoration(color: Color(0xB3000000), borderRadius: Corner.control),
                child: Row(
                  children: [
                    Expanded(
                      child: TextField(
                        controller: _text,
                        autofocus: true,
                        onChanged: (text) => setState(() => _query = text),
                        textInputAction: TextInputAction.search,
                        style: c.body.copyWith(color: _ink),
                        cursorColor: c.accent,
                        decoration: InputDecoration.collapsed(
                          hintText: 'Pesquisar em ${widget.title}',
                          hintStyle: c.body.copyWith(color: _ink.withValues(alpha: 0.6), overflow: TextOverflow.ellipsis),
                        ),
                      ),
                    ),
                    if (_query.isNotEmpty)
                      Btn(Glyphs.close, 'Limpar', () {
                        _text.clear();
                        setState(() => _query = '');
                      }, color: _ink, iconSize: 18),
                  ],
                ),
              ),
            )
          else ...[
            const Spacer(),
            _over(Glyphs.search, 'Buscar', Shell.of(context).openSearch),
            if (widget.songs.length > 1 || widget.menu.isNotEmpty || widget.grid) ...[
              const SizedBox(width: 8),
              Builder(builder: (context) => _over(Glyphs.more, 'Mais opções', () => _more(context))),
            ],
          ],
        ],
      ),
    );
  }

  void _more(BuildContext anchor) => showLumeMenu(
        anchor,
        (context) => Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            // A lupa busca em tudo; aqui, só nesta coleção.
            for (final (label, glyph, run) in [if (widget.songs.length > 1) ('Pesquisar aqui', Glyphs.search, _search), ...widget.menu])
              MenuItem(label, glyph, danger: label.startsWith('Apagar'), () {
                Navigator.pop(context);
                run();
              }),
            if (widget.grid) ...[
              const MenuDivider(),
              const MenuLabel('Visual'),
              ListenableBuilder(listenable: Look.now, builder: (context, _) => MenuGrids(Look.now.insideColumns, (n) => Look.now.change(insideColumns: n))),
            ],
            if (widget.order != null) ...[const MenuDivider(), widget.order!],
          ],
        ),
      );
}

/// "Ordenar" abre e fecha dentro do próprio menu, para não virar uma lista comprida.
class _FolderOrder extends StatefulWidget {
  const _FolderOrder(this.path);

  final String path;

  @override
  State<_FolderOrder> createState() => _FolderOrderState();
}

class _FolderOrderState extends State<_FolderOrder> {
  bool _open = false;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: Look.now,
        builder: (context, _) {
          final c = context.c;
          final now = Look.now.folderOrder(widget.path);
          return Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              MenuItem('Ordenar', Glyphs.rows, () => setState(() => _open = !_open), trailing: now.sort.label, open: _open),
              if (_open) ...[
                for (final s in FolderSort.values)
                  Semantics(
                    selected: s == now.sort,
                    child: Tap(
                      onTap: () => Look.now.orderFolder(widget.path, s),
                      label: s.label,
                      child: SizedBox(
                        height: 44,
                        child: Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 12),
                          child: Row(
                            children: [
                              Expanded(child: Text(s.label, style: c.body.copyWith(fontSize: 13.5, color: s == now.sort ? c.accentOnBg : c.text))),
                              if (s == now.sort) Drawn(Glyphs.check, size: 18, color: c.accentOnBg),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),
                const SizedBox(height: 6),
                MenuSegments(const ['Crescente', 'Decrescente'], now.descending ? 1 : 0, (i) => Look.now.orderFolder(widget.path, now.sort, descending: i == 1)),
              ],
            ],
          );
        },
      );
}
