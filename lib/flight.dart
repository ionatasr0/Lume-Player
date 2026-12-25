import 'dart:math';
import 'dart:ui';

import 'package:flutter/material.dart';

import 'art.dart';
import 'dock.dart';
import 'landscape.dart';
import 'player.dart';
import 'player_screen.dart';
import 'slide.dart';
import 'theme.dart';
import 'widgets.dart';

/// De onde a capa sai (miniplayer) e onde ela pousa (o painel aberto do player).
class CoverSpots {
  final mini = GlobalKey();
  BuildContext? _big, _small;
  final _screen = GlobalKey();

  /// O painel da capa grande; nas letras e no Labs a capa é a pequena do cabeçalho.
  bool onBig = true;

  static RenderBox? _box(BuildContext? context) => switch (context?.findRenderObject()) { final RenderBox b when b.attached && b.hasSize => b, _ => null };

  /// A pílula do miniplayer na tela.
  Rect? get pill => switch (_box(mini.currentContext)) { final b? => b.localToGlobal(Offset.zero) & b.size, _ => null };

  Rect? get _landing {
    final screen = _box(_screen.currentContext);
    final cover = _box(onBig ? _big : _small);
    return screen == null || cover == null ? null : cover.localToGlobal(Offset.zero, ancestor: screen) & cover.size;
  }
}

/// O lugar da capa no player: enquanto ela voa, fica guardado e vazio.
class Landing extends StatefulWidget {
  const Landing({super.key, required this.slide, required this.spots, required this.big, required this.child});

  final Slide slide;
  final CoverSpots spots;
  final bool big;
  final Widget child;

  @override
  State<Landing> createState() => _LandingState();
}

class _LandingState extends State<Landing> {
  @override
  void initState() {
    super.initState();
    // Trocando de painel, o que sai ainda está lá quando o novo entra: vale o último.
    widget.big ? widget.spots._big = context : widget.spots._small = context;
  }

  @override
  void dispose() {
    if (widget.spots._big == context) widget.spots._big = null;
    if (widget.spots._small == context) widget.spots._small = null;
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: widget.slide,
        builder: (context, child) => Opacity(opacity: widget.slide.covering ? 1 : 0, child: child),
        child: widget.child,
      );
}

/// O miniplayer cresce até virar o player: a pílula abre, a capa voa do cantinho para o lugar dela e o
/// resto aparece por baixo. Fechar é o mesmo caminho ao contrário, também com o dedo.
///
/// O player não é refeito em quadro nenhum: só andam o recorte, a posição dele e a capa.
class Flight extends StatelessWidget {
  const Flight({super.key, required this.slide, required this.spots, required this.player, required this.top, required this.child});

  final Slide slide;
  final CoverSpots spots;
  final LumePlayer player;

  /// A barra de cima do player, desenhada depois da capa.
  final Widget top;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final size = MediaQuery.sizeOf(context);
    final screen = RepaintBoundary(
      key: spots._screen,
      // Toque em parte vazia não pode chegar no que está atrás.
      child: GestureDetector(behavior: HitTestBehavior.opaque, excludeFromSemantics: true, onTap: () {}, child: child),
    );
    final face = IgnorePointer(child: ExcludeSemantics(child: MiniFace(player: player, cover: false)));
    final thumb = _FlyingCover(player: player, big: false);
    final art = _FlyingCover(player: player, big: true);
    final bar = Align(alignment: Alignment.topCenter, child: top);
    final c = Tinted.of(context);
    return ListenableBuilder(
      listenable: slide,
      builder: (context, _) => Offstage(
        offstage: !slide.shown,
        child: TickerMode(
          enabled: slide.shown,
          child: AnimatedBuilder(
            animation: slide.position,
            builder: (context, _) {
              final t = slide.position.value.clamp(0.0, 1.0);
              // Medida a cada quadro: ao abrir uma tela do player, a barra some e a pílula desce junto.
              final pill = spots.pill ?? Rect.fromLTWH(12, size.height - (landscape(context) ? 94 : 130), size.width - 24, Dock.mini);
              slide.travel = pill.top;
              final sheet = Rect.lerp(pill, Offset.zero & size, t)!;
              final still = t == 1;
              final corner = Radius.circular(lerpDouble(Dock.mini / 2, 0, _part(t, 0.35, 1))!);
              final veil = 1 - _part(t, 0, 0.24);
              final from = Rect.fromLTWH(sheet.left + 8, sheet.top + 8, 44, 44);
              final to = (spots._landing ?? PlayerScreen.coverRect(context)).shift(Offset(0, sheet.top));
              return Stack(
                fit: StackFit.expand,
                children: [
                  if (t < 0.4)
                    Positioned.fromRect(
                      rect: sheet,
                      child: DecoratedBox(
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.all(corner),
                          boxShadow: [BoxShadow(color: Colors.black.withValues(alpha: (c.light ? 0.15 : 0.4) * (1 - t / 0.4)), blurRadius: 18, offset: const Offset(0, 6))],
                        ),
                      ),
                    ),
                  ClipRRect(
                    clipper: _SheetClip(RRect.fromRectAndRadius(sheet, corner)),
                    clipBehavior: still ? Clip.none : Clip.antiAlias,
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        Transform.translate(offset: Offset(0, sheet.top), child: IgnorePointer(ignoring: !slide.isOpen && t < 0.1, child: screen)),
                        if (veil > 0) ...[
                          IgnorePointer(child: ColoredBox(color: MiniFace.color(c).withValues(alpha: veil))),
                          Positioned(left: sheet.left, top: sheet.top, width: sheet.width, height: Dock.mini, child: Opacity(opacity: max(0, veil * 1.6 - 0.6), child: Padding(padding: const EdgeInsets.all(1), child: face))),
                        ],
                        // Pousada, quem aparece é a capa do próprio player; esta continua montada e com a imagem
                        // aberta, para já estar inteira no quadro em que o dedo a pega.
                        Positioned.fromRect(
                          rect: Rect.lerp(from, to, t)!,
                          child: IgnorePointer(
                            child: Opacity(
                              opacity: slide.covering ? 0 : 1,
                              child: ClipRRect(
                                borderRadius: BorderRadius.circular(lerpDouble(22, spots.onBig ? 0 : 12, spots.onBig ? _part(t, 0.1, 0.8) : t)!),
                                child: Stack(
                                  fit: StackFit.expand,
                                  children: [
                                    Opacity(opacity: spots.onBig ? 1 : 0, child: art),
                                    Opacity(opacity: spots.onBig ? 1 - _part(t, 0.2, 0.6) : 1, child: thumb),
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ),
                        Transform.translate(offset: Offset(0, sheet.top), child: IgnorePointer(ignoring: !slide.isOpen && t < 0.1, child: bar)),
                      ],
                    ),
                  ),
                ],
              );
            },
          ),
        ),
      ),
    );
  }

  /// Quanto [t] andou entre [from] e [to].
  static double _part(double t, double from, double to) => ((t - from) / (to - from)).clamp(0.0, 1.0);
}

class _SheetClip extends CustomClipper<RRect> {
  const _SheetClip(this.shape);

  final RRect shape;

  @override
  RRect getClip(Size size) => shape;

  @override
  bool shouldReclip(_SheetClip old) => old.shape != shape;
}

class _FlyingCover extends StatelessWidget {
  const _FlyingCover({required this.player, required this.big});

  final LumePlayer player;
  final bool big;

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: player.nowId,
        builder: (context, _, _) => switch (player.current?.song) {
          null => const SizedBox.shrink(),
          final song when big => ArtFader(song: song, token: Artwork.shape, load: Artwork.cover, duration: const Duration(milliseconds: 420)),
          final song => Cover(song, radius: 0),
        },
      );
}
