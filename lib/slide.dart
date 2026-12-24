import 'dart:math';

import 'package:flutter/material.dart';

import 'diary.dart';
import 'motion.dart';

/// Uma tela que sobe de baixo por cima de tudo (player e fila) e pode descer com o dedo.
///
/// Fica sempre montada: abrir é só mover uma tela pronta, sem construir nada no quadro do toque.
class Slide extends ChangeNotifier {
  Slide(TickerProvider vsync, this.name, {required SpringDescription enter, required SpringDescription exit})
      : _enter = enter,
        _exit = exit,
        position = AnimationController.unbounded(vsync: vsync),
        clock = AnimationController(vsync: vsync, duration: Duration(milliseconds: (Enter.seconds * 1000).round())) {
    position.addListener(_moved);
  }

  /// Como aparece na medição do Diagnóstico.
  final String name;
  final SpringDescription _enter;
  final SpringDescription _exit;
  static final _back = Motion.spring(0.8, 500);

  /// Quanto o dedo anda entre fechada e aberta; nulo é a altura da tela.
  double? travel;

  /// 0 = fora da tela, 1 = no lugar.
  final AnimationController position;

  /// Tempo desde a abertura, para os controles entrarem em cascata.
  final AnimationController clock;

  bool isOpen = false;

  /// Alguma parte aparece.
  bool shown = false;

  /// Parada cobrindo tudo: o que está atrás não precisa ser desenhado.
  bool covering = false;

  /// Com o dedo a tela cola: nada de mola até soltar.
  bool _held = false;

  bool get held => _held;

  /// O gesto de agora começou com a lista no topo: só esse leva a tela, voltar ao topo não.
  bool fromTop = false;

  /// O dedo está abrindo, e não fechando.
  bool _rising = false;

  void _moved() => _set(shown: position.value > 0, covering: !_held && isOpen && position.value >= 1 && !position.isAnimating);

  void _set({required bool shown, required bool covering}) {
    if (this.shown == shown && this.covering == covering) return;
    this.shown = shown;
    this.covering = covering;
    notifyListeners();
  }

  void open() {
    if (isOpen) return;
    isOpen = true;
    _held = false;
    if (!shown) clock.forward(from: 0);
    // Já entra na tela agora, um tantinho, para montar o desenho antes da mola correr.
    if (position.value <= 0) position.value = 0.0001;
    notifyListeners();
    _animate(position.animateWith(Motion.run(_enter, position.value, 1, position.velocity)), 1);
  }

  void close() {
    if (!isOpen) return;
    isOpen = false;
    _held = false;
    _set(shown: shown, covering: false);
    notifyListeners();
    _animate(position.animateWith(Motion.run(_exit, position.value, 0, position.velocity)), 0);
  }

  Future<void> _animate(TickerFuture run, double end) async {
    final measure = Smooth.begin(name);
    try {
      await run.orCancel;
      position.value = end;
      _moved();
    } on TickerCanceled {
      // Outra animação ou o dedo assumiu.
    } finally {
      Smooth.end(measure);
    }
  }

  /// O dedo pegou a tela para descer ou, com ela fechada e [rising], para subir.
  void dragStart({bool rising = false}) {
    if (!isOpen && !rising && !shown) return;
    _held = true;
    _rising = !isOpen;
    position.stop();
    if (!isOpen) {
      isOpen = true;
      if (!shown) clock.forward(from: 0);
      position.value = position.value.clamp(_least, 1.0);
      notifyListeners();
    }
    _moved();
  }

  /// Com o dedo nela, a tela nunca some de vez: dá para mudar de ideia no mesmo gesto.
  static const _least = 0.0001;

  void drag(double fraction) {
    if (_held) position.value = (position.value - fraction).clamp(_least, 1.0);
  }

  /// Vale um arremesso ([speed], em telas por segundo para baixo, com [fling]) ou ter passado de 22%
  /// do caminho. A mola continua na velocidade do dedo.
  void dragEnd({bool fling = false, double speed = 0}) {
    if (!_held) return;
    _held = false;
    final stay = fling ? speed < 0 : position.value >= (_rising ? 0.22 : 0.78);
    if (stay) {
      _animate(position.animateWith(Motion.run(_back, position.value, 1, -speed)), 1);
    } else {
      isOpen = false;
      notifyListeners();
      _animate(position.animateWith(Motion.run(_exit, position.value, 0, min(-speed, 0))), 0);
    }
  }

  @override
  void dispose() {
    position.dispose();
    clock.dispose();
    super.dispose();
  }
}

class SlideOver extends StatelessWidget {
  const SlideOver({super.key, required this.slide, required this.child});

  final Slide slide;
  final Widget child;

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: slide,
        child: SlideTransition(
          // A mola passa um fiapo do ponto; a tela para na borda.
          position: slide.position.drive(_Offset()),
          // Toque em parte vazia não pode chegar no que está atrás.
          child: RepaintBoundary(child: GestureDetector(behavior: HitTestBehavior.opaque, excludeFromSemantics: true, onTap: () {}, child: child)),
        ),
        builder: (context, child) => Offstage(offstage: !slide.shown, child: TickerMode(enabled: slide.shown, child: child!)),
      );
}

class _Offset extends Animatable<Offset> {
  @override
  Offset transform(double t) => Offset(0, 1 - t.clamp(0.0, 1.0));
}

/// Descer com o dedo a partir de [child] ou, com [rising], subir a tela fechada.
class DragDown extends StatelessWidget {
  const DragDown({super.key, required this.slide, this.rising = false, required this.child});

  final Slide slide;
  final bool rising;
  final Widget child;

  /// Numa lista já no começo, puxar mais leva a tela inteira.
  bool _scrolled(ScrollNotification n) {
    if (n.metrics.axis != Axis.vertical || rising) return false;
    final way = slide.travel ?? 800;
    switch (n) {
      case ScrollStartNotification(:final metrics):
        slide.fromTop = metrics.extentBefore <= 0;
      case OverscrollNotification(:final overscroll, dragDetails: _?) when overscroll < 0 && slide.fromTop:
        if (!slide.held) slide.dragStart();
        slide.drag(-overscroll / way);
      case ScrollUpdateNotification(:final scrollDelta?, dragDetails: _?) when slide.held:
        slide.drag(-scrollDelta / way);
      case ScrollEndNotification(:final dragDetails) when slide.held:
        final speed = dragDetails?.primaryVelocity ?? 0;
        slide.dragEnd(fling: speed.abs() > 600, speed: speed / way);
    }
    return false;
  }

  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height;
    final dpr = MediaQuery.devicePixelRatioOf(context);
    return GestureDetector(
      behavior: HitTestBehavior.translucent,
      onVerticalDragStart: (_) => slide.dragStart(rising: rising),
      onVerticalDragUpdate: (d) => slide.drag(d.delta.dy / (slide.travel ?? height)),
      onVerticalDragEnd: (d) {
        final speed = d.velocity.pixelsPerSecond.dy;
        slide.dragEnd(fling: speed.abs() * dpr > 1400, speed: speed / (slide.travel ?? height));
      },
      onVerticalDragCancel: slide.dragEnd,
      child: NotificationListener<ScrollNotification>(onNotification: _scrolled, child: child),
    );
  }
}
