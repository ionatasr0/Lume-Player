import 'dart:async';
import 'dart:math';
import 'dart:ui' as ui;

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import 'diary.dart';
import 'library.dart';
import 'lyrics.dart';
import 'player.dart';
import 'slide.dart';

/// O modo de descanso do player: sem toque por um tempo, ficam só a capa, o nome, a barra e o verso.
///
/// Aqui moram as regras de quando entra e sai. O desenho segue [progress], de 0 (normal) a 1.
class Rest extends ChangeNotifier {
  Rest(TickerProvider vsync, {required this.player, required this.slide, required this.queue})
      : _vsync = vsync,
        progress = AnimationController(vsync: vsync, duration: const Duration(milliseconds: 620), reverseDuration: const Duration(milliseconds: 420)) {
    _watched = Listenable.merge([player, slide, queue, auto])..addListener(_check);
    progress.addStatusListener((s) {
      if (s.isDismissed) _shade.value = 0;
      _settle();
    });
    GestureBinding.instance.pointerRouter.addGlobalRoute(_touched);
    _life = AppLifecycleListener(onHide: () => _set(() => _awake = false), onShow: () => _set(() => _awake = true));
  }

  static const wait = Duration(seconds: 8);

  /// Entra sozinho. Desligado nos Ajustes, só pela lua.
  static final auto = ValueNotifier(true);

  static void setAuto(bool on) {
    auto.value = on;
    Library.setAutoRest(on);
  }

  /// Tela AMOLED: fundo apagado, escurece depois de um tempo e nada para no mesmo lugar.
  static final amoled = ValueNotifier(false);

  static void setAmoled(bool on) {
    amoled.value = on;
    Library.setAmoledRest(on);
  }

  /// As barras do Android estão escondidas por aqui.
  static final barsHidden = ValueNotifier(false);

  final LumePlayer player;
  final Slide slide;
  final Slide queue;
  final AnimationController progress;
  final TickerProvider _vsync;

  /// Quanto já escureceu, de 0 a 1.
  late final _shade = AnimationController(vsync: _vsync, duration: const Duration(seconds: 12));
  late final _glide = AnimationController(vsync: _vsync, duration: const Duration(seconds: 5), value: 1);
  late final Listenable care = Listenable.merge([progress, _shade, _glide]);
  Timer? _step;

  /// Quanto tempo com tudo aceso, e de quanto em quanto tempo as coisas andam.
  static const bright = Duration(seconds: 60);
  static const stay = Duration(seconds: 50);

  /// Os lugares, espalhados: x e y da tela toda, e a altura da capa no espaço dela. De -1 a 1.
  static const _spots = [(0.0, 0.0, 0.0), (0.7, -0.5, 0.8), (-0.8, 0.6, -0.6), (0.3, 1.0, 0.3), (-0.4, -1.0, -1.0), (1.0, 0.3, 0.55), (-1.0, -0.2, -0.3), (0.5, 0.7, 1.0), (-0.2, -0.7, -0.8)];

  /// Segue de onde o último descanso parou: quem descansa sempre pouco também varia.
  static int _spot = 0;
  int _from = 0;

  /// A escuridão por cima de tudo.
  double get shade => 0.5 * Curves.easeInOut.transform(_shade.value) * progress.value;

  ({double x, double y, double cover}) get drift {
    if (!amoled.value) return (x: 0, y: 0, cover: 0);
    final t = Curves.easeInOut.transform(_glide.value);
    final a = _spots[_from], b = _spots[_spot];
    final on = Curves.easeInOutCubic.transform(progress.value);
    return (x: ui.lerpDouble(a.$1, b.$1, t)! * on, y: ui.lerpDouble(a.$2, b.$2, t)! * on, cover: ui.lerpDouble(a.$3, b.$3, t)! * on);
  }

  void _move() {
    _from = _spot;
    _spot = (_spot + 1) % _spots.length;
    _still ? _glide.value = 1 : _glide.forward(from: 0);
  }

  void _protect() {
    if (!amoled.value) return;
    // Já começa noutro lugar que o do último descanso.
    _from = _spot = (_spot + 1) % _spots.length;
    _glide.value = 1;
    _step = Timer.periodic(stay, (_) => _move());
    _dim = Timer(bright, _shade.forward);
  }

  Timer? _dim;

  void _unprotect() {
    _step?.cancel();
    _dim?.cancel();
    _shade.stop();
  }

  void _bars(bool hide) {
    barsHidden.value = hide;
    Library.hideBars(hide, buttons: amoled.value);
  }

  late final Listenable _watched;
  late final AppLifecycleListener _life;

  Timer? _timer;
  final _fingers = <int>{};

  bool on = false;

  /// Segura os toques: no descanso e até a tela voltar inteira, sem dedo nenhum nela. O toque que
  /// acorda, ou o segundo de um toque duplo, não aciona nada.
  bool blocking = false;

  bool _awake = true;
  bool _onCover = true;
  bool _inFront = true;
  bool _spoken = false;
  bool _still = false;

  /// Tocando, com o player parado cobrindo a tela no painel da capa, e nada aberto por cima dele.
  bool get ready => player.playing && player.current != null && slide.covering && !queue.shown && _onCover && _inFront && _awake;

  void _set(VoidCallback change) {
    change();
    _check();
  }

  set onCover(bool value) => _set(() => _onCover = value);

  /// [inFront]: nenhum menu, folha ou aviso aberto. [spoken]: leitor de tela ligado, que toca sem a tela
  /// saber; aí só a lua entra. [still]: a pessoa pediu ao Android para tirar as animações.
  void surroundings({required bool inFront, required bool spoken, required bool still}) => _set(() {
        _inFront = inFront;
        _spoken = spoken;
        _still = still;
      });

  void _touched(PointerEvent e) {
    if (e is PointerDownEvent) {
      _fingers.add(e.pointer);
      if (on) leave();
      _timer?.cancel();
      _timer = null;
    } else if (e is PointerUpEvent || e is PointerCancelEvent) {
      _fingers.remove(e.pointer);
      _settle();
      _check();
    }
  }

  void _check() {
    // O aviso pode vir no meio de uma montagem, quando ninguém pode ser refeito.
    if (SchedulerBinding.instance.schedulerPhase == SchedulerPhase.persistentCallbacks) {
      SchedulerBinding.instance.addPostFrameCallback((_) => _gone ? null : _check());
      return;
    }
    if (!ready) leave();
    if (ready && !on && auto.value && !_spoken && _fingers.isEmpty) {
      _timer ??= Timer(wait, enter);
    } else {
      _timer?.cancel();
      _timer = null;
    }
  }

  void enter() {
    _timer?.cancel();
    _timer = null;
    if (on || !ready) return;
    on = blocking = true;
    LyricsLink.keepScreenOn(this, true);
    _bars(true);
    _protect();
    notifyListeners();
    _run(1);
  }

  void leave() {
    if (!on) return;
    on = false;
    LyricsLink.keepScreenOn(this, false);
    _bars(false);
    _unprotect();
    notifyListeners();
    _run(0);
  }

  Future<void> _run(double to) async {
    if (_still || !_awake) {
      progress.value = to;
      return _settle();
    }
    final measure = Smooth.begin('Modo de descanso');
    await (to == 1 ? progress.forward() : progress.reverse()).orCancel.catchError((Object _) {});
    Smooth.end(measure);
  }

  void _settle() {
    if (!blocking || on || _fingers.isNotEmpty || !progress.isDismissed) return;
    blocking = false;
    notifyListeners();
  }

  bool _gone = false;

  @override
  void dispose() {
    _gone = true;
    _timer?.cancel();
    _watched.removeListener(_check);
    GestureBinding.instance.pointerRouter.removeGlobalRoute(_touched);
    _life.dispose();
    if (on) {
      LyricsLink.keepScreenOn(this, false);
      _bars(false);
    }
    _unprotect();
    _shade.dispose();
    _glide.dispose();
    progress.dispose();
    super.dispose();
  }
}

/// Por cima do player: conta ao [Rest] o que há em volta e segura os toques durante o descanso.
class RestGuard extends StatefulWidget {
  const RestGuard(this.rest, {super.key});

  final Rest rest;

  @override
  State<RestGuard> createState() => _RestGuardState();
}

class _RestGuardState extends State<RestGuard> {
  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    widget.rest.surroundings(
      inFront: ModalRoute.isCurrentOf(context) ?? true,
      spoken: MediaQuery.accessibleNavigationOf(context),
      still: MediaQuery.disableAnimationsOf(context),
    );
  }

  @override
  Widget build(BuildContext context) => ListenableBuilder(
        listenable: widget.rest,
        builder: (context, _) => widget.rest.blocking
            ? Semantics(
                button: true,
                label: 'Sair do descanso',
                onTap: widget.rest.leave,
                child: Listener(
                  behavior: HitTestBehavior.opaque,
                  child: AnimatedBuilder(
                    animation: widget.rest.care,
                    builder: (context, _) => SizedBox.expand(child: widget.rest.shade == 0 ? null : ColoredBox(color: Colors.black.withValues(alpha: widget.rest.shade))),
                  ),
                ),
              )
            : const SizedBox.shrink(),
      );
}

/// Some e devolve o lugar conforme [rest] anda. Parado em 0, é como se não existisse.
class Fold extends StatelessWidget {
  const Fold(this.rest, {super.key, this.sideways = false, required this.child});

  final Animation<double> rest;
  final bool sideways;
  final Widget child;

  @override
  Widget build(BuildContext context) => AnimatedBuilder(
        animation: rest,
        child: child,
        builder: (context, child) {
          final t = rest.value;
          final left = 1 - Curves.easeInOutCubic.transform(t);
          return ClipRect(
            clipBehavior: t == 0 ? Clip.none : Clip.hardEdge,
            child: Align(
              alignment: sideways ? Alignment.centerLeft : Alignment.topCenter,
              widthFactor: sideways ? left : null,
              heightFactor: sideways ? null : left,
              // Some antes de o espaço acabar: nada aparece espremido.
              child: Opacity(opacity: max(0, 1 - t * 1.8), child: child),
            ),
          );
        },
      );
}

/// As barras do Android somem no descanso, mas o conteúdo não pode ir para o lugar delas: enquanto
/// estão escondidas, e até voltarem, valem os recuos de antes.
class SteadyInsets extends StatefulWidget {
  const SteadyInsets({super.key, required this.child});

  final Widget child;

  @override
  State<SteadyInsets> createState() => _SteadyInsetsState();
}

class _SteadyInsetsState extends State<SteadyInsets> {
  Size? _size;
  EdgeInsets _known = EdgeInsets.zero;
  bool _hold = false;
  Timer? _back;

  @override
  void initState() {
    super.initState();
    Rest.barsHidden.addListener(_changed);
  }

  void _changed() {
    _back?.cancel();
    if (Rest.barsHidden.value) {
      _hold = true;
    } else {
      // Se a barra não voltar do mesmo tamanho (a navegação mudou, por exemplo), vale o que o Android diz.
      _back = Timer(const Duration(seconds: 1), () => setState(() => _hold = false));
    }
  }

  @override
  void dispose() {
    _back?.cancel();
    Rest.barsHidden.removeListener(_changed);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final data = MediaQuery.of(context);
    if (!_hold || data.size != _size) _known = data.viewPadding;
    _size = data.size;
    final now = data.viewPadding;
    final top = max(_known.top, now.top), bottom = max(_known.bottom, now.bottom);
    // Com o celular deitado, a câmera e os botões ficam dos lados.
    final left = max(_known.left, now.left), right = max(_known.right, now.right);
    return MediaQuery(
      data: data.copyWith(
        viewPadding: EdgeInsets.fromLTRB(left, top, right, bottom),
        // Com o teclado aberto o recuo de baixo é mesmo zero.
        padding: EdgeInsets.fromLTRB(left, top, right, data.viewInsets.bottom > 0 ? data.padding.bottom : bottom),
      ),
      child: widget.child,
    );
  }
}
