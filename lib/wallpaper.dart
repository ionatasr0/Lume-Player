import 'dart:math';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import 'art.dart';
import 'song.dart';

/// O fundo do player e do descanso, o mesmo nos dois: a capa bem desfocada, enchendo a tela e escurecida.
/// Só preto por cima, nunca outra cor: o tom é sempre o da capa.
class Wallpaper extends StatelessWidget {
  const Wallpaper({super.key, required this.song});

  final Song song;

  /// Quanto a capa é ampliada além de encher a tela.
  static const _zoom = 1.35;

  @override
  Widget build(BuildContext context) => ArtFader(song: song, load: Artwork.mood, duration: const Duration(milliseconds: 600), solid: true, draw: _paint);

  static void _paint(Canvas canvas, Size size, ui.Image image, Color? tone, double alpha) {
    final area = Offset.zero & size;
    if (alpha < 1) canvas.saveLayer(area, Paint()..color = Color.fromRGBO(0, 0, 0, alpha));
    final whole = Size(image.width.toDouble(), image.height.toDouble());
    final part = applyBoxFit(BoxFit.cover, whole, size).source / _zoom;
    canvas.drawImageRect(image, Alignment.center.inscribe(part, Offset.zero & whole), area, Paint()..filterQuality = FilterQuality.medium);
    // Mais luz no meio, menos nas pontas. Capa clara escurece mais, para o texto branco ter leitura.
    final middle = min(0.7, 0.36 / max(tone?.r ?? 1, 0.01));
    Color dark(double light) => Colors.black.withValues(alpha: 1 - middle * light);
    canvas.drawRect(
      area,
      Paint()
        ..shader = LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, stops: const [0, 0.35, 0.6, 1], colors: [dark(0.7), dark(1), dark(1), dark(0.55)]).createShader(area),
    );
    if (alpha < 1) canvas.restore();
  }
}
