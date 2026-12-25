import 'package:flutter/gestures.dart' show DragStartBehavior;
import 'package:flutter/material.dart';

import 'dialogs.dart';
import 'icons.dart';
import 'landscape.dart';
import 'labs.dart';
import 'labs_widgets.dart';
import 'theme.dart';
import 'widgets.dart';

/// As 32 bandas em tela cheia, com cabos grandes para o dedo, rolando de lado.
class ProEqScreen extends StatelessWidget {
  const ProEqScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    // Deitado, os estilos sobem para a linha do título: a altura fica para as bandas.
    final wide = landscape(context);
    return Scaffold(
      backgroundColor: c.bg,
      resizeToAvoidBottomInset: false,
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 8, 20, 0),
              child: Row(
                children: [
                  Btn(Glyphs.back, 'Voltar', () => Navigator.maybePop(context)),
                  const SizedBox(width: 8),
                  if (wide) ...[
                    Text('Equalizador', maxLines: 1, style: c.title),
                    const Expanded(child: EqStyles(pro: true, padding: EdgeInsets.symmetric(horizontal: 20, vertical: 6))),
                    const SizedBox(width: 12),
                  ] else
                    Expanded(child: Text('Equalizador', maxLines: 1, overflow: TextOverflow.ellipsis, style: c.title)),
                  Pick(
                    (l) => l.proEq,
                    (context, on) => Row(
                      spacing: 10,
                      children: [Text(on ? 'Pro ligado' : 'Pro desligado', style: c.tiny), LabSwitch(on, (v) => LabsLink.change({'proEq': v}), label: 'Modo Pro')],
                    ),
                  ),
                ],
              ),
            ),
            if (wide) const SizedBox(height: 6) else const Align(
              alignment: Alignment.centerLeft,
              child: EqStyles(pro: true, padding: EdgeInsets.symmetric(horizontal: 20, vertical: 12)),
            ),
            Expanded(
              child: Container(
                margin: const EdgeInsets.symmetric(horizontal: 12),
                clipBehavior: Clip.antiAlias,
                decoration: BoxDecoration(color: c.surface, borderRadius: Corner.card, border: c.light ? Border.all(color: c.line) : null),
                child: MediaQuery.withClampedTextScaling(
                  maxScaleFactor: 1.4,
                  child: ListView.builder(
                    scrollDirection: Axis.horizontal,
                    padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 12),
                    itemExtent: BandLook.tall.width,
                    itemCount: 32,
                    itemBuilder: (context, i) => Pick((l) => (l.proGains[i], l.proEq), (context, now) {
                      final (gain, on) = now;
                      return Column(
                        children: [
                          Text(hertz(proHertz[i]), style: c.tiny),
                          Text(decibels(gain), style: c.body.copyWith(fontSize: 13)),
                          const SizedBox(height: 4),
                          Expanded(child: Band(name: hertz(proHertz[i]), gain: gain, onChange: (db) => LabsLink.setProBand(i, db), look: BandLook.tall, enabled: on)),
                        ],
                      );
                    }),
                  ),
                ),
              ),
            ),
            if (!wide) Padding(padding: const EdgeInsets.only(top: 6), child: Text('Deslize para ver todas as bandas', style: c.tiny)),
            const Padding(
              padding: EdgeInsets.fromLTRB(12, 0, 12, 8),
              child: SavedEqActions(pro: true, lift: 56, trailing: TextAction('Zerar', LabsLink.zeroPro)),
            ),
          ],
        ),
      ),
    );
  }
}

/// O Modo Pro dentro do cartão: a curva inteira, o ajuste fino da banda escolhida e as 32 barrinhas.
class ProGraph extends StatefulWidget {
  const ProGraph({super.key});

  @override
  State<ProGraph> createState() => _ProGraphState();
}

class _ProGraphState extends State<ProGraph> {
  final _scroll = ScrollController();
  int _chosen = 16;
  bool _drawing = false;
  int _last = -1;

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  void _choose(int band, {bool follow = true}) {
    setState(() => _chosen = band.clamp(0, 31));
    if (!follow || !_scroll.hasClients) return;
    final to = _chosen * BandLook.small.width - _scroll.position.viewportDimension / 2;
    _scroll.animateTo(to.clamp(0, _scroll.position.maxScrollExtent), duration: const Duration(milliseconds: 260), curve: Curves.fastOutSlowIn);
  }

  static const _overview = 96.0;

  /// O dedo pinta a curva: cada banda que ele cruza vai para a altura dele, sem deixar buraco.
  void _draw(Offset at, double width) {
    final band = (at.dx / width * 32).floor().clamp(0, 31);
    var db = ((0.5 - at.dy / _overview) * 24).clamp(-12.0, 12.0);
    db = db.abs() < 0.6 ? 0 : (db * 2).round() / 2;
    final gains = [...LabsLink.labs.value!.proGains];
    if (_last >= 0) {
      final from = gains[_last];
      final step = (band - _last).sign;
      for (var k = _last + step; step != 0 && k != band; k += step) {
        gains[k] = from + (db - from) * (k - _last) / (band - _last);
      }
    }
    gains[band] = db;
    LabsLink.change({'proGains': gains, 'proPreset': ''});
    _last = band;
    if (band != _chosen) setState(() => _chosen = band);
  }

  void _drawn() {
    _last = -1;
    _choose(_chosen);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final hz = hertz(proHertz[_chosen]);
    return Padding(
      padding: const EdgeInsets.only(top: 14),
      child: Column(
        children: [
          Row(
            children: [
              Expanded(child: Text(_drawing ? 'Arraste para desenhar a curva' : 'Toque na curva para escolher a banda', style: c.tiny)),
              LabChip('Desenhar', () => setState(() => _drawing = !_drawing), on: _drawing),
            ],
          ),
          const SizedBox(height: 10),
          LayoutBuilder(
            builder: (context, box) {
              final width = box.maxWidth;
              void start(DragStartDetails d) => _draw(d.localPosition, width);
              void move(DragUpdateDetails d) => _draw(d.localPosition, width);
              void end(DragEndDetails _) => _drawn();
              return GestureDetector(
                behavior: HitTestBehavior.opaque,
                // A curva começa onde o dedo encostou, não onde o arrasto foi reconhecido.
                dragStartBehavior: DragStartBehavior.down,
                onTapUp: (d) {
                  if (!_drawing) return _choose((d.localPosition.dx / width * 32).floor());
                  _draw(d.localPosition, width);
                  _drawn();
                },
                onVerticalDragStart: _drawing ? start : null,
                onVerticalDragUpdate: _drawing ? move : null,
                onVerticalDragEnd: _drawing ? end : null,
                onHorizontalDragStart: _drawing ? start : null,
                onHorizontalDragUpdate: _drawing ? move : null,
                onHorizontalDragEnd: _drawing ? end : null,
                child: ClipRRect(
                  borderRadius: Corner.control,
                  child: ColoredBox(
                    color: c.surface2,
                    child: RepaintBoundary(child: CustomPaint(size: Size(width, _overview), painter: _CurvePainter(_scroll, _chosen, c))),
                  ),
                ),
              );
            },
          ),
          const SizedBox(height: 4),
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [for (final t in const ['20 Hz', '200', '2k', '20 kHz']) Text(t, style: c.tiny.copyWith(fontSize: 10.2))],
          ),
          Container(
            margin: const EdgeInsets.symmetric(vertical: 14),
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
            decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.control),
            child: Row(
              children: [
                Btn(Glyphs.back, 'Banda anterior', () => _choose(_chosen - 1), iconSize: 16),
                Expanded(
                  child: Pick(
                    (l) => l.proGains[_chosen],
                    (context, gain) => Column(children: [Text('$hz Hz', style: c.body), Text('${decibels(gain)} dB', style: c.tiny.copyWith(color: c.accentOnBg))]),
                  ),
                ),
                Btn(Glyphs.chevronRight, 'Próxima banda', () => _choose(_chosen + 1), iconSize: 16),
                const SizedBox(width: 6),
                Btn(_minus, 'Diminuir meio decibel', () => _step(-0.5), bg: c.text, color: c.bg),
                const SizedBox(width: 6),
                Btn(Glyphs.plus, 'Aumentar meio decibel', () => _step(0.5), bg: c.text, color: c.bg),
              ],
            ),
          ),
          MediaQuery.withClampedTextScaling(
            maxScaleFactor: 1.2,
            child: SizedBox(
              height: 222,
              child: ListView.builder(
                controller: _scroll,
                scrollDirection: Axis.horizontal,
                itemExtent: BandLook.small.width,
                itemCount: 32,
                itemBuilder: (context, i) => Pick((l) => l.proGains[i], (context, gain) {
                  final style = c.tiny.copyWith(fontSize: 9.6, color: i == _chosen ? c.accentOnBg : c.muted);
                  return Column(
                    children: [
                      Text(decibels(gain), maxLines: 1, style: style),
                      const SizedBox(height: 4),
                      Expanded(
                        child: Band(
                          name: hertz(proHertz[i]),
                          gain: gain,
                          onChange: (db) => LabsLink.setProBand(i, db),
                          look: BandLook.small,
                          chosen: i == _chosen,
                          onTouch: () => _choose(i, follow: false),
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(hertz(proHertz[i]), maxLines: 1, style: style),
                    ],
                  );
                }),
              ),
            ),
          ),
        ],
      ),
    );
  }

  void _step(double by) => LabsLink.setProBand(_chosen, ((LabsLink.labs.value!.proGains[_chosen] + by) * 2).round() / 2);

  static final _minus = Glyph(['M5,12 h14'], width: 2.2);
}

/// A curva das 32 bandas, a escolhida e a faixa que as barrinhas mostram agora.
class _CurvePainter extends CustomPainter {
  _CurvePainter(this.scroll, this.chosen, this.c) : super(repaint: Listenable.merge([scroll, LabsLink.labs]));

  final ScrollController scroll;
  final int chosen;
  final Palette c;

  @override
  void paint(Canvas canvas, Size size) {
    final gains = LabsLink.labs.value!.proGains;
    final paint = Paint()..color = c.faint;
    final mid = size.height / 2;
    canvas.drawRect(Rect.fromLTWH(0, mid - 0.5, size.width, 1), paint);
    if (scroll.hasClients && scroll.position.hasContentDimensions) {
      final p = scroll.position;
      final total = p.maxScrollExtent + p.viewportDimension;
      canvas.drawRect(
        Rect.fromLTWH(p.pixels / total * size.width, 0, p.viewportDimension / total * size.width, size.height),
        paint..color = c.accentOnBg.withValues(alpha: 0.12),
      );
    }
    Offset at(int i) => Offset(size.width * (i + 0.5) / 32, mid - gains[i] / 26 * size.height);
    final path = Path()..moveTo(at(0).dx, at(0).dy);
    for (var i = 1; i < 32; i++) {
      path.lineTo(at(i).dx, at(i).dy);
    }
    canvas.drawPath(
      path,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2
        ..strokeJoin = StrokeJoin.round
        ..color = c.accentOnBg,
    );
    canvas.drawCircle(at(chosen), 4, paint..color = c.accentOnBg);
  }

  @override
  bool shouldRepaint(_CurvePainter old) => old.chosen != chosen || old.c != c;
}

/// Salvar a curva de agora com um nome (ou por cima de uma salva), renomear e apagar.
class SavedEqActions extends StatefulWidget {
  const SavedEqActions({super.key, required this.pro, this.trailing, this.lift = 0});

  final bool pro;

  /// Quanto o aviso sobe para não tapar estas ações.
  final double lift;
  final Widget? trailing;

  @override
  State<SavedEqActions> createState() => _SavedEqActionsState();
}

class _SavedEqActionsState extends State<SavedEqActions> {
  /// Mexer numa banda vira "Personalizado", mas o nome dela continua sendo a sugestão para salvar por cima.
  String? _picked;

  bool get _pro => widget.pro;
  EqLibrary get _library => LabsLink.saved.value;

  void _use(String name) => LabsLink.change(_pro ? {'proPreset': name} : {'preset': name, 'eqEnabled': true});

  Future<void> _save(String? current) async {
    final labs = LabsLink.labs.value!;
    final gains = _pro ? labs.proGains : labs.gains;
    final again = current == null && _picked != null && _library.find(_picked!, pro: _pro) != null ? _picked : null;
    final name = await _ask(
      _pro ? 'Salvar a EQ Pro' : 'Salvar a equalização',
      'Salvar',
      again ?? _library.suggest(pro: _pro),
      problem: (n) => _library.problem(n, pro: _pro),
      note: (n) => _library.find(n, pro: _pro) == null ? null : 'Já existe com esse nome: a curva salva será trocada pela de agora.',
    );
    if (name == null || !mounted) return;
    final existed = _library.find(name, pro: _pro) != null;
    LabsLink.setLibrary(_library.save(name, gains, pro: _pro));
    _use(name);
    say(context, existed ? '“$name” atualizada.' : '“$name” salva.', lift: widget.lift);
  }

  Future<void> _rename(String current) async {
    final name = await _ask('Renomear', 'Renomear', current, problem: (n) => _library.problem(n, pro: _pro, renaming: current));
    if (name == null) return;
    LabsLink.setLibrary(_library.rename(current, name, pro: _pro));
    _use(name);
  }

  void _delete(String name) {
    final before = _library;
    LabsLink.setLibrary(before.remove(name, pro: _pro));
    _use(_pro ? '' : EqLibrary.custom);
    say(context, '“$name” foi apagada. O som continua igual.', lift: widget.lift, undo: () {
      LabsLink.setLibrary(before);
      _use(name);
    });
  }

  Future<String?> _ask(String title, String confirm, String initial, {required String? Function(String) problem, String? Function(String)? note}) async {
    final name = await askName(context, title, confirm: confirm, initial: initial, problem: problem, note: note, most: EqLibrary.maxName);
    return name == null ? null : EqLibrary.clean(name);
  }

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: LabsLink.saved,
        builder: (context, library, _) => Pick((l) => _pro ? l.proPreset : l.preset, (context, name) {
          final c = context.c;
          final current = name.isEmpty ? null : library.find(name, pro: _pro)?.name;
          if (current != null) _picked = current;
          return Padding(
            padding: const EdgeInsets.only(top: 6),
            child: SizedBox(
              width: double.infinity,
              child: Wrap(
                alignment: WrapAlignment.spaceBetween,
                children: [
                  TextAction('Salvar como meu', () => _save(current), color: c.text),
                  if (current != null) ...[TextAction('Renomear', () => _rename(current)), TextAction('Apagar', () => _delete(current))],
                  ?widget.trailing,
                ],
              ),
            ),
          );
        }),
      );
}
