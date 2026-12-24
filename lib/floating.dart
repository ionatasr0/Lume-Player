import 'dart:async';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'art.dart';
import 'icons.dart';
import 'look.dart';
import 'motion.dart';
import 'player.dart';
import 'player_screen.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// A janelinha que toca um áudio aberto em outro app, sem sair dele.
class FloatingApp extends StatelessWidget {
  const FloatingApp({super.key, required this.player});

  final LumePlayer player;

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Lume Player',
        debugShowCheckedModeBanner: false,
        color: Colors.transparent,
        theme: ThemeData(brightness: Brightness.dark, fontFamily: 'Inter', splashFactory: InkRipple.splashFactory),
        builder: (context, child) => Tinted(palette: Look.now.palette, child: child!),
        home: FloatingWindow(player: player),
      );
}

/// O que o lado Android contou do arquivo. [waiting] é a música que estava tocando e volta depois.
typedef _File = ({String name, String? folder, int bytes, bool known, String? waiting});

enum _Queue { no, adding, done }

class FloatingWindow extends StatefulWidget {
  const FloatingWindow({super.key, required this.player});

  final LumePlayer player;

  @override
  State<FloatingWindow> createState() => _FloatingWindowState();
}

class _FloatingWindowState extends State<FloatingWindow> with SingleTickerProviderStateMixin {
  static const _android = MethodChannel('lume/flutuante');
  static final _enter = Motion.spring(0.86, 300);

  /// 0 = embaixo da tela, 1 = no lugar.
  late final _rise = AnimationController.unbounded(vsync: this);
  final _card = GlobalKey();

  _File? _file;
  Uint8List? _cover;
  String? _problem;
  String? _trouble;
  _Queue _queue = _Queue.no;
  bool _opening = false;
  bool _details = false;
  bool _leaving = false;

  @override
  void initState() {
    super.initState();
    _android.setMethodCallHandler((call) async {
      if (call.method == 'again') _load();
    });
    _load();
    _rise.animateWith(Motion.run(_enter, 0, 1));
  }

  @override
  void dispose() {
    _android.setMethodCallHandler(null);
    _rise.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    setState(() {
      _problem = _trouble = null;
      _queue = _Queue.no;
      _opening = false;
    });
    try {
      final raw = await _android.invokeMapMethod<String, Object?>('open');
      if (raw == null || !mounted) return;
      setState(() {
        _file = (name: raw['file']! as String, folder: raw['folder'] as String?, bytes: raw['bytes']! as int, known: raw['known'] == true, waiting: raw['waiting'] as String?);
        _cover = null;
      });
      final cover = await _android.invokeMethod<Uint8List>('cover').catchError((Object _) => null);
      if (mounted) setState(() => _cover = cover);
    } on PlatformException catch (e) {
      if (mounted) {
        setState(() {
          _file = null;
          _problem = e.message ?? 'Não consegui abrir este arquivo.';
        });
      }
    }
  }

  Future<void> _close() async {
    if (_leaving) return;
    _leaving = true;
    await _rise.animateTo(0, duration: const Duration(milliseconds: 200), curve: Curves.fastOutSlowIn);
    await _android.invokeMethod<void>('close');
  }

  Future<void> _addToQueue() async {
    setState(() {
      _queue = _Queue.adding;
      _trouble = null;
    });
    try {
      await _android.invokeMethod<void>('queue');
      if (mounted) setState(() => _queue = _Queue.done);
    } on PlatformException catch (e) {
      if (mounted) {
        setState(() {
          _queue = _Queue.no;
          _trouble = e.message;
        });
      }
    }
  }

  Future<void> _openInLume() async {
    setState(() {
      _opening = true;
      _trouble = null;
    });
    try {
      await _android.invokeMethod<void>('openInLume');
    } on PlatformException catch (e) {
      if (mounted) {
        setState(() {
          _opening = false;
          _trouble = e.message;
        });
      }
    }
  }

  void _drag(DragUpdateDetails d) => _rise.value = (_rise.value - d.delta.dy / (_card.currentContext!.size!.height + 60)).clamp(0.0, 1.0);

  void _release(DragEndDetails d) {
    if (_leaving) return;
    if (_rise.value < 0.75 || d.velocity.pixelsPerSecond.dy > 600) {
      _close();
    } else {
      _rise.animateWith(Motion.run(_enter, _rise.value, 1));
    }
  }

  void _skip(int seconds) {
    final player = widget.player;
    final to = player.position + Duration(seconds: seconds);
    player.seek(to < Duration.zero ? Duration.zero : to > player.duration ? player.duration : to);
  }

  @override
  Widget build(BuildContext context) {
    final padding = MediaQuery.viewPaddingOf(context);
    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.light.copyWith(statusBarColor: Colors.transparent, systemNavigationBarColor: Colors.transparent, systemNavigationBarContrastEnforced: false),
      child: PopScope(
        canPop: false,
        onPopInvokedWithResult: (_, _) => _close(),
        child: Stack(
          fit: StackFit.expand,
          children: [
            Semantics(
              label: 'Fechar',
              button: true,
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: _close,
                child: AnimatedBuilder(animation: _rise, builder: (context, _) => ColoredBox(color: Colors.black.withValues(alpha: 0.45 * _rise.value.clamp(0.0, 1.0)))),
              ),
            ),
            Align(
              alignment: Alignment.bottomCenter,
              child: Padding(
                padding: EdgeInsets.fromLTRB(10, padding.top + 12, 10, 12 + padding.bottom),
                child: AnimatedBuilder(
                  animation: _rise,
                  // Com a mola passando um fiapo do ponto, a janelinha sobe um tantinho e assenta.
                  builder: (context, child) => FractionalTranslation(translation: Offset(0, (1 - _rise.value) * 1.2), child: child),
                  child: ConstrainedBox(
                    key: _card,
                    constraints: const BoxConstraints(maxWidth: 480),
                    child: RepaintBoundary(
                      child: GestureDetector(onVerticalDragUpdate: _drag, onVerticalDragEnd: _release, child: _window(context)),
                    ),
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _window(BuildContext context) {
    final c = context.c;
    return Material(
      color: c.light ? c.surface : const Color(0xFF141413),
      shape: RoundedRectangleBorder(borderRadius: const BorderRadius.all(Radius.circular(24)), side: BorderSide(color: c.light ? c.line : const Color(0xFF2A2A28))),
      clipBehavior: Clip.antiAlias,
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(18, 8, 18, 14),
        child: AnimatedSize(
          duration: const Duration(milliseconds: 220),
          curve: Curves.fastOutSlowIn,
          alignment: Alignment.topCenter,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              SizedBox(
                height: 48,
                child: Row(
                  children: [
                    Container(width: 24, height: 24, decoration: BoxDecoration(color: c.accent, shape: BoxShape.circle), child: Center(child: Drawn(Glyphs.note, size: 14, color: c.accentInk))),
                    const SizedBox(width: 10),
                    Expanded(child: Text('Lume', style: c.button.copyWith(fontSize: 15))),
                    Transform.translate(offset: const Offset(12, 0), child: Btn(Glyphs.close, 'Fechar', _close, color: c.muted)),
                  ],
                ),
              ),
              if (_problem != null)
                Padding(
                  padding: const EdgeInsets.fromLTRB(0, 8, 0, 14),
                  child: Text(_problem!, style: c.body.weight(400)),
                )
              else
                ListenableBuilder(listenable: widget.player, builder: (context, _) => _playing(context, widget.player.current?.song)),
            ],
          ),
        ),
      ),
    );
  }

  Widget _playing(BuildContext context, Song? song) {
    final c = context.c;
    final player = widget.player;
    final file = _file;
    // Lendo o arquivo: a janelinha já sobe do tamanho certo.
    if (song == null || file == null) return const SizedBox(height: 300);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (file.waiting case final waiting?)
          Container(
            margin: const EdgeInsets.only(top: 4, bottom: 4),
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
            decoration: BoxDecoration(color: _box(c), borderRadius: Corner.control),
            child: Row(
              children: [
                Drawn(Glyphs.pause, size: 16, color: c.accentOnBg),
                const SizedBox(width: 10),
                Expanded(
                  child: Text.rich(
                    TextSpan(children: [TextSpan(text: waiting, style: TextStyle(color: c.text).weight(600)), const TextSpan(text: ' está pausada. Ela volta quando você fechar.')]),
                    maxLines: 3,
                    overflow: TextOverflow.ellipsis,
                    style: c.small,
                  ),
                ),
              ],
            ),
          ),
        const SizedBox(height: 10),
        Row(
          children: [
            SizedBox.square(
              dimension: 88,
              child: ClipRRect(
                borderRadius: Corner.control,
                child: AnimatedSwitcher(
                  duration: const Duration(milliseconds: 220),
                  layoutBuilder: (now, before) => Stack(fit: StackFit.expand, children: [...before, ?now]),
                  child: _cover == null
                      ? DecoratedBox(key: const ValueKey(false), decoration: BoxDecoration(gradient: spareGradient(song)), child: Center(child: Drawn(Glyphs.note, size: 28, color: Colors.white.withValues(alpha: 0.55))))
                      : Image.memory(_cover!, key: ValueKey(song.id), fit: BoxFit.cover, cacheWidth: 320, excludeFromSemantics: true),
                ),
              ),
            ),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(song.title, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.cardTitle.copyWith(fontSize: 19)),
                  const SizedBox(height: 2),
                  Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small.copyWith(fontSize: 14, color: c.soft)),
                  if (song.album.isNotEmpty) Text(song.album, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: 10),
        SeekBar(player: player, song: song, small: true),
        if (player.error case final error?) Padding(padding: const EdgeInsets.only(top: 8), child: Text(error, style: c.small.copyWith(color: dangerRed))),
        const SizedBox(height: 8),
        Row(
          mainAxisAlignment: MainAxisAlignment.center,
          spacing: 36,
          children: [
            _jump(c, Glyphs.back10, 'Voltar 10 segundos', -10),
            Btn(player.playing ? Glyphs.pause : Glyphs.play, player.playing ? 'Pausar' : 'Tocar', player.toggle, size: 68, iconSize: 28, bg: c.text, color: c.light ? c.surface : const Color(0xFF141413), round: true),
            _jump(c, Glyphs.forward10, 'Avançar 10 segundos', 10),
          ],
        ),
        const SizedBox(height: 14),
        _sound(c, song),
        if (_details) _facts(c, file),
        const SizedBox(height: 12),
        Row(
          spacing: 10,
          children: [
            Expanded(
              child: IgnorePointer(
                ignoring: _queue != _Queue.no,
                child: _action(c, switch (_queue) { _Queue.no => 'Adicionar à fila', _Queue.adding => 'Guardando…', _Queue.done => 'Na fila' }, _addToQueue, _box(c), c.text, done: _queue == _Queue.done),
              ),
            ),
            Expanded(child: IgnorePointer(ignoring: _opening, child: _action(c, _opening ? 'Abrindo…' : 'Abrir no Lume', _openInLume, c.accent, c.accentInk))),
          ],
        ),
        if (_trouble != null || !file.known)
          Padding(
            padding: const EdgeInsets.only(top: 10),
            child: Text(_trouble ?? 'Os dois guardam uma cópia em Music › Lume Recebidas.', textAlign: TextAlign.center, style: c.tiny.copyWith(color: _trouble == null ? null : dangerRed)),
          ),
      ],
    );
  }

  static Color _box(Palette c) => c.light ? c.surface2 : const Color(0xFF20201E);

  Widget _jump(Palette c, Glyph glyph, String label, int seconds) => Tap(
        onTap: () => _skip(seconds),
        label: label,
        press: 0.9,
        radius: const BorderRadius.all(Radius.circular(28)),
        child: SizedBox.square(
          dimension: 56,
          child: MediaQuery.withNoTextScaling(
            child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [Drawn(glyph, size: 24, color: c.text), Text('10 s', style: c.tiny.weight(500))]),
          ),
        ),
      );

  Widget _action(Palette c, String text, VoidCallback onTap, Color bg, Color ink, {bool done = false}) => Tap(
        onTap: onTap,
        label: text,
        color: bg,
        press: 0.97,
        child: SizedBox(
          height: 48,
          child: Padding(padding: const EdgeInsets.symmetric(horizontal: 10), child: Center(child: FittedBox(fit: BoxFit.scaleDown, child: Row(spacing: 6, children: [Text(text, maxLines: 1, style: c.button.copyWith(color: ink)), if (done) Drawn(Glyphs.check, size: 18, color: c.accentOnBg)])))),
        ),
      );

  /// Por onde sai e o que o motor abriu. Tocar mostra o arquivo.
  Widget _sound(Palette c, Song song) => ListenableBuilder(
        listenable: Listenable.merge([widget.player.output, widget.player.heard]),
        builder: (context, _) {
          final (:kind, :name, :bitPerfect) = widget.player.output.value;
          final heard = widget.player.heard.value;
          final line = fileLine(song, heard?.id == song.id ? heard!.file : null);
          return Tap(
            onTap: () => setState(() => _details = !_details),
            label: 'Detalhes do arquivo: $name, $line',
            color: _box(c),
            child: ConstrainedBox(
              constraints: const BoxConstraints(minHeight: 44),
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                child: Row(
                  children: [
                    Drawn(kind == 'speaker' ? Glyphs.speaker : Glyphs.headphones, size: 18, color: c.accentOnBg),
                    const SizedBox(width: 10),
                    // O nome do fone sai inteiro; se faltar espaço, o arquivo desce para a linha de baixo.
                    Expanded(
                      child: Wrap(
                        alignment: WrapAlignment.spaceBetween,
                        spacing: 10,
                        children: [Text(name, style: c.small.weight(500).copyWith(color: c.text)), Text(bitPerfect ? 'Bit perfect · $line' : line, style: c.small)],
                      ),
                    ),
                    const SizedBox(width: 8),
                    Transform.rotate(angle: _details ? pi : 0, child: Drawn(Glyphs.chevronDown, size: 16, color: c.muted)),
                  ],
                ),
              ),
            ),
          );
        },
      );

  Widget _facts(Palette c, _File file) => Container(
        margin: const EdgeInsets.only(top: 8),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        decoration: BoxDecoration(borderRadius: Corner.control, border: Border.all(color: c.light ? c.line : const Color(0xFF2A2A28))),
        child: Column(
          children: [
            for (final (label, value) in [('Arquivo', file.name), if (file.folder != null) ('Pasta', file.folder!), if (file.bytes > 0) ('Tamanho', fileSize(file.bytes))])
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 4),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [ConstrainedBox(constraints: const BoxConstraints(minWidth: 64), child: Text(label, style: c.small)), const SizedBox(width: 8), Expanded(child: Text(value, style: c.small.copyWith(color: c.text)))],
                ),
              ),
          ],
        ),
      );
}
