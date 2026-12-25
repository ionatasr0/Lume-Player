import 'dart:math';

import 'package:flutter/material.dart';

/// O celular deitado. Tela dividida, mesmo mais larga que alta, continua no jeito em pé.
bool landscape(BuildContext context) {
  final size = MediaQuery.sizeOf(context);
  return size.width > size.height && size.width >= 480;
}

/// Quantas colunas uma grade de [chosen] ganha deitada: as capas ficam mais ou menos do tamanho que têm
/// em pé. A lista continua lista.
int columnsFor(BuildContext context, int chosen) {
  if (chosen == 1 || !landscape(context)) return chosen;
  return max(chosen + 1, (chosen * MediaQuery.sizeOf(context).width / 411).round());
}

/// Afasta [child] da câmera e dos botões do Android que, com o celular deitado, ficam dos lados. Dentro
/// daqui, a largura da tela já é a que sobra.
class Sides extends StatelessWidget {
  const Sides({super.key, this.left = true, required this.child});

  final bool left;
  final Widget child;

  /// O que foi tirado, para um fundo que queira chegar até a borda.
  static EdgeInsets of(BuildContext context) => context.dependOnInheritedWidgetOfExactType<_Taken>()?.sides ?? EdgeInsets.zero;

  @override
  Widget build(BuildContext context) {
    final data = MediaQuery.of(context);
    final sides = EdgeInsets.only(left: left ? data.viewPadding.left : 0, right: data.viewPadding.right);
    return Padding(
      padding: sides,
      child: MediaQuery(
        data: data.removePadding(removeLeft: true, removeRight: true).removeViewPadding(removeLeft: true, removeRight: true).copyWith(size: Size(data.size.width - sides.horizontal, data.size.height)),
        child: _Taken(sides: sides, child: child),
      ),
    );
  }
}

class _Taken extends InheritedWidget {
  const _Taken({required this.sides, required super.child});

  final EdgeInsets sides;

  @override
  bool updateShouldNotify(_Taken old) => old.sides != sides;
}
