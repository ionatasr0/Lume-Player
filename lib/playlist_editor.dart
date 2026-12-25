import 'dart:async';
import 'dart:math';

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';
import 'package:flutter/semantics.dart';
import 'package:flutter/services.dart';

import 'dialogs.dart';
import 'dock.dart';
import 'icons.dart';
import 'landscape.dart';
import 'labs_widgets.dart';
import 'library.dart';
import 'player.dart';
import 'playlist_cover.dart';
import 'playlist_dialogs.dart';
import 'playlists.dart';
import 'queue_list.dart';
import 'shell.dart';
import 'song.dart';
import 'song_drawer.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

/// O que está no dedo: uma música da playlist ([from] é o lugar dela) ou algo da gaveta (-1).
class _Held {
  _Held({required this.songs, required this.from, required this.title, required this.size, required this.grab, required this.square});

  final List<Song> songs;
  final int from;
  final String title;
  final Size size;

  /// Onde o dedo pegou, dentro do item.
  final Offset grab;
  final bool square;
}

/// Criar ou editar uma playlist. A playlist fica à vista e a gaveta de baixo traz a biblioteca: tocar
/// põe ou tira; segurar e arrastar põe no lugar certo. Dentro da playlist, arrastar muda a ordem, e
/// soltar na gaveta tira.
class PlaylistEditor extends StatefulWidget {
  const PlaylistEditor({super.key, required this.player, required this.store, this.id});

  static const route = 'editar playlist';

  final LumePlayer player;
  final SongStore store;

  /// Nulo: uma nova.
  final int? id;

  @override
  State<PlaylistEditor> createState() => _PlaylistEditorState();
}

class _PlaylistEditorState extends State<PlaylistEditor> with TickerProviderStateMixin {
  static const _bar = 64.0;
  static const _gripArea = 56.0;

  late final Playlist? _before = widget.id == null ? null : Playlists.find(widget.id!);
  late final _original = [for (final s in _before?.songs(widget.store.shelves) ?? const <Song>[]) s.id];
  /// As que não estão no aparelho agora (o cartão saiu, por exemplo) continuam na playlist.
  late final _away = [for (final id in _before?.ids ?? const <int>[]) if (widget.store.shelves.song(id) == null) id];
  late final _name = TextEditingController(text: _before?.name);
  late List<int> _ids = [..._original];
  late Set<int> _chosen = _ids.toSet();
  late String? _cover = _before?.cover;

  /// Fotos escolhidas agora: as que não ficarem são apagadas na saída.
  final _tried = <String>{};
  bool _grid = false;
  bool _saving = false;
  bool _saved = false;

  final _scroll = ScrollController();
  final _headKey = GlobalKey();
  final _areaKey = GlobalKey();
  final _searchFocus = FocusNode();
  late final _motion = DrawerMotion(this, _ids.isEmpty ? DrawerStop.half : DrawerStop.closed);
  late final _picks = PickList(widget.store, _motion);
  late SongDrawer _drawer;

  /// As que acabaram de entrar piscam de leve.
  Set<int> _fresh = const {};
  Timer? _freshTimer;

  @override
  void initState() {
    super.initState();
    _name.addListener(_refresh);
    _picks.addListener(_refresh);
    _motion.addListener(_refresh);
    _searchFocus.addListener(() {
      if (_searchFocus.hasFocus) _motion.settle(DrawerStop.full);
    });
    widget.player.nowId.addListener(_measure);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _measure();
  }

  @override
  void dispose() {
    widget.player.nowId.removeListener(_measure);
    _freshTimer?.cancel();
    _edges.dispose();
    _landing.dispose();
    _finger.dispose();
    _motion.dispose();
    _picks.dispose();
    _searchFocus.dispose();
    _scroll.dispose();
    _name.dispose();
    for (final path in _tried) {
      if (path != (_saved ? _cover : _before?.cover)) Playlists.dropCover(path);
    }
    super.dispose();
  }

  void _refresh() => setState(() {});

  double get _top => MediaQuery.viewPaddingOf(context).top + _bar;

  /// Embaixo: o miniplayer flutua por cima da gaveta.
  double get _bottom => widget.player.nowId.value == null ? MediaQuery.viewPaddingOf(context).bottom : Dock.space(context) - 6;

  /// Deitado, a playlist fica à esquerda e a gaveta à direita.
  bool get _wide => landscape(context);
  double get _width => MediaQuery.sizeOf(context).width;
  double get _split => _wide ? (_width * 0.5).roundToDouble() : _width;

  bool _inDrawer(Offset p) => _wide ? p.dx > _split : p.dy > _drawerTop;

  void _measure() {
    final height = MediaQuery.sizeOf(context).height;
    if (_wide) {
      final all = height - _top;
      return _motion.measure(closed: all, half: all, full: all, fixed: true);
    }
    _motion.measure(closed: SongDrawer.head + _bottom, half: height * 0.6, full: height - _top - 8);
  }

  bool get _changed => _name.text.trim() != (_before?.name ?? '') || _cover != _before?.cover || !_sameOrder;
  bool get _sameOrder => _ids.length == _original.length && Iterable<int>.generate(_ids.length).every((i) => _ids[i] == _original[i]);

  List<Song> get _songs => widget.store.shelves.pick(_ids);

  // ───────── Mudanças na lista ─────────

  void _set(List<int> ids, {Set<int> fresh = const {}}) => setState(() {
        _ids = ids;
        _chosen = ids.toSet();
        _fresh = fresh;
        _freshTimer?.cancel();
        if (fresh.isNotEmpty) _freshTimer = Timer(const Duration(milliseconds: 900), () => _fresh = const {});
      });

  /// Tira e deixa voltar atrás: as tiradas voltam para onde estavam, sem mexer no que mudou depois.
  void _take(Set<int> gone, String text) {
    final before = _ids;
    _set([for (final id in _ids) if (!gone.contains(id)) id]);
    say(context, text, undo: () {
      if (!mounted) return;
      final ids = [..._ids];
      for (final (i, id) in before.indexed) {
        if (gone.contains(id) && !_chosen.contains(id)) ids.insert(min(i, ids.length), id);
      }
      _set(ids, fresh: gone);
    });
  }

  /// Tocar na gaveta.
  void _toggle(List<Song> songs) {
    final missing = [for (final s in songs) if (!_chosen.contains(s.id)) s.id];
    if (missing.isEmpty) {
      if (songs.length == 1) return _set([for (final id in _ids) if (id != songs.first.id) id]);
      return _take({for (final s in songs) s.id}, '${songs.length} músicas tiradas da playlist.');
    }
    HapticFeedback.selectionClick();
    _set([..._ids, ...missing.toSet()], fresh: missing.toSet());
    // A playlist rola até a que entrou, no pedaço que a gaveta deixa ver.
    if (_motion.stop == DrawerStop.full) return;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scroll.hasClients) _scroll.animateTo(_scroll.position.maxScrollExtent, duration: const Duration(milliseconds: 280), curve: Curves.fastOutSlowIn);
    });
  }

  void _sort(List<Song> Function(List<Song>) by) => _set([for (final s in by(_songs)) s.id]);

  static int _byArtist(Song a, Song b) {
    for (final by in [a.artist.toLowerCase().compareTo(b.artist.toLowerCase()), a.album.toLowerCase().compareTo(b.album.toLowerCase())]) {
      if (by != 0) return by;
    }
    return a.track.compareTo(b.track);
  }

  // ───────── Arrastar ─────────

  _Held? _held;

  /// Onde ela vai entrar; -1 enquanto está fora da lista.
  int _to = -1;
  bool _overDrawer = false;

  /// Segurar e soltar sem mexer não faz nada.
  bool _moving = false;
  bool _dropping = false;
  Offset _start = Offset.zero;
  DrawerStop? _comeBack;
  final _finger = ValueNotifier(Offset.zero);
  late final _landing = AnimationController(vsync: this, duration: const Duration(milliseconds: 180));
  late final Ticker _edges = createTicker(_tick);
  Duration _last = Duration.zero;

  /// Onde a playlist acaba embaixo.
  double get _drawerTop => MediaQuery.sizeOf(context).height - (_wide ? _bottom : _motion.now);
  double get _headHeight => _headKey.currentContext?.size?.height ?? 0;
  double get _row => max(44.0, lineHeight(context, context.c.body) + lineHeight(context, context.c.tiny)) + 20;
  Cells get _cells => Cells.of(context, grid: _grid, row: _row, width: _split);

  /// Da tela para dentro da lista de músicas.
  Offset _inList(Offset p) => p - Offset(0, _top - (_scroll.hasClients ? _scroll.offset : 0) + _headHeight);
  Offset _onScreen(Offset p) => p - _inList(Offset.zero);

  int? _songAt(Offset p) => p.dy < _top || _inDrawer(p) ? null : _cells.hit(_inList(p), _ids.length);

  bool _onGrip(Offset p) => !_grid && _held == null && p.dx > 8 && p.dx < _gripArea && _songAt(p) != null;

  void _press(Offset p, {required bool grip}) {
    if (_held != null) return;
    if (_songAt(p) case final int i) {
      final song = widget.store.shelves.song(_ids[i])!;
      _lift(_Held(songs: [song], from: i, title: song.title, size: _cells.size, grab: p - _onScreen(_cells.at(i)), square: _grid), p);
      if (grip) _move(p);
      return;
    }
    if (!_inDrawer(p)) return;
    final area = _areaKey.currentContext!.findRenderObject()! as RenderBox;
    final hit = _drawer.hit(context, area.localToGlobal(p));
    if (hit == null) return;
    final (:pick, :at) = hit;
    _lift(_Held(songs: pick.songs, from: -1, title: pick.songs.length > 1 ? '${pick.title} · ${pick.songs.length}' : pick.title, size: at.size, grab: p - area.globalToLocal(at.topLeft), square: _picks.asGrid), p);
  }

  /// Tem o que levantar embaixo do dedo? Senão, segurar não prende o gesto: a gaveta e a lista andam.
  bool _onSomething(Offset global) {
    final p = (_areaKey.currentContext!.findRenderObject()! as RenderBox).globalToLocal(global);
    return _songAt(p) != null || (_inDrawer(p) && _drawer.hit(context, global) != null);
  }

  void _lift(_Held held, Offset p) {
    HapticFeedback.mediumImpact();
    FocusManager.instance.primaryFocus?.unfocus();
    _start = p;
    _finger.value = p;
    _moving = _dropping = false;
    setState(() {
      _held = held;
      _to = held.from;
      _overDrawer = false;
    });
  }

  void _move(Offset p) {
    final held = _held;
    if (held == null || _dropping) return;
    _finger.value = p;
    if (!_moving) {
      if (held.from < 0 && (p - _start).distance < 12) return;
      _moving = true;
      _last = Duration.zero;
      _edges.start();
      // Levando da gaveta, ela sai da frente e volta depois.
      if (held.from < 0) {
        _comeBack = _motion.stop;
        _motion.settle(DrawerStop.closed);
      }
    }
    _follow();
  }

  void _follow() {
    final held = _held!;
    final p = _finger.value;
    final over = _inDrawer(p);
    // Uma linha da própria playlist é medida pelo meio dela; o que vem da gaveta, pelo dedo.
    final at = _inList(held.from >= 0 ? p - held.grab + held.size.center(Offset.zero) : p);
    final allIn = held.from < 0 && held.songs.every((s) => _chosen.contains(s.id));
    final to = over || allIn ? -1 : _cells.near(at, held.from >= 0 ? _ids.length - 1 : _ids.length);
    if (to == _to && over == _overDrawer) return;
    HapticFeedback.selectionClick();
    setState(() {
      _to = to;
      _overDrawer = over;
    });
  }

  void _tick(Duration now) {
    final seconds = min((now - _last).inMicroseconds / 1e6, 0.05);
    _last = now;
    if (_dropping || _held == null || !_scroll.hasClients) return;
    final y = _finger.value.dy;
    if (!_inDrawer(_finger.value)) {
      final by = edgeScroll(pointerY: y - _top, viewport: _drawerTop - _top, row: _row, seconds: seconds);
      final next = (_scroll.offset + by).clamp(0.0, _scroll.position.maxScrollExtent);
      if (next != _scroll.offset) _scroll.jumpTo(next);
    }
    // A gaveta e a lista também andam com o dedo parado.
    _follow();
  }

  void _clear() {
    _edges.stop();
    setState(() {
      _held = null;
      _to = -1;
      _overDrawer = false;
    });
    if (_comeBack case final back?) _motion.settle(back);
    _comeBack = null;
  }

  Future<void> _drop({bool cancel = false}) async {
    final held = _held;
    if (held == null || _dropping) return;
    if (cancel || !_moving) return _clear();
    final _Held(:from, :songs) = held;
    if (_overDrawer) {
      _clear();
      if (from >= 0) _take({songs.first.id}, 'Tirada da playlist.');
      return;
    }
    final to = _to;
    if (to < 0) {
      _clear();
      return say(context, songs.length > 1 ? 'Já estão na playlist.' : 'Já está na playlist.');
    }
    _dropping = true;
    _edges.stop();
    // Desliza até o vão antes de a lista mudar.
    final start = _finger.value;
    final end = _onScreen(_cells.at(to)) + held.grab;
    void glide() => _finger.value = Offset.lerp(start, end, Curves.fastOutSlowIn.transform(_landing.value))!;
    _landing.addListener(glide);
    try {
      await _landing.forward(from: 0).orCancel;
    } on TickerCanceled {
      return;
    } finally {
      _landing.removeListener(glide);
    }
    if (!mounted || _held != held) return;
    final ids = [..._ids];
    if (from >= 0) {
      ids.insert(to, ids.removeAt(from));
      _set(ids);
    } else {
      final fresh = {for (final s in songs) if (!_chosen.contains(s.id)) s.id};
      _set(ids..insertAll(min(to, ids.length), fresh), fresh: fresh);
    }
    _clear();
  }

  /// Quantos lugares o item [i] anda para abrir o vão.
  int _shift(int i) {
    final held = _held;
    if (held == null) return 0;
    if (held.from < 0) return _to >= 0 && i >= _to ? 1 : 0;
    if (_overDrawer) return i > held.from ? -1 : 0;
    return slotShift(i, held.from, _to);
  }

  // ───────── Capa, arquivo, salvar ─────────

  Future<void> _pickCover() async {
    final path = await Playlists.pickCover();
    if (path == null) return;
    if (!mounted) return unawaited(Playlists.dropCover(path));
    if (path.isEmpty) return say(context, 'Não consegui usar essa foto.');
    _tried.add(path);
    setState(() => _cover = path);
  }

  String get _shownName => _name.text.trim().isEmpty ? 'Playlist' : _name.text.trim();

  Future<void> _export() async {
    final ok = await Playlists.export(id: widget.id, name: _shownName, ids: _ids);
    if (ok != null && mounted) say(context, ok ? 'Playlist salva no arquivo.' : 'Não deu para salvar o arquivo.');
  }

  Future<void> _save() async {
    if (_saving) return;
    _saving = true;
    final shell = Shell.of(context);
    final id = await Playlists.save(id: widget.id, name: _name.text, ids: [..._ids, ..._away], cover: _cover);
    _saving = false;
    if (!mounted) return;
    if (id == null) return say(context, 'Não consegui salvar a playlist.');
    _saved = true;
    Navigator.pop(context);
    if (widget.id == null) shell.openPlaylist(id);
  }

  Future<void> _delete() async {
    final id = widget.id!;
    if (!await confirmDeletePlaylist(context, _before!.name) || !mounted) return;
    Navigator.of(context).popUntil((r) => r.settings.name != PlaylistEditor.route && r.settings.name != 'playlist $id');
    await Playlists.delete(id);
  }

  Future<void> _back() async {
    if (_picks.inside != null && _motion.stop != DrawerStop.closed) return _picks.leave();
    if (_motion.stop == DrawerStop.full) return unawaited(_motion.settle(DrawerStop.half));
    final leave = await askYes(context, 'Sair sem salvar?', 'O que você mudou nesta playlist se perde.', yes: 'Sair', no: 'Continuar editando');
    if (leave && mounted) Navigator.pop(context);
  }

  // ───────── A tela ─────────

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final held = _held;
    _drawer = SongDrawer(
      key: const ValueKey('gaveta'),
      motion: _motion,
      picks: _picks,
      focus: _searchFocus,
      chosen: _chosen,
      title: held == null
          ? 'Adicionar músicas'
          : held.from >= 0
              ? 'Solte aqui para tirar da playlist'
              : _overDrawer && _moving
                  ? 'Solte aqui para desistir'
                  : 'Leve até a playlist',
      hot: held != null && _overDrawer && _moving,
      bottom: _wide ? MediaQuery.viewPaddingOf(context).bottom : _bottom,
      width: _wide ? _width - _split : _width,
      onToggle: _toggle,
    );
    return PopScope(
      canPop: !_changed && _motion.stop != DrawerStop.full && (_picks.inside == null || _motion.stop == DrawerStop.closed),
      onPopInvokedWithResult: (left, _) => left ? null : _back(),
      child: RawGestureDetector(
        key: _areaKey,
        // Um reconhecedor para a tela toda: a linha de onde o arrasto saiu pode sumir da lista no caminho.
        gestures: {
          _Hold: GestureRecognizerFactoryWithHandlers<_Hold>(
            () => _Hold(_onSomething),
            (it) => it
              ..onLongPressStart = ((d) => _press(d.localPosition, grip: false))
              ..onLongPressMoveUpdate = ((d) => _move(d.localPosition))
              ..onLongPressEnd = ((_) => _drop())
              ..onLongPressCancel = (() => _drop(cancel: true)),
          ),
          _GripDrag: GestureRecognizerFactoryWithHandlers<_GripDrag>(
            () => _GripDrag(_onGrip),
            (it) => it
              ..dragStartBehavior = DragStartBehavior.down
              ..onStart = ((d) => _press(d.localPosition, grip: true))
              ..onUpdate = ((d) => _move(d.localPosition))
              ..onEnd = ((_) => _drop())
              ..onCancel = (() => _drop(cancel: true)),
          ),
        },
        excludeFromSemantics: true,
        child: Stack(
          fit: StackFit.expand,
          children: [
            Positioned(left: 0, top: _top, bottom: 0, width: _split, child: _playlist(context)),
            Align(alignment: Alignment.topCenter, child: _header(c)),
            Align(alignment: Alignment.bottomRight, child: _drawer),
            if (held != null)
              ValueListenableBuilder(
                valueListenable: _finger,
                builder: (context, p, child) => Positioned(left: p.dx - held.grab.dx, top: p.dy - held.grab.dy, width: held.size.width, height: held.size.height, child: child!),
                child: _Ghost(held),
              ),
          ],
        ),
      ),
    );
  }

  Widget _header(Palette c) => Padding(
        padding: EdgeInsets.fromLTRB(8, MediaQuery.viewPaddingOf(context).top, 16, 0),
        child: SizedBox(
          height: _bar,
          child: MediaQuery.withClampedTextScaling(
            maxScaleFactor: 1.25,
            child: Row(
              children: [
                Btn(Glyphs.back, 'Voltar', () => Navigator.maybePop(context), iconSize: 22),
                const SizedBox(width: 4),
                Expanded(child: Text(widget.id == null ? 'Nova playlist' : 'Editar playlist', maxLines: 1, overflow: TextOverflow.ellipsis, style: c.title)),
                if (widget.id != null) TextAction('Apagar', _delete, color: dangerRed),
                const SizedBox(width: 4),
                MainAction(widget.id == null ? 'Criar' : 'Salvar', widget.id == null ? Glyphs.plus : null, _save),
              ],
            ),
          ),
        ),
      );

  Widget _playlist(BuildContext context) {
    final c = context.c;
    final songs = _songs;
    final cells = _cells;
    return Rolling(
      builder: (context, physics) => CustomScrollView(
        controller: _scroll,
        physics: physics,
        slivers: [
          SliverToBoxAdapter(child: KeyedSubtree(key: _headKey, child: _about(c, songs))),
          SliverPadding(
            padding: EdgeInsets.symmetric(horizontal: cells.left),
            sliver: SliverGrid.builder(
              gridDelegate: cells.delegate,
              itemCount: songs.length,
              itemBuilder: (context, i) {
                final song = songs[i];
                final by = cells.at(i + _shift(i)) - cells.at(i);
                return AnimatedSlide(
                  key: ValueKey(song.id),
                  // Solta, a ordem nova já vem no lugar: aí o desvio some sem animar.
                  duration: Duration(milliseconds: _held == null ? 0 : 170),
                  curve: Curves.fastOutSlowIn,
                  offset: Offset(by.dx / cells.size.width, by.dy / cells.size.height),
                  child: Opacity(opacity: _held?.from == i ? 0 : 1, child: _Fresh(on: _fresh.contains(song.id), child: _grid ? _tile(c, song) : _line(c, song, i))),
                );
              },
            ),
          ),
          if (songs.isEmpty)
            SliverToBoxAdapter(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 20, 20, 24),
                child: Text('Nenhuma música ainda. Na gaveta, toque para adicionar ou segure e arraste até aqui.', style: c.small),
              ),
            ),
          // A última linha sempre para acima da gaveta, onde quer que ela esteja.
          SliverToBoxAdapter(child: AnimatedBuilder(animation: _motion.height, builder: (context, _) => SizedBox(height: (_wide ? _bottom : _motion.now) + 12))),
        ],
      ),
    );
  }

  Widget _about(Palette c, List<Song> songs) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 10),
            child: Row(
              children: [
                SizedBox(
                  width: 94,
                  height: 94,
                  child: Stack(
                    children: [
                      Positioned(
                        left: 0,
                        top: 6,
                        width: 88,
                        height: 88,
                        child: Tap(onTap: _pickCover, label: 'Escolher foto da playlist', radius: Corner.card, child: PlaylistCover(songs: songs, file: _cover, radius: 14)),
                      ),
                      Positioned(
                        right: 0,
                        bottom: 0,
                        child: IgnorePointer(
                          child: Container(
                            width: 30,
                            height: 30,
                            alignment: Alignment.center,
                            decoration: BoxDecoration(color: c.accent, shape: BoxShape.circle),
                            child: Drawn(Glyphs.pencil, size: 15, color: c.accentInk),
                          ),
                        ),
                      ),
                      if (_cover != null)
                        Positioned(
                          right: 0,
                          top: 0,
                          child: Tap(
                            onTap: () => setState(() => _cover = null),
                            label: 'Tirar a foto',
                            radius: BorderRadius.circular(20),
                            child: SizedBox.square(
                              dimension: 40,
                              child: Align(
                                alignment: Alignment.topRight,
                                child: Container(
                                  width: 26,
                                  height: 26,
                                  alignment: Alignment.center,
                                  decoration: BoxDecoration(color: c.surface3, shape: BoxShape.circle),
                                  child: Drawn(Glyphs.close, size: 12, color: c.text),
                                ),
                              ),
                            ),
                          ),
                        ),
                    ],
                  ),
                ),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      TextField(
                        controller: _name,
                        textInputAction: TextInputAction.done,
                        textCapitalization: TextCapitalization.sentences,
                        style: c.title,
                        cursorColor: c.accentOnBg,
                        decoration: InputDecoration.collapsed(hintText: 'Nome da playlist', hintStyle: c.title.copyWith(color: c.faint)),
                      ),
                      Container(height: 2, margin: const EdgeInsets.only(top: 6, bottom: 8), color: c.line),
                      Text('${plural(songs.length, 'música', 'músicas')} · ${long(total(songs))}', style: c.tiny),
                      Transform.translate(
                        offset: const Offset(-8, 0),
                        child: TextAction('Salvar na memória', _export, glyph: Glyphs.download, color: c.accentOnBg),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.only(right: 12, bottom: 6),
            child: Row(
              children: [
                Expanded(
                  child: SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.only(left: 20),
                    child: Row(
                      spacing: 8,
                      children: [
                        Text('Ordenar:', style: c.tiny),
                        LabChip('Título', () => _sort((all) => all..sort((a, b) => fold(a.title).compareTo(fold(b.title))))),
                        LabChip('Artista', () => _sort((all) => all..sort(_byArtist))),
                        LabChip('Inverter', () => _sort((all) => all.reversed.toList())),
                      ],
                    ),
                  ),
                ),
                const SizedBox(width: 4),
                Btn(_grid ? Glyphs.rows : Glyphs.grid, _grid ? 'Ver a playlist em lista' : 'Ver a playlist em 4 por linha', () => setState(() => _grid = !_grid), iconSize: 18, color: c.muted),
              ],
            ),
          ),
        ],
      );

  void _shiftBy(int i, int by) => _set([..._ids]..insert(i + by, _ids[i])..removeAt(by < 0 ? i + 1 : i));

  Widget _line(Palette c, Song song, int i) => Padding(
        padding: const EdgeInsets.symmetric(horizontal: 12),
        child: Row(
          children: [
            // Quem usa leitor de tela muda a ordem pelas ações, sem arrastar.
            Semantics(
              container: true,
              label: 'Mudar ${song.title} de lugar',
              customSemanticsActions: {
                if (i > 0) const CustomSemanticsAction(label: 'Subir'): () => _shiftBy(i, -1),
                if (i < _ids.length - 1) const CustomSemanticsAction(label: 'Descer'): () => _shiftBy(i, 1),
              },
              child: SizedBox.square(dimension: 44, child: Center(child: Drawn(Glyphs.grip, size: 20, color: c.muted))),
            ),
            SizedBox.square(dimension: 44, child: Cover(song)),
            const SizedBox(width: 12),
            Expanded(child: _Names(song)),
            Btn(Glyphs.close, 'Tirar ${song.title} da playlist', () => _take({song.id}, 'Tirada da playlist.'), color: c.muted, iconSize: 16),
          ],
        ),
      );

  Widget _tile(Palette c, Song song) => Tap(
        onTap: () => _take({song.id}, 'Tirada da playlist.'),
        label: 'Tirar ${song.title} da playlist',
        ripple: false,
        press: 0.95,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AspectRatio(aspectRatio: 1, child: Cover(song, px: Library.tile)),
            const SizedBox(height: 4),
            Text(song.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
          ],
        ),
      );
}

class _Names extends StatelessWidget {
  const _Names(this.song);

  final Song song;

  @override
  Widget build(BuildContext context) => Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(song.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.body),
          Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.tiny),
        ],
      );
}

/// Quem acabou de entrar chega com um brilho na cor de destaque, que some.
class _Fresh extends StatelessWidget {
  const _Fresh({required this.on, required this.child});

  final bool on;
  final Widget child;

  @override
  Widget build(BuildContext context) => TweenAnimationBuilder(
        key: ValueKey(on),
        tween: Tween<double>(begin: on ? 1 : 0, end: 0),
        duration: Duration(milliseconds: on ? 700 : 0),
        curve: Curves.easeIn,
        child: child,
        builder: (context, glow, child) => DecoratedBox(decoration: BoxDecoration(color: context.c.accent.withValues(alpha: 0.28 * glow), borderRadius: Corner.control), child: child),
      );
}

/// O que está no dedo, um pouco maior e por cima de tudo.
class _Ghost extends StatelessWidget {
  const _Ghost(this.held);

  final _Held held;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final face = held.songs.first;
    return IgnorePointer(
      child: ExcludeSemantics(
        child: RepaintBoundary(
          child: TweenAnimationBuilder(
            tween: Tween<double>(begin: 1, end: held.square ? 1.08 : 1.02),
            duration: const Duration(milliseconds: 140),
            builder: (context, scale, child) => Transform.scale(scale: scale, child: child),
            child: held.square
                ? Align(alignment: Alignment.topCenter, child: AspectRatio(aspectRatio: 1, child: Cover(face, px: Library.tile, radius: 12)))
                : Container(
                    margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 3),
                    padding: const EdgeInsets.symmetric(horizontal: 12),
                    decoration: BoxDecoration(
                      color: c.surface3,
                      borderRadius: Corner.control,
                      boxShadow: const [BoxShadow(color: Color(0x73000000), blurRadius: 18, offset: Offset(0, 6))],
                    ),
                    child: Row(
                      children: [
                        SizedBox.square(dimension: 44, child: Cover(face)),
                        const SizedBox(width: 12),
                        Expanded(child: held.songs.length == 1 ? _Names(face) : Text(held.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body)),
                      ],
                    ),
                  ),
          ),
        ),
      ),
    );
  }
}

/// Segurar só vale em cima do que dá para levantar.
class _Hold extends LongPressGestureRecognizer {
  _Hold(this.allowed);

  final bool Function(Offset global) allowed;

  @override
  bool isPointerAllowed(PointerDownEvent event) => allowed(event.position) && super.isPointerAllowed(event);
}

/// A alça pega na hora, antes que a lista role.
class _GripDrag extends PanGestureRecognizer {
  _GripDrag(this.onGrip);

  final bool Function(Offset) onGrip;

  @override
  bool isPointerAllowed(PointerEvent event) => onGrip(event.localPosition) && super.isPointerAllowed(event);

  @override
  void addAllowedPointer(PointerDownEvent event) {
    super.addAllowedPointer(event);
    resolve(GestureDisposition.accepted);
  }
}
