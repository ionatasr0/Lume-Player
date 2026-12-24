import 'dart:io';
import 'dart:math';

import 'package:flutter/material.dart';

import 'library.dart';
import 'menu.dart';
import 'pictures.dart';
import 'player.dart';
import 'shell.dart';
import 'shelves.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// Álbum na parede da Coleção, com a etiqueta "Tocando" no álbum da música atual.
class WallTile extends StatelessWidget {
  const WallTile({super.key, required this.player, required this.album});

  final LumePlayer player;
  final Album album;

  static double textHeight(BuildContext context) => 9 + lineHeight(context, context.c.body.copyWith(fontSize: 14)) + lineHeight(context, context.c.tiny);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Tap(
      onTap: () => Shell.of(context).openAlbum(album.id),
      onLongPress: () => pageMenu(context, albumPicture(Shell.of(context), album)),
      press: 0.96,
      ripple: false,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          AspectRatio(
            aspectRatio: 1,
            child: Stack(
              fit: StackFit.expand,
              children: [
                Cover(album.songs.first, px: Library.tile, radius: 12),
                Positioned(
                  top: 10,
                  right: 10,
                  child: ValueListenableBuilder(
                    valueListenable: player.nowId,
                    builder: (context, _, _) => AnimatedSwitcher(
                      duration: const Duration(milliseconds: 220),
                      transitionBuilder: (child, animation) => FadeTransition(opacity: animation, child: ScaleTransition(scale: animation, child: child)),
                      child: player.current?.song.albumId == album.id ? PlayingBadge(player: player) : const SizedBox.shrink(),
                    ),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 9),
          Text(album.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body.copyWith(fontSize: 14)),
          Text(album.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny),
        ],
      ),
    );
  }
}

/// Artista na parede: foto redonda (a capa do álbum mais novo), nome e quantas músicas.
class ArtistTile extends StatelessWidget {
  const ArtistTile({super.key, required this.artist});

  final Artist artist;

  static double textHeight(BuildContext context) => 8 + lineHeight(context, context.c.body.copyWith(fontSize: 13)) + lineHeight(context, context.c.tiny);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Tap(
      onTap: () => Shell.of(context).openArtist(artist.name),
      onLongPress: () => pageMenu(context, artistPicture(Shell.of(context), artist)),
      press: 0.96,
      ripple: false,
      child: Column(
        children: [
          AspectRatio(aspectRatio: 1, child: ArtistPhoto(artist)),
          const SizedBox(height: 8),
          Text(artist.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body.copyWith(fontSize: 13)),
          Text(plural(artist.songs.length, 'música', 'músicas'), maxLines: 1, style: c.tiny),
        ],
      ),
    );
  }
}

/// A foto escolhida; sem ela, a capa do álbum mais novo.
class ArtistPhoto extends StatelessWidget {
  const ArtistPhoto(this.artist, {super.key});

  final Artist artist;

  @override
  Widget build(BuildContext context) {
    final cover = Cover(artist.face, px: Library.tile, radius: 999);
    final photo = artist.photo;
    return photo == null
        ? cover
        : ClipOval(child: Image.file(File(photo), fit: BoxFit.cover, width: double.infinity, height: double.infinity, cacheWidth: Library.tile, gaplessPlayback: true, excludeFromSemantics: true, frameBuilder: (_, child, frame, _) => frame == null ? cover : child, errorBuilder: (_, _, _) => cover));
  }
}

/// Álbuns que rolam de lado (na busca e na tela do artista).
class AlbumStrip extends StatelessWidget {
  const AlbumStrip(this.albums, {super.key, required this.width});

  final List<Album> albums;
  final double width;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return SizedBox(
      height: width + 10 + lineHeight(context, c.body) + lineHeight(context, c.small),
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 20),
        itemCount: albums.length,
        separatorBuilder: (_, _) => const SizedBox(width: 12),
        itemBuilder: (context, i) {
          final a = albums[i];
          return SizedBox(
            width: width,
            child: Tap(
              onTap: () => Shell.of(context).openAlbum(a.id),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  SizedBox.square(dimension: width, child: Cover(a.songs.first, px: Library.tile, radius: 12)),
                  const SizedBox(height: 10),
                  Text(a.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                  Text(a.year > 0 ? '${a.artist} · ${a.year}' : a.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small),
                ],
              ),
            ),
          );
        },
      ),
    );
  }
}

/// Etiqueta com três barrinhas que pulam enquanto a música toca.
class PlayingBadge extends StatefulWidget {
  const PlayingBadge({super.key, required this.player});

  final LumePlayer player;

  @override
  State<PlayingBadge> createState() => _PlayingBadgeState();
}

class _PlayingBadgeState extends State<PlayingBadge> with SingleTickerProviderStateMixin {
  late final _bars = AnimationController(vsync: this, duration: const Duration(milliseconds: 900));
  late final _tab = Shell.of(context).tab;

  @override
  void initState() {
    super.initState();
    widget.player.addListener(_arrange);
    _tab.addListener(_arrange);
    _arrange();
  }

  /// A Coleção fica montada ao lado das outras abas: fora da vista, as barrinhas param.
  void _arrange() {
    final run = widget.player.playing && _tab.value == LumeTab.colecao;
    if (run == _bars.isAnimating) return;
    run ? _bars.repeat() : _bars.stop();
    setState(() {});
  }

  @override
  void dispose() {
    widget.player.removeListener(_arrange);
    _tab.removeListener(_arrange);
    _bars.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return RepaintBoundary(
      child: Container(
        height: 28,
        padding: const EdgeInsets.symmetric(horizontal: 10),
        decoration: BoxDecoration(color: c.accent, borderRadius: BorderRadius.circular(8)),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            CustomPaint(size: const Size(10, 11), painter: _BarsPainter(_bars, moving: _bars.isAnimating, color: c.accentInk)),
            const SizedBox(width: 6),
            Text('Tocando', style: c.button.weight(800).copyWith(fontSize: 11, color: c.accentInk)),
          ],
        ),
      ),
    );
  }
}

class _BarsPainter extends CustomPainter {
  _BarsPainter(this.run, {required this.moving, required this.color}) : super(repaint: run);

  final Animation<double> run;
  final bool moving;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()..color = color;
    for (var i = 0; i < 3; i++) {
      final h = size.height * (moving ? 0.3 + 0.7 * sin((run.value + i * 0.33) * pi).abs() : 0.45);
      canvas.drawRect(Rect.fromLTWH(i * 4, size.height - h, 2, h), paint);
    }
  }

  @override
  bool shouldRepaint(_BarsPainter old) => old.moving != moving || old.color != color;
}
