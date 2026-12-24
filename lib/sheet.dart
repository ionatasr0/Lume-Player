import 'package:flutter/material.dart';

import 'shell.dart';
import 'theme.dart';

/// Uma folha que sobe de baixo, com as cores do tema mesmo quando aberta do player.
Future<void> showSheet(ShellState shell, Widget child) => openSheet(shell.context, child);

Future<void> openSheet(BuildContext context, Widget child) => showModalBottomSheet<void>(
      context: context,
      useRootNavigator: true,
      isScrollControlled: true,
      useSafeArea: true,
      // Quem pinta a folha é a [_Pull], para o fundo descer junto com o dedo.
      enableDrag: false,
      backgroundColor: Colors.transparent,
      elevation: 0,
      builder: (_) => _Pull(child: child),
    );

/// Deslizar para baixo fecha de qualquer ponto da folha, também por cima do texto que rola: já no
/// começo dele, o que sobra do gesto puxa a folha.
class _Pull extends StatefulWidget {
  const _Pull({required this.child});

  final Widget child;

  @override
  State<_Pull> createState() => _PullState();
}

class _PullState extends State<_Pull> with SingleTickerProviderStateMixin {
  /// O gesto começou com o texto no topo.
  bool _fromTop = false;
  late final _down = AnimationController.unbounded(vsync: this);

  @override
  void dispose() {
    _down.dispose();
    super.dispose();
  }

  bool _scrolled(ScrollNotification n) {
    if (n.metrics.axis != Axis.vertical) return false;
    switch (n) {
      case ScrollStartNotification(:final metrics):
        _fromTop = metrics.extentBefore <= 0;
      case OverscrollNotification(:final overscroll, dragDetails: _?) when overscroll < 0 && _fromTop:
        _drag(-overscroll);
      // Mudou de ideia no mesmo gesto: a folha volta antes de o texto andar muito.
      case ScrollUpdateNotification(:final scrollDelta?, dragDetails: _?) when _down.value > 0:
        _drag(-scrollDelta);
      case ScrollEndNotification(:final dragDetails) when _down.value > 0:
        _release(dragDetails?.primaryVelocity ?? 0);
    }
    return false;
  }

  void _drag(double by) => _down.value = (_down.value + by).clamp(0, double.infinity);

  void _release(double speed) {
    if (_down.value > 90 || (_down.value > 0 && speed > 700)) {
      Navigator.pop(context);
    } else {
      _down.animateTo(0, duration: const Duration(milliseconds: 180), curve: Curves.fastOutSlowIn);
    }
  }

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: _down,
        builder: (context, child) => Transform.translate(offset: Offset(0, _down.value), child: child),
        child: GestureDetector(
          excludeFromSemantics: true,
          onVerticalDragUpdate: (d) => _drag(d.delta.dy),
          onVerticalDragEnd: (d) => _release(d.velocity.pixelsPerSecond.dy),
          onVerticalDragCancel: () => _release(0),
          child: Material(
          color: context.c.bg,
          clipBehavior: Clip.antiAlias,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(18)),
          child: NotificationListener<OverscrollIndicatorNotification>(
            onNotification: (n) {
              // Em cima quem responde é a folha, sem o esticar do Android.
              if (n.leading) n.disallowIndicator();
              return false;
            },
            child: NotificationListener<ScrollNotification>(onNotification: _scrolled, child: widget.child),
          ),
        ),
        ),
      );
}
