import 'dart:io';
import 'dart:typed_data';

import 'package:flutter/material.dart';

import 'art.dart';
import 'icons.dart';
import 'library.dart';
import 'song.dart';
import 'theme.dart';

/// A capa de uma playlist: a foto escolhida ou um mosaico das primeiras músicas.
class PlaylistCover extends StatefulWidget {
  const PlaylistCover({super.key, required this.songs, this.file, this.radius = 8});

  final List<Song> songs;
  final String? file;
  final double radius;

  @override
  State<PlaylistCover> createState() => _PlaylistCoverState();
}

class _PlaylistCoverState extends State<PlaylistCover> {
  static const _px = 264;
  Uint8List? _bytes;
  String _key = '';

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(PlaylistCover old) {
    super.didUpdateWidget(old);
    _load();
  }

  /// O mosaico antigo fica até o novo chegar.
  Future<void> _load() async {
    if (widget.file != null) return;
    final key = Library.mosaicKey(widget.songs);
    if (key == _key) return;
    _key = key;
    if (widget.songs.isEmpty) {
      _bytes = null;
      return;
    }
    final bytes = await Library.smallMosaic(widget.songs);
    if (mounted && key == _key) setState(() => _bytes = bytes);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final songs = widget.songs;
    final spare = Container(
      decoration: BoxDecoration(color: c.surface2, gradient: songs.isEmpty ? null : spareGradient(songs.first)),
      child: Center(child: Drawn(songs.isEmpty ? Glyphs.playlist : Glyphs.note, size: 22, color: songs.isEmpty ? c.muted : Colors.white.withValues(alpha: 0.55))),
    );
    final ImageProvider? image = widget.file != null ? FileImage(File(widget.file!)) : _bytes != null ? MemoryImage(_bytes!) : null;
    return ClipRRect(
      borderRadius: BorderRadius.circular(widget.radius),
      child: AnimatedSwitcher(
        duration: const Duration(milliseconds: 220),
        layoutBuilder: (now, before) => Stack(fit: StackFit.expand, children: [...before, ?now]),
        child: image == null
            ? SizedBox.expand(key: ValueKey(songs.isEmpty), child: spare)
            : Image(
                key: ValueKey(image),
                image: ResizeImage(image, width: _px),
                fit: BoxFit.cover,
                gaplessPlayback: true,
                excludeFromSemantics: true,
                errorBuilder: (_, _, _) => spare,
              ),
      ),
    );
  }
}
