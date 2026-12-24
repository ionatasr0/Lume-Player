import 'package:flutter/material.dart';

import 'dock.dart';
import 'icons.dart';
import 'player.dart';
import 'shell.dart';
import 'shelves.dart';
import 'song.dart';
import 'song_row.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tiles.dart';
import 'tracks_screen.dart';
import 'widgets.dart';

/// Busca de artistas, álbuns e músicas, sem ligar para acento.
class SearchScreen extends StatefulWidget {
  const SearchScreen({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  final _text = TextEditingController();
  String _query = '';
  List<Song> _found = const [];
  List<Album> _albums = const [];
  List<Artist> _artists = const [];

  void _search(String text) {
    final q = fold(text.trim());
    setState(() {
      _query = text.trim();
      final shelves = q.isEmpty ? Shelves() : widget.store.shelves;
      _found = shelves.songs.where((s) => s.words.contains(q)).take(60).toList();
      _albums = shelves.albums.where((a) => a.words.contains(q)).take(20).toList();
      _artists = shelves.artists.where((a) => a.words.contains(q)).take(20).toList();
    });
  }

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final style = c.body.weight(400);
    final keyboard = MediaQuery.viewInsetsOf(context).bottom;
    final dock = Dock.space(context);
    return SafeArea(
      bottom: false,
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(8, 12, 16, 0),
            child: Row(
              children: [
                Btn(Glyphs.back, 'Voltar', () => Navigator.maybePop(context), iconSize: 22),
                const SizedBox(width: 4),
                Expanded(
                  child: Container(
                    height: 48,
                    padding: const EdgeInsets.only(left: 16, right: 4),
                    decoration: BoxDecoration(color: c.surface, borderRadius: Corner.control, border: c.light ? Border.all(color: c.line) : null),
                    child: Row(
                      children: [
                        Drawn(Glyphs.search, size: 18, color: c.muted),
                        const SizedBox(width: 10),
                        Expanded(
                          child: TextField(
                            controller: _text,
                            autofocus: true,
                            onChanged: _search,
                            textInputAction: TextInputAction.search,
                            style: style,
                            cursorColor: c.accentOnBg,
                            decoration: InputDecoration.collapsed(hintText: 'Músicas, álbuns, artistas', hintStyle: style.copyWith(color: c.faint)),
                          ),
                        ),
                        if (_query.isNotEmpty)
                          Btn(Glyphs.close, 'Limpar', () {
                            _text.clear();
                            _search('');
                          }, color: c.muted, iconSize: 18),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
          Expanded(
            child: Rolling(
              builder: (context, physics) => CustomScrollView(
                physics: physics,
                slivers: [
                  if (_artists.isNotEmpty) ...[
                    _header(c, 'Artistas', 12),
                    SliverToBoxAdapter(child: _ArtistStrip(_artists)),
                  ],
                  if (_albums.isNotEmpty) ...[
                    _header(c, 'Álbuns', 12),
                    SliverToBoxAdapter(child: AlbumStrip(_albums, width: 120)),
                  ],
                  if (_found.isNotEmpty) ...[
                    _header(c, 'Músicas', 6),
                    SliverFixedExtentList.builder(
                      itemExtent: SongRow.heightOf(context) + 4,
                      itemCount: _found.length,
                      itemBuilder: (context, i) => SongRow(
                        key: ValueKey(_found[i].id),
                        player: widget.player,
                        song: _found[i],
                        onTap: () {
                          FocusScope.of(context).unfocus();
                          widget.player.playSongs(_found, start: i, from: 'Busca');
                        },
                      ),
                    ),
                  ] else if (_query.isNotEmpty && _albums.isEmpty && _artists.isEmpty)
                    SliverToBoxAdapter(child: Padding(padding: const EdgeInsets.all(24), child: Text('Nada encontrado para “$_query”.', style: c.small))),
                  SliverToBoxAdapter(child: SizedBox(height: keyboard > dock ? keyboard : dock)),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _header(Palette c, String title, double bottom) =>
      SliverToBoxAdapter(child: Padding(padding: EdgeInsets.fromLTRB(20, 20, 20, bottom), child: Text(title, style: c.button)));
}

class _ArtistStrip extends StatelessWidget {
  const _ArtistStrip(this.artists);

  final List<Artist> artists;

  @override
  Widget build(BuildContext context) {
    final style = context.c.tiny.copyWith(color: context.c.text);
    return SizedBox(
      height: 72 + 6 + lineHeight(context, style),
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 20),
        itemCount: artists.length,
        separatorBuilder: (_, _) => const SizedBox(width: 12),
        itemBuilder: (context, i) => SizedBox(
          width: 84,
          child: Tap(
            onTap: () => Shell.of(context).openArtist(artists[i].name),
            child: Column(
              children: [
                SizedBox.square(dimension: 72, child: ArtistPhoto(artists[i])),
                const SizedBox(height: 6),
                Text(artists[i].name, maxLines: 1, overflow: TextOverflow.ellipsis, style: style),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
