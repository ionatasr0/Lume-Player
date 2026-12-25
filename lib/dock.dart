import 'package:flutter/material.dart';
import 'package:flutter/physics.dart';
import 'package:flutter/services.dart';

import 'icons.dart';
import 'landscape.dart';
import 'motion.dart';
import 'player.dart';
import 'shell.dart';
import 'slide.dart';
import 'theme.dart';
import 'widgets.dart';

/// A base do app: a barra de abas, só ícones, e o miniplayer solto acima dela. Nas telas abertas por
/// cima das abas, a barra some e o miniplayer desce.
class Dock extends StatefulWidget {
  const Dock({super.key, required this.player, required this.showTabs, this.half = false});

  final LumePlayer player;
  final bool showTabs;

  /// Deitado, só na metade esquerda: na outra fica a gaveta de criar playlist.
  final bool half;

  static const mini = 60.0;

  /// O vão entre o miniplayer e a barra.
  static const gap = 10.0;
  static const tabs = 53.0;

  /// Espaço que as páginas deixam livre embaixo.
  static double space(BuildContext context, {bool withTabs = false}) => MediaQuery.viewPaddingOf(context).bottom + mini + gap + (withTabs && !landscape(context) ? tabs : 0) + 14;

  @override
  State<Dock> createState() => _DockState();
}

class _DockState extends State<Dock> with SingleTickerProviderStateMixin {
  /// Na abertura do app a base sobe de baixo e os ícones estouram um depois do outro.
  late final _entrance = AnimationController(vsync: this, duration: const Duration(milliseconds: 1500))..forward();
  static final _rise = Motion.run(Motion.spring(0.78, 260), 0, 1);
  static final _pop = Motion.run(Motion.spring(0.55, 420), 0, 1);

  double _at(double delay, SpringSimulation spring) {
    if (_entrance.isCompleted) return 1;
    final t = _entrance.value * 1.5 - delay;
    return t <= 0 ? 0 : spring.x(t);
  }

  double pop(int index) => _at(0.43 + index * 0.05, _pop);

  @override
  void dispose() {
    _entrance.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final insets = MediaQuery.viewPaddingOf(context);
    final inset = insets.bottom;
    // Deitado, as abas ficam na lateral e aqui sobra só o miniplayer.
    final wide = landscape(context);
    final mini = ValueListenableBuilder(
      valueListenable: widget.player.nowId,
      builder: (context, id, _) => AnimatedSize(
        duration: const Duration(milliseconds: 320),
        curve: SpringCurve(Motion.soft, 0.32),
        alignment: Alignment.topCenter,
        child: id == null
            ? const SizedBox(width: double.infinity)
            : Stack(
                children: [
                  // A lista se desfaz atrás do miniplayer, em vez de passar inteira pelo vão.
                  Positioned.fill(
                    child: IgnorePointer(
                      child: DecoratedBox(
                        decoration: BoxDecoration(gradient: LinearGradient(begin: Alignment.topCenter, end: Alignment.bottomCenter, colors: [c.bg.withValues(alpha: 0), c.bg.withValues(alpha: 0.9)])),
                      ),
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(12, 14, 12, Dock.gap),
                    child: Center(heightFactor: 1, child: ConstrainedBox(constraints: BoxConstraints(maxWidth: wide ? 560 : double.infinity), child: MiniPlayer(player: widget.player))),
                  ),
                ],
              ),
      ),
    );
    final bar = GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: () {},
      excludeFromSemantics: true,
      child: ColoredBox(
        color: c.surface,
        child: Column(
          children: [
            SizedBox(height: 1, width: double.infinity, child: ColoredBox(color: c.line)),
            SizedBox(height: Dock.tabs - 1, child: _Tabs(entrance: _entrance, pop: pop)),
          ],
        ),
      ),
    );
    final full = Dock.tabs + inset;
    return AnimatedBuilder(
      animation: _entrance,
      child: AnimatedPadding(
        // Ao pôr o celular em pé, a largura toda volta na hora: no caminho, ele ficaria espremido.
        duration: Duration(milliseconds: wide ? 260 : 0),
        curve: Curves.fastOutSlowIn,
        padding: EdgeInsets.only(left: wide ? insets.left + (widget.showTabs ? Rail.width : 0) : 0, right: !wide ? 0 : insets.right + (widget.half ? (MediaQuery.sizeOf(context).width - insets.horizontal) / 2 : 0)),
        child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          mini,
          TweenAnimationBuilder(
            tween: Tween<double>(end: widget.showTabs && !wide ? 1 : 0),
            duration: const Duration(milliseconds: 260),
            curve: Curves.fastOutSlowIn,
            child: bar,
            builder: (context, shown, child) => ColoredBox(
              color: c.bg.withValues(alpha: 0.9),
              child: SizedBox(
                width: double.infinity,
                height: inset + (full - inset) * shown,
                child: shown == 0
                    ? null
                    : IgnorePointer(
                        ignoring: !widget.showTabs,
                        child: ExcludeSemantics(
                          excluding: !widget.showTabs,
                          child: ClipRect(child: OverflowBox(alignment: Alignment.topCenter, minHeight: full, maxHeight: full, child: Opacity(opacity: shown, child: child))),
                        ),
                      ),
              ),
            ),
          ),
        ],
      ),
      ),
      builder: (context, child) => FractionalTranslation(translation: Offset(0, (1 - _at(0.25, _rise)) * 1.4), child: child),
    );
  }
}

/// As abas com o celular deitado: em pé, na lateral, para não gastar a altura da tela.
class Rail extends StatelessWidget {
  const Rail({super.key});

  static const width = 64.0;

  /// A coluna dos ícones na tela, sem a câmera, a barra de status e a de gestos.
  static Rect area(MediaQueryData screen) =>
      Rect.fromLTRB(screen.viewPadding.left, screen.viewPadding.top, screen.viewPadding.left + width, screen.size.height - screen.viewPadding.bottom);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final insets = MediaQuery.viewPaddingOf(context);
    return DecoratedBox(
      decoration: BoxDecoration(color: c.surface, border: Border(right: BorderSide(color: c.line))),
      child: Padding(
        padding: EdgeInsets.fromLTRB(insets.left, insets.top, 0, insets.bottom),
        child: SizedBox(width: width, child: _Tabs(entrance: kAlwaysCompleteAnimation, pop: (_) => 1, upright: true)),
      ),
    );
  }
}

class _Tabs extends StatefulWidget {
  const _Tabs({required this.entrance, required this.pop, this.upright = false});

  final Animation<double> entrance;
  final double Function(int) pop;
  final bool upright;

  @override
  State<_Tabs> createState() => _TabsState();
}

class _TabsState extends State<_Tabs> {
  static const _tabs = LumeTab.values;

  /// O dedo arrastando pela barra vai trocando de aba.
  void _dragTo(Offset at, Size size) {
    final (x, width) = widget.upright ? (at.dy, size.height) : (at.dx, size.width);
    final shell = Shell.of(context);
    final tab = _tabs[(x / (width / _tabs.length)).floor().clamp(0, _tabs.length - 1)];
    if (tab == shell.tab.value) return;
    HapticFeedback.selectionClick();
    shell.goTo(tab);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final shell = Shell.of(context);
    return LayoutBuilder(
      builder: (context, box) => GestureDetector(
        onHorizontalDragStart: widget.upright ? null : (d) => _dragTo(d.localPosition, box.biggest),
        onHorizontalDragUpdate: widget.upright ? null : (d) => _dragTo(d.localPosition, box.biggest),
        onVerticalDragStart: widget.upright ? (d) => _dragTo(d.localPosition, box.biggest) : null,
        onVerticalDragUpdate: widget.upright ? (d) => _dragTo(d.localPosition, box.biggest) : null,
        child: Padding(
          padding: widget.upright ? const EdgeInsets.symmetric(vertical: 6) : const EdgeInsets.symmetric(horizontal: 6),
          child: Flex(
            direction: widget.upright ? Axis.vertical : Axis.horizontal,
            children: [
              for (final (i, tab) in _tabs.indexed)
                Expanded(
                  child: ValueListenableBuilder(
                    valueListenable: shell.tab,
                    builder: (context, now, child) => Semantics(selected: now == tab, child: child),
                    child: Tap(
                      onTap: () => shell.goTo(tab),
                      label: tab.label,
                      radius: const BorderRadius.all(Radius.circular(17)),
                      child: SizedBox.expand(
                        child: AnimatedBuilder(
                          // A cor acompanha o arrastar das páginas.
                          animation: Listenable.merge([shell.pages, widget.entrance]),
                          builder: (context, _) {
                            final page = shell.pages.hasClients && shell.pages.position.haveDimensions ? shell.pages.page! : shell.tab.value.index.toDouble();
                            final near = (1 - (page - i).abs()).clamp(0.0, 1.0);
                            final pop = widget.pop(i);
                            return Center(
                              child: Transform.scale(
                                scale: (1 + 0.1 * near) * (0.3 + 0.7 * pop),
                                child: Drawn(tab.glyph, color: Color.lerp(c.muted, c.accentOnBg, near)!.withValues(alpha: pop.clamp(0.0, 1.0))),
                              ),
                            );
                          },
                        ),
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

/// A faixa atual, numa pílula solta: a linha embaixo é o progresso. Tocar ou puxar para cima abre o player.
class MiniPlayer extends StatelessWidget {
  const MiniPlayer({super.key, required this.player});

  final LumePlayer player;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final shell = Shell.of(context);
    const corner = BorderRadius.all(Radius.circular(Dock.mini / 2));
    return ListenableBuilder(
      listenable: shell.playerSlide,
      // Com o player saindo daqui, quem aparece é ele.
      builder: (context, child) => Opacity(opacity: shell.playerSlide.shown ? 0 : 1, child: child),
      child: Semantics(
        label: 'Abrir o player',
        container: true,
        child: DecoratedBox(
          key: shell.spots.mini,
          decoration: BoxDecoration(
            color: MiniFace.color(c),
            borderRadius: corner,
            border: Border.all(color: c.line),
            boxShadow: [BoxShadow(color: Color(c.light ? 0x26000000 : 0x66000000), blurRadius: 18, offset: const Offset(0, 6))],
          ),
          child: Padding(
            padding: const EdgeInsets.all(1),
            child: DragDown(
              slide: shell.playerSlide,
              rising: true,
              child: Material(type: MaterialType.transparency, child: InkWell(onTap: shell.openPlayer, borderRadius: corner, child: MiniFace(player: player))),
            ),
          ),
        ),
      ),
    );
  }
}

/// O que se lê no miniplayer. Sem [cover], o lugar dela fica vazio: é a capa que está voando.
class MiniFace extends StatelessWidget {
  const MiniFace({super.key, required this.player, this.cover = true});

  final LumePlayer player;
  final bool cover;

  static Color color(Palette c) => Color.alphaBlend(c.float, c.bg);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final progress = PositionBuilder(
      player: player,
      every: const Duration(milliseconds: 500),
      builder: (context, now) {
        final total = player.duration.inMilliseconds;
        return CustomPaint(
          size: const Size(double.infinity, 2),
          painter: _ProgressPainter(total > 0 ? (now.inMilliseconds / total).clamp(0.0, 1.0) : 0, c.line, c.accentOnBg),
        );
      },
    );
    return SizedBox(
      height: Dock.mini - 2,
      child: Stack(
        children: [
          Positioned(left: 30, right: 30, bottom: 0, child: RepaintBoundary(child: progress)),
          // A altura é fixa: letra maior que isso não caberia.
          Padding(
            padding: const EdgeInsets.only(left: 7, right: 10),
            child: ListenableBuilder(listenable: player, builder: (context, _) => MediaQuery.withClampedTextScaling(maxScaleFactor: 1.4, child: Builder(builder: (context) => _content(context, color(c))))),
          ),
        ],
      ),
    );
  }

  Widget _content(BuildContext context, Color back) {
    final c = context.c;
    final song = player.current?.song;
    if (song == null) return const SizedBox.expand();
    return Row(
      children: [
        Expanded(
          child: AnimatedSwitcher(
            duration: const Duration(milliseconds: 320),
            reverseDuration: const Duration(milliseconds: 160),
            switchInCurve: Curves.fastOutSlowIn,
            transitionBuilder: (child, animation) => FadeTransition(
              opacity: animation,
              // Só a que chega desliza; a que sai apenas some.
              child: child.key == ValueKey(player.nowId.value)
                  ? SlideTransition(position: animation.drive(Tween(begin: const Offset(0.1, 0), end: Offset.zero)), child: child)
                  : child,
            ),
            child: Row(
              key: ValueKey(song.id),
              children: [
                SizedBox.square(dimension: 44, child: cover ? Cover(song, radius: 22) : null),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.center,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      // Esfumado na borda direita: um degradê da cor do fundo, sem camada extra.
                      Stack(
                        children: [
                          Marquee(song.title, style: c.body, wait: const Duration(seconds: 2)),
                          Positioned.fill(
                            left: null,
                            child: IgnorePointer(
                              child: SizedBox(
                                width: 20,
                                child: DecoratedBox(decoration: BoxDecoration(gradient: LinearGradient(colors: [back.withValues(alpha: 0), back]))),
                              ),
                            ),
                          ),
                        ],
                      ),
                      Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
              ],
            ),
          ),
        ),
        Btn(player.playing ? Glyphs.pause : Glyphs.play, player.playing ? 'Pausar' : 'Tocar', player.toggle, iconSize: 22),
        Btn(Glyphs.next, 'Próxima', player.skipToNext),
      ],
    );
  }
}

class _ProgressPainter extends CustomPainter {
  _ProgressPainter(this.value, this.back, this.front);

  final double value;
  final Color back;
  final Color front;

  @override
  void paint(Canvas canvas, Size size) {
    void line(double width, Color color) =>
        canvas.drawRRect(RRect.fromRectAndRadius(Offset.zero & Size(width, size.height), Radius.circular(size.height / 2)), Paint()..color = color);
    line(size.width, back);
    line(size.width * value, front);
  }

  @override
  bool shouldRepaint(_ProgressPainter old) => old.value != value || old.front != front || old.back != back;
}
