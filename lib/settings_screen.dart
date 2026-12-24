import 'package:flutter/material.dart';

import 'diagnosis_screen.dart';
import 'dock.dart';
import 'icons.dart';
import 'look.dart';
import 'lyrics.dart';
import 'lyrics_settings.dart';
import 'player.dart';
import 'rest.dart';
import 'shell.dart';
import 'song.dart';
import 'song_store.dart';
import 'theme.dart';
import 'widgets.dart';

/// Ajustes desta versão de teste: só o que muda a aparência, as letras, a biblioteca e o Diagnóstico.
class SettingsScreen extends StatelessWidget {
  const SettingsScreen({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final look = Look.now;
    Widget group(String text) => Padding(padding: const EdgeInsets.fromLTRB(20, 26, 20, 10), child: Text(text, style: c.button));
    Widget note(String text) => Padding(padding: const EdgeInsets.fromLTRB(24, 10, 24, 0), child: Text(text, style: c.tiny.copyWith(height: 1.45)));
    return SafeArea(
      bottom: false,
      child: ListView(
        padding: EdgeInsets.only(bottom: Dock.space(context)),
        children: [
          const PageHeader('Ajustes'),
          group('Tema'),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20),
            child: Row(
              spacing: 10,
              children: [for (final t in LumeTheme.values) Expanded(child: _ThemeCard(t, on: t == look.theme, onTap: () => look.change(theme: t)))],
            ),
          ),
          note('Muda o fundo, os cartões e o texto. O player, as letras e a fila ficam sempre escuros, por cima da capa.'),
          group('Cor de destaque'),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                for (final (i, color) in accentChoices.indexed)
                  Semantics(
                    selected: color == look.accent,
                    child: Tap(
                      onTap: () => look.change(accent: color),
                      label: 'Cor de destaque ${i + 1}',
                      color: color,
                      child: Container(
                        width: 40,
                        height: 40,
                        decoration: BoxDecoration(borderRadius: Corner.control, border: color == look.accent ? Border.all(width: 3, color: c.text) : null),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          note('Botões, chaves, barra de progresso e abas ativas usam essa cor. O lilás é o padrão.'),
          group('Letras'),
          ValueListenableBuilder(
            valueListenable: LyricsLink.config,
            builder: (context, cfg, _) => _Row(Glyphs.lyrics, 'Letras', cfg.summary, () => Shell.of(context).openPage('letras', const LyricsSettings())),
          ),
          group('Player'),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20),
            child: DecoratedBox(
              decoration: BoxDecoration(color: c.surface, borderRadius: Corner.card, border: c.light ? Border.all(color: c.line) : null),
              child: Column(
                children: [
                  ValueListenableBuilder(
                    valueListenable: Rest.auto,
                    builder: (context, on, _) => SwitchRow('Descanso automático', 'Depois de 8 segundos sem toque', on, Rest.setAuto),
                  ),
                  ValueListenableBuilder(
                    valueListenable: Rest.amoled,
                    builder: (context, on, _) => SwitchRow('Descanso para tela AMOLED', 'Fundo preto, que escurece e muda de lugar', on, Rest.setAmoled),
                  ),
                ],
              ),
            ),
          ),
          note('No descanso ficam só a capa, o nome, a barra e o verso, e a tela não apaga enquanto a música toca. Desligado, só a lua do player entra nele.\n\nNo jeito AMOLED, os pontos pretos ficam apagados e nada fica muito tempo no mesmo lugar, para poupar bateria e a tela. Em tela LCD não faz diferença.'),
          group('Biblioteca'),
          ListenableBuilder(
            listenable: store,
            builder: (context, _) => _Row(Glyphs.refresh, 'Procurar músicas de novo', plural(store.songs.length, 'música', 'músicas'), store.load),
          ),
          group('Teste'),
          _Row(Glyphs.wave, 'Diagnóstico', 'Fluidez, motor e registro do app', () => Shell.of(context).openPage('diagnostico', DiagnosisScreen(player: player))),
        ],
      ),
    );
  }
}

class _ThemeCard extends StatelessWidget {
  const _ThemeCard(this.theme, {required this.on, required this.onTap});

  final LumeTheme theme;
  final bool on;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final its = Palette(theme, accentChoices.first);
    Widget bar(Color color, {double? width}) => Container(width: width, height: 10, decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(5)));
    return Semantics(
      selected: on,
      child: Tap(
        onTap: onTap,
        label: theme.label,
        color: c.surface,
        radius: Corner.card,
        child: Container(
          padding: const EdgeInsets.all(10),
          decoration: BoxDecoration(borderRadius: Corner.card, border: Border.all(width: 2, color: on ? c.accent : Colors.transparent)),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                height: 44,
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(color: its.bg, borderRadius: Corner.segmentItem),
                child: Stack(
                  children: [
                    FractionallySizedBox(widthFactor: 0.7, child: bar(its.surface2)),
                    Align(alignment: Alignment.bottomRight, child: bar(its.accent, width: 10)),
                  ],
                ),
              ),
              const SizedBox(height: 8),
              Text(theme.label, style: c.small.copyWith(color: c.text)),
            ],
          ),
        ),
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.glyph, this.title, this.subtitle, this.onTap);

  final Glyph glyph;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 20),
      child: Tap(
        onTap: onTap,
        label: '$title. $subtitle',
        color: c.surface,
        radius: Corner.card,
        child: Container(
          constraints: const BoxConstraints(minHeight: 64),
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
          decoration: BoxDecoration(borderRadius: Corner.card, border: c.light ? Border.all(color: c.line) : null),
          child: Row(
            children: [
              Drawn(glyph, size: 22, color: c.soft),
              const SizedBox(width: 14),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [Text(title, style: c.body), Text(subtitle, style: c.tiny)]),
              ),
              Drawn(Glyphs.chevronRight, size: 18, color: c.faint),
            ],
          ),
        ),
      ),
    );
  }
}
