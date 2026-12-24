import 'package:flutter/material.dart';

import 'dock.dart';
import 'lyrics.dart';
import 'theme.dart';
import 'widgets.dart';

/// Ajustes › Letras.
class LyricsSettings extends StatefulWidget {
  const LyricsSettings({super.key});

  @override
  State<LyricsSettings> createState() => _LyricsSettingsState();
}

class _LyricsSettingsState extends State<LyricsSettings> {
  late var _saved = LyricsLink.saved();

  Future<void> _clear() async {
    await LyricsLink.clearSaved();
    if (mounted) setState(() => _saved = LyricsLink.saved());
  }

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: LyricsLink.config,
        builder: (context, cfg, _) {
          final c = context.c;
          Widget group(String text) => Padding(padding: const EdgeInsets.fromLTRB(20, 26, 20, 10), child: Text(text, style: c.button));
          return SafeArea(
            bottom: false,
            child: ListView(
              padding: EdgeInsets.only(bottom: Dock.space(context)),
              children: [
                const PageHeader('Letras'),
                Padding(padding: const EdgeInsets.fromLTRB(20, 20, 20, 0), child: _Preview(cfg)),
                group('Letras ao vivo'),
                SettingsGroup([
                  SwitchRow('Mostrar letras sincronizadas', 'A letra acompanha a música no player', cfg.synced, (v) => LyricsLink.save(cfg.change(synced: v))),
                  SwitchRow(
                    'Palavra por palavra quando disponível',
                    'Se a letra não tiver tempo por palavra, mostra linha por linha',
                    cfg.word,
                    cfg.synced ? (v) => LyricsLink.save(cfg.change(word: v)) : null,
                  ),
                ]),
                group('Tamanho do texto'),
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 20),
                  child: Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      for (final s in LyricsSize.values)
                        Semantics(
                          selected: s == cfg.size,
                          child: Pill(s.label, null, () => LyricsLink.save(cfg.change(size: s)), bg: s == cfg.size ? c.accent : c.surface2, ink: s == cfg.size ? c.accentInk : c.text, height: 44),
                        ),
                    ],
                  ),
                ),
                group('Onde buscar, nesta ordem'),
                SettingsGroup([
                  SwitchRow(
                    '1. Buscar online',
                    'Com internet, vem primeiro (Better Lyrics, depois LRCLIB). Sem internet, usa a cópia salva e depois o arquivo',
                    cfg.online,
                    (v) => LyricsLink.save(cfg.change(online: v)),
                  ),
                  SwitchRow('2. Arquivo .lrc ou .ttml', 'Com o mesmo nome, na pasta da música', cfg.files, (v) => LyricsLink.save(cfg.change(files: v))),
                  SwitchRow('3. Letra dentro do arquivo', 'Tags do MP3, FLAC e M4A. O arquivo nunca é alterado', cfg.embedded, (v) => LyricsLink.save(cfg.change(embedded: v))),
                ]),
                FutureBuilder(
                  future: _saved,
                  builder: (context, saved) => saved.data?.status == null
                      ? const SizedBox.shrink()
                      : Padding(padding: const EdgeInsets.fromLTRB(24, 10, 24, 0), child: Text('Última busca de letra cantada: ${saved.data!.status}', style: c.tiny)),
                ),
                group('Rede e privacidade'),
                SettingsGroup([
                  SwitchRow('Permitir acesso à rede', 'Só para buscar letras (Better Lyrics e LRCLIB). Desligado, nada sai do aparelho.', cfg.network, LyricsLink.allowNetwork),
                  SwitchRow('Guardar letras no aparelho', 'As letras da internet ficam salvas para ver sem rede', cfg.save, (v) => LyricsLink.save(cfg.change(save: v))),
                ]),
                FutureBuilder(
                  future: _saved,
                  builder: (context, saved) => (saved.data?.count ?? 0) == 0
                      ? const SizedBox.shrink()
                      : Padding(
                          padding: const EdgeInsets.fromLTRB(20, 14, 20, 0),
                          child: Align(alignment: Alignment.centerLeft, child: Pill('Apagar letras salvas (${saved.data!.count})', null, _clear, bg: c.surface3, ink: c.text, height: 46)),
                        ),
                ),
              ],
            ),
          );
        },
      );
}

/// Muda na hora com os ajustes.
class _Preview extends StatelessWidget {
  const _Preview(this.cfg);

  static const _words = ['Que ', 'a ', 'noite ', 'é ', 'curta ', 'pra ', 'quem ', 'sabe ', 'escutar'];
  final LyricsConfig cfg;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final karaoke = cfg.synced && cfg.word;
    return Container(
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(color: c.surface, borderRadius: Corner.card, border: c.light ? Border.all(color: c.line) : null),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Prévia, ${!cfg.synced ? 'texto fixo' : karaoke ? 'palavra por palavra' : 'linha por linha'}', style: c.small),
          const SizedBox(height: 10),
          Text.rich(
            TextSpan(
              children: [
                for (final (i, w) in _words.indexed)
                  TextSpan(
                    text: w,
                    style: TextStyle(
                      color: !karaoke || i < 4
                          ? c.text
                          : i == 4
                              ? c.accentOnBg
                              : c.text.withValues(alpha: 0.42),
                    ),
                  ),
              ],
            ),
            style: c.title.weight(700).copyWith(fontSize: cfg.size.points, height: 1.3),
          ),
          const SizedBox(height: 10),
          Text(
            !cfg.synced
                ? 'A letra aparece inteira, sem acompanhar a música.'
                : karaoke
                    ? 'Quando a letra não tiver tempo por palavra, o Lume usa linha por linha.'
                    : 'A linha inteira acende quando começa a ser cantada.',
            style: c.tiny,
          ),
        ],
      ),
    );
  }
}

/// Um cartão com linhas separadas por um fio.
class SettingsGroup extends StatelessWidget {
  const SettingsGroup(this.rows, {super.key});

  final List<Widget> rows;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 20),
      decoration: BoxDecoration(color: c.surface, borderRadius: Corner.card, border: c.light ? Border.all(color: c.line) : null),
      child: Column(
        children: [
          for (final (i, row) in rows.indexed) ...[if (i > 0) Container(height: 1, margin: const EdgeInsets.symmetric(horizontal: 16), color: c.line), row],
        ],
      ),
    );
  }
}

/// Título, explicação e uma chave. A linha inteira responde ao toque. Sem [onChange], fica apagada.
class SwitchRow extends StatelessWidget {
  const SwitchRow(this.title, this.subtitle, this.on, this.onChange, {super.key});

  final String title;
  final String subtitle;
  final bool on;
  final ValueChanged<bool>? onChange;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final change = onChange;
    return MergeSemantics(
      child: Tap(
        onTap: change == null ? null : () => change(!on),
        child: Opacity(
          opacity: change == null ? 0.45 : 1,
          child: Container(
            constraints: const BoxConstraints(minHeight: 64),
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            child: Row(
              children: [
                Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [Text(title, style: c.body), Text(subtitle, style: c.tiny)])),
                const SizedBox(width: 12),
                Switch(
                  value: on,
                  onChanged: change,
                  activeTrackColor: c.accent,
                  activeThumbColor: c.accentInk,
                  inactiveTrackColor: c.surface3,
                  inactiveThumbColor: c.muted,
                  trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
