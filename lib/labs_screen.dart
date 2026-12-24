import 'package:flutter/material.dart';

import 'diary.dart';
import 'dock.dart';
import 'icons.dart';
import 'labs.dart';
import 'labs_panel.dart';
import 'labs_widgets.dart';
import 'phone_card.dart';
import 'player.dart';
import 'pro_eq.dart';
import 'shell.dart';
import 'theme.dart';
import 'widgets.dart';

/// A aba Labs: o equalizador aberto e, embaixo, as outras partes, que abrem no lugar, uma por vez.
class LabsScreen extends StatefulWidget {
  const LabsScreen({super.key, required this.player});

  final LumePlayer player;

  @override
  State<LabsScreen> createState() => _LabsScreenState();
}

enum _Part {
  efeitos('Efeitos'),
  fone('Fone e palco'),
  reproducao('Reprodução');

  const _Part(this.label);
  final String label;
}

class _LabsScreenState extends State<LabsScreen> with AutomaticKeepAliveClientMixin {
  @override
  bool get wantKeepAlive => true;

  final _scroll = ScrollController();
  final _rows = {for (final p in _Part.values) p: GlobalKey()};
  final _content = {for (final p in _Part.values) p: GlobalKey()};
  _Part? _open;

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  void _toggle(_Part part) {
    final was = _open;
    // Fechou uma parte acima: a rolagem desconta a altura dela e a linha tocada não pula.
    if (was != null && was.index < part.index) _scroll.jumpTo((_scroll.offset - _content[was]!.currentContext!.size!.height).clamp(0, double.infinity));
    setState(() => _open = was == part ? null : part);
    if (_open != null) _opening = Smooth.begin('Abrir parte do Labs');
  }

  Measure? _opening;

  /// A parte abriu inteira: a linha dela sobe até o topo.
  Future<void> _opened(_Part part) async {
    if (_opening case final m?) Smooth.end(m);
    _opening = null;
    await WidgetsBinding.instance.endOfFrame;
    if (!mounted || _open != part) return;
    final row = _rows[part]!.currentContext!.findRenderObject()! as RenderBox;
    final below = row.localToGlobal(Offset.zero).dy - MediaQuery.viewPaddingOf(context).top;
    if (below <= 0) return;
    await _scroll.animateTo((_scroll.offset + below).clamp(0, _scroll.position.maxScrollExtent), duration: const Duration(milliseconds: 320), curve: Curves.fastOutSlowIn);
  }

  void _original() {
    final before = LabsLink.allOff();
    say(context, 'Som original. Suas equalizações continuam guardadas.', undo: () => LabsLink.change(before));
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    return SafeArea(
      bottom: false,
      child: ListenableBuilder(
        listenable: LabsLink.labs,
        builder: (context, child) => LabsLink.labs.value == null ? const SizedBox.shrink() : child!,
        child: Builder(builder: _page),
      ),
    );
  }

  Widget _page(BuildContext context) {
    final c = context.c;
    return SingleChildScrollView(
      controller: _scroll,
      padding: EdgeInsets.only(bottom: Dock.space(context, withTabs: true)),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 16, 12, 0),
            // Com letra grande no Android, a ação desce de linha em vez de cortar o título.
            child: SizedBox(
              width: double.infinity,
              child: Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text('Lume Labs', style: c.pageTitle),
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Pick((l) => l.changesSound, (context, on) => on ? TextAction('Voltar ao original', _original) : const SizedBox.shrink()),
                      Btn(Glyphs.search, 'Buscar', Shell.of(context).openSearch, iconSize: 22),
                    ],
                  ),
                ],
              ),
            ),
          ),
          const _EqCard(),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 12, 20, 4),
            child: ValueListenableBuilder(
              valueListenable: widget.player.output,
              builder: (context, output, _) => Pick(
                (l) => l.active.join(', '),
                (context, on) => Text(
                  output.bitPerfect
                      ? 'Bit perfect ativo: nenhum ajuste muda o som agora.'
                      : on.isEmpty
                          ? 'Som natural: nenhum ajuste ligado.'
                          : 'Ligado agora: $on',
                  style: c.tiny,
                ),
              ),
            ),
          ),
          for (final part in _Part.values) ...[
            _PartRow(key: _rows[part], part, open: _open == part, onTap: () => _toggle(part)),
            if (_open == part)
              _Reveal(
                key: _content[part],
                onEnd: () => _opened(part),
                child: Padding(
                  padding: const EdgeInsets.only(bottom: 14),
                  child: switch (part) {
                    _Part.efeitos => const _Effects(),
                    _Part.fone => const _Stage(),
                    _Part.reproducao => _Playback(widget.player),
                  },
                ),
              ),
          ],
          Padding(padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 16), child: Text('Os efeitos valem para tudo o que tocar no Lume.', style: c.tiny)),
        ],
      ),
    );
  }
}

/// Ícone, nome, como a parte está agora e a seta, virada para baixo quando aberta.
class _PartRow extends StatelessWidget {
  const _PartRow(this.part, {super.key, required this.open, required this.onTap});

  final _Part part;
  final bool open;
  final VoidCallback onTap;

  String _summary(Labs l) => switch (part) {
        _Part.efeitos => l.effects.isEmpty ? 'Nenhum ligado' : l.effects.join(', '),
        _Part.fone => () {
            final mine = Phone.parse(l.text('hpMine'));
            final all = [if (mine != null) l.proEq ? mine.label : '${mine.label} (Modo Pro desligado)', ...l.stage];
            return all.isEmpty ? 'Sem perfil, palco normal' : all.join(', ');
          }(),
        _Part.reproducao => [
            l.speed == 100 ? 'Velocidade normal' : 'Velocidade ${times(l.speed)}',
            if (l.on('fadeOut')) 'Fade ${l.n('fadeSeconds')} s',
            if (l.on('skipSilence')) 'Pular silêncios',
            if (l.bitPerfect) 'Bit perfect',
          ].join(', '),
      };

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Semantics(
      expanded: open,
      child: Tap(
        onTap: onTap,
        radius: BorderRadius.zero,
        child: Column(
          children: [
            Container(
              constraints: const BoxConstraints(minHeight: 62),
              padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10),
              child: Row(
                spacing: 14,
                children: [
                  Drawn(switch (part) { _Part.efeitos => Glyphs.flask, _Part.fone => Glyphs.headphones, _Part.reproducao => Glyphs.disc }, size: 22, color: c.muted),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      spacing: 2,
                      children: [Text(part.label, maxLines: 1, style: c.body), Pick(_summary, (context, text) => Text(text, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny))],
                    ),
                  ),
                  AnimatedRotation(turns: open ? 0.25 : 0, duration: const Duration(milliseconds: 220), curve: Curves.fastOutSlowIn, child: Drawn(Glyphs.chevronRight, size: 18, color: c.muted)),
                ],
              ),
            ),
            Container(height: 1, margin: const EdgeInsets.symmetric(horizontal: 20), color: c.line),
          ],
        ),
      ),
    );
  }
}

/// Abre para baixo.
class _Reveal extends StatelessWidget {
  const _Reveal({super.key, required this.onEnd, required this.child});

  final VoidCallback onEnd;
  final Widget child;

  @override
  Widget build(BuildContext context) => TweenAnimationBuilder(
        tween: Tween<double>(begin: 0, end: 1),
        duration: const Duration(milliseconds: 220),
        curve: Curves.fastOutSlowIn,
        onEnd: onEnd,
        builder: (context, shown, child) => ClipRect(child: Align(alignment: Alignment.topCenter, heightFactor: shown, child: Opacity(opacity: shown, child: child))),
        child: child,
      );
}

/// O equalizador inteiro num cartão: estilos, 10 bandas, salvar, 32 bandas, graves e Modo Pro.
class _EqCard extends StatelessWidget {
  const _EqCard();

  /// O que o equalizador está fazendo, em português simples.
  static String _phrase(Labs l) {
    if (l.proEq) return 'O Modo Pro está no lugar deste';
    if (!l.eqEnabled) return 'Desligado';
    if (l.gains.every((g) => g == 0)) return 'Não muda o som';
    return switch (l.preset) {
      'JM-1' => 'O som neutro do Lume',
      'Quente' => 'Graves cheios e voz mais macia',
      'Mais graves' => 'Mais graves, sem mexer na voz',
      'Mais médios' => 'Voz e instrumentos na frente',
      'Mais agudos' => 'Mais brilho nos agudos',
      'Vocal' => 'A voz na frente',
      'V' => 'Graves e agudos fortes, voz atrás',
      'U' => 'Graves e agudos um pouco acima',
      'M' => 'Mais corpo e mais presença',
      'W' => 'Graves, voz e agudos em destaque',
      EqLibrary.custom => 'Ajustado por você',
      _ => 'Salva por você: ${l.preset}',
    };
  }

  void _expand(BuildContext context) => Navigator.of(context, rootNavigator: true).push(LiftRoute(const ProEqScreen(), name: 'equalizador'));

  @override
  Widget build(BuildContext context) => LabCard(
        'Equalizador',
        Pick(_phrase, (context, text) => Text(text)),
        trailing: Pick((l) => l.eqEnabled, (context, on) => LabSwitch(on, (v) => LabsLink.change({'eqEnabled': v}), label: 'Equalizador')),
        [
          const EqStyles(),
          const EqBands(),
          const _Regions(),
          const Hint('Arraste as bandas. Toque duplo zera a banda.'),
          SavedEqActions(pro: false, trailing: TextAction('Abrir 32 bandas', () => _expand(context), color: context.c.accentOnBg)),
          const LabLine(),
          const BassSlider('Graves reforçados', hint: 'Mais peso embaixo, sem mexer no resto'),
          const LabLine(top: 0),
          FxSwitch('proEq', 'Modo Pro', (_) => '32 bandas, de 20 Hz a 20 kHz, no lugar das 10 de cima'),
          const _ProMode(),
        ],
      );
}

/// Sob as bandas, em que parte do som elas mexem, nas mesmas colunas.
class _Regions extends StatelessWidget {
  const _Regions();

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: LayoutBuilder(
        builder: (context, box) {
          const band = 28.0;
          final step = (box.maxWidth - band) / 9;
          return SizedBox(
            height: 7 + MediaQuery.textScalerOf(context).scale(16),
            child: Stack(
              clipBehavior: Clip.none,
              children: [
                for (final (name, first, last) in const [('Graves', 0, 3), ('Voz', 4, 6), ('Agudos', 7, 9)])
                  Positioned(
                    left: step * first + 4,
                    width: step * (last - first) + band - 8,
                    top: 0,
                    child: Column(
                      children: [
                        Container(height: 1, color: c.faint.withValues(alpha: 0.6)),
                        const SizedBox(height: 6),
                        Text(name, maxLines: 1, style: c.tiny.copyWith(color: c.text, height: 1.2)),
                      ],
                    ),
                  ),
              ],
            ),
          );
        },
      ),
    );
  }
}

class _ProMode extends StatelessWidget {
  const _ProMode();

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: LabsLink.saved,
        builder: (context, saved, _) => Pick((l) => (l.proEq, l.proPreset), (context, now) {
          final (on, name) = now;
          return Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              if (saved.pro.isNotEmpty) ...[
                Hint(on ? 'Salvas por você' : 'Salvas por você. Tocar numa liga o Modo Pro'),
                Chips([for (final e in saved.pro) LabChip(e.name, () => LabsLink.proStyle(e.name, e.gains), on: on && name == e.name)]),
              ],
              if (on) ...const [
                ProGraph(),
                Chips([LabChip('Zerar', LabsLink.zeroPro), LabChip('Copiar do equalizador', LabsLink.copyToPro)], top: 12),
                SavedEqActions(pro: true),
              ] else
                const Hint('O perfil do fone (em Fone e palco) também usa o Modo Pro.'),
            ],
          );
        }),
      );
}

class _Effects extends StatelessWidget {
  const _Effects();

  static String _level(int v, String low, String mid, String high, [int a = 34, int b = 67]) => v < a ? low : v < b ? mid : high;
  static String _db(int v) => v == 0 ? 'Normal' : '${v > 0 ? '+' : '−'}${v.abs()} dB';

  static bool _classicOn(Labs l) => l.slowed || l.n('reverb') > 0 || l.on('surround');
  static bool _partyOn(Labs l) => l.n('echo') == 18 && l.n('echoTime') == 110 && l.n('reverb') == 25 && l.n('toneBass') == 3;

  @override
  Widget build(BuildContext context) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Pick(
            (l) => l.hasEffects,
            (context, on) => !on
                ? const SizedBox.shrink()
                : Padding(
                    padding: const EdgeInsets.only(left: 12),
                    child: TextAction('Desligar efeitos', () {
                      final before = LabsLink.effectsOff();
                      say(context, 'Efeitos desligados. O equalizador continua.', undo: () => LabsLink.change(before));
                    }, color: context.c.accentOnBg),
                  ),
          ),
          const LabCard('Modo diversão', Text('Um efeito por vez. Toque de novo para desligar.'), [
            FxOptions(
              'funMode',
              [
                (1, 'Nightcore', 'Mais rápido e mais agudo'),
                (2, 'Festa ao lado', "Abafado e ondulando, como em outro cômodo ou embaixo d'água"),
                (3, 'Imersivo', 'Palco aberto e grave envolvente, no espírito do Atmos. Melhor com fone'),
              ],
              LabsLink.fun,
            ),
          ]),
          LabCard('Slowed + reverb', const Text('Mais lento, mais grave, numa sala grande.'), [
            Pick(
              _classicOn,
              (context, on) => Chips([
                LabChip(on ? 'Desligar os três' : 'Ligar o clássico', on: on, () {
                  LabsLink.change(on
                      ? {'slowed': false, 'reverb': 0, 'surround': false}
                      : {'slowed': true, 'slowSpeed': 85, 'reverb': 45, if (LabsLink.labs.value!.funMode == 1) 'funMode': 0});
                }),
              ]),
            ),
            FxSwitch(
              'slowed',
              'Slowed',
              (l) => l.funMode == 1 ? 'O Nightcore está ligado: ligar o Slowed desliga ele.' : 'Velocidade e tom descem juntos · ${times(l.n('slowSpeed'))}',
              onChange: LabsLink.slow,
            ),
            Pick((l) => l.slowed, (context, on) => on ? FxChips('slowSpeed', [for (final v in const [80, 85, 90, 95]) (v, times(v))], top: 0, bottom: 10) : const SizedBox.shrink()),
            const LabLine(),
            const FxSlider('reverb', 'Reverb', FxSlider.percent),
            Pick(
              (l) => l.n('reverb') > 0,
              (context, on) => !on
                  ? const SizedBox.shrink()
                  : Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        const FxChips('reverbType', [(0, 'Placa, de estúdio'), (1, 'Salão de concerto')], top: 0, bottom: 6),
                        FxSlider('reverbSize', 'Sala', (v) => _level(v, 'Quarto', 'Salão', 'Catedral')),
                        FxSlider('reverbDamp', 'Abafamento', (v) => _level(v, 'Brilhante', 'Macio', 'Abafado')),
                        FxSlider('reverbPreDelay', 'Pré-delay', (v) => '$v ms'),
                      ],
                    ),
            ),
            const LabLine(),
            FxSwitch('surround', 'Surround 8D', (_) => 'O som gira em volta da cabeça. Use fone.'),
            Pick(
              (l) => l.on('surround'),
              (context, on) => !on
                  ? const SizedBox.shrink()
                  : Column(
                      children: [
                        FxSlider('surroundSpeed', 'Velocidade do giro', (v) => _level(v, 'Bem lento', 'Clássico', 'Rápido', 25, 60)),
                        FxSlider('surroundDepth', 'Intensidade', (v) => '$v%', fix: (v) => v < 10 ? 10 : v),
                      ],
                    ),
            ),
          ]),
          LabCard('Mais efeitos', const Text('Eco, chorus, brilho e tom.'), [
            Pick(
              _partyOn,
              (context, on) => Chips([
                // Sala de festa: ambiência curta, um eco discreto e um pouco mais de grave.
                LabChip(on ? 'Festa ligada' : 'Festa', on: on, () {
                  LabsLink.change(on
                      ? {'echo': 0, 'reverb': 0, 'toneBass': 0}
                      : {'reverb': 25, 'reverbType': 0, 'reverbSize': 45, 'reverbDamp': 50, 'reverbPreDelay': 15, 'echo': 18, 'echoTime': 110, 'echoFeedback': 20, 'toneBass': 3});
                }),
              ]),
            ),
            const FxSlider('echo', 'Eco', FxSlider.percent),
            Pick(
              (l) => l.n('echo') > 0,
              (context, on) => !on
                  ? const SizedBox.shrink()
                  : Column(
                      children: [
                        FxSlider('echoTime', 'Tempo do eco', (v) => '$v ms', min: 60, max: 800),
                        FxSlider('echoFeedback', 'Repetições', (v) => _level(v, 'Poucas', 'Algumas', 'Muitas', 25, 60), max: 85),
                      ],
                    ),
            ),
            const LabLine(),
            const FxSlider('chorus', 'Chorus', FxSlider.percent, hint: 'Engorda o som, como mais gente tocando'),
            const FxSlider('exciter', 'Brilho', FxSlider.percent, hint: 'Mais ar e detalhe no agudo'),
            const FxSlider('deEsser', 'Menos "S"', FxSlider.percent, hint: 'Suaviza gravações estridentes'),
            const LabLine(),
            const FxSlider('toneBass', 'Grave', _db, min: -12, max: 12),
            const FxSlider('toneTreble', 'Agudo', _db, min: -12, max: 12),
          ]),
          const LabCard('Retrô', Text('Um som de outra época. Toque de novo para desligar.'), [
            FxOptions(
              'vintage',
              [
                (1, 'Vinil', 'Chiado de superfície, estalos e o balanço do toca-discos'),
                (2, 'Fita cassete', 'Grave encorpado, saturação quente e oscilação de fita'),
                (3, 'Rádio AM', 'Mono, faixa estreita e um pouco sujo, como rádio de pilha'),
              ],
              toggleVintage,
            ),
          ]),
          const LabCard('Volume noturno', Text('O baixinho sobe e o alto desce. Bom à noite, no ônibus ou com volume baixo.'), [
            FxChips('night', [(0, 'Desligado'), (1, 'Leve'), (2, 'Forte')]),
          ]),
        ],
      );
}

class _Stage extends StatelessWidget {
  const _Stage();

  static String _width(int v) => v == 0
      ? 'Mono'
      : v >= 95 && v <= 105
          ? 'Normal'
          : '${v < 100 ? 'Fechado' : 'Aberto'}, $v%';

  @override
  Widget build(BuildContext context) => Column(
        children: [
          const PhoneCard(),
          LabCard('Fone e palco', const Text('Ajuste onde o som fica em volta de você.'), [
            Padding(padding: const EdgeInsets.only(top: 4), child: Text('Crossfeed', style: context.c.body)),
            const Hint('Mistura um pouco de cada lado no outro, como caixas de som. Tira o cansaço de discos antigos no fone.'),
            const FxChips('crossfeed', [(0, 'Desligado'), (1, 'Suave'), (2, 'Médio'), (3, 'Forte')]),
            const LabLine(top: 14),
            // Gruda no "Normal" perto do meio.
            FxSlider('width', 'Largura estéreo', _width, max: 200, fix: (v) => v >= 95 && v <= 105 ? 100 : v),
            const LabLine(),
            FxSwitch('karaoke', 'Karaokê', (_) => 'Tira a voz do centro e mantém o grave. Funciona melhor em gravações de estúdio.'),
          ]),
        ],
      );
}

class _Playback extends StatelessWidget {
  const _Playback(this.player);

  final LumePlayer player;

  @override
  Widget build(BuildContext context) => Column(
        children: [
          LabCard('Entre as músicas', null, [
            Pick(
              (l) => (l.speed, l.funMode == 1),
              (context, now) => now.$1 == 100 ? const SizedBox.shrink() : Hint('Velocidade ${times(now.$1)} por causa do ${now.$2 ? 'Nightcore' : 'Slowed'}, na parte Efeitos.'),
            ),
            FxSwitch('fadeOut', 'Fade de saída', (l) => 'Termina cada faixa suavemente · ${l.n('fadeSeconds')} s'),
            Pick((l) => l.on('fadeOut'), (context, on) => on ? FxChips('fadeSeconds', [for (final s in const [3, 6, 10, 12]) (s, '$s s')], top: 0, bottom: 12) : const SizedBox.shrink()),
            const LabLine(top: 0),
            FxSwitch('skipSilence', 'Pular silêncios', (_) => 'Corta trechos mudos no começo e no fim'),
          ]),
          LabCard('Saída USB', null, [ValueListenableBuilder(valueListenable: player.output, builder: (context, output, _) => BitPerfectSwitch(output: output))]),
          LabCard('Motor Lume', const Text('O Lume decodifica tudo sozinho. Não há outro decodificador de reserva.'), [
            ValueListenableBuilder(
              valueListenable: player.heard,
              builder: (context, heard, _) => heard == null
                  ? const Hint('Lume pronto. Toque uma faixa para ver o formato.')
                  : Padding(
                      padding: const EdgeInsets.only(top: 6),
                      child: Text(
                        ['Lume', heard.file.codec, if (heard.file.bits > 0) '${heard.file.bits} bits', '${heard.file.rate} Hz'].join(' · '),
                        style: context.c.tiny.copyWith(color: context.c.accentOnBg),
                      ),
                    ),
            ),
          ]),
        ],
      );
}
