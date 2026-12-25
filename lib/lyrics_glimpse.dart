import 'dart:math';
import 'dart:ui' show lerpDouble;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import 'karaoke.dart';
import 'lyrics.dart';
import 'lyrics_feed.dart';
import 'player.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// A prévia da letra em cima do nome: só o verso de agora, com as palavras acendendo no ritmo.
/// O lugar é sempre de duas linhas, para nada pular a cada verso; verso de uma linha encosta no nome. No descanso, fica maior. Sem letra com tempo, não ocupa lugar.
class LyricsGlimpse extends StatefulWidget {
  const LyricsGlimpse({super.key, required this.player, required this.song, required this.feed, required this.rest, required this.onOpen});

  final LumePlayer player;
  final Song song;
  final LyricsFeed feed;
  final Animation<double> rest;
  final VoidCallback onOpen;

  @override
  State<LyricsGlimpse> createState() => _LyricsGlimpseState();
}

class _LyricsGlimpseState extends State<LyricsGlimpse> with TickerProviderStateMixin {
  late final _room = AnimationController(vsync: this, duration: const Duration(milliseconds: 320));
  Lyrics? _lyrics;
  bool _visible = false;
  bool _watching = false;

  int _at = -1;
  Widget? _built;

  /// A posição da música para as palavras: anda a cada quadro só enquanto há palavra sendo cantada.
  final _clock = ValueNotifier(0);
  late final Ticker _frames = createTicker((_) => _step());

  void _step() {
    final now = widget.player.position.inMilliseconds;
    // O acerto com o motor às vezes recua uns milissegundos: a palavra espera, em vez de voltar.
    if (now >= _clock.value || _clock.value - now >= 120) _clock.value = now;
    if (!_singing(now)) _frames.stop();
  }

  bool _singing(int now) {
    final words = _words;
    return words != null && widget.player.playing && now < words.last.end + 600;
  }

  /// As palavras do verso de agora; nulo se a letra não tem o tempo delas ou se a pessoa preferiu por linha.
  List<LyricUnit>? get _words {
    final lyrics = _lyrics;
    if (lyrics == null || _at < 0 || !lyrics.wordTiming || !LyricsLink.config.value.word) return null;
    final row = lyrics.rows[_at];
    return row.words.isEmpty || !_sung(row) ? null : row.words;
  }

  @override
  void initState() {
    super.initState();
    widget.feed.addListener(_changed);
    _read();
    // Voltando de Letras a letra já está aqui: o lugar dela também.
    if (_lyrics != null) _room.value = 1;
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _visible = TickerMode.valuesOf(context).enabled;
    _watch();
  }

  @override
  void didUpdateWidget(LyricsGlimpse old) {
    super.didUpdateWidget(old);
    _read();
  }

  @override
  void dispose() {
    widget.feed.removeListener(_changed);
    if (_watching) widget.player.unwatch();
    _room.dispose();
    _frames.dispose();
    _clock.dispose();
    super.dispose();
  }

  void _changed() => setState(_read);

  static bool _sung(LyricRow r) => !r.pause && r.text.trim().isNotEmpty;

  void _read() {
    final lyrics = widget.feed.answerFor(widget.song.id)?.lyrics;
    final next = lyrics != null && LyricsLink.config.value.synced && lyrics.rows.any(_sung) ? lyrics : null;
    if (next != _lyrics) _at = -1;
    _lyrics = next;
    // Trocou a música: o lugar só fecha se a nova não tiver letra. Senão o nome subiria e desceria à toa.
    if (next != null) {
      _room.forward();
    } else if (!widget.feed.loadingFor(widget.song.id)) {
      _room.reverse();
    }
    _watch();
  }

  /// Com verso na tela, o relógio se acerta com o motor mais vezes.
  void _watch() {
    final watch = _visible && _lyrics != null;
    if (watch == _watching) return;
    _watching = watch;
    watch ? widget.player.watch() : widget.player.unwatch();
  }

  /// Na mesma antecipação do painel Letras. O acerto com o motor às vezes recua uns milissegundos:
  /// o verso espera, em vez de voltar.
  int _row(Lyrics lyrics, int now) {
    final i = lyrics.rowAt(now + Lyrics.early);
    return i == _at - 1 && lyrics.rows[_at].at - (now + Lyrics.early) < 120 ? _at : i;
  }

  @override
  Widget build(BuildContext context) {
    _built = null;
    final c = context.c;
    final scaler = MediaQuery.textScalerOf(context);
    return PositionBuilder(
      player: widget.player,
      every: const Duration(milliseconds: 120),
      builder: (context, now) {
        final lyrics = _lyrics;
        final at = lyrics == null ? -1 : _row(lyrics, now.inMilliseconds);
        final same = at == _at;
        _at = at;
        _step();
        if (_singing(now.inMilliseconds) && !_frames.isActive) _frames.start();
        // O mesmo verso devolve o mesmo desenho: nada é refeito.
        if (_built case final built? when same) return built;
        return _built = _build(c, scaler, lyrics, at);
      },
    );
  }

  Widget _build(Palette c, TextScaler scaler, Lyrics? lyrics, int at) {
    final rows = lyrics?.rows ?? const <LyricRow>[];
    final now = at >= 0 && _sung(rows[at]) ? rows[at].text : null;
    final key = ValueKey((widget.song.id, lyrics?.source, at));
    final lines = AnimatedSwitcher(
      duration: const Duration(milliseconds: 280),
      reverseDuration: const Duration(milliseconds: 180),
      layoutBuilder: (now, before) => Stack(fit: StackFit.expand, children: [...before, ?now]),
      transitionBuilder: (child, animation) => FadeTransition(
        opacity: animation,
        child: SlideTransition(
          position: CurvedAnimation(parent: animation, curve: Curves.fastOutSlowIn).drive(Tween(begin: Offset(0, child.key == key ? 0.22 : -0.22), end: Offset.zero)),
          child: child,
        ),
      ),
      child: _Lines(key: key, now: now, words: _words, clock: _clock, rest: widget.rest, scaler: scaler, style: c.title.weight(700), accent: c.accent),
    );
    return AnimatedBuilder(
      animation: Listenable.merge([_room, widget.rest]),
      child: Tap(
        onTap: widget.onOpen,
        label: ['Letra', ?now, 'Abrir a letra completa'].join('. '),
        child: lines,
      ),
      builder: (context, child) {
        final open = Curves.fastOutSlowIn.transform(_room.value);
        if (open == 0) return const SizedBox(width: double.infinity);
        final t = Curves.easeInOutCubic.transform(widget.rest.value);
        final height = 2 * lerpDouble(_Lines.line(scaler, _Lines.normal), _Lines.line(scaler, _Lines.resting), t)!;
        final gap = lerpDouble(8, 16, t)!;
        return ClipRect(
          clipBehavior: open == 1 ? Clip.none : Clip.hardEdge,
          child: Align(
            alignment: Alignment.bottomLeft,
            heightFactor: open,
            child: Opacity(opacity: open, child: Padding(padding: EdgeInsets.only(bottom: gap), child: SizedBox(width: double.infinity, height: height, child: child))),
          ),
        );
      },
    );
  }
}

/// Como um verso cabe: o tamanho da letra e onde cada linha acaba. [whole] falso: nem encolhendo coube.
typedef _Fit = ({double size, List<int> breaks, bool whole});

class _Lines extends StatefulWidget {
  const _Lines({super.key, required this.now, required this.words, required this.clock, required this.rest, required this.scaler, required this.style, required this.accent});

  final String? now;
  final List<LyricUnit>? words;
  final ValueNotifier<int> clock;
  final Animation<double> rest;
  final TextScaler scaler;
  final TextStyle style;
  final Color accent;

  static const normal = 19.0;
  static const resting = 22.0;
  static const _height = 1.36;
  static double line(TextScaler scaler, double size) => scaler.scale(size) * _height;

  @override
  State<_Lines> createState() => _LinesState();
}

class _LinesState extends State<_Lines> {
  double? _width;
  late _Fit _normal;
  late _Fit _resting;

  TextStyle _style(double size) => widget.style.copyWith(fontSize: size, height: _Lines._height, letterSpacing: -0.01 * size);

  /// Uma linha, mesmo que um tiquinho menor; senão duas inteiras, encolhendo só o que precisar.
  _Fit _fit(double base, double width) {
    final painter = TextPainter(textDirection: TextDirection.ltr, textScaler: widget.scaler);
    List<int> breaks(double size) {
      painter
        ..text = TextSpan(text: widget.now, style: _style(size))
        ..layout(maxWidth: width);
      var at = 0;
      return [for (final _ in painter.computeLineMetrics()) at = painter.getLineBoundary(TextPosition(offset: min(at + 1, widget.now!.length))).end];
    }

    try {
      for (var size = base; size >= base * 0.9; size -= 0.5) {
        if (breaks(size) case final b when b.length == 1) return (size: size, breaks: b, whole: true);
      }
      const least = 13.0;
      for (var size = base; size >= least; size -= 0.5) {
        if (breaks(size) case final b when b.length == 2) return (size: size, breaks: b, whole: true);
      }
      return (size: least, breaks: breaks(least), whole: false);
    } finally {
      painter.dispose();
    }
  }

  Widget _verse(_Fit fit, double scale, double opacity) {
    final style = _style(fit.size);
    return Positioned(
      bottom: 0,
      left: 0,
      right: 0,
      child: Opacity(
        opacity: opacity.clamp(0, 1),
        child: Transform.scale(
          scale: scale / fit.size,
          alignment: Alignment.bottomLeft,
          child: RepaintBoundary(
            child: switch (widget.words) {
              final words? when fit.whole => KaraokeLine(text: widget.now!, words: words, clock: widget.clock, style: style, accent: widget.accent),
              _ => Text(widget.now!, maxLines: 2, overflow: TextOverflow.ellipsis, style: style),
            },
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) => LayoutBuilder(
        builder: (context, box) {
          final sung = widget.now != null;
          if (sung && box.maxWidth != _width) {
            _width = box.maxWidth;
            _normal = _fit(_Lines.normal, box.maxWidth);
            _resting = _fit(_Lines.resting, box.maxWidth);
          }
          return AnimatedBuilder(
            animation: widget.rest,
            builder: (context, _) {
              final t = Curves.easeInOutCubic.transform(widget.rest.value);
              final children = <Widget>[];
              if (sung) {
                final size = lerpDouble(_normal.size, _resting.size, t)!;
                // Com a mesma quebra, um tamanho vira o outro sem ninguém notar. Com outra, um sai antes de o outro entrar.
                final same = listEquals(_normal.breaks, _resting.breaks);
                final leaving = same ? (1 - t) / 0.35 : 1 - t / 0.45;
                final coming = same ? (t - 0.25) / 0.4 : (t - 0.45) / 0.45;
                if (leaving > 0) children.add(_verse(_normal, size, leaving));
                if (coming > 0) children.add(_verse(_resting, size, coming));
              }
              return Stack(clipBehavior: Clip.none, children: children);
            },
          );
        },
      );
}
