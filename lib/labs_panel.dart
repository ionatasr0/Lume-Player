import 'package:flutter/material.dart';

import 'icons.dart';
import 'labs.dart';
import 'labs_widgets.dart';
import 'player.dart';
import 'shell.dart';
import 'theme.dart';
import 'widgets.dart';

/// O Labs dentro do player: as chaves mais usadas, sem abrir outra tela.
class PlayerLabs extends StatelessWidget {
  const PlayerLabs({super.key, required this.player});

  final LumePlayer player;

  @override
  Widget build(BuildContext context) => Tinted(
        palette: context.c.overCover,
        child: ValueListenableBuilder(valueListenable: LabsLink.labs, builder: (context, labs, child) => labs == null ? const SizedBox.shrink() : child!, child: _Blocks(player)),
      );
}

class _Blocks extends StatelessWidget {
  const _Blocks(this.player);

  final LumePlayer player;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    Widget title(String text) => Padding(padding: const EdgeInsets.only(top: 12), child: Text(text, style: c.body));
    return ListView(
      padding: const EdgeInsets.only(bottom: 6),
      children: [
        Row(
          children: [
            Expanded(child: Text('Lume Labs', style: c.cardTitle)),
            Tap(
              onTap: Shell.of(context).openLabs,
              label: 'Abrir o Labs completo',
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 14),
                child: Row(spacing: 4, children: [Text('Abrir completo', style: c.button.copyWith(fontSize: 13, color: c.accent)), Drawn(Glyphs.chevronRight, size: 14, color: c.accent)]),
              ),
            ),
          ],
        ),
        _Block([
          FxSwitch('eqEnabled', 'Equalizador', (l) => l.proEq ? 'O Modo Pro está no lugar deste' : l.preset, space: 0),
          Pick((l) => l.eqEnabled, (context, on) => on ? const Column(crossAxisAlignment: CrossAxisAlignment.start, children: [EqStyles(padding: EdgeInsets.only(top: 10)), EqBands(height: 148, values: false)]) : const SizedBox(width: double.infinity)),
        ]),
        const _Block([BassSlider('Graves reforçados')]),
        _Block([
          FxSwitch('slowed', 'Slowed', (l) => 'Velocidade e tom descem juntos · ${times(l.n('slowSpeed'))}', onChange: LabsLink.slow, space: 0),
          const FxSlider('reverb', 'Reverb', FxSlider.percent),
          const FxSlider('echo', 'Eco', FxSlider.percent),
          Pick((l) => l.n('echo') > 0, (context, on) => on ? FxSlider('echoTime', 'Tempo do eco', (v) => '$v ms', min: 60, max: 800) : const SizedBox.shrink()),
          FxSwitch('surround', 'Surround 8D', (_) => 'Use fone', space: 0),
        ]),
        _Block([
          Text('Modo diversão', style: c.body),
          const FxChips('funMode', [(1, 'Nightcore'), (2, 'Festa ao lado'), (3, 'Imersivo')], onPick: LabsLink.fun),
          title('Retrô'),
          const FxChips('vintage', [(1, 'Vinil'), (2, 'Fita'), (3, 'Rádio AM')], onPick: toggleVintage),
          title('Volume noturno'),
          const FxChips('night', [(0, 'Desligado'), (1, 'Leve'), (2, 'Forte')]),
        ]),
        _Block([
          ValueListenableBuilder(valueListenable: player.output, builder: (context, output, _) => BitPerfectSwitch(output: output, space: 4)),
          FxSwitch('fadeOut', 'Fade de saída', (l) => 'Termina cada faixa suavemente · ${l.n('fadeSeconds')} s', space: 4),
          FxSwitch('skipSilence', 'Pular silêncios', (_) => 'Corta trechos mudos no começo e no fim', space: 4),
        ]),
      ],
    );
  }
}

/// Um modo por vez; tocar no ligado desliga.
void toggleVintage(int mode) => LabsLink.change({'vintage': LabsLink.labs.value!.n('vintage') == mode ? 0 : mode});

class BassSlider extends StatelessWidget {
  const BassSlider(this.title, {super.key, this.hint});

  final String title;
  final String? hint;

  @override
  Widget build(BuildContext context) => FxSlider('bass', title, (v) => FxSlider.percent(v ~/ 10), max: 1000, hint: hint);
}

class _Block extends StatelessWidget {
  const _Block(this.children);

  final List<Widget> children;

  @override
  Widget build(BuildContext context) => Container(
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
        decoration: BoxDecoration(color: context.c.surface, borderRadius: Corner.card),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: children),
      );
}
