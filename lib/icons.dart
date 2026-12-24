import 'dart:math';

import 'package:flutter/widgets.dart';

/// Um desenho de 24 por 24, em traço ou preenchido, com os mesmos caminhos do Icons.kt do Lume.
class Glyph {
  Glyph(this._stroke, {List<String> fill = const [], this.width = 2}) : _fill = fill;

  final List<String> _stroke;
  final List<String> _fill;
  final double width;

  late final Path stroke = _join(_stroke);
  late final Path fill = _join(_fill);
  bool get hasFill => _fill.isNotEmpty;
  bool get hasStroke => _stroke.isNotEmpty;

  static Path _join(List<String> all) => all.fold(Path(), (path, d) => path..addPath(parsePath(d), Offset.zero));

  /// Pinta num quadrado de lado [size] a partir da origem.
  void paint(Canvas canvas, double size, Color color) {
    canvas.save();
    canvas.scale(size / 24);
    final paint = Paint()..color = color;
    if (hasFill) canvas.drawPath(fill, paint);
    if (hasStroke) {
      paint
        ..style = PaintingStyle.stroke
        ..strokeWidth = width
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round;
      canvas.drawPath(stroke, paint);
    }
    canvas.restore();
  }
}

final _token = RegExp(r'[A-Za-z]|-?\d*\.?\d+');

/// O pedaço de SVG que os ícones usam: M L H V C S A Z e, só daqui, "Ox,y,r" (círculo).
Path parsePath(String d) {
  final tokens = [for (final m in _token.allMatches(d)) m[0]!];
  final path = Path();
  var i = 0;
  var command = '';
  var at = Offset.zero, start = Offset.zero, control = Offset.zero;
  double number() => double.parse(tokens[i++]);
  while (i < tokens.length) {
    if (RegExp('[A-Za-z]').hasMatch(tokens[i])) command = tokens[i++];
    final base = command == command.toLowerCase() ? at : Offset.zero;
    Offset point() => base + Offset(number(), number());
    var bend = false;
    switch (command.toUpperCase()) {
      case 'M':
        at = start = point();
        path.moveTo(at.dx, at.dy);
        // Pares a mais depois do M são retas.
        command = command == 'm' ? 'l' : 'L';
      case 'L':
        at = point();
        path.lineTo(at.dx, at.dy);
      case 'H':
        at = Offset(base.dx + number(), at.dy);
        path.lineTo(at.dx, at.dy);
      case 'V':
        at = Offset(at.dx, base.dy + number());
        path.lineTo(at.dx, at.dy);
      case 'C' || 'S':
        final first = command.toUpperCase() == 'C' ? point() : at * 2 - control;
        control = point();
        at = point();
        path.cubicTo(first.dx, first.dy, control.dx, control.dy, at.dx, at.dy);
        bend = true;
      case 'A':
        final radius = Radius.elliptical(number(), number());
        final turn = number();
        final large = number() == 1;
        final clockwise = number() == 1;
        at = point();
        path.arcToPoint(at, radius: radius, rotation: turn, largeArc: large, clockwise: clockwise);
      case 'Z':
        path.close();
        at = start;
      case 'O':
        path.addOval(Rect.fromCircle(center: Offset(number(), number()), radius: number()));
      default:
        throw FormatException('Comando desconhecido no ícone', d);
    }
    if (!bend) control = at;
  }
  return path;
}

class Drawn extends StatelessWidget {
  const Drawn(this.glyph, {super.key, this.size = 24, required this.color});

  final Glyph glyph;
  final double size;
  final Color color;

  @override
  Widget build(BuildContext context) => CustomPaint(size: Size.square(size), painter: _GlyphPainter(glyph, color));
}

class _GlyphPainter extends CustomPainter {
  _GlyphPainter(this.glyph, this.color);

  final Glyph glyph;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) => glyph.paint(canvas, min(size.width, size.height), color);

  @override
  bool shouldRepaint(_GlyphPainter old) => old.glyph != glyph || old.color != color;
}

abstract final class Glyphs {
  static final note = Glyph(['M9,18 V5.5 l10,-2 V16', 'O6.5,18,2.5', 'O16.5,16,2.5']);
  static final disc = Glyph(['O12,12,8.5', 'O12,12,2.5']);
  static final folder = Glyph(['M3,6.5 A1.5,1.5 0 0 1 4.5,5 H9 l2,2.5 h8.5 A1.5,1.5 0 0 1 21,9 v9.5 a1.5,1.5 0 0 1 -1.5,1.5 h-15 A1.5,1.5 0 0 1 3,18.5 Z']);
  static final flask = Glyph(['M9,3 h6', 'M10,3 v6 L4.5,18.5 A1.6,1.6 0 0 0 5.9,21 h12.2 a1.6,1.6 0 0 0 1.4,-2.5 L14,9 V3', 'M7,15 h10']);
  static final search = Glyph(['O11,11,6.5', 'M16,16 l4.5,4.5']);
  static final sliders = Glyph(['M4,7 h9', 'M17,7 h3', 'M4,17 h3', 'M11,17 h9', 'O15,7,2', 'O9,17,2']);
  static final play = Glyph([], fill: ['M7,4.5 v15 l12.5,-7.5 Z']);
  static final pause = Glyph(['M8.5,5.5 v13', 'M15.5,5.5 v13'], width: 3);
  static final next = Glyph(['M18.5,5.5 v13'], fill: ['M5.5,5.5 l10,6.5 l-10,6.5 Z'], width: 2.2);
  static final previous = Glyph(['M5.5,5.5 v13'], fill: ['M18.5,5.5 l-10,6.5 l10,6.5 Z'], width: 2.2);
  static final shuffle = Glyph(['M16,4 h4 v4', 'M4,20 L20,4', 'M20,16 v4 h-4', 'M14.5,14.5 L20,20', 'M4,4 l5,5']);
  static final repeat = Glyph(['M17,2.5 l3,3 l-3,3', 'M4,11 V9.5 a4,4 0 0 1 4,-4 h12', 'M7,21.5 l-3,-3 l3,-3', 'M20,13 v1.5 a4,4 0 0 1 -4,4 H4']);
  static final repeatOne = Glyph(['M17,2.5 l3,3 l-3,3', 'M4,11 V9.5 a4,4 0 0 1 4,-4 h12', 'M7,21.5 l-3,-3 l3,-3', 'M20,13 v1.5 a4,4 0 0 1 -4,4 H4', 'M11.5,10.5 l1,-0.8 v4.8']);
  static final heart = Glyph(['M12,20 s-7.5,-4.6 -7.5,-10 A4.3,4.3 0 0 1 12,7.4 A4.3,4.3 0 0 1 19.5,10 c0,5.4 -7.5,10 -7.5,10 Z']);
  static final heartFilled = Glyph([], fill: ['M12,20 s-7.5,-4.6 -7.5,-10 A4.3,4.3 0 0 1 12,7.4 A4.3,4.3 0 0 1 19.5,10 c0,5.4 -7.5,10 -7.5,10 Z']);
  static final moon = Glyph(['M20,14.5 A8.5,8.5 0 0 1 9.5,4 A8.5,8.5 0 1 0 20,14.5 Z']);
  static final more = Glyph([], fill: ['O5,12,1.8', 'O12,12,1.8', 'O19,12,1.8']);
  static final moreVert = Glyph([], fill: ['O12,5,1.7', 'O12,12,1.7', 'O12,19,1.7']);
  static final back = Glyph(['M15,5 l-7,7 l7,7'], width: 2.2);
  static final chevronDown = Glyph(['M6,9 l6,6 l6,-6'], width: 2.2);
  static final chevronRight = Glyph(['M9,6 l6,6 l-6,6']);
  static final queue = Glyph(['M4,6 h12', 'M4,11 h12', 'M4,16 h7'], fill: ['M16,14 l4,2.5 l-4,2.5 Z']);
  static final timer = Glyph(['O12,13,8', 'M12,9 v4 l2.5,1.5', 'M9.5,2.5 h5']);
  static final grip = Glyph([], fill: ['O9,6,1.6', 'O15,6,1.6', 'O9,12,1.6', 'O15,12,1.6', 'O9,18,1.6', 'O15,18,1.6']);
  static final close = Glyph(['M6,6 l12,12', 'M18,6 L6,18']);
  static final wave = Glyph(['M2.5,13 c2,0 2.6,-6.5 4.8,-6.5 S10,18 12,18 s2.6,-12 4.8,-12 S19.5,13 21.5,13'], width: 2.4);
  static final lyrics = Glyph(['M4,6 h16', 'M4,11 h11', 'M4,16 h14', 'M4,21 h8']);
  static final refresh = Glyph(['M19.5,12 a7.5,7.5 0 1 1 -2.2,-5.3', 'M19.5,4.5 v4 h-4']);
  static final grid = Glyph(['M4,4 h6.5 v6.5 H4 Z', 'M13.5,4 H20 v6.5 h-6.5 Z', 'M4,13.5 h6.5 V20 H4 Z', 'M13.5,13.5 H20 V20 h-6.5 Z'], width: 1.8);
  static final rows = Glyph(['M4,6 h16', 'M4,12 h16', 'M4,18 h16']);
  static final playNext = Glyph(['M3,6 h18', 'M3,12 h8', 'M3,18 h8'], fill: ['M15,11 l6,3.5 l-6,3.5 Z']);
  static final addQueue = Glyph(['M3,6 h18', 'M3,12 h18', 'M3,18 h9', 'M18,15 v6', 'M15,18 h6']);
  static final check = Glyph(['M5,12.5 l4.5,4.5 L19,7.5'], width: 2.2);
  static final back10 = Glyph(['M5,11 a7,7 0 1 1 2,6', 'M5,5 v6 h6']);
  static final forward10 = Glyph(['M19,11 a7,7 0 1 0 -2,6', 'M19,5 v6 h-6']);
  static final info = Glyph(['O12,12,9', 'M12,11 v6', 'M12,7.5 v0.5']);
  static final headphones = Glyph(['M4,15 v-3 a8,8 0 0 1 16,0 v3', 'M4,14 h3 v6 H4 Z', 'M17,14 h3 v6 h-3 Z'], width: 1.8);
  static final speaker = Glyph(['M4,9.5 h3.5 l4.5,-4 v13 l-4.5,-4 H4 Z', 'M15.5,9 a4.2,4.2 0 0 1 0,6', 'M18,6.5 a7.8,7.8 0 0 1 0,11'], width: 1.8);
  static final file = Glyph(['M6,3 h8 l4,4 v14 H6 Z', 'M14,3 v4 h4'], width: 1.8);
  static final plus = Glyph(['M12,5 v14', 'M5,12 h14'], width: 2.2);
  static const _star = 'M12,3.5 l2.6,5.3 l5.9,0.9 l-4.3,4.1 l1,5.8 L12,16.9 l-5.2,2.7 l1,-5.8 l-4.3,-4.1 l5.9,-0.9 Z';
  static final star = Glyph([_star], width: 1.6);
  static final starFilled = Glyph([], fill: [_star]);
  static final playlist = Glyph(['M4,6 h12', 'M4,11 h12', 'M4,16 h7', 'O16.5,17.5,2.5', 'M19,17.5 V9.5 l2,-1']);
  static final upload = Glyph(['M12,15 V4', 'M8,8 l4,-4 l4,4', 'M5,19 h14']);
  static final download = Glyph(['M12,4 V15', 'M8,11 l4,4 l4,-4', 'M5,19 h14']);
  static final pencil = Glyph(['M4,20 h4 L19,9 a2.1,2.1 0 0 0 -4,-4 L4,16 Z', 'M13.5,6.5 l4,4']);
  static final trash = Glyph(['M4,7 h16', 'M9,7 V4.5 h6 V7', 'M6,7 l1,13 h10 l1,-13', 'M10,11 v5', 'M14,11 v5']);
  static final share = Glyph(['O18,5.5,2.5', 'O6,12,2.5', 'O18,18.5,2.5', 'M8.2,10.8 l7.6,-4.1', 'M8.2,13.2 l7.6,4.1']);
  static final mic = Glyph(['M9,6 a3,3 0 0 1 6,0 v5 a3,3 0 0 1 -6,0 Z', 'M5.5,11 a6.5,6.5 0 0 0 13,0', 'M12,17.5 V21']);
  static final chip = Glyph(['M7,7 h10 v10 H7 Z', 'M10,3 v4', 'M14,3 v4', 'M10,17 v4', 'M14,17 v4', 'M3,10 h4', 'M3,14 h4', 'M17,10 h4', 'M17,14 h4'], width: 1.8);
  static final person = Glyph(['O12,8,4', 'M4,21 c1,-5 15,-5 16,0']);
}
