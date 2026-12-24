import 'look.dart';
import 'shelves.dart';
import 'song.dart';

/// Nome para ordenar, ignorando traços e aspas do começo, como no Lume.
String _name(String s) => s.toLowerCase().replaceFirst(RegExp(r'''^[- "'(]+'''), '');

/// Ordena pela chave de cada item, calculada uma vez só. A posição original desempata.
List<T> _by<T>(List<T> list, Comparable<Object?> Function(T) key, {required bool descending}) {
  final keys = [for (final x in list) key(x)];
  final order = List.generate(list.length, (i) => i)
    ..sort((a, b) {
      final by = Comparable.compare(keys[a], keys[b]);
      return by != 0 ? by : a.compareTo(b);
    });
  return [for (final i in descending ? order.reversed : order) list[i]];
}

List<Song> arrange(List<Song> songs, SongSort sort, {required bool descending}) => _by(
      songs,
      switch (sort) { SongSort.nome => (s) => _name(s.title), SongSort.recentes => (s) => s.added, SongSort.ano => (s) => s.year },
      descending: descending,
    );

List<Album> arrangeAlbums(List<Album> albums, SongSort sort, {required bool descending}) => _by(
      albums,
      switch (sort) { SongSort.nome => (a) => _name(a.title), SongSort.recentes => (a) => a.added, SongSort.ano => (a) => a.year },
      descending: descending,
    );

List<Artist> arrangeArtists(List<Artist> artists, SongSort sort, {required bool descending}) {
  int most(Artist a, int Function(Song) of) => a.songs.fold(0, (best, s) => of(s) > best ? of(s) : best);
  return _by(
    artists,
    switch (sort) {
      SongSort.nome => (a) => _name(a.name),
      SongSort.recentes => (a) => most(a, (s) => s.added),
      SongSort.ano => (a) => most(a, (s) => s.year),
    },
    descending: descending,
  );
}

/// Ordens dentro de uma pasta.
enum FolderSort {
  titulo('titulo', 'Título (A–Z)'),
  artista('artista', 'Artista'),
  album('album', 'Álbum'),
  recentes('recentes', 'Mais recentes'),
  duracao('duracao', 'Duração');

  const FolderSort(this.key, this.label);
  final String key;
  final String label;

  /// Datas e duração começam do maior para o menor.
  bool get startsDescending => this == recentes || this == duracao;

  List<Song> apply(List<Song> songs, {required bool descending}) {
    // O separador é menor que qualquer letra: "Sol" vem antes de "Sol de março".
    String joined(List<String> parts) => parts.join('\u0000');
    String track(Song s) => s.track.toString().padLeft(4, '0');
    return _by(
      songs,
      switch (this) {
        titulo => (s) => _name(s.title),
        artista => (s) => joined([s.artist.toLowerCase(), s.album.toLowerCase(), track(s)]),
        album => (s) => joined([s.album.toLowerCase(), track(s), s.title.toLowerCase()]),
        recentes => (s) => s.added,
        duracao => (s) => s.durationMs,
      },
      descending: descending,
    );
  }
}
