import 'dart:math';

import 'package:flutter/material.dart';

import 'icons.dart';
import 'labs.dart';
import 'theme.dart';
import 'widgets.dart';

/// Refaz só quando o valor escolhido muda: arrastar um controle não refaz a tela inteira.
class Pick<T> extends StatefulWidget {
  const Pick(this.of, this.builder, {super.key});

  final T Function(Labs labs) of;
  final Widget Function(BuildContext context, T value) builder;

  @override
  State<Pick<T>> createState() => _PickState<T>();
}

class _PickState<T> extends State<Pick<T>> {
  late T _value = widget.of(LabsLink.labs.value!);

  @override
  void initState() {
    super.initState();
    LabsLink.labs.addListener(_check);
  }

  @override
  void didUpdateWidget(Pick<T> old) {
    super.didUpdateWidget(old);
    _value = widget.of(LabsLink.labs.value!);
  }

  @override
  void dispose() {
    LabsLink.labs.removeListener(_check);
    super.dispose();
  }

  void _check() {
    final next = widget.of(LabsLink.labs.value!);
    if (next != _value) setState(() => _value = next);
  }

  @override
  Widget build(BuildContext context) => widget.builder(context, _value);
}

/// Cartão do Labs: título e explicação à esquerda, a chave (se houver) à direita.
class LabCard extends StatelessWidget {
  const LabCard(this.title, this.subtitle, this.children, {super.key, this.trailing});

  final String title;
  final Widget? subtitle;
  final List<Widget> children;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.fromLTRB(20, 14, 20, 0),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(color: c.surface, borderRadius: Corner.card, border: c.light ? Border.all(color: c.line) : null),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            spacing: 12,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  spacing: 2,
                  children: [Text(title, style: c.cardTitle), if (subtitle != null) DefaultTextStyle(style: c.tiny, child: subtitle!)],
                ),
              ),
              ?trailing,
            ],
          ),
          const SizedBox(height: 6),
          ...children,
        ],
      ),
    );
  }
}

class Hint extends StatelessWidget {
  const Hint(this.text, {super.key});

  final String text;

  @override
  Widget build(BuildContext context) => Padding(padding: const EdgeInsets.only(top: 6), child: Text(text, style: context.c.tiny));
}

class LabLine extends StatelessWidget {
  const LabLine({super.key, this.top = 6});

  final double top;

  @override
  Widget build(BuildContext context) => Container(height: 1, margin: EdgeInsets.only(top: top), color: context.c.line);
}

/// Pílulas que descem de linha quando não cabem.
class Chips extends StatelessWidget {
  const Chips(this.children, {super.key, this.top = 10, this.bottom = 0});

  final List<Widget> children;
  final double top;
  final double bottom;

  @override
  Widget build(BuildContext context) => Padding(padding: EdgeInsets.only(top: top, bottom: bottom), child: Wrap(spacing: 8, runSpacing: 8, children: children));
}

/// Uma opção: na cor de destaque quando ligada.
class LabChip extends StatelessWidget {
  const LabChip(this.text, this.onTap, {super.key, this.on = false});

  final String text;
  final bool on;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Semantics(
      selected: on,
      child: TweenAnimationBuilder(
        tween: ColorTween(end: on ? c.accent : c.surface3),
        duration: const Duration(milliseconds: 180),
        builder: (context, color, child) => Tap(onTap: onTap, label: text, color: color!, press: 0.95, child: child!),
        child: Container(
          height: 44,
          constraints: const BoxConstraints(maxWidth: 268),
          padding: const EdgeInsets.symmetric(horizontal: 14),
          child: Center(
            widthFactor: 1,
            child: Text(text, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.button.copyWith(fontSize: 13, color: on ? c.accentInk : c.text)),
          ),
        ),
      ),
    );
  }
}

/// Escolha entre valores de um ajuste.
class FxChips extends StatelessWidget {
  const FxChips(this.id, this.options, {super.key, this.top = 10, this.bottom = 0, this.onPick});

  final String id;
  final List<(int, String)> options;
  final double top;
  final double bottom;

  /// Sem ele, só guarda o valor.
  final ValueChanged<int>? onPick;

  @override
  Widget build(BuildContext context) => Pick(
        (l) => l.n(id),
        (context, now) => Chips(
          [for (final (value, name) in options) LabChip(name, () => onPick == null ? LabsLink.change({id: value}) : onPick!(value), on: now == value)],
          top: top,
          bottom: bottom,
        ),
      );
}

/// Opções de uma por vez com explicação; tocar de novo desliga.
class FxOptions extends StatelessWidget {
  const FxOptions(this.id, this.options, this.onPick, {super.key});

  final String id;
  final List<(int, String, String)> options;
  final ValueChanged<int> onPick;

  @override
  Widget build(BuildContext context) => Pick((l) => l.n(id), (context, now) {
        final c = context.c;
        return Padding(
          padding: const EdgeInsets.only(top: 8),
          child: Column(
            spacing: 8,
            children: [
              for (final (value, name, about) in options)
                Semantics(
                  toggled: now == value,
                  child: Tap(
                    onTap: () => onPick(value),
                    color: now == value ? c.accent : c.surface2,
                    press: 0.98,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                      child: Row(
                        spacing: 10,
                        children: [
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              spacing: 2,
                              children: [
                                Text(name, style: c.body.copyWith(color: now == value ? c.accentInk : c.text)),
                                Text(about, style: c.tiny.copyWith(color: now == value ? c.accentInk.withValues(alpha: 0.75) : c.muted)),
                              ],
                            ),
                          ),
                          if (now == value) Drawn(Glyphs.check, size: 18, color: c.accentInk),
                        ],
                      ),
                    ),
                  ),
                ),
            ],
          ),
        );
      });
}

class LabSwitch extends StatelessWidget {
  const LabSwitch(this.on, this.onChange, {super.key, this.label});

  final bool on;
  final ValueChanged<bool> onChange;
  final String? label;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Semantics(
      label: label,
      child: Switch(
        value: on,
        onChanged: onChange,
        activeTrackColor: c.accent,
        activeThumbColor: c.accentInk,
        inactiveTrackColor: c.surface3,
        inactiveThumbColor: c.soft,
        trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
      ),
    );
  }
}

/// Título, explicação e a chave de um ajuste. A linha inteira responde ao toque.
class FxSwitch extends StatelessWidget {
  const FxSwitch(this.id, this.title, this.about, {super.key, this.onChange, this.space = 12});

  final String id;
  final String title;
  final String Function(Labs labs) about;
  final ValueChanged<bool>? onChange;
  final double space;

  @override
  Widget build(BuildContext context) => Pick((l) => (l.on(id), about(l)), (context, now) {
        final c = context.c;
        final (on, about) = now;
        void change(bool v) => onChange == null ? LabsLink.change({id: v}) : onChange!(v);
        return MergeSemantics(
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: () => change(!on),
            child: Padding(
              padding: EdgeInsets.symmetric(vertical: space),
              child: Row(
                spacing: 12,
                children: [
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, spacing: 2, children: [Text(title, style: c.body), Text(about, style: c.tiny)]),
                  ),
                  LabSwitch(on, change),
                ],
              ),
            ),
          ),
        );
      });
}

/// Controle deslizante com o valor na linha do título.
class LabSlider extends StatelessWidget {
  const LabSlider(this.title, this.shown, this.value, this.onChange, {super.key, this.hint, this.onEnd, this.semantics});

  final String title;
  final String shown;
  final double value;
  final ValueChanged<double> onChange;
  final ValueChanged<double>? onEnd;
  final String? hint;
  final String? semantics;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Padding(
      padding: const EdgeInsets.only(top: 10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            spacing: 12,
            children: [
              Expanded(child: Text(title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body)),
              Text(shown, maxLines: 1, style: c.tiny.copyWith(color: c.accentOnBg)),
            ],
          ),
          if (hint != null) Padding(padding: const EdgeInsets.only(top: 2), child: Text(hint!, style: c.tiny)),
          SliderTheme(
            data: SliderThemeData(
              trackHeight: 4,
              thumbColor: c.text,
              activeTrackColor: c.accentOnBg,
              inactiveTrackColor: c.surface3,
              overlayColor: c.text.withValues(alpha: 0.12),
              thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 10, elevation: 0, pressedElevation: 0),
              overlayShape: const RoundSliderOverlayShape(overlayRadius: 20),
              trackShape: const _EdgeTrack(),
            ),
            child: MergeSemantics(
              child: Semantics(
                label: title,
                child: Slider(value: value.clamp(0, 1), onChanged: onChange, onChangeEnd: onEnd, semanticFormatterCallback: (_) => shown),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// O trilho vai de ponta a ponta do cartão, com a bolinha sempre dentro.
class _EdgeTrack extends RoundedRectSliderTrackShape {
  const _EdgeTrack();

  @override
  Rect getPreferredRect({required RenderBox parentBox, Offset offset = Offset.zero, required SliderThemeData sliderTheme, bool isEnabled = false, bool isDiscrete = false}) =>
      Rect.fromLTWH(offset.dx + 10, offset.dy + (parentBox.size.height - 4) / 2, parentBox.size.width - 20, 4);
}

/// Um ajuste de número: de [min] a [max], com o texto do valor.
class FxSlider extends StatelessWidget {
  const FxSlider(this.id, this.title, this.shown, {super.key, this.min = 0, this.max = 100, this.hint, this.fix});

  final String id;
  final String title;
  final String Function(int value) shown;
  final int min;
  final int max;
  final String? hint;

  /// Última palavra sobre o valor (grudar no meio, piso).
  final int Function(int value)? fix;

  /// "Desligado" no zero; senão, a porcentagem.
  static String percent(int v) => v == 0 ? 'Desligado' : '$v%';

  @override
  Widget build(BuildContext context) => Pick(
        (l) => l.n(id),
        (context, now) => LabSlider(title, shown(now), (now - min) / (max - min), (v) {
          final next = min + (v * (max - min)).round();
          LabsLink.change({id: fix?.call(next) ?? next});
        }, hint: hint),
      );
}

/// Como uma banda é desenhada.
enum BandLook {
  /// As 10 do equalizador simples.
  simple(28, 9),

  /// As 32 no cartão, rolando de lado.
  small(36, 14),

  /// As 32 em tela cheia, com um cabo grande para o dedo.
  tall(56, 25);

  const BandLook(this.width, this.edge);
  final double width;

  /// Meio cabo: o que sobra nas pontas para ele não sair do desenho.
  final double edge;
}

/// Uma banda de −12 a +12 dB. Arraste para cima ou para baixo; toque duplo zera.
class Band extends StatefulWidget {
  const Band({super.key, required this.name, required this.gain, required this.onChange, required this.look, this.enabled = true, this.chosen = false, this.onTouch});

  final String name;
  final double gain;
  final ValueChanged<double> onChange;
  final BandLook look;
  final bool enabled;
  final bool chosen;

  /// Se vier, um toque só escolhe a banda, sem mudar o valor.
  final VoidCallback? onTouch;

  @override
  State<Band> createState() => _BandState();
}

class _BandState extends State<Band> {
  bool _held = false;

  double _at(double y) {
    final edge = widget.look.edge;
    final part = ((y - edge) / (context.size!.height - 2 * edge)).clamp(0.0, 1.0);
    return ((12 - part * 24) * 2).round() / 2;
  }

  void _hold(bool on) => setState(() => _held = on);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final w = widget;
    return Semantics(
      container: true,
      slider: true,
      label: '${w.name} hertz',
      value: '${decibels(w.gain)} decibéis',
      increasedValue: '${decibels(min(w.gain + 0.5, 12))} decibéis',
      decreasedValue: '${decibels(max(w.gain - 0.5, -12))} decibéis',
      onIncrease: () => w.onChange(min(w.gain + 0.5, 12)),
      onDecrease: () => w.onChange(max(w.gain - 0.5, -12)),
      excludeSemantics: true,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onDoubleTap: () => w.onChange(0),
        onTapUp: (d) => w.onTouch == null ? w.onChange(_at(d.localPosition.dy)) : w.onTouch!(),
        onVerticalDragStart: (_) {
          _hold(true);
          w.onTouch?.call();
        },
        onVerticalDragUpdate: (d) => w.onChange(_at(d.localPosition.dy)),
        onVerticalDragEnd: (_) => _hold(false),
        onVerticalDragCancel: () => _held ? _hold(false) : null,
        // Trocar de estilo leva os cabos até a curva nova; sob o dedo, sem atraso nenhum.
        child: TweenAnimationBuilder(
          tween: Tween<double>(end: w.gain),
          duration: _held ? Duration.zero : const Duration(milliseconds: 260),
          curve: Curves.fastOutSlowIn,
          builder: (context, gain, _) => CustomPaint(size: Size(w.look.width, double.infinity), painter: _BandPainter(gain, w.look, c, enabled: w.enabled, chosen: w.chosen)),
        ),
      ),
    );
  }
}

class _BandPainter extends CustomPainter {
  _BandPainter(this.gain, this.look, this.c, {required this.enabled, required this.chosen});

  final double gain;
  final BandLook look;
  final Palette c;
  final bool enabled;
  final bool chosen;

  @override
  void paint(Canvas canvas, Size size) {
    final x = size.width / 2;
    final mid = size.height / 2;
    final y = mid - gain / 24 * (size.height - 2 * look.edge);
    final accent = enabled ? c.accentOnBg : c.faint;
    final paint = Paint();
    void rail(double top, double bottom, Color color) =>
        canvas.drawRRect(RRect.fromLTRBR(x - 2, top, x + 2, bottom, const Radius.circular(2)), paint..color = color);
    if (look != BandLook.simple) canvas.drawRect(Rect.fromLTRB(x - (look == BandLook.tall ? 16 : 8), mid - 0.5, x + (look == BandLook.tall ? 16 : 8), mid + 0.5), paint..color = c.line);
    rail(look.edge, size.height - look.edge, c.surface3);
    rail(min(y, mid), max(y, mid), look == BandLook.small && !chosen ? accent.withValues(alpha: accent.a * 0.6) : accent);
    final at = Offset(x, y);
    switch (look) {
      case BandLook.simple:
        canvas.drawCircle(at, 9, paint..color = enabled ? c.text : c.muted.withValues(alpha: 1));
      case BandLook.small:
        if (chosen) canvas.drawCircle(at, 13.6, paint..color = accent.withValues(alpha: 0.25));
        canvas.drawCircle(at, 8, paint..color = c.text);
      case BandLook.tall:
        final knob = RRect.fromRectAndRadius(Rect.fromCenter(center: at, width: 34, height: 48), const Radius.circular(12));
        canvas.drawRRect(knob, paint..color = c.surface2);
        canvas.drawRRect(
          knob.deflate(1),
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2
            ..color = accent,
        );
        canvas.drawRect(Rect.fromCenter(center: at, width: 12, height: 2), paint..color = accent);
    }
  }

  @override
  bool shouldRepaint(_BandPainter old) => old.gain != gain || old.c != c || old.enabled != enabled || old.chosen != chosen;
}

/// As 10 bandas, com o valor em cima e a frequência embaixo.
class EqBands extends StatelessWidget {
  const EqBands({super.key, this.height = 168, this.values = true});

  final double height;
  final bool values;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    // Letra grande no Android não pode juntar os números de bandas vizinhas.
    return MediaQuery.withClampedTextScaling(
      maxScaleFactor: 1.2,
      child: Padding(
        padding: const EdgeInsets.only(top: 14),
        child: SizedBox(
          height: height + (values ? 52 : 26),
          child: LayoutBuilder(
          // Painel estreito, com o celular deitado: as dez encolhem juntas.
          builder: (context, box) => FittedBox(
            fit: BoxFit.scaleDown,
            child: SizedBox(width: max(box.maxWidth, BandLook.simple.width * 10), height: box.maxHeight, child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              for (final (i, name) in eqLabels.indexed)
                SizedBox(
                  width: BandLook.simple.width,
                  child: Pick((l) => (l.gains[i], l.eqEnabled && !l.proEq), (context, now) {
                    final (gain, enabled) = now;
                    return Column(
                      children: [
                        if (values)
                          SizedBox(
                            height: 26,
                            child: OverflowBox(
                              maxWidth: 40,
                              child: Text(decibels(gain), maxLines: 1, textAlign: TextAlign.center, style: c.tiny.copyWith(fontSize: 10.2, color: gain != 0 && enabled ? c.accentOnBg : c.muted)),
                            ),
                          ),
                        SizedBox(height: height, child: Band(name: name, gain: gain, onChange: (db) => LabsLink.setBand(i, db), look: BandLook.simple, enabled: enabled)),
                        Expanded(child: Align(alignment: Alignment.bottomCenter, child: Text(name, maxLines: 1, style: c.tiny.copyWith(fontSize: 10.2)))),
                      ],
                    );
                  }),
                ),
            ],
          )))),
        ),
      ),
    );
  }
}

/// Os estilos do app e as equalizações salvas, numa fileira que rola de lado.
class EqStyles extends StatelessWidget {
  const EqStyles({super.key, this.pro = false, this.padding = const EdgeInsets.only(top: 8)});

  final bool pro;
  final EdgeInsets padding;

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: LabsLink.saved,
        builder: (context, saved, _) => Pick((l) => pro ? (l.proEq ? l.proPreset : '') : l.preset, (context, now) {
          return SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: padding,
            child: Row(
              spacing: 8,
              children: [
                for (final p in LabsLink.presets) LabChip(p.name, () => pro ? LabsLink.proStyle(p.name, p.pro) : LabsLink.style(p.name, p.gains), on: now == p.name),
                for (final e in saved.list(pro: pro)) LabChip(e.name, () => pro ? LabsLink.proStyle(e.name, e.gains) : LabsLink.style(e.name, e.gains), on: now == e.name),
                if (!pro && now == EqLibrary.custom) const LabChip(EqLibrary.custom, null, on: true),
              ],
            ),
          );
        }),
      );
}

/// Bit perfect, com o motivo quando está ligado e o Android não confirmou.
class BitPerfectSwitch extends StatelessWidget {
  const BitPerfectSwitch({super.key, required this.output, this.space = 12});

  final ({String kind, String name, bool bitPerfect}) output;
  final double space;

  @override
  Widget build(BuildContext context) => FxSwitch(
        'bitPerfect',
        'Bit perfect',
        (l) => !l.bitPerfect
            ? 'Com DAC ou fone USB, entrega o som sem EQ, efeitos nem normalização'
            : output.bitPerfect
                ? 'Confirmado: o Android entrega o som sem converter. EQ e efeitos ficam de fora'
                : LabsLink.sdk < 34
                    ? 'Ligado, mas precisa do Android 14 ou mais novo'
                    : output.kind == 'usb'
                        ? 'Ligado, mas o Android não confirmou neste aparelho USB'
                        : 'Ligado, esperando um DAC ou fone USB',
        space: space,
      );
}
