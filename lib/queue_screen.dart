import 'package:flutter/material.dart';

import 'art.dart';
import 'icons.dart';
import 'landscape.dart';
import 'player.dart';
import 'queue_list.dart';
import 'slide.dart';
import 'song.dart';
import 'theme.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

/// A fila: tocando agora e "A seguir", com arrastar para mudar a ordem.
class QueueScreen extends StatefulWidget {
  const QueueScreen({super.key, required this.player, required this.slide});

  final LumePlayer player;
  final Slide slide;

  @override
  State<QueueScreen> createState() => _QueueScreenState();
}

class _QueueScreenState extends State<QueueScreen> {
  LumePlayer get player => widget.player;
  Slide get slide => widget.slide;

  final _drag = ValueNotifier(QueueDrag.none);

  @override
  void dispose() {
    _drag.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Material(
        color: Colors.black,
        child: ListenableBuilder(
          listenable: Listenable.merge([player, slide]),
          // Fechada, não monta nada: uma fila de mil faixas não pesa em quem está na lista.
          builder: (context, _) => player.current == null || !slide.shown ? const SizedBox.expand() : _content(context, player.current!.song),
        ),
      );

  Widget _content(BuildContext context, Song now) {
    final c = context.c;
    final upcoming = player.upcoming;
    final total = Duration(milliseconds: upcoming.fold(0, (sum, e) => sum + e.song.durationMs));
    final padding = MediaQuery.viewPaddingOf(context);
    final wide = landscape(context);
    final top = [
              DragDown(
                slide: slide,
                child: Padding(
                  padding: const EdgeInsets.only(top: 10, bottom: 14),
                  child: Row(
                    children: [
                      SizedBox(width: 88, child: Align(alignment: Alignment.centerLeft, child: Btn(Glyphs.chevronDown, 'Voltar ao player', slide.close, iconSize: 22))),
                      Expanded(child: Text('Fila', textAlign: TextAlign.center, style: c.title.copyWith(fontSize: 26))),
                      SizedBox(
                        width: 88,
                        child: Align(
                          alignment: Alignment.centerRight,
                          child: Tap(
                            onTap: upcoming.isEmpty ? null : player.clearUpcoming,
                            label: 'Tirar da fila as músicas que vêm a seguir',
                            color: Colors.white.withValues(alpha: 0.08),
                            child: SizedBox(
                              height: 44,
                              child: Padding(
                                padding: const EdgeInsets.symmetric(horizontal: 16),
                                child: Center(widthFactor: 1, child: Text('Limpar', style: c.button.copyWith(fontSize: 13, color: upcoming.isEmpty ? c.faint : c.text))),
                              ),
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              _nowCard(c, now),
              Padding(
                padding: const EdgeInsets.only(top: 18, bottom: 6),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text('A seguir', style: c.title.copyWith(fontSize: 21)),
                          Text(
                            [if (player.origin.isNotEmpty) 'de ${player.origin}', plural(upcoming.length, 'faixa', 'faixas'), if (total > Duration.zero) long(total)].join(' · '),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: c.tiny,
                          ),
                        ],
                      ),
                    ),
                    _toggle(c, Glyphs.shuffle, 'Aleatório', player.shuffled, player.toggleShuffle),
                    const SizedBox(width: 8),
                    _toggle(
                      c,
                      player.loop == Loop.one ? Glyphs.repeatOne : Glyphs.repeat,
                      player.loop == Loop.one ? 'Repetir faixa' : 'Repetir fila',
                      player.loop != Loop.off,
                      player.cycleRepeat,
                    ),
                  ],
                ),
              ),
              if (upcoming.length > 1)
                Padding(
                  padding: const EdgeInsets.only(bottom: 6),
                  child: Text.rich(
                    TextSpan(
                      children: [
                        const TextSpan(text: 'Segure '),
                        WidgetSpan(alignment: PlaceholderAlignment.middle, child: Drawn(Glyphs.grip, size: 14, color: c.muted)),
                        const TextSpan(text: ' e arraste para mudar a ordem, ou até Tocando agora para tocar na hora. Toque longo: tocar a seguir.'),
                      ],
                    ),
                    style: c.tiny,
                  ),
                ),
    ];
    final list = upcoming.isEmpty
                    ? Padding(
                        padding: const EdgeInsets.only(top: 24),
                        child: Text('A fila está vazia. Use “A seguir” ou “Fila” no menu ⋮ de qualquer música.', style: c.small.copyWith(height: 1.5)),
                      )
                    : Rolling(
                        builder: (context, physics) => QueueList(player: player, entries: upcoming, drag: _drag, physics: physics, bottom: padding.bottom + 24, beside: wide),
                      );
    return Stack(
      fit: StackFit.expand,
      children: [
        RepaintBoundary(
          child: Stack(
            fit: StackFit.expand,
            children: [
              ClipRect(child: Transform.scale(scale: 1.35, child: ArtFader(song: now, load: Artwork.backdrop, duration: const Duration(milliseconds: 600), solid: true))),
              const DecoratedBox(
                decoration: BoxDecoration(
                  gradient: LinearGradient(
                    begin: Alignment.topCenter,
                    end: Alignment.bottomCenter,
                    stops: [0, 0.4, 1],
                    colors: [Color(0xB30B0B0A), Color(0xEB0B0B0A), Color(0xFF000000)],
                  ),
                ),
              ),
            ],
          ),
        ),
        Sides(
          child: Padding(
            padding: EdgeInsets.fromLTRB(16, padding.top, 16, 0),
            // Deitado, a lista fica ao lado do que toca agora, com a altura toda para ela.
            child: wide
                ? Row(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Expanded(flex: 9, child: SingleChildScrollView(padding: EdgeInsets.only(bottom: padding.bottom + 12), child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: top))),
                      const SizedBox(width: 20),
                      Expanded(flex: 11, child: Padding(padding: const EdgeInsets.only(top: 10), child: list)),
                    ],
                  )
                : Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [...top, Expanded(child: list)]),
          ),
        ),
      ],
    );
  }

  /// Também recebe a música arrastada da lista: solta aqui, ela toca na hora.
  Widget _nowCard(Palette c, Song now) => ValueListenableBuilder(
        valueListenable: _drag,
        builder: (context, drag, _) {
          final hot = drag == QueueDrag.hot;
          final waiting = drag == QueueDrag.dragging;
          return AnimatedScale(
            scale: hot ? 1.02 : 1,
            duration: const Duration(milliseconds: 160),
            child: AnimatedContainer(
              duration: const Duration(milliseconds: 160),
              constraints: const BoxConstraints(minHeight: 88),
              padding: const EdgeInsets.fromLTRB(12, 0, 16, 0),
              decoration: BoxDecoration(
                color: hot ? c.accent.withValues(alpha: 0.16) : Colors.white.withValues(alpha: 0.12),
                borderRadius: Corner.card,
                border: Border.all(color: hot ? c.accent : Colors.white.withValues(alpha: waiting ? 0.25 : 0)),
              ),
              child: Row(
                children: [
                  SizedBox.square(dimension: 62, child: Cover(now, px: 320)),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          hot ? 'Solte para tocar agora' : waiting ? 'Arraste até aqui' : 'Tocando agora',
                          style: c.tiny.copyWith(fontSize: 11, color: waiting ? Colors.white.withValues(alpha: 0.78) : c.accent),
                        ),
                        Text(now.title, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.cardTitle),
                        Text(now.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small.copyWith(color: Colors.white.withValues(alpha: 0.78))),
                      ],
                    ),
                  ),
                  Drawn(player.playing ? Glyphs.wave : Glyphs.pause, size: 20, color: c.accent),
                ],
              ),
            ),
          );
        },
      );

  Widget _toggle(Palette c, Glyph glyph, String label, bool on, VoidCallback tap) =>
      Btn(glyph, label, tap, color: on ? c.accent : c.soft, bg: on ? c.accent.withValues(alpha: 0.18) : Colors.white.withValues(alpha: 0.08), iconSize: 18);
}
