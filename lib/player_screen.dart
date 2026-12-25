import 'dart:async';
import 'dart:math';
import 'dart:ui' show lerpDouble;

import 'package:flutter/material.dart';

import 'art.dart';
import 'diary.dart';
import 'flight.dart';
import 'icons.dart';
import 'labs_panel.dart';
import 'landscape.dart';
import 'lyrics_feed.dart';
import 'lyrics_glimpse.dart';
import 'lyrics_panel.dart';
import 'menu.dart';
import 'motion.dart';
import 'player.dart';
import 'playlist_dialogs.dart';
import 'rest.dart';
import 'shell.dart';
import 'slide.dart';
import 'song.dart';
import 'song_info.dart';
import 'sound_path.dart';
import 'theme.dart';
import 'widgets.dart';
import 'wallpaper.dart';

const _warm = Color(0xD1FFF0E1);
const _warmSoft = Color(0xB8FFF0E1);
Color _on(double alpha) => Colors.white.withValues(alpha: alpha);

enum _Pane {
  player('Player'),
  letras('Letras'),
  labs('Labs');

  const _Pane(this.label);
  final String label;

  Glyph get glyph => switch (this) { player => Glyphs.disc, letras => Glyphs.lyrics, labs => Glyphs.flask };
}

/// O player: a capa logo abaixo da barra de cima, dissolvida num fundo feito dela mesma, desfocado.
class PlayerScreen extends StatefulWidget {
  const PlayerScreen({super.key, required this.player, required this.slide, required this.spots, required this.rest});

  final LumePlayer player;
  final Slide slide;
  final CoverSpots spots;
  final Rest rest;

  /// Onde a capa começa: colada na barra de cima.
  static double coverTop(BuildContext context) => MediaQuery.viewPaddingOf(context).top + 40;

  /// Até um pouco mais da metade da tela, sem passar de quadrada.
  static Size coverSize(BuildContext context) {
    final screen = MediaQuery.sizeOf(context);
    final bottom = max(min(screen.height * 0.58, screen.height - 400), 220.0);
    return Size(screen.width, min(max(bottom - coverTop(context), 140), screen.width));
  }

  /// Deitado, a capa ocupa a altura toda do lado esquerdo, ao lado da câmera.
  static Rect _side(BuildContext context) {
    final screen = MediaQuery.sizeOf(context);
    final insets = MediaQuery.viewPaddingOf(context);
    return Rect.fromLTWH(insets.left, 0, min(screen.height, (screen.width - insets.horizontal) * 0.46), screen.height);
  }

  static Rect coverRect(BuildContext context) => landscape(context) ? _side(context) : Offset(0, coverTop(context)) & coverSize(context);

  @override
  State<PlayerScreen> createState() => _PlayerScreenState();
}

/// A barra de cima do player. Fica por cima da capa, também enquanto ela voa, e leva o player para baixo.
class PlayerTopBar extends StatelessWidget {
  const PlayerTopBar({super.key, required this.player, required this.slide, required this.rest, required this.openQueue});

  final LumePlayer player;
  final Slide slide;
  final Animation<double> rest;
  final VoidCallback openQueue;

  @override
  Widget build(BuildContext context) {
    final bar = Material(
      type: MaterialType.transparency,
      child: ListenableBuilder(
        listenable: player,
        builder: (context, _) => switch (player.current?.song) { null => const SizedBox.shrink(), final song => _bar(context, song) },
      ),
    );
    final wide = landscape(context);
    final insets = MediaQuery.viewPaddingOf(context);
    return Padding(
      // Deitado, só em cima do lado direito: a capa fica livre.
      padding: wide ? EdgeInsets.only(left: PlayerScreen._side(context).right, right: insets.right) : EdgeInsets.zero,
      child: DragDown(
      slide: slide,
      child: AnimatedBuilder(
        animation: Listenable.merge([slide.position, rest]),
        // Só aparece quando a capa, no caminho dela, já passou por aqui. No descanso, some.
        builder: (context, child) => Opacity(opacity: ((slide.position.value - 0.6) / 0.35).clamp(0.0, 1.0) * max(0, 1 - rest.value * 1.8), child: child),
        child: RepaintBoundary(child: bar),
      ),
      ),
    );
  }

  Widget _bar(BuildContext context, Song song) {
    final c = context.c;
    // No "repetir uma", a próxima é ela mesma.
    final next = player.loop == Loop.one ? song : player.upcoming.firstOrNull?.song;
    return Padding(
      padding: EdgeInsets.fromLTRB(14, MediaQuery.viewPaddingOf(context).top + 8, 14, 8),
      child: Row(
        children: [
          SizedBox(
            width: 92,
            child: Align(alignment: Alignment.centerLeft, heightFactor: 1, child: Btn(Glyphs.chevronDown, 'Fechar player', slide.close, iconSize: 22)),
          ),
          // Deitado, no meio ficam Player, Letras e Labs.
          if (landscape(context))
            const Spacer()
          else
          Expanded(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 8),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text('Tocando de', maxLines: 1, style: c.tiny.copyWith(color: _on(0.85))),
                  Text(player.origin.isEmpty ? song.album : player.origin, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.button),
                ],
              ),
            ),
          ),
          SizedBox(
            width: 92,
            child: Align(
              alignment: Alignment.centerRight,
              heightFactor: 1,
              child: Tap(
                onTap: openQueue,
                label: 'Abrir a fila',
                child: SizedBox(
                  height: 44,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 10),
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        if (next == null) Drawn(Glyphs.queue, size: 22, color: c.text) else SizedBox.square(dimension: 32, child: Cover(next)),
                        const SizedBox(width: 8),
                        Flexible(child: Text('Fila', maxLines: 1, softWrap: false, overflow: TextOverflow.fade, style: c.button)),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _PlayerScreenState extends State<PlayerScreen> {
  _Pane _pane = _Pane.player;
  int _way = 1;
  late final _feed = LyricsFeed(widget.player);

  Animation<double> get _rest => widget.rest.progress;

  @override
  void initState() {
    super.initState();
    widget.spots.onBig = true;
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _feed.visible = TickerMode.valuesOf(context).enabled;
  }

  @override
  void dispose() {
    _feed.dispose();
    super.dispose();
  }


  void _show(_Pane pane) {
    if (pane == _pane) return;
    final measure = Smooth.begin('Trocar de painel no player');
    Timer(const Duration(milliseconds: 360), () => Smooth.end(measure));
    setState(() {
      _way = pane.index > _pane.index ? 1 : -1;
      _pane = pane;
      widget.spots.onBig = pane == _Pane.player;
    });
    widget.rest.onCover = pane == _Pane.player;
  }

  @override
  Widget build(BuildContext context) => Material(
        color: Colors.black,
        child: ListenableBuilder(
          listenable: widget.player,
          builder: (context, _) {
            final entry = widget.player.current;
            return entry == null ? const SizedBox.expand() : _screen(context, entry.song);
          },
        ),
      );

  Widget _screen(BuildContext context, Song song) {
    return Stack(
      fit: StackFit.expand,
      children: [
        RepaintBoundary(child: Wallpaper(song: song)),
        // No jeito AMOLED o descanso apaga o fundo.
        AnimatedBuilder(
          animation: _rest,
          builder: (context, _) => _rest.value == 0 || !Rest.amoled.value ? const SizedBox.expand() : ColoredBox(color: Colors.black.withValues(alpha: Curves.easeInOut.transform(_rest.value))),
        ),
        DragDown(
          slide: widget.slide,
          child: _Drifting(
            rest: widget.rest,
            child: landscape(context) ? _lying(context, song) : _standing(context, song),
          ),
        ),
      ],
    );
  }

  /// A capa e, no lugar dela, Letras e Labs.
  Widget _panes(Widget child) => AnimatedSwitcher(
                  duration: const Duration(milliseconds: 340),
                  switchInCurve: Curves.linear,
                  layoutBuilder: (now, before) => Stack(fit: StackFit.expand, children: [...before, ?now]),
                  transitionBuilder: (child, animation) {
                    final mine = child.key == ValueKey(_pane);
                    final side = (mine ? _way : -_way) / 9;
                    return FadeTransition(
                      opacity: CurvedAnimation(parent: animation, curve: mine ? const Interval(0.18, 1, curve: Curves.fastOutSlowIn) : const Interval(0.5, 1)),
                      child: SlideTransition(
                        position: CurvedAnimation(parent: animation, curve: Curves.fastOutSlowIn, reverseCurve: Curves.fastOutSlowIn.flipped)
                            .drive(Tween(begin: Offset(side, 0), end: Offset.zero)),
                        child: child,
                      ),
                    );
                  },
                  child: KeyedSubtree(key: ValueKey(_pane), child: child),
                );

  Widget _standing(BuildContext context, Song song) {
    final padding = MediaQuery.viewPaddingOf(context);
    final player = widget.player;
    final clock = widget.slide.clock;
    return Column(
            children: [
              // Só a parte de cima troca de painel: a barra de tempo e os botões ficam no lugar.
              Expanded(child: _panes(_pane == _Pane.player ? _coverPane(context, song) : _smallPane(context, song))),
              Padding(
                padding: EdgeInsets.fromLTRB(24, 0, 24, padding.bottom),
                child: Column(
                  children: [
                    Enter(clock: clock, index: 1, distance: 30, child: Transport(player: player, song: song, rest: _rest)),
                    Fold(
                      _rest,
                      child: Padding(padding: const EdgeInsets.only(top: 14), child: Enter(clock: clock, index: 3, distance: 30, child: _PaneBar(pane: _pane, onPick: _show))),
                    ),
                    const SizedBox(height: 14),
                  ],
                ),
              ),
            ],
    );
  }

  /// Deitado: a capa (ou a letra, ou o Labs) à esquerda; à direita, o nome e os controles, sempre no lugar.
  Widget _lying(BuildContext context, Song song) {
    final padding = MediaQuery.viewPaddingOf(context);
    final clock = widget.slide.clock;
    final side = PlayerScreen._side(context);
    final cover = _pane == _Pane.player;
    return Stack(
      fit: StackFit.expand,
      children: [
        Positioned.fromRect(
          rect: side,
          child: _panes(
            cover
                ? _SideCover(rest: widget.rest, child: Landing(slide: widget.slide, spots: widget.spots, big: true, child: RepaintBoundary(child: _RestingCover(song: song, rest: _rest))))
                : Padding(
                    padding: EdgeInsets.fromLTRB(20, padding.top + 8, 0, _pane == _Pane.labs ? padding.bottom : 0),
                    child: _panel(song),
                  ),
          ),
        ),
        Positioned(
          left: side.right,
          right: padding.right,
          top: padding.top,
          bottom: padding.bottom,
          child: Column(
            children: [
              Fold(
                _rest,
                child: Padding(padding: const EdgeInsets.fromLTRB(66, 4, 112, 0), child: Enter(clock: clock, distance: 30, child: _PaneBar(pane: _pane, onPick: _show))),
              ),
              Expanded(
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(24, 2, 24, 8),
                  child: LayoutBuilder(
                    // Tela baixa ou letra grande: tudo encolhe junto, em vez de passar da borda.
                    builder: (context, box) => FittedBox(
                      fit: BoxFit.scaleDown,
                      child: SizedBox(
                        width: max(box.maxWidth, MediaQuery.textScalerOf(context).scale(320)),
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Stack(
                              alignment: Alignment.bottomLeft,
                              children: [
                                // Fora da capa o lugar do nome continua do mesmo tamanho: os controles não saem do lugar.
                                Visibility.maintain(visible: cover, child: Enter(clock: clock, distance: 30, child: _titleBlock(context, song))),
                                if (!cover) _smallHead(context, song),
                              ],
                            ),
                            Enter(clock: clock, index: 1, distance: 30, child: Transport(player: widget.player, song: song, rest: _rest, low: true)),
                          ],
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _panel(Song song) => _pane == _Pane.letras ? LyricsPanel(player: widget.player, song: song, feed: _feed) : PlayerLabs(player: widget.player);

  Widget _coverPane(BuildContext context, Song song) => CustomMultiChildLayout(
        delegate: _CoverLayout(widget.rest, MediaQuery.viewPaddingOf(context).top, PlayerScreen.coverTop(context), PlayerScreen.coverSize(context)),
        children: [
          LayoutId(
            id: _Part.cover,
            child: Landing(slide: widget.slide, spots: widget.spots, big: true, child: RepaintBoundary(child: _RestingCover(song: song, rest: _rest))),
          ),
          LayoutId(
            id: _Part.title,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 24),
              child: Enter(clock: widget.slide.clock, distance: 30, child: _titleBlock(context, song)),
            ),
          ),
        ],
      );

  /// Cabeçalho pequeno de Letras e Labs.
  Widget _smallPane(BuildContext context, Song song) => Padding(
      padding: EdgeInsets.fromLTRB(24, MediaQuery.viewPaddingOf(context).top + 60, 24, 0),
      child: Column(
        children: [
          _smallHead(context, song),
          Expanded(
            child: _panel(song),
          ),
        ],
      ),
    );

  Widget _smallHead(BuildContext context, Song song) {
    final c = context.c;
    return Row(
            children: [
              SizedBox.square(dimension: 48, child: Landing(slide: widget.slide, spots: widget.spots, big: false, child: Cover(song, radius: 12))),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Marquee(song.title, style: c.cardTitle),
                    Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small.copyWith(color: _warm)),
                  ],
                ),
              ),
              _titleButtons(context, song),
            ],
          );
  }

  Widget _titleBlock(BuildContext context, Song song) {
    final c = context.c;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        LyricsGlimpse(player: widget.player, song: song, feed: _feed, rest: _rest, onOpen: () => _show(_Pane.letras)),
        Row(
          children: [
            Expanded(
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 320),
                reverseDuration: const Duration(milliseconds: 180),
                layoutBuilder: (now, before) => Stack(alignment: Alignment.centerLeft, children: [...before, ?now]),
                transitionBuilder: (child, animation) => FadeTransition(
                  opacity: animation,
                  child: SlideTransition(
                    position: CurvedAnimation(parent: animation, curve: Curves.fastOutSlowIn)
                        .drive(Tween(begin: Offset(child.key == ValueKey(song.id) ? 1 / 8 : -1 / 8, 0), end: Offset.zero)),
                    child: child,
                  ),
                ),
                child: Column(
                  key: ValueKey(song.id),
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    FitTitle(song.title, style: c.title.copyWith(fontSize: 29.9, letterSpacing: -0.02 * 29.9)),
                    const SizedBox(height: 6),
                    Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body.weight(400).copyWith(color: _warm)),
                  ],
                ),
              ),
            ),
            Fold(_rest, sideways: true, child: Padding(padding: const EdgeInsets.only(left: 4), child: _titleButtons(context, song, moon: true))),
          ],
        ),
        if (widget.player.error != null)
          Padding(padding: const EdgeInsets.only(top: 6), child: Text(widget.player.error!, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.small.copyWith(color: const Color(0xFFFFB4AB)))),
      ],
    );
  }

  /// A lua (só com a capa grande), coração e ⋯: o desenho deles encosta na margem do texto, como o resto da tela.
  Widget _titleButtons(BuildContext context, Song song, {bool moon = false}) => Transform.translate(
        offset: const Offset(10, 0),
        child: Row(
          children: [
            if (moon)
              Btn(
                Glyphs.moon,
                'Modo de descanso',
                () => widget.player.playing ? widget.rest.enter() : say(context, 'O descanso entra com a música tocando'),
                size: 48,
                iconSize: 22,
                color: widget.player.playing ? null : _on(0.4),
              ),
            ValueListenableBuilder(
              valueListenable: widget.player.favorites,
              builder: (context, favorites, _) {
                final liked = favorites.contains(song.id);
                return Btn(
                  liked ? Glyphs.heartFilled : Glyphs.heart,
                  liked ? 'Remover das favoritas' : 'Favoritar',
                  () => widget.player.favorite(song),
                  size: 48,
                  iconSize: 24,
                  color: liked ? context.c.accent : null,
                );
              },
            ),
            Builder(builder: (context) => Btn(Glyphs.more, 'Mais opções', () => _more(context), size: 48, iconSize: 22)),
          ],
        ),
      );

  void _more(BuildContext anchor) {
    final shell = Shell.of(anchor);
    final song = widget.player.current?.song;
    showLumeMenu(
      anchor,
      (context) => Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          _TimerMenu(player: widget.player),
          if (song != null) ...[
            const MenuDivider(),
            MenuItem('Adicionar à playlist', Glyphs.plus, () {
              Navigator.pop(context);
              pickPlaylist(shell, song);
            }),
            MenuItem('Informações da música', Glyphs.info, () {
              Navigator.pop(context);
              showSongInfo(shell, song);
            }),
            ...fileItems(context, shell, song),
            ...placeItems(context, shell, song),
            deleteItem(context, shell, song),
          ],
        ],
      ),
    );
  }

}

/// No jeito AMOLED, a tela inteira anda uns pontos de vez em quando.
class _Drifting extends StatelessWidget {
  const _Drifting({required this.rest, required this.child});

  final Rest rest;
  final Widget child;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: rest.care,
        child: child,
        builder: (context, child) {
          final d = rest.drift;
          return Transform.translate(offset: Offset(10 * d.x, 12 * d.y), child: child);
        },
      );
}

enum _Part { cover, title }

/// O nome fica no meio do que sobra embaixo da capa; se não couber, sobe por cima da borda dissolvida
/// dela. No descanso, encosta na barra de tempo e a capa vai para o meio do espaço de cima.
class _CoverLayout extends MultiChildLayoutDelegate {
  _CoverLayout(this.rest, this.inset, this.top, this.cover) : super(relayout: rest.care);

  final Rest rest;
  final double inset;
  final double top;
  final Size cover;

  @override
  void performLayout(Size size) {
    final t = Curves.easeInOutCubic.transform(rest.progress.value);
    final title = layoutChild(_Part.title, BoxConstraints(minWidth: size.width, maxWidth: size.width));
    final low = size.height - title.height;
    final under = top + cover.height;
    final titleTop = lerpDouble(min(under + (size.height - under - title.height) / 2, low), low, t)!;
    final room = max(low - 20 - inset, 80.0);
    // No jeito AMOLED a capa passeia: menor que a tela para não ser cortada, e solta na altura.
    final loose = Rest.amoled.value;
    final side = loose ? min(size.width - 28, room - 24) : min(size.width, room);
    final free = (room - side) / 2;
    final rect = Rect.lerp(
      Rect.fromLTWH(0, top, cover.width, cover.height),
      Rect.fromLTWH((size.width - side) / 2, inset + free + (loose ? max(0, free - 12) * rest.drift.cover : 0), side, side),
      t,
    )!;
    layoutChild(_Part.cover, BoxConstraints.tight(rect.size));
    positionChild(_Part.cover, rect.topLeft);
    positionChild(_Part.title, Offset(0, titleTop));
  }

  @override
  bool shouldRelayout(_CoverLayout old) => old.inset != inset || old.top != top || old.cover != cover;
}

/// Deitado a capa já está no lugar; só no jeito AMOLED ela encolhe um pouco, para poder passear.
class _SideCover extends StatelessWidget {
  const _SideCover({required this.rest, required this.child});

  final Rest rest;
  final Widget child;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: rest.care,
        child: child,
        builder: (context, child) => Padding(padding: EdgeInsets.all(Rest.amoled.value ? 16 * Curves.easeInOutCubic.transform(rest.progress.value) : 0), child: child),
      );
}

/// A capa de sempre, com as bordas dissolvidas; no descanso, a inteira e nítida surge por cima dela.
class _RestingCover extends StatefulWidget {
  const _RestingCover({required this.song, required this.rest});

  final Song song;
  final Animation<double> rest;

  @override
  State<_RestingCover> createState() => _RestingCoverState();
}

class _RestingCoverState extends State<_RestingCover> with SingleTickerProviderStateMixin {
  /// A inteira só é aberta quando precisa; até ela chegar, a de sempre fica.
  late final _arrived = AnimationController(vsync: this, duration: const Duration(milliseconds: 240));

  @override
  void initState() {
    super.initState();
    widget.rest.addStatusListener(_left);
  }

  void _left(AnimationStatus status) {
    if (status.isDismissed) _arrived.value = 0;
  }

  @override
  void dispose() {
    widget.rest.removeStatusListener(_left);
    _arrived.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final soft = ArtFader(song: widget.song, token: Artwork.shape, load: Artwork.cover, duration: const Duration(milliseconds: 420));
    final whole = ArtFader(song: widget.song, load: Artwork.whole, duration: const Duration(milliseconds: 420), fit: BoxFit.contain, onShown: (_) => _arrived.forward());
    return AnimatedBuilder(
      animation: Listenable.merge([widget.rest, _arrived]),
      builder: (context, _) {
        final resting = widget.rest.value > 0;
        final t = min(widget.rest.value, _arrived.value);
        return LayoutBuilder(
          builder: (context, box) => Stack(
            fit: StackFit.expand,
            children: [
              // Só sai quando a inteira já cobre tudo: capa que não é quadrada deixa faixas dos lados.
              Opacity(opacity: 1 - ((t - 0.6) / 0.4).clamp(0.0, 1.0), child: soft),
              if (resting)
                Opacity(
                  opacity: Curves.easeIn.transform(t),
                  child: OverflowBox(minWidth: box.maxWidth, maxWidth: box.maxWidth, minHeight: box.maxWidth, maxHeight: box.maxWidth, child: whole),
                ),
            ],
          ),
        );
      },
    );
  }
}

/// Timer para dormir, dentro do menu ⋯.
class _TimerMenu extends StatefulWidget {
  const _TimerMenu({required this.player});

  final LumePlayer player;

  @override
  State<_TimerMenu> createState() => _TimerMenuState();
}

class _TimerMenuState extends State<_TimerMenu> {
  static const _minutes = [15, 30, 45, 60, 90];
  bool _open = false;

  void _set(int? minutes) {
    widget.player.sleep(minutes);
    Navigator.pop(context);
  }

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: widget.player.sleepAt,
        builder: (context, at, _) {
          final left = at?.difference(DateTime.now()).inMinutes;
          final labels = [for (final m in _minutes) '$m', if (at != null) 'Desligar'];
          return Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              MenuItem(
                'Timer para dormir',
                Glyphs.timer,
                () => setState(() => _open = !_open),
                trailing: left == null ? 'Desligado' : '${left + 1} min',
                open: _open,
              ),
              if (_open) ...[
                const MenuLabel('Parar daqui a quantos minutos'),
                for (var row = 0; row < labels.length; row += 3)
                  Padding(
                    padding: const EdgeInsets.only(bottom: 4),
                    child: MenuSegments(labels.sublist(row, min(row + 3, labels.length)), -1, (i) => _set(row + i < _minutes.length ? _minutes[row + i] : null)),
                  ),
              ],
            ],
          );
        },
      );
}

/// Por onde o som sai e qual é o arquivo, numa linha só.
class SoundLine extends StatelessWidget {
  const SoundLine({super.key, required this.player, required this.song});

  final LumePlayer player;
  final Song song;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final style = c.tiny.weight(500).copyWith(color: _warm);
    return SizedBox(
      height: 44,
      child: ListenableBuilder(
        listenable: Listenable.merge([player.output, player.heard]),
        builder: (context, _) {
          final (:kind, :name, :bitPerfect) = player.output.value;
          final heard = player.heard.value;
          final file = heard?.id == song.id ? heard!.file : null;
          return LayoutBuilder(
            builder: (context, box) {
              // O nome do fone sai sempre inteiro, com a marca. Se faltar espaço, quem encurta é o arquivo.
              final painter = TextPainter(textDirection: TextDirection.ltr, textScaler: MediaQuery.textScalerOf(context), maxLines: 1);
              double width(String text) => (painter
                    ..text = TextSpan(text: text, style: style)
                    ..layout())
                  .width;
              final full = fileLine(song, file);
              final room = box.maxWidth - 2 * 10 - 2 * (16 + 7) - 25 - (bitPerfect ? width('Bit perfect') + 7 : 0);
              final text = width(name) + width(full) < room ? full : shortFileLine(song, file);
              painter.dispose();
              return Tap(
                onTap: () => showSoundPath(Shell.of(context), player, song),
                label: 'Caminho do som: $name, $full',
                child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 10),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    Drawn(kind == 'speaker' ? Glyphs.speaker : Glyphs.headphones, size: 16, color: _warm),
                    const SizedBox(width: 7),
                    Flexible(child: Text(name, maxLines: 1, overflow: TextOverflow.ellipsis, style: style)),
                    Container(margin: const EdgeInsets.symmetric(horizontal: 12), width: 1, height: 12, color: _on(0.3)),
                    Drawn(Glyphs.file, size: 16, color: bitPerfect ? c.accent : _warm),
                    const SizedBox(width: 7),
                    if (bitPerfect) Padding(padding: const EdgeInsets.only(right: 7), child: Text('Bit perfect', style: style.copyWith(color: c.accent))),
                    Text(text, maxLines: 1, style: style),
                  ],
                ),
                ),
              );
            },
          );
        },
      ),
    );
  }
}

/// Linha do som, barra de tempo e os cinco botões.
class Transport extends StatelessWidget {
  const Transport({super.key, required this.player, required this.song, required this.rest, this.low = false});

  final LumePlayer player;
  final Song song;
  final Animation<double> rest;

  /// Mais baixo, para o celular deitado.
  final bool low;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Column(
      children: [
        Fold(rest, child: Padding(padding: EdgeInsets.only(top: low ? 0 : 4), child: SoundLine(player: player, song: song))),
        SeekBar(player: player, song: song, rest: rest),
        Fold(rest, child: Padding(padding: EdgeInsets.only(top: low ? 0 : 8), child: _Snug(width: 288, child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Btn(Glyphs.shuffle, player.shuffled ? 'Aleatório, ligado' : 'Aleatório, desligado', player.toggleShuffle, size: 48, iconSize: 22, color: player.shuffled ? c.accent : _warm),
            Btn(Glyphs.previous, 'Anterior', player.skipToPrevious, size: 56, iconSize: 30),
            Btn(
              player.playing ? Glyphs.pause : Glyphs.play,
              player.playing ? 'Pausar' : 'Tocar',
              player.toggle,
              size: low ? 64 : 80,
              iconSize: 30,
              bg: c.text,
              color: const Color(0xFF140D0A),
              round: true,
            ),
            Btn(Glyphs.next, 'Próxima', player.skipToNext, size: 56, iconSize: 30),
            Btn(
              player.loop == Loop.one ? Glyphs.repeatOne : Glyphs.repeat,
              switch (player.loop) { Loop.off => 'Repetir, desligado', Loop.one => 'Repetir uma', Loop.all => 'Repetir todas' },
              player.cycleRepeat,
              size: 48,
              iconSize: 22,
              color: player.loop == Loop.off ? _warm : c.accent,
            ),
          ],
        )))),
      ],
    );
  }
}

/// Com a tela no zoom máximo, os botões encolhem juntos em vez de passar da borda.
class _Snug extends StatelessWidget {
  const _Snug({required this.width, required this.child});

  final double width;
  final Widget child;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
        builder: (context, box) => FittedBox(fit: BoxFit.scaleDown, child: SizedBox(width: max(width, box.maxWidth), child: child)),
      );
}

/// Um fio até onde a música tocou e uma bolinha que cresce enquanto o dedo arrasta.
class SeekBar extends StatefulWidget {
  const SeekBar({super.key, required this.player, required this.song, this.small = false, this.rest = kAlwaysDismissedAnimation});

  final LumePlayer player;
  final Song song;

  /// A da janelinha: mais baixa, com as cores do tema e o tempo total à direita.
  final bool small;

  /// No descanso ficam só o fio e o quanto já tocou.
  final Animation<double> rest;

  @override
  State<SeekBar> createState() => _SeekBarState();
}

class _SeekBarState extends State<SeekBar> with SingleTickerProviderStateMixin {
  late final _grow = AnimationController(vsync: this, duration: const Duration(milliseconds: 160));
  double? _at;

  @override
  void didUpdateWidget(SeekBar old) {
    super.didUpdateWidget(old);
    // A música trocou com o dedo na barra: soltar não pode pular na outra.
    if (old.song.id != widget.song.id) _drop();
  }

  @override
  void dispose() {
    _grow.dispose();
    super.dispose();
  }

  void _drop() {
    _at = null;
    _grow.reverse();
  }

  void _move(Offset local, double width) => setState(() => _at = (local.dx / width).clamp(0.0, 1.0));

  void _commit() {
    final at = _at;
    if (at == null) return;
    widget.player.seek(widget.player.duration * at);
    setState(_drop);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final small = widget.small;
    final numbers = small ? c.numbers : c.numbers.copyWith(color: _warmSoft);
    return LayoutBuilder(
      builder: (context, box) => PositionBuilder(
        player: widget.player,
        every: const Duration(milliseconds: 250),
        builder: (context, now) {
          final total = widget.player.duration;
          final value = _at ?? (total > Duration.zero ? (now.inMilliseconds / total.inMilliseconds).clamp(0.0, 1.0) : 0.0);
          final shown = total * value;
          const step = Duration(seconds: 10);
          final later = shown + step < total ? shown + step : total;
          final sooner = shown > step ? shown - step : Duration.zero;
          return Column(
            children: [
              Semantics(
                container: true,
                slider: true,
                label: 'Posição da música',
                value: '${clock(shown)} de ${clock(total)}',
                increasedValue: clock(later),
                decreasedValue: clock(sooner),
                onIncrease: () => widget.player.seek(later),
                onDecrease: () => widget.player.seek(sooner),
                child: GestureDetector(
                  behavior: HitTestBehavior.opaque,
                  onTapUp: (d) {
                    _move(d.localPosition, box.maxWidth);
                    _commit();
                  },
                  onHorizontalDragStart: (d) {
                    _grow.forward();
                    _move(d.localPosition, box.maxWidth);
                  },
                  onHorizontalDragUpdate: (d) => _move(d.localPosition, box.maxWidth),
                  onHorizontalDragEnd: (_) => _commit(),
                  onHorizontalDragCancel: _commit,
                  child: RepaintBoundary(
                    child: CustomPaint(size: Size(box.maxWidth, small ? 28 : 36), painter: _SeekPainter(value, _grow, widget.rest, small ? c.text.withValues(alpha: 0.2) : _on(0.22), small ? c.accentOnBg : c.accent, c.text)),
                  ),
                ),
              ),
              Fold(
                widget.rest,
                child: Padding(
                  padding: EdgeInsets.only(top: small ? 0 : 4),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [Text(clock(shown), style: numbers), Text(small ? clock(total) : '−${clock(total - shown)}', style: numbers)],
                  ),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

class _SeekPainter extends CustomPainter {
  _SeekPainter(this.value, this.grow, this.rest, this.track, this.active, this.thumb) : super(repaint: Listenable.merge([grow, rest]));

  final double value;
  final Animation<double> grow;
  final Animation<double> rest;
  final Color track;
  final Color active;
  final Color thumb;

  @override
  void paint(Canvas canvas, Size size) {
    final thumbs = 1 - rest.value;
    final r = (7 + 3 * grow.value) * thumbs;
    final h = 4 + 2 * grow.value;
    final width = size.width - 2 * r;
    final y = size.height / 2;
    void line(double w, Color color) =>
        canvas.drawRRect(RRect.fromRectAndRadius(Rect.fromLTWH(r, y - h / 2, w, h), Radius.circular(h / 2)), Paint()..color = color);
    line(width, track);
    line(width * value, active);
    if (thumbs > 0) canvas.drawCircle(Offset(r + width * value, y), r, Paint()..color = thumb);
  }

  @override
  bool shouldRepaint(_SeekPainter old) => old.value != value || old.active != active;
}

/// Player, Letras e Labs trocam o painel no mesmo lugar, sem abrir outra tela.
class _PaneBar extends StatelessWidget {
  const _PaneBar({required this.pane, required this.onPick});

  final _Pane pane;
  final ValueChanged<_Pane> onPick;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(color: _on(0.07), borderRadius: Corner.segment),
      child: LayoutBuilder(builder: (context, box) => Row(
        spacing: 4,
        children: [
          for (final p in _Pane.values)
            Expanded(
              child: Semantics(
                selected: p == pane,
                child: AnimatedContainer(
                  duration: const Duration(milliseconds: 180),
                  height: 44,
                  decoration: BoxDecoration(color: c.accent.withValues(alpha: p == pane ? 1 : 0), borderRadius: Corner.segmentItem),
                  child: Tap(
                    onTap: () => onPick(p),
                    label: p.label,
                    radius: Corner.segmentItem,
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Drawn(p.glyph, size: 20, color: p == pane ? c.accentInk : _on(0.9)),
                        // No aperto, só o desenho.
                        if (box.maxWidth >= 250) ...[
                          const SizedBox(width: 7),
                          Flexible(child: Text(p.label, maxLines: 1, style: c.button.copyWith(fontSize: 13.5, color: p == pane ? c.accentInk : _on(0.9)))),
                        ],
                      ],
                    ),
                  ),
                ),
              ),
            ),
        ],
      )),
    );
  }
}
