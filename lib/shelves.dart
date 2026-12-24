import 'song.dart';

class Album {
  const Album({required this.id, required this.title, required this.artist, required this.year, required this.added, required this.words, required this.songs, this.picked = false});

  final int id;
  final String title;
  final String artist;
  final int year;
  final int added;
  final String words;

  /// A capa é uma imagem escolhida no Lume, e não a dos arquivos.
  final bool picked;

  /// Na ordem do disco.
  final List<Song> songs;
}

class Artist {
  const Artist({required this.name, required this.words, required this.albums, required this.songs, this.photo});

  final String name;
  final String words;

  /// Do mais novo para o mais antigo.
  final List<Album> albums;
  final List<Song> songs;

  /// A foto escolhida, num arquivo do app.
  final String? photo;

  /// Sem [photo]: a capa do álbum mais novo.
  Song get face => (albums.firstOrNull?.songs ?? songs).first;
}

const sdCard = 'Cartão SD';
const internal = 'Memória interna';

class Folder {
  const Folder({required this.path, required this.name, required this.songs});

  final String path;
  final String name;
  final List<Song> songs;

  /// Onde a pasta está guardada e o caminho dentro de lá. O da memória interna vem sem a raiz
  /// ("/Download"); o do cartão vem inteiro ("/storage/1A2B-3C4D/Música").
  ({String place, List<String> inside}) get where {
    final parts = path.split('/').where((p) => p.isNotEmpty).toList();
    if (path.startsWith('/storage/') && parts.length >= 2 && parts[1] != 'emulated') return (place: sdCard, inside: parts.sublist(2));
    return (place: internal, inside: parts.skipWhile((p) => p == 'storage' || p == 'emulated' || int.tryParse(p) != null).toList());
  }

  /// As pastas de cima, sem ela mesma.
  List<String> get parents {
    final inside = where.inside;
    return inside.isEmpty ? inside : inside.sublist(0, inside.length - 1);
  }

  String get humanPlace => [where.place, if (parents.isNotEmpty) parents.join(' › ')].join(' · ');

  /// A música que empresta a capa: só se a pasta é de um álbum ou de um artista só.
  Song? get single {
    final first = songs.firstOrNull;
    if (first == null) return null;
    final same = songs.every((s) => s.albumId == first.albumId) || (first.artist != unknownArtist && songs.every((s) => s.artist == first.artist));
    return same ? first : null;
  }
}

/// Tudo o que a biblioteca do Lume contou, já agrupado do lado Kotlin.
class Shelves {
  Shelves({this.songs = const [], this.albums = const [], this.artists = const [], this.folders = const []});

  factory Shelves.fromMap(Map<Object?, Object?> raw) {
    final songs = [for (final m in raw['songs']! as List<Object?>) Song.fromMap(m! as Map<Object?, Object?>)];
    List<Song> pick(Object? places) => [for (final i in places! as List<int>) songs[i]];
    List<Map<Object?, Object?>> list(String name) => (raw[name]! as List<Object?>).cast();
    final albums = [
      for (final m in list('albums'))
        Album(
          id: m['id']! as int,
          title: m['title']! as String,
          artist: m['artist']! as String,
          year: m['year']! as int,
          added: m['added']! as int,
          words: m['words']! as String,
          songs: pick(m['songs']),
          picked: m['picked'] == true,
        ),
    ];
    final byId = {for (final a in albums) a.id: a};
    return Shelves(
      songs: songs,
      albums: albums,
      artists: [
        for (final m in list('artists'))
          Artist(name: m['name']! as String, words: m['words']! as String, albums: [for (final id in m['albums']! as List<int>) ?byId[id]], songs: pick(m['songs']), photo: m['photo'] as String?),
      ],
      folders: [for (final m in list('folders')) Folder(path: m['path']! as String, name: m['name']! as String, songs: pick(m['songs']))],
    );
  }

  final List<Song> songs;
  final List<Album> albums;
  final List<Artist> artists;
  final List<Folder> folders;

  late final _albums = {for (final a in albums) a.id: a};
  late final _artists = {for (final a in artists) a.name: a};
  late final _folders = {for (final f in folders) f.path: f};

  late final _songs = {for (final s in songs) s.id: s};

  Song? song(int id) => _songs[id];

  /// As que ainda estão no aparelho, na ordem dada.
  List<Song> pick(Iterable<int> ids) => [for (final id in ids) ?_songs[id]];
  Album? album(int id) => _albums[id];
  Artist? artist(String name) => _artists[name];
  Folder? folder(String path) => _folders[path];

  /// A pasta onde a música está.
  Folder? folderOf(Song song) => folders.where((f) => f.songs.any((s) => s.id == song.id)).firstOrNull;

  /// As seis pastas com mais músicas, para os filtros de Faixas.
  late final List<Folder> biggest = ([...folders]..sort((a, b) => b.songs.length.compareTo(a.songs.length))).take(6).toList();
}
