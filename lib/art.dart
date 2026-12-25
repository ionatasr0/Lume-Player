import 'dart:collection';
import 'dart:io';
import 'dart:math';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';

import 'icons.dart';
import 'library.dart';
import 'song.dart';

/// Cores de reserva de quem não tem capa, sempre as mesmas para o mesmo álbum.
const _spare = [
  (Color(0xFF5A2A1C), Color(0xFFF4B36A)),
  (Color(0xFF13262A), Color(0xFF6FB3A8)),
  (Color(0xFF1B1435), Color(0xFFE25C8B)),
  (Color(0xFF241A4A), Color(0xFFB79CF0)),
  (Color(0xFF0F1630), Color(0xFF4A7BD8)),
  (Color(0xFF2B0B10), Color(0xFFF06B5B)),
  (Color(0xFF2A2420), Color(0xFFE8D9BC)),
];

RadialGradient spareGradient(Song song) {
  final (dark, light) = _spare[song.albumId.abs() % _spare.length];
  return RadialGradient(colors: [light.withValues(alpha: 0.9), dark], radius: 0.9);
}

/// O que o player desenha, já pronto. Fica guardada uma cópia; quem usa pede a sua com [ui.Image.clone].
typedef Baked = ({int songId, ui.Image image, Color? tone});

/// As imagens grandes do player, montadas uma vez por música.
///
/// A capa já sai com as bordas dissolvidas e o fundo já sai desfocado: durante as animações a GPU só
/// estica imagens prontas, sem máscara nem desfoque refeitos a cada quadro.
class Artwork {
  static final _covers = _Shelf(3);
  static final _heroes = _Shelf(2);
  static final _wholes = _Shelf(2);
  static final _moods = _Shelf(4);
  static final _backdrops = _Shelf(6);

  /// Tamanho da capa do player em pixels de verdade; a tela informa antes de pedir.
  static Size coverSize = const Size(1080, 1080);

  /// Com o celular deitado, são os lados da capa que se dissolvem.
  static bool sideways = false;

  /// Muda quando o celular gira: a capa precisa ser montada de novo.
  static Object get shape => (coverSize, sideways);

  /// A capa inteira, nítida até a borda e na proporção dela, para o modo de descanso.
  static Future<Baked> whole(Song song) => _wholes.get(_key(song), () => _bakeCover(song, Library.art(song, 1024), null, const [0, 1], const [_full, _full]));

  /// O fundo do player: o de sempre, bem mais desfocado. "tone" é um cinza com o brilho do ponto mais claro.
  static Future<Baked> mood(Song song) => _moods.get(_key(song), () => _bakeMood(song));

  static Future<Baked> _bakeMood(Song song) async {
    // Uma cópia: a original pode sair da prateleira no meio da conta.
    final art = await backdrop(song).then((b) => b.image.clone());
    final size = Size(art.width.toDouble(), art.height.toDouble());
    final sigma = size.longestSide * 0.145;
    final soft = await _record(size, (canvas) => canvas.drawImage(art, Offset.zero, Paint()..imageFilter = ui.ImageFilter.blur(sigmaX: sigma, sigmaY: sigma, tileMode: TileMode.clamp)));
    art.dispose();
    final px = (await soft.toByteData())!.buffer.asUint8List();
    // Tira uma parte do cinza de cada cor: o preto fica mais preto e o azul mais azul, sem mudar o tom.
    var light = 0;
    for (var i = 0; i < px.length; i += 4) {
      final grey = min(px[i], min(px[i + 1], px[i + 2])) * 0.45;
      for (var c = i; c < i + 3; c++) {
        px[c] = (px[c] - grey).round();
        light = max(light, px[c]);
      }
    }
    final buffer = await ui.ImmutableBuffer.fromUint8List(px);
    final raw = ui.ImageDescriptor.raw(buffer, width: soft.width, height: soft.height, pixelFormat: ui.PixelFormat.rgba8888);
    final codec = await raw.instantiateCodec();
    final image = (await codec.getNextFrame()).image;
    codec.dispose();
    raw.dispose();
    buffer.dispose();
    soft.dispose();
    return (songId: song.id, image: image, tone: Color.fromARGB(255, light, light, light));
  }

  static Future<Baked> cover(Song song) =>
      _covers.get((_key(song), shape), () => _bakeCover(song, Library.art(song, 1024), coverSize, const [0, 0.07, 0.7, 1], const [_clear, _full, _full, _clear], sideways: sideways));

  /// Com [file], a foto escolhida no lugar da capa da música.
  static Future<Baked> backdrop(Song song, {String? file}) => _backdrops.get(file ?? _key(song), () => _bakeBackdrop(song, file));

  /// A mesma música com outra capa é outra imagem.
  static Object _key(Song song) => (song.id, song.modified);

  /// A capa do alto de um álbum, artista ou pasta: só a borda de baixo se dissolve. Com [mix], um
  /// quadrado de quatro capas dessas músicas. Com [file], a foto escolhida para a playlist. Sem [soft], a
  /// borda fica inteira.
  static Future<Baked> hero(Song song, {List<Song>? mix, String? file, bool soft = true}) {
    final side = min(coverSize.width, 800.0);
    Future<Baked> make(Future<Uint8List?> art) => _bakeCover(song, art, Size.square(side), const [0, 0.8, 1], [_full, _full, soft ? _clear : _full]);
    if (file != null) return _heroes.get((file, soft), () => make(File(file).readAsBytes().then<Uint8List?>((b) => b).catchError((Object _) => null)));
    if (mix == null) return _heroes.get((_key(song), soft), () => make(Library.art(song, 1024)));
    return _heroes.get((Library.mosaicKey(mix), soft), () => make(Library.mosaic(mix)));
  }

  static const _clear = Color(0x00000000);
  static const _full = Color(0xFF000000);

  /// Capa e fundo de quem vai aparecer, para o player abrir com tudo no lugar.
  static void prepare(Song song) {
    cover(song);
    mood(song);
  }

  /// O Android avisou que falta memória. O que está na tela tem cópia própria e continua lá.
  static void forget() {
    Library.forgetMosaics();
    _covers.clear();
    _heroes.clear();
    _wholes.clear();
    _moods.clear();
    _backdrops.clear();
  }

  static Future<Baked> _bakeCover(Song song, Future<Uint8List?> loading, Size? wanted, List<double> stops, List<Color> fade, {bool sideways = false}) async {
    final bytes = await loading;
    final art = bytes == null ? null : await _open(bytes);
    // Sem tamanho pedido, o da própria capa, até a largura da tela.
    final own = art == null ? const Size.square(1024) : Size(art.width.toDouble(), art.height.toDouble());
    final size = wanted ?? own * min(1, coverSize.width / own.longestSide);
    final image = await _record(size, (canvas) {
      final area = Offset.zero & size;
      canvas.saveLayer(area, Paint());
      if (art != null) {
        final from = applyBoxFit(BoxFit.cover, Size(art.width.toDouble(), art.height.toDouble()), size).source;
        final source = Alignment.center.inscribe(from, Offset.zero & Size(art.width.toDouble(), art.height.toDouble()));
        canvas.drawImageRect(art, source, area, Paint()..filterQuality = FilterQuality.medium);
      } else {
        canvas.drawRect(area, Paint()..shader = spareGradient(song).createShader(area));
        final side = size.shortestSide * 0.17;
        canvas.translate((size.width - side) / 2, (size.height - side) / 2);
        Glyphs.note.paint(canvas, side, Colors.white.withValues(alpha: 0.45));
        canvas.translate(-(size.width - side) / 2, -(size.height - side) / 2);
      }
      // As bordas se dissolvem no fundo.
      canvas.drawRect(
        area,
        Paint()
          ..blendMode = BlendMode.dstIn
          ..shader = LinearGradient(begin: sideways ? Alignment.centerLeft : Alignment.topCenter, end: sideways ? Alignment.centerRight : Alignment.bottomCenter, stops: stops, colors: fade).createShader(area),
      );
      canvas.restore();
    });
    art?.dispose();
    return (songId: song.id, image: image, tone: null);
  }

  static Future<Baked> _bakeBackdrop(Song song, String? file) async {
    final ready = await Library.backdrop(song, file: file);
    if (ready != null) {
      final image = await _open(ready);
      if (image != null) return (songId: song.id, image: image, tone: null);
    }
    const size = Size(96, 96);
    final image = await _record(size, (canvas) => canvas.drawRect(Offset.zero & size, Paint()..shader = spareGradient(song).createShader(Offset.zero & size)));
    return (songId: song.id, image: image, tone: null);
  }

  static Future<ui.Image?> _open(Uint8List bytes) async {
    try {
      final codec = await ui.instantiateImageCodec(bytes);
      final frame = await codec.getNextFrame();
      codec.dispose();
      return frame.image;
    } on Exception {
      return null;
    }
  }

  static Future<ui.Image> _record(Size size, void Function(Canvas) draw) async {
    final recorder = ui.PictureRecorder();
    draw(Canvas(recorder));
    final picture = recorder.endRecording();
    final image = await picture.toImage(max(1, size.width.round()), max(1, size.height.round()));
    picture.dispose();
    return image;
  }
}

/// Guarda as últimas [_most] imagens prontas.
class _Shelf {
  _Shelf(this._most);

  final int _most;
  final _ready = LinkedHashMap<Object, Future<Baked>>();

  Future<Baked> get(Object key, Future<Baked> Function() make) {
    final future = _ready.remove(key) ?? make();
    _ready[key] = future;
    // Quem pediu copia antes de qualquer descarte: os avisos saem na ordem em que foram pedidos.
    if (_ready.length > _most) _ready.remove(_ready.keys.first)!.then((old) => old.image.dispose());
    return future;
  }

  void clear() {
    for (final future in _ready.values) {
      future.then((old) => old.image.dispose());
    }
    _ready.clear();
  }
}

typedef ArtDraw = void Function(Canvas canvas, Size size, ui.Image image, Color? tone, double alpha);

/// Mostra a imagem pronta de uma faixa. Trocou a música, a nova surge por cima da antiga; enquanto
/// ela não chega, a antiga fica.
class ArtFader extends StatefulWidget {
  const ArtFader({super.key, required this.song, required this.load, required this.duration, this.token, this.fit = BoxFit.cover, this.solid = false, this.appear = false, this.onShown, this.draw});

  final Song song;
  final Future<Baked> Function(Song) load;
  final Duration duration;

  /// Mudou, carrega de novo, mesmo com a mesma [song] (o mosaico de uma pasta reordenada).
  final Object? token;

  /// A primeira imagem também surge aos poucos, em vez de já estar lá.
  final bool appear;

  final BoxFit fit;

  /// Imagem sem transparência: a antiga fica inteira embaixo até o fim, sem escurecer no meio.
  final bool solid;
  final ValueChanged<Baked>? onShown;

  /// Desenha a imagem de outro jeito que não esticada no espaço.
  final ArtDraw? draw;

  @override
  State<ArtFader> createState() => _ArtFaderState();
}

class _ArtFaderState extends State<ArtFader> with SingleTickerProviderStateMixin {
  late final _fade = AnimationController(vsync: this, duration: widget.duration);
  ui.Image? _old;
  ui.Image? _new;
  Color? _oldTone;
  Color? _newTone;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(ArtFader old) {
    super.didUpdateWidget(old);
    if (old.song.id != widget.song.id || old.song.modified != widget.song.modified || old.token != widget.token) _load();
  }

  Future<void> _load() async {
    final song = widget.song;
    final token = widget.token;
    final baked = await widget.load(widget.song);
    if (!mounted || song.id != widget.song.id || song.modified != widget.song.modified || token != widget.token) return;
    setState(() {
      _old?.dispose();
      _old = _new;
      _new = baked.image.clone();
      _oldTone = _newTone;
      _newTone = baked.tone;
    });
    widget.onShown?.call(baked);
    await _fade.forward(from: _old == null && !widget.appear ? 1 : 0).orCancel.catchError((Object _) {});
    if (!mounted || !_fade.isCompleted || _old == null) return;
    setState(() {
      _old!.dispose();
      _old = null;
    });
  }

  @override
  void dispose() {
    _fade.dispose();
    _old?.dispose();
    _new?.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => CustomPaint(size: Size.infinite, painter: _FadePainter(_old, _new, _fade, widget.solid, widget.fit, widget.draw, _oldTone, _newTone));
}

class _FadePainter extends CustomPainter {
  _FadePainter(this.old, this.now, this.fade, this.solid, this.fit, this.draw, this.oldTone, this.tone) : super(repaint: fade);

  final ui.Image? old;
  final ui.Image? now;
  final Animation<double> fade;
  final bool solid;
  final BoxFit fit;
  final ArtDraw? draw;
  final Color? oldTone;
  final Color? tone;

  @override
  void paint(Canvas canvas, Size size) {
    final t = Curves.fastOutSlowIn.transform(fade.value);
    if (old != null && t < 1) _draw(canvas, size, old!, oldTone, solid ? 1 : 1 - t * t);
    if (now != null) _draw(canvas, size, now!, tone, t);
  }

  void _draw(Canvas canvas, Size size, ui.Image image, Color? tone, double alpha) {
    if (alpha <= 0) return;
    if (draw != null) return draw!(canvas, size, image, tone, alpha);
    final whole = Size(image.width.toDouble(), image.height.toDouble());
    final fitted = applyBoxFit(fit, whole, size);
    final source = Alignment.center.inscribe(fitted.source, Offset.zero & whole);
    canvas.drawImageRect(
      image,
      source,
      Alignment.center.inscribe(fitted.destination, Offset.zero & size),
      Paint()
        ..color = Color.fromRGBO(0, 0, 0, alpha)
        ..filterQuality = FilterQuality.low,
    );
  }

  @override
  bool shouldRepaint(_FadePainter old) => old.old != this.old || old.now != now || old.solid != solid || old.draw != draw;
}
