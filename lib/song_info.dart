import 'package:flutter/material.dart';

import 'icons.dart';
import 'library.dart';
import 'sheet.dart';
import 'shell.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// "Informações da música".
void showSongInfo(ShellState shell, Song song) => showSheet(shell, _SongInfo(shell, song));

class _SongInfo extends StatefulWidget {
  const _SongInfo(this.shell, this.song);

  final ShellState shell;
  final Song song;

  @override
  State<_SongInfo> createState() => _SongInfoState();
}

class _SongInfoState extends State<_SongInfo> {
  // O cartão do formato é escuro nos dois temas.
  static const _card = Color(0xFF0E0E0D);
  static const _cardText = Color(0xFFF4F2EC);
  static const _cardSoft = Color(0xFFA3A39C);

  Map<String, Object?>? _facts;
  bool _read = false;
  bool _more = false;

  @override
  void initState() {
    super.initState();
    Library.fileDetails(widget.song).then((facts) {
      if (mounted) {
        setState(() {
          _facts = facts;
          _read = true;
        });
      }
    });
  }

  int _number(String key) => _facts?[key] as int? ?? 0;
  String _text(String key) => _facts?[key] as String? ?? '';

  /// Enquanto o arquivo não é lido, "…"; se não deu para saber, "—".
  String _or(String? known) => known ?? (_read ? '—' : '…');

  static String _date(int seconds) {
    final d = DateTime.fromMillisecondsSinceEpoch(seconds * 1000);
    const months = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
    return '${d.day} de ${months[d.month - 1]}. de ${d.year}';
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final song = widget.song;
    final bytes = _number('bytes') > 0 ? _number('bytes') : song.bytes;
    final channels = _number('channels');
    final sound = [
      if (_number('rate') > 0) khz(_number('rate')),
      if (_number('bits') > 0) '${_number('bits')} bits',
      if (channels > 0) switch (channels) { 1 => 'Mono', 2 => 'Estéreo', _ => '$channels canais' },
    ].join(' · ');
    final folder = widget.shell.widget.store.shelves.folder(_text('folder'));
    final inside = _text('folder').replaceFirst(RegExp(r'^/storage/(emulated/\d+|[^/]+)'), '').split('/').where((p) => p.isNotEmpty).toList();
    final soft = c.small.copyWith(color: c.soft);
    final rule = Container(height: 1, margin: const EdgeInsets.symmetric(vertical: 14), color: c.line);
    return SingleChildScrollView(
      padding: EdgeInsets.fromLTRB(24, 22, 24, 16 + MediaQuery.viewPaddingOf(context).bottom),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              SizedBox.square(dimension: 76, child: Cover(song, px: Library.tile)),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(song.title, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.title.copyWith(fontSize: 24)),
                    Text([song.artist, if (song.album.isNotEmpty) song.album].join(' · '), maxLines: 1, overflow: TextOverflow.ellipsis, style: soft),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Btn(Glyphs.close, 'Fechar', () => Navigator.pop(context), size: 48, bg: c.surface2),
            ],
          ),
          const SizedBox(height: 20),
          Container(
            padding: const EdgeInsets.all(20),
            decoration: const BoxDecoration(color: _card, borderRadius: Corner.card),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(child: Text(song.shownFormat.isEmpty ? 'Áudio' : song.shownFormat, maxLines: 1, style: c.hero.copyWith(fontSize: 44, height: 46 / 44, color: _cardText))),
                    // Um .m4a pode ser dos dois jeitos: sem certeza, sem etiqueta.
                    if (!song.m4a && song.format.isNotEmpty)
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
                        decoration: BoxDecoration(color: song.lossless ? c.accent : _cardText.withValues(alpha: 0.14), borderRadius: Corner.control),
                        child: Text(song.lossless ? 'Sem perdas' : 'Com perdas', style: c.button.copyWith(color: song.lossless ? c.accentInk : _cardText)),
                      ),
                  ],
                ),
                const SizedBox(height: 6),
                Text(_or(sound.isEmpty ? null : sound), style: c.body.weight(400).copyWith(color: _cardSoft)),
                const SizedBox(height: 16),
                IntrinsicHeight(
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    spacing: 10,
                    children: [
                      for (final (label, value) in [
                        ('Duração', clock(Duration(milliseconds: song.durationMs))),
                        ('Tamanho', bytes > 0 ? fileSize(bytes) : _or(null)),
                        ('Taxa média', _or(_number('kbps') > 0 ? '${_number('kbps')} kbps' : null)),
                      ])
                        Expanded(
                          child: Container(
                            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
                            decoration: BoxDecoration(color: _cardText.withValues(alpha: 0.09), borderRadius: Corner.segmentItem),
                            child: Column(
                              mainAxisAlignment: MainAxisAlignment.spaceBetween,
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                FittedBox(fit: BoxFit.scaleDown, alignment: Alignment.centerLeft, child: Text(label, maxLines: 1, style: c.small.copyWith(color: _cardSoft))),
                                // Letra grande não corta nem parte: o texto encolhe para caber.
                                FittedBox(fit: BoxFit.scaleDown, alignment: Alignment.centerLeft, child: Text(value, maxLines: 1, style: c.cardTitle.copyWith(fontSize: 17, color: _cardText))),
                              ],
                            ),
                          ),
                        ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 18),
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('Pasta', style: soft),
                    Text(_or(inside.isEmpty ? null : inside.sublist(inside.length > 2 ? inside.length - 2 : 0).join(' › ')), maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                  ],
                ),
              ),
              if (folder != null)
                Pill('Abrir', null, () {
                  Navigator.pop(context);
                  widget.shell.openFolder(folder.path);
                }, bg: c.surface2, ink: c.text, height: 44),
            ],
          ),
          rule,
          Text('Arquivo', style: soft),
          Text(_or(_text('file').isEmpty ? null : _text('file')), style: c.body),
          rule,
          Align(alignment: Alignment.centerLeft, child: Transform.translate(offset: const Offset(-8, 0), child: TextAction(_more ? 'Menos detalhes' : 'Mais detalhes', () => setState(() => _more = !_more), color: c.accentOnBg))),
          AnimatedSize(
            duration: const Duration(milliseconds: 220),
            curve: Curves.fastOutSlowIn,
            alignment: Alignment.topCenter,
            child: !_more
                ? const SizedBox(width: double.infinity)
                : Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      for (final (label, value) in [
                        ('Álbum', song.album),
                        if (song.track > 0) ('Faixa', '${song.track}'),
                        if (song.year > 0) ('Ano', '${song.year}'),
                        ('Tipo', _text('mime')),
                        ('Caminho', _text('path')),
                        if (song.added > 0) ('Adicionada em', _date(song.added)),
                        if (_facts != null) ('Tocou', plural(_number('plays'), 'vez', 'vezes')),
                      ])
                        if (value.isNotEmpty)
                          Padding(
                            padding: const EdgeInsets.only(top: 10),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [Text(label, style: c.tiny.copyWith(color: c.soft)), Text(value, style: c.body.weight(400))],
                            ),
                          ),
                    ],
                  ),
          ),
          const SizedBox(height: 20),
          Row(
            spacing: 12,
            children: [
              Expanded(
                child: Pill('Tocar a seguir', Glyphs.play, () {
                  Navigator.pop(context);
                  widget.shell.widget.player.playNext([song]);
                }, bg: c.accent, ink: c.accentInk, height: 56),
              ),
              Btn(Glyphs.share, 'Compartilhar', () => Library.share(song), size: 56, bg: c.surface2),
            ],
          ),
        ],
      ),
    );
  }
}
