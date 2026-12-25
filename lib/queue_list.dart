import 'dart:math';

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';
import 'package:flutter/semantics.dart';
import 'package:flutter/services.dart';

import 'icons.dart';
import 'player.dart';
import 'theme.dart';
import 'widgets.dart';

/// Em que pé está o arrasto: o cartão "Tocando agora" fica em cima da lista e também recebe a música.
enum QueueDrag { none, dragging, hot }

/// Quanto a lista anda sozinha quando o dedo chega perto de uma borda, em pontos.
double edgeScroll({required double pointerY, required double viewport, required double row, required double seconds}) {
  if (viewport <= 0) return 0;
  final edge = min(row, viewport / 3);
  final top = (1 - pointerY / edge).clamp(0.0, 1.0);
  final bottom = (1 - (viewport - pointerY) / edge).clamp(0.0, 1.0);
  return (bottom * bottom - top * top) * row * 18 * seconds;
}

/// Quantas linhas (e para que lado) a posição [i] se afasta enquanto [from] passeia até [to].
int slotShift(int i, int from, int to) => from < to && i > from && i <= to
    ? -1
    : to < from && i >= to && i < from
        ? 1
        : 0;

/// "A seguir": tocar pula para a música; segurar traz para primeira; segurar no ⠿ arrasta. Solta em
/// cima de "Tocando agora", ela toca na hora.
class QueueList extends StatefulWidget {
  const QueueList({super.key, required this.player, required this.entries, required this.drag, required this.physics, required this.bottom, this.beside = false});

  final LumePlayer player;
  final List<QueueEntry> entries;
  final ValueNotifier<QueueDrag> drag;
  final ScrollPhysics? physics;
  final double bottom;

  /// "Tocando agora" está à esquerda da lista, e não em cima.
  final bool beside;

  static const row = 68.0;
  static const _grip = 44.0;

  @override
  State<QueueList> createState() => _QueueListState();
}

class _QueueListState extends State<QueueList> with TickerProviderStateMixin {
  static const _row = QueueList.row;

  final _scroll = ScrollController();
  late final Ticker _edges = createTicker(_tick);
  late final _landing = AnimationController(vsync: this, duration: const Duration(milliseconds: 180));

  /// Onde a linha no dedo está desenhada, a partir do alto da lista.
  final _top = ValueNotifier(0.0);

  QueueEntry? _held;
  int _from = 0;
  int _to = 0;
  double _finger = 0;
  double _grab = 0;

  /// O dedo está em cima de "Tocando agora".
  bool _out = false;
  Duration _last = Duration.zero;
  bool _dropped = false;

  double get _viewport => _scroll.position.viewportDimension;

  @override
  void didUpdateWidget(QueueList old) {
    super.didUpdateWidget(old);
    // A fila mudou por outro motivo (a música acabou, alguém mexeu): o arrasto não vale mais.
    final same = old.entries.length == widget.entries.length && Iterable<int>.generate(old.entries.length).every((i) => old.entries[i].key == widget.entries[i].key);
    if (_held != null && !same) {
      _edges.stop();
      _landing.stop();
      _held = null;
      _tell(QueueDrag.none);
    }
  }

  @override
  void dispose() {
    _edges.dispose();
    _landing.dispose();
    _top.dispose();
    _scroll.dispose();
    super.dispose();
  }

  /// O cartão ouve isto; durante uma montagem, o aviso espera o quadro acabar.
  void _tell(QueueDrag state) {
    if (SchedulerBinding.instance.schedulerPhase == SchedulerPhase.persistentCallbacks) {
      SchedulerBinding.instance.addPostFrameCallback((_) => mounted ? widget.drag.value = state : null);
    } else {
      widget.drag.value = state;
    }
  }

  void _press(LongPressStartDetails d) {
    if (_held != null) return;
    final i = (d.localPosition.dy + _scroll.offset) ~/ _row;
    if (i < 0 || i >= widget.entries.length) return;
    if (d.localPosition.dx < context.size!.width - QueueList._grip) {
      if (i == 0) return;
      HapticFeedback.mediumImpact();
      widget.player.move(i, 0);
      return;
    }
    HapticFeedback.mediumImpact();
    _from = _to = i;
    _finger = d.localPosition.dy;
    _out = false;
    _grab = _finger + _scroll.offset - i * _row;
    _dropped = false;
    _last = Duration.zero;
    setState(() => _held = widget.entries[i]);
    _tell(QueueDrag.dragging);
    _follow();
    _edges.start();
  }

  void _moved(LongPressMoveUpdateDetails d) {
    if (_held == null || _dropped) return;
    _finger = d.localPosition.dy;
    _out = widget.beside ? d.localPosition.dx < 0 : _finger < 0;
    _follow();
  }

  void _follow() {
    final hot = _out;
    _top.value = (_finger - _grab).clamp(0.0, max(0.0, _viewport - _row));
    final to = hot ? _from : ((_top.value + _scroll.offset) / _row).round().clamp(0, widget.entries.length - 1);
    final state = hot ? QueueDrag.hot : QueueDrag.dragging;
    if (to != _to || state != widget.drag.value) HapticFeedback.selectionClick();
    if (to != _to) setState(() => _to = to);
    _tell(state);
  }

  void _tick(Duration now) {
    final seconds = (now - _last).inMicroseconds / 1e6;
    _last = now;
    // Em cima do cartão, a lista espera parada.
    if (_out) return;
    final by = edgeScroll(pointerY: _finger, viewport: _viewport, row: _row, seconds: min(seconds, 0.05));
    final next = (_scroll.offset + by).clamp(0.0, _scroll.position.maxScrollExtent);
    if (next == _scroll.offset) return;
    _scroll.jumpTo(next);
    _follow();
  }

  Future<void> _drop({bool cancel = false}) async {
    final held = _held;
    if (held == null || _dropped) return;
    _dropped = true;
    _edges.stop();
    final hot = !cancel && widget.drag.value == QueueDrag.hot;
    _tell(QueueDrag.none);
    if (hot) {
      setState(() => _held = null);
      widget.player.playNow(held);
      return;
    }
    if (cancel && _to != _from) setState(() => _to = _from);
    // A linha desliza até o lugar dela antes de a lista mudar.
    final start = _top.value;
    final end = _to * _row - _scroll.offset;
    void glide() => _top.value = start + (end - start) * Curves.fastOutSlowIn.transform(_landing.value);
    _landing.addListener(glide);
    try {
      await _landing.forward(from: 0).orCancel;
    } on TickerCanceled {
      return;
    } finally {
      _landing.removeListener(glide);
    }
    if (!mounted || _held != held) return;
    final (from, to) = (_from, _to);
    setState(() => _held = null);
    if (from != to) widget.player.move(from, to);
  }

  @override
  Widget build(BuildContext context) {
    final entries = widget.entries;
    final held = _held;
    return RawGestureDetector(
      // Um só reconhecedor para a lista toda: a linha de onde o arrasto saiu pode rolar para fora.
      gestures: {
        LongPressGestureRecognizer: GestureRecognizerFactoryWithHandlers<LongPressGestureRecognizer>(
          LongPressGestureRecognizer.new,
          (it) => it
            ..onLongPressStart = _press
            ..onLongPressMoveUpdate = _moved
            ..onLongPressEnd = ((_) => _drop())
            ..onLongPressCancel = () => _drop(cancel: true),
        ),
      },
      excludeFromSemantics: true,
      child: Stack(
        clipBehavior: Clip.none,
        children: [
          ListView.builder(
            controller: _scroll,
            physics: widget.physics,
            itemExtent: _row,
            padding: EdgeInsets.only(bottom: widget.bottom),
            itemCount: entries.length,
            itemBuilder: (context, i) {
              final e = entries[i];
              return AnimatedSlide(
                key: ValueKey(e.key),
                // Solta, a ordem nova já vem no lugar: aí o desvio some sem animar.
                duration: Duration(milliseconds: held == null ? 0 : 160),
                curve: Curves.fastOutSlowIn,
                offset: Offset(0, held == null ? 0 : slotShift(i, _from, _to).toDouble()),
                child: Opacity(opacity: held?.key == e.key ? 0 : 1, child: _line(e, i)),
              );
            },
          ),
          if (held != null)
            ValueListenableBuilder(
              valueListenable: _top,
              builder: (context, top, child) => Transform.translate(offset: Offset(0, top), child: child),
              child: IgnorePointer(
                child: ExcludeSemantics(
                  child: RepaintBoundary(
                    child: SizedBox(
                      height: _row,
                      child: DecoratedBox(
                        decoration: BoxDecoration(
                          color: context.c.surface2,
                          borderRadius: Corner.control,
                          boxShadow: const [BoxShadow(color: Color(0x73000000), blurRadius: 18, offset: Offset(0, 6))],
                        ),
                        child: _line(held, _from),
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }

  Widget _line(QueueEntry e, int i) {
    final c = context.c;
    return Tap(
      onTap: () => widget.player.jumpTo(e),
      child: Padding(
        padding: const EdgeInsets.only(left: 4),
        child: Row(
          children: [
            SizedBox.square(dimension: 48, child: Cover(e.song)),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(e.song.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                  Text(e.song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
                ],
              ),
            ),
            Btn(Glyphs.close, 'Tirar da fila', () => widget.player.remove(e), color: c.muted, iconSize: 16),
            // Quem usa leitor de tela muda a ordem pelas ações, sem arrastar.
            Semantics(
              container: true,
              label: 'Mudar a ordem',
              customSemanticsActions: {
                const CustomSemanticsAction(label: 'Tocar agora'): () => widget.player.playNow(e),
                if (i > 0) const CustomSemanticsAction(label: 'Subir'): () => widget.player.move(i, i - 1),
                if (i < widget.entries.length - 1) const CustomSemanticsAction(label: 'Descer'): () => widget.player.move(i, i + 1),
              },
              child: SizedBox.square(dimension: QueueList._grip, child: Center(child: Drawn(Glyphs.grip, size: 18, color: c.soft))),
            ),
          ],
        ),
      ),
    );
  }
}
