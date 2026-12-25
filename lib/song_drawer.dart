import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/physics.dart';

import 'diary.dart';
import 'icons.dart';
import 'labs_widgets.dart';
import 'library.dart';
import 'motion.dart';
import 'order.dart';
import 'look.dart';
import 'shelves.dart';
import 'song.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

enum DrawerStop { closed, half, full }

/// A altura da gaveta. Ela cola no dedo e, solta, uma mola leva até a parada mais próxima.
class DrawerMotion extends ChangeNotifier {
  DrawerMotion(TickerProvider vsync, this.stop) : height = AnimationController.unbounded(vsync: vsync);

  static final _spring = Motion.spring(0.9, 340);

  final AnimationController height;
  DrawerStop stop;
  double _closed = 0, _half = 0, _full = 0;
  bool _held = false;

  /// O dedo está puxando pela lista de dentro, e não pela alça.
  bool byList = false;

  double _of(DrawerStop s) => switch (s) { DrawerStop.closed => _closed, DrawerStop.half => _half, DrawerStop.full => _full };

  double get now => height.value.clamp(_closed, max(_closed, _full));

  /// 0 fechada, 1 na metade ou mais.
  double get opened => fixed ? 1 : _half <= _closed ? 0 : ((now - _closed) / (_half - _closed)).clamp(0.0, 1.0);

  /// Deitado, ela não sobe nem desce: fica sempre aberta, ao lado da playlist.
  bool fixed = false;

  /// As paradas, em pontos. Muda com a tela e com o miniplayer.
  void measure({required double closed, required double half, required double full, bool fixed = false}) {
    if (closed == _closed && half == _half && full == _full && fixed == this.fixed) return;
    this.fixed = fixed;
    if (fixed) stop = DrawerStop.half;
    final first = _full == 0;
    _closed = closed;
    _half = half;
    _full = full;
    if (_held) return;
    first ? height.value = _of(stop) : settle(stop);
  }

  Future<void> settle(DrawerStop to, [double velocity = 0]) async {
    if (fixed) to = DrawerStop.half;
    _held = byList = false;
    final changed = to != stop;
    stop = to;
    if (changed) notifyListeners();
    final end = _of(to);
    if (height.value == end && velocity == 0) return;
    final measure = Smooth.begin('Gaveta da playlist');
    try {
      // Meio ponto já não se vê: a mola para ali.
      await height.animateWith(SpringSimulation(_spring, height.value, end, velocity, tolerance: const Tolerance(distance: 0.5, velocity: 20))).orCancel;
      height.value = end;
    } on TickerCanceled {
      // O dedo ou outra parada assumiu.
    } finally {
      Smooth.end(measure);
    }
  }

  void toggle() => fixed ? null : settle(stop == DrawerStop.closed ? DrawerStop.half : DrawerStop.closed);

  void grab() {
    _held = true;
    height.stop();
  }

  /// [by] positivo sobe.
  void drag(double by) {
    if (_held) height.value = (height.value + by).clamp(_closed, _full);
  }

  /// Puxada pela lista: só desce, e no máximo volta para onde estava. Falso quando já voltou.
  void pull(double down) {
    if (!byList) grab();
    byList = true;
    height.value = (height.value - down).clamp(_closed, _of(stop));
    if (height.value >= _of(stop)) _held = byList = false;
  }

  /// [velocity] em pontos por segundo, positiva para cima. Um arremesso vai pelo menos até a próxima parada.
  void release(double velocity) {
    if (!_held) return;
    final at = height.value;
    final aim = at + velocity * 0.12;
    var to = DrawerStop.values.reduce((a, b) => (_of(a) - aim).abs() <= (_of(b) - aim).abs() ? a : b);
    if (velocity > 400 && _of(to) <= at) to = DrawerStop.values.firstWhere((s) => _of(s) > at, orElse: () => DrawerStop.full);
    if (velocity < -400 && _of(to) >= at) to = DrawerStop.values.lastWhere((s) => _of(s) < at, orElse: () => DrawerStop.closed);
    settle(to, velocity);
  }

  @override
  void dispose() {
    height.dispose();
    super.dispose();
  }
}

/// A lista de dentro da gaveta: no alto dela, puxar para baixo desce a gaveta, sem soltar o dedo.
class _DrawerScroll extends ScrollController {
  _DrawerScroll(this.motion);

  final DrawerMotion motion;

  @override
  ScrollPosition createScrollPosition(ScrollPhysics physics, ScrollContext context, ScrollPosition? oldPosition) =>
      _DrawerPosition(motion, physics: physics, context: context, oldPosition: oldPosition);
}

class _DrawerPosition extends ScrollPositionWithSingleContext {
  _DrawerPosition(this.motion, {required super.physics, required super.context, super.oldPosition});

  final DrawerMotion motion;

  @override
  void applyUserOffset(double delta) {
    if (motion.byList || (delta > 0 && pixels <= minScrollExtent)) return motion.pull(delta);
    super.applyUserOffset(delta);
  }

  @override
  void goBallistic(double velocity) {
    if (!motion.byList) return super.goBallistic(velocity);
    motion.release(velocity);
    super.goBallistic(0);
  }
}

/// Onde cada item de uma lista ou grade fica, para arrastar por conta sem depender do que está montado.
class Cells {
  const Cells({required this.columns, required this.size, this.left = 0, this.gapX = 0, this.gapY = 0});

  /// Uma linha por item na largura toda, ou quatro quadradinhos por linha.
  factory Cells.of(BuildContext context, {required bool grid, required double row, required double width}) {
    if (!grid) return Cells(columns: 1, size: Size(width, row));
    // Deitado sobra largura: mais quadradinhos por linha, do mesmo tamanho.
    final columns = max(4, width ~/ 100);
    final side = (width - 2 * 16 - (columns - 1) * 8) / columns;
    return Cells(columns: columns, size: Size(side, side + 6 + lineHeight(context, context.c.tiny)), left: 16, gapX: 8, gapY: 8);
  }

  final int columns;
  final Size size;
  final double left;
  final double gapX;
  final double gapY;

  Offset at(int i) => Offset(left + (i % columns) * (size.width + gapX), (i ~/ columns) * (size.height + gapY));

  /// O lugar mais perto de [p], de 0 a [last].
  int near(Offset p, int last) {
    final column = ((p.dx - left + gapX / 2) / (size.width + gapX)).floor().clamp(0, columns - 1);
    final line = (p.dy / (size.height + gapY)).floor();
    return max(0, line * columns + column).clamp(0, max(0, last));
  }

  /// O item embaixo de [p]; nulo nos vãos e fora da lista.
  int? hit(Offset p, int count) {
    if (p.dy < 0) return null;
    final i = near(p, count);
    return i < count && (at(i) & size).contains(p) ? i : null;
  }

  SliverGridDelegate get delegate =>
      SliverGridDelegateWithFixedCrossAxisCount(crossAxisCount: columns, crossAxisSpacing: gapX, mainAxisSpacing: gapY, mainAxisExtent: size.height);
}

enum AddMode {
  musicas('Músicas'),
  albuns('Álbuns'),
  pastas('Pastas'),
  artistas('Artistas');

  const AddMode(this.label);
  final String label;
}

/// Um item da gaveta: uma música, ou um álbum, pasta ou artista com as músicas dele.
class Pick {
  Pick(this.title, this.words, this.songs, {this.sub, this.glyph, this.round = false});

  final String title;
  final String words;
  final List<Song> songs;

  /// Nulo nos grupos: aí aparece quantas já entraram.
  final String? sub;
  final Glyph? glyph;
  final bool round;

  bool get group => sub == null;
  Song get face => songs.first;
}

/// O que a gaveta mostra agora: tipo, busca e o álbum (ou pasta, ou artista) aberto dentro dela.
class PickList extends ChangeNotifier {
  PickList(this.store, DrawerMotion motion) : scroll = _DrawerScroll(motion);

  final SongStore store;
  final ScrollController scroll;

  /// Para achar o item embaixo do dedo.
  final listKey = GlobalKey();
  final text = TextEditingController();
  AddMode mode = AddMode.musicas;
  bool grid = false;

  /// O grupo aberto e como estava a lista de fora, para voltar igual.
  Pick? inside;
  String _outerText = '';
  double _outerAt = 0;

  Object? _allFrom, _shownFrom;
  List<Pick> _all = const [], _shown = const [];

  bool get canGrid => inside != null || mode == AddMode.musicas || mode == AddMode.albuns;
  bool get asGrid => grid && canGrid;

  static Pick _song(Song s) => Pick(s.title, s.words, [s], sub: '${s.artist} · ${s.album}');

  List<Pick> get shown {
    final shelves = store.shelves;
    final from = (shelves, mode, inside);
    if (from != _allFrom) {
      _allFrom = from;
      _all = switch (mode) {
        _ when inside != null => [for (final s in inside!.songs) _song(s)],
        AddMode.musicas => [for (final s in shelves.songs) _song(s)],
        AddMode.albuns => [for (final a in arrangeAlbums(shelves.albums, SongSort.nome, descending: false)) Pick(a.title, a.words, a.songs)],
        AddMode.pastas => [for (final f in _byName(shelves.folders)) Pick(f.name, fold(f.name), f.songs, glyph: Glyphs.folder)],
        AddMode.artistas => [for (final a in arrangeArtists(shelves.artists, SongSort.nome, descending: false)) Pick(a.name, a.words, a.songs, glyph: Glyphs.mic, round: true)],
      };
    }
    final q = fold(text.text.trim());
    if (_shownFrom != (from, q)) {
      _shownFrom = (from, q);
      _shown = q.isEmpty ? _all : _all.where((p) => p.words.contains(q)).toList();
    }
    return _shown;
  }

  static List<Folder> _byName(List<Folder> folders) => [...folders]..sort((a, b) => fold(a.name).compareTo(fold(b.name)));

  void _changed({double at = 0}) {
    notifyListeners();
    if (scroll.hasClients) scroll.jumpTo(at);
  }

  void show(AddMode to) {
    if (mode == to) return;
    mode = to;
    _changed();
  }

  void search(String _) => _changed();

  void toggleGrid() {
    grid = !grid;
    _changed();
  }

  void enter(Pick group) {
    _outerText = text.text;
    _outerAt = scroll.offset;
    inside = group;
    text.clear();
    _changed();
  }

  void leave() {
    inside = null;
    text.text = _outerText;
    notifyListeners();
    // A lista de fora só volta a ter a altura dela no próximo quadro.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (scroll.hasClients) scroll.jumpTo(min(_outerAt, scroll.position.maxScrollExtent));
    });
  }

  @override
  void dispose() {
    scroll.dispose();
    text.dispose();
    super.dispose();
  }
}

/// A gaveta "Adicionar músicas": busca, tipos e lista ou 4×4. Tocar põe ou tira; a gaveta sobe, desce
/// e para em três alturas.
class SongDrawer extends StatelessWidget {
  const SongDrawer({
    super.key,
    required this.motion,
    required this.picks,
    required this.focus,
    required this.chosen,
    required this.title,
    required this.hot,
    required this.bottom,
    required this.width,
    required this.onToggle,
  });

  final DrawerMotion motion;
  final PickList picks;
  final FocusNode focus;

  /// As músicas que já estão na playlist.
  final Set<int> chosen;
  final String title;

  /// Pronta para receber o que está no dedo.
  final bool hot;

  /// Espaço embaixo, do miniplayer e da barra do Android.
  final double bottom;
  final double width;
  final ValueChanged<List<Song>> onToggle;

  static const head = 56.0;

  static double rowOf(BuildContext context) => max(44, lineHeight(context, context.c.body) + lineHeight(context, context.c.tiny)) + 16;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    const top = BorderRadius.vertical(top: Radius.circular(18));
    return AnimatedBuilder(
      animation: motion.height,
      builder: (context, child) => SizedBox(width: width, height: motion.now, child: child),
      child: RepaintBoundary(
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 160),
          decoration: BoxDecoration(
            color: c.surface,
            borderRadius: top,
            border: Border.all(color: hot ? c.accentOnBg : c.line),
            boxShadow: [BoxShadow(color: Color(c.light ? 0x1F000000 : 0x80000000), blurRadius: 20, offset: const Offset(0, -4))],
          ),
          child: ClipRRect(
            borderRadius: top,
            child: Material(
              type: MaterialType.transparency,
              child: Column(
                children: [
                  _head(context),
                  Expanded(
                    child: ClipRect(
                      child: AnimatedBuilder(
                        animation: motion.height,
                        // Fechada, o que está dentro continua montado, mas fora do alcance.
                        builder: (context, child) => Offstage(offstage: motion.opened == 0, child: child),
                        child: CustomSingleChildLayout(delegate: const _AtLeast(280), child: _content(context)),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _head(BuildContext context) {
    final c = context.c;
    return ListenableBuilder(
      listenable: motion,
      builder: (context, _) => GestureDetector(
        behavior: HitTestBehavior.opaque,
        excludeFromSemantics: true,
        onVerticalDragStart: (_) {
          focus.unfocus();
          motion.grab();
        },
        onVerticalDragUpdate: (d) => motion.drag(-d.delta.dy),
        onVerticalDragEnd: (d) => motion.release(-d.velocity.pixelsPerSecond.dy),
        onVerticalDragCancel: () => motion.release(0),
        child: Tap(
          onTap: () {
            focus.unfocus();
            motion.toggle();
          },
          label: motion.fixed ? null : motion.stop == DrawerStop.closed ? 'Abrir a gaveta de músicas' : 'Fechar a gaveta de músicas',
          radius: BorderRadius.zero,
          child: SizedBox(
            height: head,
            child: MediaQuery.withClampedTextScaling(
              maxScaleFactor: 1.3,
              child: Stack(
                children: [
                  if (!motion.fixed)
                  Align(
                    alignment: Alignment.topCenter,
                    child: Container(margin: const EdgeInsets.only(top: 8), width: 38, height: 4, decoration: BoxDecoration(color: c.faint, borderRadius: BorderRadius.circular(2))),
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(20, 10, 14, 0),
                    child: Row(
                      children: [
                        Expanded(
                          child: AnimatedSwitcher(
                            duration: const Duration(milliseconds: 160),
                            layoutBuilder: (now, before) => Stack(alignment: Alignment.centerLeft, children: [...before, ?now]),
                            child: Text(title, key: ValueKey(title), maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body.copyWith(color: hot ? c.accentOnBg : null)),
                          ),
                        ),
                        const SizedBox(width: 8),
                        AnimatedSwitcher(
                          duration: const Duration(milliseconds: 200),
                          transitionBuilder: (child, a) => FadeTransition(opacity: a, child: ScaleTransition(scale: a.drive(Tween(begin: 0.8, end: 1.0)), child: child)),
                          child: Text('${chosen.length} na playlist', key: ValueKey(chosen.length), style: c.tiny),
                        ),
                        const SizedBox(width: 8),
                        if (!motion.fixed)
                        AnimatedBuilder(
                          animation: motion.height,
                          builder: (context, child) => Transform.rotate(angle: (1 - motion.opened) * pi, child: child),
                          child: Drawn(Glyphs.chevronDown, size: 20, color: c.muted),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _content(BuildContext context) {
    final c = context.c;
    final style = c.body.weight(400);
    return ListenableBuilder(
      listenable: picks,
      builder: (context, _) {
        final shown = picks.shown;
        final inside = picks.inside;
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 2, 12, 0),
              child: Row(
                children: [
                  Expanded(
                    child: Container(
                      height: 44,
                      padding: const EdgeInsets.only(left: 14),
                      decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.control),
                      child: Row(
                        children: [
                          Drawn(Glyphs.search, size: 18, color: c.muted),
                          const SizedBox(width: 10),
                          Expanded(
                            child: TextField(
                              controller: picks.text,
                              focusNode: focus,
                              onChanged: picks.search,
                              textInputAction: TextInputAction.search,
                              style: style,
                              cursorColor: c.accentOnBg,
                              decoration: InputDecoration.collapsed(
                                hintText: inside == null ? 'Buscar na biblioteca' : 'Buscar em ${inside.title}',
                                hintStyle: style.copyWith(color: c.muted, overflow: TextOverflow.ellipsis),
                              ),
                            ),
                          ),
                          if (picks.text.text.isNotEmpty)
                            Btn(Glyphs.close, 'Limpar', () {
                              picks.text.clear();
                              picks.search('');
                            }, color: c.muted, iconSize: 16),
                        ],
                      ),
                    ),
                  ),
                  const SizedBox(width: 4),
                  if (picks.canGrid)
                    Btn(picks.asGrid ? Glyphs.rows : Glyphs.grid, picks.asGrid ? 'Ver a gaveta em lista' : 'Ver a gaveta em 4 por linha', picks.toggleGrid, iconSize: 18, color: c.muted),
                ],
              ),
            ),
            SizedBox(
              height: 60,
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 180),
                child: inside == null
                    ? ListView.separated(
                        key: const ValueKey('tipos'),
                        scrollDirection: Axis.horizontal,
                        padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
                        itemCount: AddMode.values.length,
                        separatorBuilder: (_, _) => const SizedBox(width: 8),
                        itemBuilder: (context, i) => LabChip(AddMode.values[i].label, () => picks.show(AddMode.values[i]), on: picks.mode == AddMode.values[i]),
                      )
                    : Padding(
                        key: ValueKey(inside),
                        padding: const EdgeInsets.fromLTRB(6, 8, 8, 8),
                        child: Row(
                          children: [
                            Btn(Glyphs.back, 'Voltar para ${picks.mode.label}', picks.leave, iconSize: 18),
                            Expanded(child: Text(inside.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.button)),
                            TextAction(inside.songs.every((s) => chosen.contains(s.id)) ? 'Tirar todas' : 'Pôr todas', () => onToggle(inside.songs), color: c.accentOnBg),
                          ],
                        ),
                      ),
              ),
            ),
            Expanded(
              child: shown.isEmpty
                  ? Padding(padding: const EdgeInsets.all(20), child: Text(picks.text.text.trim().isEmpty ? 'Nada aqui ainda.' : 'Nada encontrado para “${picks.text.text.trim()}”.', style: c.small))
                  : _list(context, shown),
            ),
          ],
        );
      },
    );
  }

  Widget _list(BuildContext context, List<Pick> shown) {
    final grid = picks.asGrid;
    final cells = Cells.of(context, grid: grid, row: rowOf(context), width: width);
    final keyboard = MediaQuery.viewInsetsOf(context).bottom;
    return Rolling(
      builder: (context, physics) => GridView.builder(
        key: picks.listKey,
        controller: picks.scroll,
        physics: physics,
        keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
        padding: EdgeInsets.fromLTRB(cells.left, 0, cells.left, max(bottom, keyboard) + 12),
        gridDelegate: cells.delegate,
        itemCount: shown.length,
        itemBuilder: (context, i) {
          final p = shown[i];
          final n = p.songs.where((s) => chosen.contains(s.id)).length;
          final open = p.group ? () => picks.enter(p) : () => onToggle(p.songs);
          return grid ? _PickTile(p, n, onTap: open, onCheck: () => onToggle(p.songs)) : _PickRow(p, n, onTap: open, onCheck: () => onToggle(p.songs));
        },
      ),
    );
  }

  /// O item embaixo do dedo e onde ele está desenhado, em coordenadas da tela.
  ({Pick pick, Rect at})? hit(BuildContext context, Offset finger) {
    final box = picks.listKey.currentContext?.findRenderObject() as RenderBox?;
    if (box == null || motion.opened == 0) return null;
    final local = box.globalToLocal(finger);
    if (!(Offset.zero & box.size).contains(local)) return null;
    final cells = Cells.of(context, grid: picks.asGrid, row: rowOf(context), width: width);
    final scrolled = Offset(0, picks.scroll.offset);
    final i = cells.hit(local + scrolled, picks.shown.length);
    return i == null ? null : (pick: picks.shown[i], at: box.localToGlobal(cells.at(i) - scrolled) & cells.size);
  }
}

/// Na gaveta quase fechada, o que está dentro fica cortado em vez de espremido.
class _AtLeast extends SingleChildLayoutDelegate {
  const _AtLeast(this.least);

  final double least;

  @override
  BoxConstraints getConstraintsForChild(BoxConstraints box) => BoxConstraints.tightFor(width: box.maxWidth, height: max(least, box.maxHeight));

  @override
  bool shouldRelayout(_AtLeast old) => old.least != least;
}

/// "2 de 14" quando parte já entrou.
String _sub(Pick p, int n) => p.sub ?? (n > 0 ? '$n de ${p.songs.length}' : plural(p.songs.length, 'música', 'músicas'));

/// Tocar numa música põe ou tira; num grupo, abre. O marcador põe ou tira o grupo todo.
class _PickRow extends StatelessWidget {
  const _PickRow(this.pick, this.inside, {required this.onTap, required this.onCheck});

  final Pick pick;

  /// Quantas músicas dele já estão na playlist.
  final int inside;
  final VoidCallback onTap;
  final VoidCallback onCheck;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final full = inside == pick.songs.length;
    final dot = CheckDot(full ? 1 : inside > 0 ? 0.5 : 0);
    return Semantics(
      checked: pick.group ? null : full,
      child: Tap(
        onTap: onTap,
        radius: BorderRadius.zero,
        child: Padding(
          padding: const EdgeInsets.only(left: 20, right: 12),
          child: Row(
            children: [
              SizedBox.square(
                dimension: 44,
                child: pick.glyph == null
                    ? Cover(pick.face)
                    : DecoratedBox(
                        decoration: BoxDecoration(color: c.surface2, borderRadius: BorderRadius.circular(pick.round ? 22 : 8)),
                        child: Center(child: Drawn(pick.glyph!, size: 20, color: c.accentOnBg)),
                      ),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(pick.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                    Text(_sub(pick, inside), maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
                  ],
                ),
              ),
              if (pick.group)
                Tap(
                  onTap: onCheck,
                  label: full ? 'Tirar todas de ${pick.title}' : 'Pôr todas de ${pick.title}',
                  radius: const BorderRadius.all(Radius.circular(22)),
                  child: SizedBox.square(dimension: 44, child: Center(child: dot)),
                )
              else
                SizedBox.square(dimension: 44, child: Center(child: dot)),
            ],
          ),
        ),
      ),
    );
  }
}

class _PickTile extends StatelessWidget {
  const _PickTile(this.pick, this.inside, {required this.onTap, required this.onCheck});

  final Pick pick;
  final int inside;
  final VoidCallback onTap;
  final VoidCallback onCheck;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final full = inside == pick.songs.length;
    return Semantics(
      checked: pick.group ? null : full,
      child: Tap(
        onTap: onTap,
        ripple: false,
        press: 0.95,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AspectRatio(
              aspectRatio: 1,
              child: Stack(
                fit: StackFit.expand,
                children: [
                  Cover(pick.face, px: Library.tile),
                  AnimatedContainer(
                    duration: const Duration(milliseconds: 160),
                    decoration: BoxDecoration(borderRadius: BorderRadius.circular(8), color: c.accent.withValues(alpha: full ? 0.55 : inside > 0 ? 0.3 : 0)),
                  ),
                  if (pick.group)
                    Align(
                      alignment: Alignment.bottomRight,
                      child: Tap(
                        onTap: onCheck,
                        label: full ? 'Tirar todas de ${pick.title}' : 'Pôr todas de ${pick.title}',
                        radius: const BorderRadius.all(Radius.circular(22)),
                        child: SizedBox.square(dimension: 44, child: Center(child: CheckDot(full ? 1 : inside > 0 ? 0.5 : 0, solid: true))),
                      ),
                    )
                  else
                    Center(
                      child: AnimatedScale(
                        scale: full ? 1 : 0,
                        duration: const Duration(milliseconds: 220),
                        curve: Curves.easeOutBack,
                        child: Drawn(Glyphs.check, size: 26, color: c.accentInk),
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 4),
            Text(pick.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
          ],
        ),
      ),
    );
  }
}

/// O marcador redondo: vazio, um traço (parte entrou) ou o certo.
class CheckDot extends StatelessWidget {
  const CheckDot(this.value, {super.key, this.solid = false});

  final double value;

  /// Em cima de uma capa: com fundo mesmo vazio.
  final bool solid;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final on = value > 0;
    return AnimatedContainer(
      duration: const Duration(milliseconds: 160),
      width: 26,
      height: 26,
      decoration: BoxDecoration(
        color: on ? c.accent : (solid ? Colors.black : c.accent).withValues(alpha: solid ? 0.45 : 0),
        shape: BoxShape.circle,
        border: Border.all(width: 2, color: on ? c.accent : solid ? Colors.white : c.faint),
      ),
      child: AnimatedScale(
        scale: on ? 1 : 0,
        duration: const Duration(milliseconds: 220),
        curve: Curves.easeOutBack,
        child: Center(
          child: value >= 1
              ? Drawn(Glyphs.check, size: 15, color: c.accentInk)
              : Container(width: 10, height: 2.4, decoration: BoxDecoration(color: c.accentInk, borderRadius: BorderRadius.circular(2))),
        ),
      ),
    );
  }
}
