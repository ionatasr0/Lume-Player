import 'package:flutter/material.dart';

import 'icons.dart';
import 'library.dart';
import 'menu.dart';
import 'player.dart';
import 'song.dart';
import 'song_drag.dart';
import 'theme.dart';
import 'widgets.dart';

/// Acende [builder] de 0 a 1 quando [song] é a que está tocando. Só estas linhas mudam na troca de faixa.
class Playing extends StatelessWidget {
  const Playing({super.key, required this.player, required this.song, this.child, required this.builder});

  final LumePlayer player;
  final Song song;
  final Widget? child;
  final ValueWidgetBuilder<double> builder;

  @override
  Widget build(BuildContext context) => ValueListenableBuilder(
        valueListenable: player.nowId,
        child: child,
        builder: (context, id, child) => TweenAnimationBuilder(
          tween: Tween<double>(end: id == song.id ? 1 : 0),
          duration: const Duration(milliseconds: 220),
          child: child,
          builder: builder,
        ),
      );
}

/// Linha de música. Tocar toca a partir dela; segurar ou ⋮ abre as opções; segurar e arrastar leva para
/// uma playlist ou outra pasta.
class SongRow extends StatelessWidget {
  const SongRow({super.key, required this.player, required this.song, required this.onTap, this.number, this.extra});

  final LumePlayer player;
  final Song song;
  final VoidCallback onTap;

  /// Nos álbuns: o número no lugar da capa, e sem repetir o artista.
  final int? number;

  /// O que só vale nesta lista (tirar da playlist), no fim do menu.
  final List<PageAction> Function(Song)? extra;

  static double heightOf(BuildContext context, {bool numbered = false}) {
    final lines = lineHeight(context, context.c.body) + lineHeight(context, context.c.tiny);
    final least = numbered ? 44.0 : 46.0;
    return (lines > least ? lines : least) + (numbered ? 16 : 12);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    const corner = BorderRadius.all(Radius.circular(16));
    BuildContext? dots;
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: Playing(
        player: player,
        song: song,
        builder: (context, on, child) => DecoratedBox(
          decoration: BoxDecoration(color: c.line.withValues(alpha: c.line.a * on), borderRadius: corner),
          child: child,
        ),
        child: SongHold(
          song: song,
          onHold: () => trackMenu(dots!, player, song, extra: extra?.call(song) ?? const []),
          child: Tap(
          onTap: onTap,
          radius: corner,
          child: Padding(
            padding: const EdgeInsets.only(left: 8),
            child: Row(
              children: [
                if (number == null)
                  SizedBox.square(dimension: 46, child: Cover(song))
                else
                  Playing(
                    player: player,
                    song: song,
                    builder: (context, on, _) =>
                        SizedBox(width: 28, child: Text('$number', maxLines: 1, softWrap: false, style: c.small.copyWith(color: Color.lerp(c.muted, c.accentOnBg, on)))),
                  ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.center,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Playing(
                        player: player,
                        song: song,
                        builder: (context, on, _) => Text(
                          song.title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: on == 0 ? c.body : c.body.copyWith(color: Color.lerp(c.text, c.accentOnBg, on)),
                        ),
                      ),
                      Text([if (number == null) song.artist, clock(Duration(milliseconds: song.durationMs))].join(' · '), maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
                    ],
                  ),
                ),
                if (song.format.isNotEmpty) Padding(padding: const EdgeInsets.only(left: 8), child: Text(song.shownFormat, style: c.tiny)),
                Builder(
                  builder: (context) {
                    dots = context;
                    return Tap(
                      onTap: () => trackMenu(context, player, song, extra: extra?.call(song) ?? const []),
                      label: 'Opções de ${song.title}',
                      radius: const BorderRadius.all(Radius.circular(22)),
                      child: SizedBox.square(dimension: 44, child: Center(child: Drawn(Glyphs.moreVert, size: 18, color: c.muted))),
                    );
                  },
                ),
              ],
            ),
          ),
        ),
        ),
      ),
    );
  }
}

/// Faixa em grade: capa, título e artista. Segurar abre as opções.
class SongTile extends StatelessWidget {
  const SongTile({super.key, required this.player, required this.song, required this.small, required this.onTap, this.extra});

  final LumePlayer player;
  final Song song;

  /// Quatro por linha: letra e cantos menores.
  final bool small;
  final VoidCallback onTap;
  final List<PageAction> Function(Song)? extra;

  /// Altura além da capa.
  static double textHeight(BuildContext context, {required bool small}) =>
      8 + lineHeight(context, _title(context.c, small: small)) + lineHeight(context, context.c.tiny);

  static TextStyle _title(Palette c, {required bool small}) => c.body.copyWith(fontSize: small ? 12 : 14);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final title = _title(c, small: small);
    return SongHold(
      song: song,
      square: true,
      onHold: () => trackMenu(context, player, song, extra: extra?.call(song) ?? const []),
      child: Tap(
      onTap: onTap,
      press: 0.96,
      ripple: false,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          AspectRatio(aspectRatio: 1, child: Cover(song, px: Library.tile, radius: small ? 8 : 12)),
          const SizedBox(height: 8),
          Playing(
            player: player,
            song: song,
            builder: (context, on, _) => Text(
              song.title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: on == 0 ? title : title.copyWith(color: Color.lerp(c.text, c.accentOnBg, on)),
            ),
          ),
          Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
        ],
      ),
      ),
    );
  }
}
