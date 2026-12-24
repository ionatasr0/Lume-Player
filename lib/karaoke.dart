import 'dart:math';

import 'package:flutter/material.dart';

import 'lyrics.dart';

/// Uma linha cantando: cada palavra se enche da esquerda para a direita no ritmo da voz, sobe um
/// pouco enquanto é cantada, na cor de destaque, e assenta em branco. A cada quadro só redesenha.
class KaraokeLine extends StatefulWidget {
  const KaraokeLine({super.key, required this.text, required this.words, required this.clock, required this.style, required this.accent, this.heat});

  final String text;
  final List<LyricUnit> words;

  /// A posição da música, em milissegundos.
  final ValueNotifier<int> clock;

  /// Com a cor da palavra já cantada.
  final TextStyle style;
  final Color accent;

  /// A intensidade da música: num trecho forte, o destaque clareia.
  final ValueNotifier<double>? heat;

  @override
  State<KaraokeLine> createState() => _KaraokeLineState();
}

class _Word {
  _Word(this.unit, this.at, this.dim, this.bright);

  final LyricUnit unit;
  final Offset at;
  final TextPainter dim;
  final TextPainter bright;
}

class _KaraokeLineState extends State<KaraokeLine> {
  List<_Word> _words = const [];
  Size _size = Size.zero;
  Object? _madeFor;

  void _clear() {
    for (final w in _words) {
      w.dim.dispose();
      w.bright.dispose();
    }
    _words = const [];
  }

  void _layout(double width, TextScaler scaler) {
    final key = (width, scaler, widget.style, widget.words);
    if (key == _madeFor) return;
    _madeFor = key;
    _clear();
    TextPainter painter(String text, TextStyle style) =>
        TextPainter(text: TextSpan(text: text, style: style), textDirection: TextDirection.ltr, textScaler: scaler)..layout(maxWidth: width);
    // A linha inteira diz onde fica cada palavra: a quebra sai igual à do verso apagado.
    final line = painter(widget.text, widget.style);
    final dim = widget.style.copyWith(color: widget.style.color!.withValues(alpha: widget.style.color!.a * 0.4));
    var from = 0;
    _words = [
      for (final unit in widget.words)
        () {
          final at = line.getOffsetForCaret(TextPosition(offset: from), Rect.zero);
          from += unit.text.length + 1;
          return _Word(unit, at, painter(unit.text, dim), painter(unit.text, widget.style));
        }(),
    ];
    _size = Size(width, line.height);
    line.dispose();
  }

  @override
  void dispose() {
    _clear();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Semantics(
        label: widget.text,
        child: LayoutBuilder(
          builder: (context, box) {
            _layout(box.maxWidth, MediaQuery.textScalerOf(context));
            return CustomPaint(size: _size, painter: _KaraokePainter(_words, widget.clock, widget.heat, widget.accent));
          },
        ),
      );
}

class _KaraokePainter extends CustomPainter {
  _KaraokePainter(this.words, this.clock, this.heat, this.accent) : super(repaint: clock);

  static const _lift = 3.0;
  static const _feather = 14.0;

  final List<_Word> words;
  final ValueNotifier<int> clock;
  final ValueNotifier<double>? heat;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    final t = clock.value;
    for (final w in words) {
      final unit = w.unit;
      final p = unit.progress(t);
      // Sobe ao começar e desce devagar depois de cantada.
      final on = ((t - unit.start) / 140).clamp(0.0, 1.0) * (1 - ((t - unit.end) / 420).clamp(0.0, 1.0));
      final at = w.at.translate(0, -_lift * on);
      if (p < 1) w.dim.paint(canvas, at);
      if (p <= 0) continue;
      final tint = 1 - ((t - unit.end) / 450).clamp(0.0, 1.0);
      if (tint <= 0) {
        w.bright.paint(canvas, at);
        continue;
      }
      // Só a palavra da vez (e a que acabou agora) precisa de uma camada, e do tamanho dela.
      final box = (at & w.bright.size).inflate(2);
      canvas.saveLayer(box, Paint());
      w.bright.paint(canvas, at);
      canvas.drawRect(
        box,
        Paint()
          ..blendMode = BlendMode.srcATop
          ..color = Color.lerp(accent, Colors.white, 0.9 * (heat?.value ?? 0))!.withValues(alpha: tint),
      );
      if (p < 1) {
        final x = at.dx + p * (w.bright.width + _feather);
        canvas.drawRect(
          box,
          Paint()
            ..blendMode = BlendMode.dstIn
            ..shader = const LinearGradient(colors: [Colors.white, Color(0x00FFFFFF)]).createShader(Rect.fromLTRB(x - _feather, 0, x, 1)),
        );
      }
      canvas.restore();
    }
  }

  @override
  bool shouldRepaint(_KaraokePainter old) => old.words != words || old.accent != accent;
}

/// A bolinha da pausa: o anel se completa exatamente quando a voz volta.
class PauseDot extends StatelessWidget {
  const PauseDot(this.pause, this.clock, {super.key, required this.active, required this.accent, required this.ink});

  final LyricRow pause;
  final ValueNotifier<int> clock;
  final bool active;
  final Color accent;
  final Color ink;

  @override
  Widget build(BuildContext context) => CustomPaint(size: const Size.square(28), painter: _DotPainter(this));
}

class _DotPainter extends CustomPainter {
  _DotPainter(this.dot) : super(repaint: dot.active ? dot.clock : null);

  final PauseDot dot;

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);
    final radius = (size.shortestSide - 3) / 2;
    final ring = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 3
      ..strokeCap = StrokeCap.round;
    canvas.drawCircle(center, radius, ring..color = dot.ink.withValues(alpha: dot.active ? 0.22 : 0.14));
    if (!dot.active) return;
    final done = ((dot.clock.value - dot.pause.at) / max(dot.pause.end - dot.pause.at, 1)).clamp(0.0, 1.0);
    canvas.drawArc(Rect.fromCircle(center: center, radius: radius), -pi / 2, 2 * pi * done, false, ring..color = dot.accent);
    canvas.drawCircle(center, radius * 0.42, Paint()..color = dot.accent);
  }

  @override
  bool shouldRepaint(_DotPainter old) => old.dot.active != dot.active || old.dot.pause != dot.pause || old.dot.accent != dot.accent;
}
