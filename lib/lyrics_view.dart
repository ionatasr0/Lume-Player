import 'dart:async';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import 'diary.dart';
import 'karaoke.dart';
import 'lyrics.dart';
import 'motion.dart';
import 'player.dart';
import 'theme.dart';
import 'widgets.dart';

/// Some suavemente nas bordas de cima e de baixo.
class FadeEdges extends StatelessWidget {
  const FadeEdges({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) => ShaderMask(
        blendMode: BlendMode.dstIn,
        shaderCallback: (box) => const LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          stops: [0, 0.12, 0.85, 1],
          colors: [Color(0x00000000), Color(0xFF000000), Color(0xFF000000), Color(0x00000000)],
        ).createShader(box),
        child: child,
      );
}

/// A letra que acompanha a música. Tocar num verso pula para ele.
class SyncedLyrics extends StatefulWidget {
  const SyncedLyrics({super.key, required this.player, required this.lyrics, required this.config, required this.footer});

  final LumePlayer player;
  final Lyrics lyrics;
  final LyricsConfig config;
  final Widget? footer;

  @override
  State<SyncedLyrics> createState() => _SyncedLyricsState();
}

class _SyncedLyricsState extends State<SyncedLyrics> with SingleTickerProviderStateMixin {
  final _scroll = ScrollController();
  final _clock = ValueNotifier(0);
  final _heat = ValueNotifier(0.0);
  late final Ticker _frames = createTicker(_frame);
  late final AppLifecycleListener _life;
  Timer? _beat;
  bool _visible = true;
  bool _inFront = true;

  int _active = -1;

  /// Versos que já passaram, mas com a voz de fundo ainda cantando.
  Set<int> _singing = const {};
  DateTime _touched = DateTime(0);
  bool _dragging = false;

  Duration _last = Duration.zero;
  Duration _asked = Duration.zero;
  double _db = -99;
  var _tracker = IntensityTracker();

  // Alturas prontas: a lista monta só o que aparece e sabe onde fica cada verso.
  Object? _measuredFor;
  List<double> _heights = const [];
  List<double> _tops = const [];
  double _view = 0;

  List<LyricRow> get _rows => widget.lyrics.rows;
  bool get _wordMode => widget.config.word && widget.lyrics.wordTiming;

  @override
  void initState() {
    super.initState();
    widget.player
      ..watch()
      ..addListener(_sync);
    _life = AppLifecycleListener(
      onHide: () {
        _inFront = false;
        _sync();
      },
      onShow: () {
        _inFront = true;
        _sync();
      },
    );
    _clock.value = widget.player.position.inMilliseconds;
    _active = widget.lyrics.rowAt(_clock.value + Lyrics.early);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _visible = TickerMode.valuesOf(context).enabled;
    _sync();
  }

  @override
  void didUpdateWidget(SyncedLyrics old) {
    super.didUpdateWidget(old);
    if (old.lyrics != widget.lyrics || old.config != widget.config) {
      _active = widget.lyrics.rowAt(_clock.value + Lyrics.early);
      _singing = const {};
      _sync();
    }
  }

  @override
  void dispose() {
    widget.player
      ..unwatch()
      ..removeListener(_sync);
    _life.dispose();
    _beat?.cancel();
    _frames.dispose();
    _scroll.dispose();
    _clock.dispose();
    _heat.dispose();
    super.dispose();
  }

  /// Palavra por palavra ou numa pausa, a tela anda a cada quadro; senão, basta de vez em quando.
  void _sync() {
    final run = widget.player.playing && _visible && _inFront;
    final smooth = _wordMode || (_active >= 0 && _rows[_active].pause);
    if (run && smooth) {
      _beat?.cancel();
      _beat = null;
      if (!_frames.isActive) {
        _last = _asked = Duration.zero;
        _frames.start();
      }
    } else {
      _frames.stop();
      if (!run) {
        _beat?.cancel();
        _beat = null;
      } else {
        _beat ??= Timer.periodic(const Duration(milliseconds: 120), (_) => _tick());
      }
    }
    if (_visible) _tick();
  }

  void _frame(Duration now) {
    if (_wordMode && widget.config.glow) {
      if (now - _asked >= const Duration(milliseconds: 60)) {
        _asked = now;
        LyricsLink.level().then((db) => _db = db);
      }
      _heat.value = _tracker.step(((now - _last).inMicroseconds / 1e6).clamp(0.001, 0.25), _db);
    }
    _last = now;
    _tick();
  }

  void _tick() {
    final now = widget.player.position.inMilliseconds;
    // O acerto com o motor às vezes recua uns milissegundos: a palavra espera, em vez de voltar.
    if (now < _clock.value && _clock.value - now < 120) return;
    if ((now - _clock.value).abs() > 2000) _tracker = IntensityTracker();
    _clock.value = now;
    final active = widget.lyrics.rowAt(now + Lyrics.early);
    final singing = {for (var i = max(0, active - 4); i < active; i++) if (_rows[i].backSings(now + Lyrics.early)) i};
    if (active == _active && singing.length == _singing.length && singing.containsAll(_singing)) return;
    final moved = active != _active;
    // Pode vir de um aviso do player no meio de uma montagem.
    void change() {
      if (!mounted) return;
      setState(() {
        _active = active;
        _singing = singing;
      });
      if (moved) {
        _sync();
        _follow();
      }
    }

    SchedulerBinding.instance.schedulerPhase == SchedulerPhase.persistentCallbacks ? SchedulerBinding.instance.addPostFrameCallback((_) => change()) : change();
  }

  double get _target => _active < 0 || _tops.isEmpty ? 0 : _tops[_active];

  /// Só rola sozinha quando o verso muda e a pessoa não está mexendo.
  Future<void> _follow() async {
    if (!_scroll.hasClients || _dragging || DateTime.now().difference(_touched) < const Duration(seconds: 3)) return;
    final to = _target.clamp(0.0, _scroll.position.maxScrollExtent);
    if ((to - _scroll.offset).abs() > _view) return _scroll.jumpTo(to);
    final measure = Smooth.begin('Letra subindo');
    await _scroll.animateTo(to, duration: const Duration(milliseconds: 620), curve: Curves.fastOutSlowIn);
    Smooth.end(measure);
  }

  TextStyle _style(Palette c) {
    final size = widget.config.size.points;
    return c.title.weight(700).copyWith(fontSize: size, height: 1.34, letterSpacing: -0.01 * size);
  }

  TextStyle _backStyle(TextStyle style) => style.copyWith(fontSize: style.fontSize! * 0.68, height: 0.92 / 0.68, color: style.color!.withValues(alpha: 0.75));

  static const _between = 6.0;

  void _measure(double width, double view, TextStyle style, TextScaler scaler) {
    final key = (widget.lyrics, width, view, style, scaler);
    if (key == _measuredFor) return;
    final first = _measuredFor == null;
    _measuredFor = key;
    _view = view;
    final painter = TextPainter(textDirection: TextDirection.ltr, textScaler: scaler);
    double height(String text, TextStyle style) {
      painter
        ..text = TextSpan(text: text, style: style)
        ..layout(maxWidth: width);
      return painter.height;
    }

    _heights = [
      for (final r in _rows)
        _between + (r.pause ? 48 : 12 + height(r.text, style) + (r.back.isEmpty ? 0 : 4 + height(r.backText, _backStyle(style)))),
    ];
    painter.dispose();
    var top = 0.0;
    _tops = [for (final h in _heights) (top += h) - h];
    // Abre já no verso certo; mudou o tamanho da letra ou a sincronia, volta para ele.
    SchedulerBinding.instance.addPostFrameCallback((_) {
      if (!mounted || !_scroll.hasClients) return;
      if (first || !_dragging) _scroll.jumpTo(_target.clamp(0.0, _scroll.position.maxScrollExtent));
    });
  }

  @override
  Widget build(BuildContext context) {
    final style = _style(context.c);
    return LayoutBuilder(
      builder: (context, box) {
        _measure(box.maxWidth, box.maxHeight, style, MediaQuery.textScalerOf(context));
        return FadeEdges(
          child: NotificationListener<ScrollNotification>(
            onNotification: (n) {
              if (n is ScrollStartNotification && n.dragDetails != null) _dragging = true;
              if (_dragging) _touched = DateTime.now();
              if (n is ScrollEndNotification) _dragging = false;
              return false;
            },
            child: CustomScrollView(
              controller: _scroll,
              slivers: [
                SliverToBoxAdapter(child: SizedBox(height: box.maxHeight * 0.38)),
                SliverVariedExtentList.builder(
                  itemCount: _rows.length,
                  itemExtentBuilder: (i, _) => i < _heights.length ? _heights[i] : null,
                  itemBuilder: (context, i) => Align(alignment: Alignment.topLeft, child: _row(context.c, i, style)),
                ),
                if (widget.footer != null) SliverToBoxAdapter(child: Padding(padding: const EdgeInsets.only(top: 24), child: widget.footer)),
                SliverToBoxAdapter(child: SizedBox(height: box.maxHeight * 0.5)),
              ],
            ),
          ),
        );
      },
    );
  }

  Widget _row(Palette c, int i, TextStyle style) {
    final row = _rows[i];
    final active = i == _active;
    void seek() {
      _touched = DateTime(0);
      widget.player.seek(Duration(milliseconds: row.at));
    }

    if (row.pause) {
      return Tap(
        onTap: seek,
        label: 'Pausa sem voz',
        child: SizedBox(
          width: double.infinity,
          height: 48,
          child: Align(alignment: Alignment.centerLeft, child: PauseDot(row, _clock, active: active, accent: c.accent, ink: c.text)),
        ),
      );
    }
    // A hierarquia vem da transparência, que cai com a distância do verso atual.
    final far = _active < 0 ? 0 : (i - _active).abs();
    final opacity = active ? 1.0 : max(0.62 - 0.09 * (far - 1), 0.22) * (i < _active ? 0.85 : 1);
    final backStyle = _backStyle(style);
    final overhang = _singing.contains(i);
    final back = row.back.isEmpty
        ? null
        : Padding(
            padding: const EdgeInsets.only(top: 4),
            child: (active || overhang) && _wordMode
                ? KaraokeLine(text: row.backText, words: row.back, clock: _clock, style: backStyle, accent: c.accent)
                : SizedBox(width: double.infinity, child: Text(row.backText, style: backStyle)),
          );
    Widget dim(double opacity, Widget child) => AnimatedOpacity(opacity: opacity, duration: const Duration(milliseconds: 260), child: child);
    return Tap(
      onTap: seek,
      child: AnimatedScale(
        scale: active || _active < 0 ? 1 : 0.88,
        alignment: Alignment.centerLeft,
        duration: const Duration(milliseconds: 450),
        curve: _grow,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 6),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              dim(
                opacity,
                active && _wordMode && row.words.isNotEmpty
                    ? KaraokeLine(text: row.text, words: row.words, clock: _clock, style: style, accent: c.accent, heat: _heat)
                    : SizedBox(width: double.infinity, child: Text(row.text, style: style)),
              ),
              if (back != null) dim(overhang ? 1 : opacity, back),
            ],
          ),
        ),
      ),
    );
  }

  static final _grow = SpringCurve(Motion.spring(0.8, 380), 0.45);
}
