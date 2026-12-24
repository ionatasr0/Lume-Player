import 'package:flutter/physics.dart';
import 'package:flutter/widgets.dart';

/// As molas do Lume (Motion.kt): amortecimento e rigidez iguais aos do Compose.
abstract final class Motion {
  static final soft = spring(0.92, 230);
  static final snappy = spring(0.92, 520);

  static SpringDescription spring(double damping, double stiffness) =>
      SpringDescription.withDampingRatio(mass: 1, stiffness: stiffness, ratio: damping);

  static const _tolerance = Tolerance(distance: 0.0005, velocity: 0.01);

  static SpringSimulation run(SpringDescription spring, double from, double to, [double velocity = 0]) =>
      SpringSimulation(spring, from, to, velocity, tolerance: _tolerance);
}

/// Uma mola como curva: vale para animações de tempo fixo, com [seconds] de duração.
class SpringCurve extends Curve {
  SpringCurve(SpringDescription spring, this.seconds) : _simulation = Motion.run(spring, 0, 1);

  final double seconds;
  final SpringSimulation _simulation;

  @override
  double transformInternal(double t) => _simulation.x(t * seconds);
}

/// Afunda um pouco ao tocar.
class PressScale extends StatefulWidget {
  const PressScale({super.key, required this.pressed, this.to = 0.94, required this.child});

  final ValueNotifier<bool> pressed;
  final double to;
  final Widget child;

  @override
  State<PressScale> createState() => _PressScaleState();
}

class _PressScaleState extends State<PressScale> with SingleTickerProviderStateMixin {
  static final _spring = Motion.spring(0.72, 650);
  late final _press = AnimationController.unbounded(vsync: this);

  @override
  void initState() {
    super.initState();
    widget.pressed.addListener(_changed);
  }

  void _changed() => _press.animateWith(Motion.run(_spring, _press.value, widget.pressed.value ? 1 : 0, _press.velocity));

  @override
  void dispose() {
    widget.pressed.removeListener(_changed);
    _press.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => ScaleTransition(
        scale: _press.drive(Tween(begin: 1, end: widget.to)),
        child: widget.child,
      );
}

/// Entrada em cascata: sobe um pouco e aparece. [clock] conta os segundos desde a abertura.
class Enter extends StatelessWidget {
  const Enter({super.key, required this.clock, this.index = 0, this.distance = 28, required this.child});

  final Animation<double> clock;
  final int index;
  final double distance;
  final Widget child;

  static final _spring = Motion.run(Motion.soft, 0, 1);

  /// Tempo até o último item assentar.
  static const seconds = 1.3;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: clock,
        child: child,
        builder: (context, child) {
          final t = clock.value * seconds - index.clamp(0, 10) * 0.046;
          final p = clock.isCompleted ? 1.0 : t <= 0 ? 0.0 : _spring.x(t);
          return Transform.translate(
            offset: Offset(0, (1 - p) * distance),
            // O fade termina antes do deslize: o item aparece primeiro e só então assenta.
            child: Opacity(opacity: (p * 1.35).clamp(0.0, 1.0), child: child),
          );
        },
      );
}
