import 'dart:async';

import 'package:flutter/material.dart';

import 'icons.dart';
import 'labs.dart';
import 'labs_widgets.dart';
import 'theme.dart';
import 'widgets.dart';

/// Perfil do fone (AutoEq): o seu fone soa neutro, ou imita outro. A curva vai para o Modo Pro.
class PhoneCard extends StatefulWidget {
  const PhoneCard({super.key});

  @override
  State<PhoneCard> createState() => _PhoneCardState();
}

class _PhoneCardState extends State<PhoneCard> {
  /// Enquanto o dedo arrasta: a conta só é feita quando ele solta.
  double? _amount;

  Future<void> _pick(Labs labs, {required bool mine}) async {
    final key = await showDialog<String>(context: context, builder: (_) => PhonePicker(mine: mine));
    if (key == null) return;
    final target = mine ? labs.text('hpTarget') : key;
    await LabsLink.usePhone(mine ? key : labs.text('hpMine'), target: target, amount: labs.n('hpAmount'));
  }

  @override
  Widget build(BuildContext context) => Pick((l) => (l.text('hpMine'), l.text('hpTarget'), l.n('hpAmount')), (context, now) {
        final labs = LabsLink.labs.value!;
        final mine = Phone.parse(now.$1);
        final target = Phone.parse(now.$2);
        final amount = _amount ?? now.$3 / 100;
        String shown(Phone p) => '${p.label} · ${p.kind}';
        return LabCard('Perfil do fone', const Text('Corrige o seu fone para o som neutro ou faz ele soar como outro. Mais de 6 mil modelos.'), [
          _PickRow('Meu fone', mine == null ? 'Escolher' : shown(mine), () => _pick(labs, mine: true)),
          if (mine != null && mine.typical) Hint('O seu modelo não foi medido: usando a média dos ${mine.kind.toLowerCase()} medidos. O resultado é aproximado.'),
          _PickRow('Soar como', target == null ? 'Neutro (curva JM-1)' : shown(target), mine == null ? null : () => _pick(labs, mine: false)),
          if (mine != null) ...[
            const SizedBox(height: 2),
            LabSlider(
              'Intensidade',
              '${(amount * 100).round()}%',
              amount,
              (v) => setState(() => _amount = v),
              onEnd: (v) async {
                await LabsLink.usePhone(now.$1, target: now.$2, amount: (v * 100).round());
                if (mounted) setState(() => _amount = null);
              },
            ),
            Chips(
              [
                LabChip('Desligar perfil', () => LabsLink.change({'hpMine': '', 'hpTarget': '', 'proEq': false, 'proGains': List.filled(32, 0.0), 'proPreset': ''})),
              ],
              top: 0,
            ),
            const Hint('A curva vai para o Modo Pro, na parte Equalizador, onde dá para retocar à mão.'),
          ],
          const Hint('Medições: projeto AutoEq (licença MIT).'),
        ]);
      });
}

class _PickRow extends StatelessWidget {
  const _PickRow(this.title, this.value, this.onTap);

  final String title;
  final String value;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final on = onTap != null;
    return Padding(
      padding: const EdgeInsets.only(top: 12),
      child: Tap(
        onTap: onTap,
        color: c.surface2,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
          child: Row(
            spacing: 10,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(title, style: c.tiny),
                    Text(value, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body.copyWith(color: on ? c.text : c.muted)),
                  ],
                ),
              ),
              ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 96),
                child: Text(on ? 'Trocar' : 'Escolha o seu antes', textAlign: TextAlign.end, style: c.tiny.copyWith(color: on ? c.accentOnBg : c.muted)),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Busca entre os fones medidos. Devolve a chave; vazia é o neutro.
class PhonePicker extends StatefulWidget {
  const PhonePicker({super.key, required this.mine});

  final bool mine;

  @override
  State<PhonePicker> createState() => _PhonePickerState();
}

class _PhonePickerState extends State<PhonePicker> {
  Timer? _wait;
  String _query = '';
  List<Phone>? _found;

  @override
  void initState() {
    super.initState();
    _search();
  }

  @override
  void dispose() {
    _wait?.cancel();
    super.dispose();
  }

  void _type(String text) {
    _query = text.trim();
    _wait?.cancel();
    _wait = Timer(const Duration(milliseconds: 160), _search);
  }

  Future<void> _search() async {
    final query = _query;
    final found = await LabsLink.phones(query);
    if (mounted && query == _query) setState(() => _found = found);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final found = _found;
    Widget item(String title, String about, String key) => Tap(
          onTap: () => Navigator.pop(context, key),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 10),
            child: SizedBox(width: double.infinity, child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [Text(title, style: c.body), Text(about, style: c.tiny)])),
          ),
        );
    return Dialog(
      backgroundColor: c.light ? c.surface : c.surface2,
      shape: const RoundedRectangleBorder(borderRadius: Corner.card),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 20, 16, 8),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(padding: const EdgeInsets.only(left: 8), child: Text(widget.mine ? 'Qual é o seu fone?' : 'Soar como qual fone?', style: c.cardTitle)),
            const SizedBox(height: 14),
            TextField(
              onChanged: _type,
              style: c.body,
              cursorColor: c.accentOnBg,
              decoration: InputDecoration(
                hintText: 'Buscar marca ou modelo',
                hintStyle: c.body.weight(400).copyWith(color: c.muted),
                filled: true,
                fillColor: c.light ? c.surface2 : c.surface3,
                prefixIcon: Padding(padding: const EdgeInsets.all(12), child: Drawn(Glyphs.search, size: 20, color: c.muted)),
                border: const OutlineInputBorder(borderRadius: Corner.control, borderSide: BorderSide.none),
              ),
            ),
            const SizedBox(height: 8),
            Flexible(
              child: SizedBox(
                height: 420,
                child: found == null
                    ? null
                    : ListView(
                        children: [
                          if (_query.isEmpty && !widget.mine) item('Neutro (curva JM-1)', 'O som de referência do Lume, sem a cara de nenhum fone', ''),
                          for (final p in found)
                            if (!p.typical)
                              item(p.name, '${p.kind} · medido por ${p.source}', p.key)
                            else if (widget.mine)
                              item('Não achei o meu: ${p.label.toLowerCase()}', 'Média de ${p.source} medidos. Resultado aproximado.', p.key),
                          if (found.isEmpty) Padding(padding: const EdgeInsets.all(8), child: Text('Nenhum fone com esse nome.', style: c.small)),
                        ],
                      ),
              ),
            ),
            Align(alignment: Alignment.centerRight, child: TextAction('Fechar', () => Navigator.pop(context), color: c.text)),
          ],
        ),
      ),
    );
  }
}
