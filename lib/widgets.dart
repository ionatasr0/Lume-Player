import 'dart:async';
import 'dart:math';
import 'dart:typed_data';

import 'package:flutter/material.dart';

import 'art.dart';
import 'icons.dart';
import 'library.dart';
import 'motion.dart';
import 'player.dart';
import 'song.dart';
import 'theme.dart';

/// Capa de lista e de grade. Sem tamanho próprio: quem usa diz o espaço.
class Cover extends StatefulWidget {
  const Cover(this.song, {super.key, this.px = Library.line, this.radius = 8, this.blank});

  final Song song;

  /// Lado da miniatura em pixels: [Library.line] ou [Library.tile].
  final int px;
  final double radius;

  /// O que mostrar enquanto não há capa, no lugar do desenho colorido com a nota.
  final Widget? blank;

  @override
  State<Cover> createState() => _CoverState();
}

class _CoverState extends State<Cover> with TickerProviderStateMixin {
  Uint8List? _bytes;
  bool _empty = false;
  ArtTicket? _ticket;
  Timer? _delay;

  /// Só a capa que chega depois aparece com fade; a que já estava pronta entra direto.
  AnimationController? _fade;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(Cover old) {
    super.didUpdateWidget(old);
    if (old.song.id == widget.song.id && old.song.modified == widget.song.modified && old.px == widget.px) return;
    _forget();
    _load();
  }

  @override
  void dispose() {
    _forget();
    super.dispose();
  }

  void _forget() {
    _delay?.cancel();
    _ticket?.cancel();
    _fade?.dispose();
    _fade = null;
  }

  void _load() {
    final Cover(:song, :px) = widget;
    _bytes = Library.small(song, px);
    _empty = _bytes == null && Library.hasSmall(song, px);
    if (_bytes != null || _empty) return;
    // Rolagem rápida: a capa que só passou pela tela nem chega a ser pedida.
    _delay = Timer(const Duration(milliseconds: 48), () {
      _ticket = Library.askSmall(song, px, (bytes) {
        if (!mounted) return;
        if (bytes != null) _fade = AnimationController(vsync: this, duration: const Duration(milliseconds: 220));
        setState(() {
          _bytes = bytes;
          _empty = bytes == null;
        });
      });
    });
  }

  @override
  Widget build(BuildContext context) {
    final bytes = _bytes;
    if (bytes == null && widget.blank != null) return widget.blank!;
    return ClipRRect(
      borderRadius: BorderRadius.circular(widget.radius),
      child: DecoratedBox(
        decoration: BoxDecoration(gradient: spareGradient(widget.song)),
        child: bytes != null
            ? Image.memory(
                bytes,
                fit: BoxFit.cover,
                width: double.infinity,
                height: double.infinity,
                cacheWidth: widget.px,
                gaplessPlayback: true,
                opacity: _fade,
                excludeFromSemantics: true,
                frameBuilder: (context, child, frame, _) {
                  if (frame != null) _fade?.forward();
                  return child;
                },
                errorBuilder: (_, _, _) => const _NoteMark(),
              )
            : _empty
                ? const _NoteMark()
                : const SizedBox.expand(),
      ),
    );
  }
}

class _NoteMark extends StatelessWidget {
  const _NoteMark();

  @override
  Widget build(BuildContext context) => LayoutBuilder(
        builder: (context, box) => Center(child: Drawn(Glyphs.note, size: min(28, box.biggest.shortestSide * 0.6), color: Colors.white.withValues(alpha: 0.55))),
      );
}

/// Refaz só o que está dentro dele enquanto a música anda. Para sozinho com o app ou a tela escondidos.
class PositionBuilder extends StatefulWidget {
  const PositionBuilder({super.key, required this.player, required this.every, required this.builder});

  final LumePlayer player;
  final Duration every;
  final Widget Function(BuildContext context, Duration position) builder;

  @override
  State<PositionBuilder> createState() => _PositionBuilderState();
}

class _PositionBuilderState extends State<PositionBuilder> {
  Timer? _timer;
  late final AppLifecycleListener _life;
  bool _inFront = true;
  bool _visible = true;

  @override
  void initState() {
    super.initState();
    widget.player.addListener(_update);
    _life = AppLifecycleListener(
      onHide: () {
        _inFront = false;
        _update();
      },
      onShow: () {
        _inFront = true;
        _update();
      },
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    // O player fechado continua montado, mas com o relógio parado.
    _visible = TickerMode.valuesOf(context).enabled;
    _schedule();
  }

  void _schedule() {
    _timer?.cancel();
    if (_visible && _inFront && widget.player.playing) _timer = Timer.periodic(widget.every, (_) => setState(() {}));
  }

  void _update() {
    _schedule();
    if (_visible) setState(() {});
  }

  @override
  void dispose() {
    _timer?.cancel();
    _life.dispose();
    widget.player.removeListener(_update);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.builder(context, widget.player.position);
}

/// Área de toque com a onda do Android e, se [press] vier, o afundar do Lume.
class Tap extends StatefulWidget {
  const Tap({super.key, required this.onTap, this.onLongPress, this.label, this.color = Colors.transparent, this.radius = Corner.control, this.press, this.ripple = true, required this.child});

  final VoidCallback? onTap;
  final VoidCallback? onLongPress;
  final String? label;
  final Color color;
  final BorderRadius radius;
  final double? press;
  final bool ripple;
  final Widget child;

  @override
  State<Tap> createState() => _TapState();
}

class _TapState extends State<Tap> {
  final _pressed = ValueNotifier(false);

  @override
  void dispose() {
    _pressed.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final ink = context.c.text;
    Widget out = Material(
      color: widget.color,
      type: widget.color.a == 0 ? MaterialType.transparency : MaterialType.canvas,
      borderRadius: widget.color.a == 0 ? null : widget.radius,
      child: InkWell(
        onTap: widget.onTap,
        onLongPress: widget.onLongPress,
        borderRadius: widget.radius,
        splashColor: widget.ripple ? ink.withValues(alpha: 0.1) : Colors.transparent,
        highlightColor: widget.ripple ? ink.withValues(alpha: 0.04) : Colors.transparent,
        onHighlightChanged: widget.press == null ? null : (down) => _pressed.value = down,
        child: widget.child,
      ),
    );
    if (widget.press != null) out = PressScale(pressed: _pressed, to: widget.press!, child: out);
    return widget.label == null ? out : Semantics(container: true, button: true, label: widget.label, excludeSemantics: true, onTap: widget.onTap, child: out);
  }
}

/// Botão de ícone, 44 de lado. Com [bg], quadrado de canto discreto; sem, redondo.
class Btn extends StatelessWidget {
  const Btn(this.glyph, this.label, this.onTap, {super.key, this.color, this.bg, this.size = 44, this.iconSize = 20, this.round = false});

  final Glyph glyph;
  final String label;
  final VoidCallback? onTap;
  final Color? color;
  final Color? bg;
  final double size;
  final double iconSize;
  final bool round;

  @override
  Widget build(BuildContext context) => Tap(
        onTap: onTap,
        label: label,
        color: bg ?? Colors.transparent,
        radius: bg == null || round ? BorderRadius.circular(size / 2) : Corner.control,
        press: 0.88,
        child: SizedBox.square(
          dimension: size,
          child: Center(
            // Troca de ícone (tocar ↔ pausar, coração) com crossfade em vez de pular.
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 180),
              child: Drawn(glyph, key: ValueKey(glyph), size: iconSize, color: color ?? context.c.text),
            ),
          ),
        ),
      );
}

/// Ação só com texto e ícone (Organizar), com 44 de toque.
class TextAction extends StatelessWidget {
  const TextAction(this.text, this.onTap, {super.key, this.glyph, this.color});

  final String text;
  final VoidCallback onTap;
  final Glyph? glyph;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final color = this.color ?? context.c.muted;
    return Tap(
      onTap: onTap,
      label: text,
      child: SizedBox(
        height: 44,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 8),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (glyph != null) ...[Drawn(glyph!, size: 18, color: color), const SizedBox(width: 8)],
              Text(text, maxLines: 1, style: context.c.button.copyWith(fontSize: 13, color: color)),
            ],
          ),
        ),
      ),
    );
  }
}

/// Ação principal da tela, na cor de destaque.
class MainAction extends StatelessWidget {
  const MainAction(this.text, this.glyph, this.onTap, {super.key, this.label});

  final String text;
  final Glyph? glyph;
  final VoidCallback onTap;

  /// O nome completo para o leitor de tela, se o texto for curto demais.
  final String? label;

  @override
  Widget build(BuildContext context) => Tap(
        onTap: onTap,
        label: label ?? text,
        color: context.c.accent,
        press: 0.97,
        child: SizedBox(
          height: 44,
          child: Padding(
            padding: EdgeInsets.only(left: glyph == null ? 18 : 14, right: 18),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                if (glyph != null) ...[Drawn(glyph!, size: 18, color: context.c.accentInk), const SizedBox(width: 8)],
                Text(text, maxLines: 1, style: context.c.button.copyWith(color: context.c.accentInk)),
              ],
            ),
          ),
        ),
      );
}

/// Botão largo, com o ícone dentro.
class Pill extends StatelessWidget {
  const Pill(this.text, this.glyph, this.onTap, {super.key, required this.bg, required this.ink, this.height = 52});

  final String text;
  final Glyph? glyph;
  final VoidCallback onTap;
  final Color bg;
  final Color ink;
  final double height;

  @override
  Widget build(BuildContext context) => Tap(
        onTap: onTap,
        label: text,
        color: bg,
        press: 0.97,
        child: SizedBox(
          height: height,
          child: Padding(
            padding: EdgeInsets.only(left: glyph == null ? 26 : 22, right: 26),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              mainAxisAlignment: MainAxisAlignment.center,
              spacing: 10,
              children: [
                if (glyph != null) Drawn(glyph!, size: 18, color: ink),
                Flexible(child: Text(text, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.body.copyWith(color: ink))),
              ],
            ),
          ),
        ),
      );
}

/// Título de aba (Coleção, Pastas) com as ações à direita.
class TabHeader extends StatelessWidget {
  const TabHeader(this.title, {super.key, this.note, required this.actions});

  final String title;

  /// Linha miúda embaixo do nome, como a contagem de faixas.
  final String? note;
  final List<Widget> actions;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(20, 16, 20, 0),
        child: Row(children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.pageTitle),
                if (note case final note?) Text(note, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.small),
              ],
            ),
          ),
          ...actions,
        ]),
      );
}

/// Voltar e o nome da tela.
class PageHeader extends StatelessWidget {
  const PageHeader(this.title, {super.key, this.trailing});

  final String title;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(8, 14, 20, 0),
        child: Row(
          children: [
            Btn(Glyphs.back, 'Voltar', () => Navigator.maybePop(context), iconSize: 22),
            const SizedBox(width: 4),
            Expanded(child: Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.pageTitle)),
            ?trailing,
          ],
        ),
      );
}

/// Uma linha que rola de lado quando não cabe: espera, dá uma volta a 40 por segundo e espera de novo.
/// Parada, não gasta quadro nenhum.
class Marquee extends StatefulWidget {
  const Marquee(this.text, {super.key, required this.style, this.wait = const Duration(milliseconds: 1500)});

  final String text;
  final TextStyle style;
  final Duration wait;

  @override
  State<Marquee> createState() => _MarqueeState();
}

class _MarqueeState extends State<Marquee> with SingleTickerProviderStateMixin {
  late final _run = AnimationController(vsync: this);
  Timer? _timer;
  double _lap = 0;

  void _arrange(double lap) {
    if (lap == _lap) return;
    _lap = lap;
    _timer?.cancel();
    _run
      ..stop()
      ..value = 0;
    if (lap > 0) _wait();
  }

  void _wait() => _timer = Timer(widget.wait, () async {
        if (!mounted) return;
        _run.duration = Duration(milliseconds: (_lap / 40 * 1000).round());
        try {
          await _run.forward(from: 0).orCancel;
        } on TickerCanceled {
          return;
        }
        _run.value = 0;
        _wait();
      });

  @override
  void didUpdateWidget(Marquee old) {
    super.didUpdateWidget(old);
    if (old.text != widget.text) _lap = -1;
  }

  @override
  void dispose() {
    _timer?.cancel();
    _run.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => LayoutBuilder(
        builder: (context, box) {
          final painter = TextPainter(
            text: TextSpan(text: widget.text, style: widget.style),
            textDirection: TextDirection.ltr,
            textScaler: MediaQuery.textScalerOf(context),
            maxLines: 1,
          )..layout();
          final width = box.maxWidth;
          final lap = painter.width > width ? painter.width + width / 3 : 0.0;
          WidgetsBinding.instance.addPostFrameCallback((_) {
            if (mounted) _arrange(lap);
          });
          return Semantics(
            label: widget.text,
            child: RepaintBoundary(child: CustomPaint(size: Size(width, painter.height), painter: _MarqueePainter(painter, _run, lap))),
          );
        },
      );
}

class _MarqueePainter extends CustomPainter {
  _MarqueePainter(this.text, this.run, this.lap) : super(repaint: run);

  final TextPainter text;
  final Animation<double> run;
  final double lap;

  @override
  void paint(Canvas canvas, Size size) {
    if (lap > 0) canvas.clipRect(Offset.zero & size);
    final x = -run.value * lap;
    text.paint(canvas, Offset(x, 0));
    if (lap > 0 && x < 0) text.paint(canvas, Offset(x + lap, 0));
  }

  @override
  bool shouldRepaint(_MarqueePainter old) => old.text.text != text.text || old.lap != lap;
}

/// Título do player: se não cabe, diminui a letra até [min]; só rola se nem assim couber.
class FitTitle extends StatelessWidget {
  const FitTitle(this.text, {super.key, required this.style, this.min = 20});

  final String text;
  final TextStyle style;
  final double min;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
        builder: (context, box) {
          final painter = TextPainter(textDirection: TextDirection.ltr, textScaler: MediaQuery.textScalerOf(context), maxLines: 1);
          double measure(double size) {
            painter
              ..text = TextSpan(text: text, style: style.copyWith(fontSize: size, letterSpacing: style.letterSpacing! / style.fontSize! * size))
              ..layout();
            return painter.width;
          }

          final full = style.fontSize!;
          var size = full;
          var width = measure(full);
          final height = painter.height;
          if (width > box.maxWidth) {
            size = (full * box.maxWidth / width * 2).floorToDouble() / 2;
            size = size.clamp(min, full);
            while ((width = measure(size)) > box.maxWidth && size > min) {
              size = max(size - 0.5, min);
            }
          }
          painter.dispose();
          final fitted = style.copyWith(fontSize: size, letterSpacing: style.letterSpacing! / full * size);
          return ConstrainedBox(
            constraints: BoxConstraints(minHeight: height),
            child: Align(alignment: Alignment.centerLeft, heightFactor: 1, child: Marquee(text, style: fitted)),
          );
        },
      );
}

/// Aviso curto embaixo da tela. [lift] sobe ele para não tapar botões.
void say(BuildContext context, String text, {VoidCallback? undo, double lift = 0}) => ScaffoldMessenger.of(context)
  ..hideCurrentSnackBar()
  ..showSnackBar(SnackBar(content: Text(text), persist: false, margin: lift == 0 ? null : EdgeInsets.fromLTRB(15, 5, 15, 10 + lift), action: undo == null ? null : SnackBarAction(label: 'Desfazer', onPressed: undo)));

/// Altura de uma linha de texto em [style], com o tamanho de letra que a pessoa escolheu no Android.
double lineHeight(BuildContext context, TextStyle style) {
  final painter = TextPainter(
    text: TextSpan(text: 'Áq', style: DefaultTextStyle.of(context).style.merge(style)),
    textDirection: TextDirection.ltr,
    textScaler: MediaQuery.textScalerOf(context),
  )..layout();
  final height = painter.height;
  painter.dispose();
  return height;
}
