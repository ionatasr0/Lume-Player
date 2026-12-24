import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'diary.dart';
import 'dock.dart';
import 'library.dart';
import 'player.dart';
import 'theme.dart';
import 'widgets.dart';

class DiagnosisScreen extends StatefulWidget {
  const DiagnosisScreen({super.key, required this.player});

  final LumePlayer player;

  @override
  State<DiagnosisScreen> createState() => _DiagnosisScreenState();
}

class _DiagnosisScreenState extends State<DiagnosisScreen> {
  String _report = 'Lendo…';
  Map<String, Object?> _engine = const {};

  @override
  void initState() {
    super.initState();
    _refresh();
  }

  Future<void> _refresh() async {
    String text;
    try {
      text = await Library.report();
    } catch (e) {
      text = 'Não consegui ler o registro do Android: $e';
    }
    final engine = await widget.player.engine();
    if (!mounted) return;
    setState(() {
      _report = text;
      _engine = engine;
    });
  }

  String _engineText(Map<String, Object?> e) => e['active'] == true
      ? '${e['codec']} ${e['bits']} bits, ${e['rate']} Hz, saída ${e['output']}${e['api'] == null ? '' : ' por ${e['api']}'}${e['float'] == true ? ' em 32 bits' : ''}, ${e['underruns']} falhas de som'
      : 'parado, saída ${e['output'] ?? '?'}';

  String get _all => [
        'MOTOR LUME\n${_engineText(_engine)}',
        _report.trim(),
        'FLUIDEZ (rolagem ${Lab.looseScroll.value ? 'solta' : 'do Android'})\n${Smooth.summary}',
        'AGORA\n${Diary.lines.join('\n')}',
        if (Diary.before.isNotEmpty) 'ANTES DE FECHAR\n${Diary.before.join('\n')}',
      ].join('\n\n');

  Future<void> _markGlitch() async {
    final player = widget.player;
    final e = await player.engine();
    Diary.note('PICOTOU: ${player.current?.song.format ?? 'nada tocando'}, ${_engineText(e)}, posição ${player.position.inSeconds} s');
    _engine = e;
    if (!mounted) return;
    setState(() {});
    say(context, 'Anotado.');
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return SafeArea(
      bottom: false,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          PageHeader(
            'Diagnóstico',
            trailing: TextAction('Copiar', () async {
              await Clipboard.setData(ClipboardData(text: _all));
              if (context.mounted) say(context, 'Copiado. É só colar na conversa.');
            }, color: c.accentOnBg),
          ),
          ValueListenableBuilder(
            valueListenable: Lab.looseScroll,
            builder: (context, loose, _) => MergeSemantics(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(20, 14, 20, 0),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text('Rolagem solta', style: c.body),
                          Text('Desliza mais e quica nas pontas. Desligada, imita o Android.', style: c.tiny),
                        ],
                      ),
                    ),
                    Switch(
                      value: loose,
                      activeTrackColor: c.accent,
                      activeThumbColor: c.accentInk,
                      inactiveTrackColor: c.surface3,
                      inactiveThumbColor: c.muted,
                      trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
                      onChanged: (on) {
                        Lab.looseScroll.value = on;
                        Smooth.reset();
                        Library.setLooseScroll(on);
                        setState(() {});
                      },
                    ),
                  ],
                ),
              ),
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(20, 12, 20, 12),
            child: Row(
              spacing: 8,
              children: [
                MainAction('Picotou agora', null, _markGlitch),
                TextAction('Zerar medição', () => setState(Smooth.reset)),
              ],
            ),
          ),
          SizedBox(height: 1, child: ColoredBox(color: c.line)),
          Expanded(
            child: SingleChildScrollView(
              padding: EdgeInsets.fromLTRB(20, 16, 20, Dock.space(context)),
              child: Text(_all, style: c.small.copyWith(color: c.soft, height: 1.5)),
            ),
          ),
        ],
      ),
    );
  }
}
