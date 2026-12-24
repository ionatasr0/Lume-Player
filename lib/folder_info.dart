import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'folders_tab.dart';
import 'icons.dart';
import 'library.dart';
import 'player.dart';
import 'sheet.dart';
import 'shelves.dart';
import 'song.dart';
import 'song_store.dart';
import 'theme.dart';
import 'widgets.dart';

/// Detalhes da pasta: onde ela está, quanto ocupa e o que tem dentro.
void showFolderInfo(BuildContext context, LumePlayer player, SongStore store, Folder folder) => openSheet(context, _FolderInfo(player: player, store: store, folder: folder));

class _FolderInfo extends StatefulWidget {
  const _FolderInfo({required this.player, required this.store, required this.folder});

  final LumePlayer player;
  final SongStore store;
  final Folder folder;

  @override
  State<_FolderInfo> createState() => _FolderInfoState();
}

class _FolderInfoState extends State<_FolderInfo> {
  static const _card = Color(0xFF0E0E0D);
  static const _cardText = Color(0xFFF4F2EC);
  static const _cardSoft = Color(0xFFA3A39C);

  late final _disk = Library.folderInfo(widget.folder);

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final folder = widget.folder;
    final songs = folder.songs;
    final bytes = songs.fold(0, (sum, s) => sum + s.bytes);
    final formats = <String, int>{};
    for (final s in songs) {
      formats[s.format] = (formats[s.format] ?? 0) + 1;
    }
    final byCount = formats.entries.toList()..sort((a, b) => b.value.compareTo(a.value));
    final lossless = songs.where((s) => s.lossless).length;
    final newest = songs.fold(0, (best, s) => s.added > best ? s.added : best);
    Widget stats(List<(String, String)> all) => Row(
          spacing: 10,
          children: [
            for (final (label, value) in all)
              Expanded(
                child: Container(
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                  decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.control),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.tiny.copyWith(color: c.soft)),
                      Text(value, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.cardTitle.copyWith(fontSize: 18)),
                    ],
                  ),
                ),
              ),
          ],
        );
    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(24, 22, 24, 16 + MediaQuery.viewPaddingOf(context).bottom),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Container(
                width: 64,
                height: 64,
                alignment: Alignment.center,
                decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.card),
                child: Drawn(Glyphs.folder, size: 30, color: c.soft),
              ),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('Detalhes da pasta', style: c.tiny.copyWith(color: c.soft)),
                    Text(folder.name, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.title.copyWith(fontSize: 24)),
                    Text(folder.humanPlace, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small.copyWith(color: c.soft)),
                  ],
                ),
              ),
              Btn(Glyphs.close, 'Fechar', () => Navigator.pop(context), size: 48, bg: c.surface2),
            ],
          ),
          const SizedBox(height: 18),
          Container(
            padding: const EdgeInsets.fromLTRB(14, 6, 6, 6),
            decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.control),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('Caminho', style: c.tiny.copyWith(color: c.soft)),
                      Text(folder.path, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.small.copyWith(color: c.text)),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                Pill('Copiar', null, () {
                  Clipboard.setData(ClipboardData(text: folder.path));
                  say(context, 'Caminho copiado');
                }, bg: c.surface3, ink: c.text, height: 44),
              ],
            ),
          ),
          const SizedBox(height: 14),
          FutureBuilder(future: _disk, builder: (context, disk) => _diskCard(c, bytes, disk.data?.total ?? 0, disk.data?.free ?? 0)),
          const SizedBox(height: 12),
          stats([('Músicas', '${songs.length}'), ('Duração', long(total(songs)))]),
          const SizedBox(height: 10),
          FutureBuilder(
            future: _disk,
            builder: (context, disk) => stats([
              ('Artistas', '${songs.map((s) => s.artist).toSet().length}'),
              ('Álbuns', '${songs.map((s) => s.albumId).toSet().length}'),
              ('Plays', disk.data == null ? '…' : '${disk.data!.plays}'),
            ]),
          ),
          Padding(padding: const EdgeInsets.only(top: 18, bottom: 8), child: Text('Qualidade', style: c.small.copyWith(color: c.soft))),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              for (final MapEntry(key: format, value: n) in byCount.take(4))
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
                  decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.control),
                  child: Text('$format · $n', style: c.button.copyWith(fontSize: 13)),
                ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            [
              '${lossless * 100 ~/ songs.length}% sem perdas',
              if (newest > 0) 'última adicionada em ${_date(DateTime.fromMillisecondsSinceEpoch(newest * 1000))}',
            ].join(' · '),
            style: c.small.copyWith(color: c.soft),
          ),
          const SizedBox(height: 22),
          Row(
            spacing: 10,
            children: [
              Expanded(
                child: Pill('Tocar pasta', Glyphs.play, () {
                  Navigator.pop(context);
                  widget.player.playSongs(songs, from: folder.name);
                }, bg: c.accent, ink: c.accentInk, height: 54),
              ),
              ValueListenableBuilder(
                valueListenable: widget.player.starred,
                builder: (context, starred, _) => StarButton(player: widget.player, folder: folder, starred: starred.contains(folder.path), size: 54, bg: c.surface2),
              ),
              Btn(Glyphs.refresh, 'Atualizar pasta', () {
                Navigator.pop(context);
                widget.store.load();
              }, size: 54, bg: c.surface2),
            ],
          ),
        ],
      ),
    );
  }

  static String _date(DateTime d) {
    const months = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
    return '${d.day} de ${months[d.month - 1]}. de ${d.year}';
  }

  /// Escuro em todos os temas, com texto claro.
  Widget _diskCard(Palette c, int bytes, int total, int free) {
    final part = total > 0 ? bytes / total : 0.0;
    // Um fiapo mínimo para a pasta sempre aparecer na barra.
    final mine = bytes > 0 ? part.clamp(0.015, 1.0) : 0.0;
    final others = total > 0 ? ((total - free - bytes) / total).clamp(0.0, 1 - mine) : 0.0;
    Widget legend(Color color, String label) => Row(
          mainAxisSize: MainAxisSize.min,
          spacing: 6,
          children: [
            Container(width: 9, height: 9, decoration: BoxDecoration(color: color, borderRadius: BorderRadius.circular(3))),
            Text(label, style: c.tiny.copyWith(color: _cardSoft)),
          ],
        );
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: const BoxDecoration(color: _card, borderRadius: Corner.card),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Ocupando', style: c.tiny.copyWith(color: _cardSoft)),
          Text.rich(
            TextSpan(
              text: size(bytes),
              style: c.hero.copyWith(fontSize: 40, height: 1.1, color: _cardText),
              children: [if (total > 0) TextSpan(text: '  de ${size(total)}', style: c.body.weight(400).copyWith(color: _cardSoft))],
            ),
          ),
          if (total > 0) ...[
            const SizedBox(height: 14),
            ClipRRect(
              borderRadius: BorderRadius.circular(6),
              child: CustomPaint(size: const Size(double.infinity, 12), painter: _DiskPainter(mine, others, c.accent)),
            ),
            const SizedBox(height: 10),
            Wrap(
              spacing: 14,
              runSpacing: 6,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                legend(c.accent, 'Esta pasta'),
                legend(_cardText.withValues(alpha: 0.35), 'Outros'),
                Text('${size(free)} livres', style: c.small.weight(600).copyWith(color: _cardText)),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _DiskPainter extends CustomPainter {
  _DiskPainter(this.mine, this.others, this.accent);

  final double mine;
  final double others;
  final Color accent;

  @override
  void paint(Canvas canvas, Size size) {
    void bar(double from, double part, Color color) => canvas.drawRect(Rect.fromLTWH(from * size.width, 0, part * size.width, size.height), Paint()..color = color);
    bar(0, 1, _FolderInfoState._cardText.withValues(alpha: 0.12));
    bar(0, mine, accent);
    bar(mine, others, _FolderInfoState._cardText.withValues(alpha: 0.35));
  }

  @override
  bool shouldRepaint(_DiskPainter old) => old.mine != mine || old.others != others || old.accent != accent;
}
