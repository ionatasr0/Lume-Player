const unknownArtist = 'Artista desconhecido';

/// Uma música do aparelho.
class Song {
  const Song({
    required this.id,
    required this.title,
    required this.artist,
    required this.albumId,
    required this.durationMs,
    this.format = '',
    required this.uri,
    this.album = '',
    this.modified = 0,
    this.m4a = false,
    this.lossless = false,
    this.added = 0,
    this.year = 0,
    this.track = 0,
    this.bytes = 0,
    this.words = '',
  });

  final int id;
  final String title;
  final String artist;
  final int albumId;
  final int durationMs;
  final String album;
  /// "FLAC", "MP3"… Vazio enquanto a biblioteca não carregou.
  final String format;
  final String uri;
  final int modified;

  /// Um .m4a pode ser AAC ou ALAC; só o motor sabe qual.
  final bool m4a;
  final bool lossless;
  final int added;
  final int year;

  /// Número no disco; 0 se o arquivo não diz.
  final int track;

  /// Tamanho do arquivo.
  final int bytes;

  /// Título, artista e álbum em minúsculas e sem acento, para a busca.
  final String words;

  String get shownFormat => m4a ? 'M4A' : format;

  factory Song.fromMap(Map<Object?, Object?> m) {
    final artist = (m['artist'] as String?) ?? '';
    return Song(
      id: (m['id'] as num).toInt(),
      title: (m['title'] as String?) ?? 'Sem título',
      artist: artist.isEmpty || artist == '<unknown>' ? unknownArtist : artist,
      albumId: (m['albumId'] as num?)?.toInt() ?? 0,
      durationMs: (m['durationMs'] as num?)?.toInt() ?? 0,
      album: (m['album'] as String?) ?? '',
      format: (m['format'] as String?) ?? '',
      uri: m['uri'] as String,
      modified: (m['modified'] as num?)?.toInt() ?? 0,
      m4a: m['m4a'] == true,
      lossless: m['lossless'] == true,
      added: (m['added'] as num?)?.toInt() ?? 0,
      year: (m['year'] as num?)?.toInt() ?? 0,
      track: (m['track'] as num?)?.toInt() ?? 0,
      bytes: (m['bytes'] as num?)?.toInt() ?? 0,
      words: (m['words'] as String?) ?? '',
    );
  }
}

String clock(Duration d) {
  final s = d.isNegative ? 0 : d.inSeconds;
  final h = s ~/ 3600;
  final m = (s % 3600) ~/ 60;
  final ss = (s % 60).toString().padLeft(2, '0');
  return h > 0 ? '$h:${m.toString().padLeft(2, '0')}:$ss' : '$m:$ss';
}

/// O que o motor contou do arquivo que está aberto.
typedef Heard = ({String codec, int bits, int rate});

/// O arquivo em palavras. Só diz o que se sabe: campo nulo é o que ninguém confirmou.
class SoundFile {
  const SoundFile._(this.label, this.numbers, this.lossless, this.codec, this.bits, this.rate);

  /// Sem [heard] (o motor ainda não abriu a faixa) não há números.
  factory SoundFile(Song song, Heard? heard) {
    if (heard == null || heard.rate <= 0) {
      final label = song.shownFormat.isEmpty ? 'Áudio' : song.shownFormat;
      final lossless = song.m4a
          ? null
          : song.lossless
              ? true
              : const {'MP3', 'AAC', 'OGG', 'WMA', 'OPUS'}.contains(song.format)
                  ? false
                  : null;
      return SoundFile._(label, null, lossless, null, 0, 0);
    }
    final (:codec, :bits, :rate) = heard;
    final lossless = switch (codec) {
      'FLAC' || 'ALAC' || 'APE' || 'WMA Lossless' || 'WAV float' => true,
      // WAV de 8 bits pode ser de telefonia, comprimido: o motor não diz qual é.
      'WAV' => bits > 8 ? true : null,
      _ => false,
    };
    // No Opus (sempre 48 kHz) e no HE-AAC (o motor abre só a metade) a taxa não é a do arquivo.
    final rateKnown = codec != 'Opus' && codec != 'HE-AAC' && !(codec == 'AAC' && rate <= 24000);
    final label = switch (codec) {
      'WAV float' => 'WAV',
      'Vorbis' => 'OGG',
      _ when codec.startsWith('MP3') => 'MP3',
      _ when codec.startsWith('WMA v') => 'WMA',
      _ => codec,
    };
    final numbers = [if (lossless != false && bits > 0) '$bits bits', if (rateKnown) khz(rate)];
    return SoundFile._(label, numbers.isEmpty ? null : numbers.join(', '), lossless, codec, bits, rate);
  }

  final String label;

  /// "16 bits, 44,1 kHz" ou "44,1 kHz".
  final String? numbers;
  final bool? lossless;

  /// O nome que o motor deu; nulo antes de ele abrir a faixa.
  final String? codec;
  final int bits;
  final int rate;

  /// Até 24 bits inteiros (ou 32 em float) passam pelo motor sem arredondar.
  bool get exact => lossless == true && codec != null && ((bits >= 1 && bits <= 24) || (codec == 'WAV float' && bits == 32));

  /// O arquivo numa frase: "FLAC, 16 bits, 44,1 kHz".
  String get line => [label, ?(numbers ?? switch (lossless) { true => 'sem perdas', false => 'com compressão', null => null })].join(', ');
}

String fileLine(Song song, Heard? heard) => SoundFile(song, heard).line;

/// "44,1 kHz".
String khz(int rate) {
  var text = (rate / 1000).toStringAsFixed(3);
  text = text.replaceFirst(RegExp(r'\.?0+$'), '');
  return '${text.replaceAll('.', ',')} kHz';
}

/// O arquivo bem curto, para quando o nome do fone é comprido: "FLAC 16/44,1".
String shortFileLine(Song song, Heard? heard) {
  final full = fileLine(song, heard);
  return heard != null && full.endsWith(' kHz') && full.contains(' bits, ') ? '${full.split(',').first} ${heard.bits}/${khz(heard.rate).replaceFirst(' kHz', '')}' : full;
}

/// "3 h 05 min" ou "42 min".
String long(Duration d) => d.inHours > 0 ? '${d.inHours} h ${(d.inMinutes % 60).toString().padLeft(2, '0')} min' : '${d.inMinutes} min';

Duration total(Iterable<Song> songs) => Duration(milliseconds: songs.fold(0, (sum, s) => sum + s.durationMs));

/// "1,4 GB", "320 MB".
String size(int bytes) => bytes <= 0
    ? '—'
    : bytes >= 1 << 30
        ? '${(bytes / (1 << 30)).toStringAsFixed(1).replaceAll('.', ',')} GB'
        : bytes >= 1 << 20
            ? '${(bytes / (1 << 20)).round()} MB'
            : '${bytes ~/ 1024} KB';

String plural(int n, String one, String many) => '$n ${n == 1 ? one : many}';

const _plain = {
  'á': 'a', 'à': 'a', 'â': 'a', 'ã': 'a', 'ä': 'a', 'å': 'a', 'é': 'e', 'è': 'e', 'ê': 'e', 'ë': 'e', 'í': 'i', 'ì': 'i', 'î': 'i', 'ï': 'i',
  'ó': 'o', 'ò': 'o', 'ô': 'o', 'õ': 'o', 'ö': 'o', 'ú': 'u', 'ù': 'u', 'û': 'u', 'ü': 'u', 'ç': 'c', 'ñ': 'n', 'ý': 'y', 'ÿ': 'y',
};

/// O texto digitado do mesmo jeito que [Song.words]: minúsculo e sem acento.
String fold(String text) => text.toLowerCase().split('').map((c) => _plain[c] ?? c).join().replaceAll(RegExp('[\u0300-\u036f]'), '');

/// "30,0 MB".
String fileSize(int bytes) {
  String point(double n, String unit) => '${n.toStringAsFixed(1).replaceAll('.', ',')} $unit';
  return bytes >= 1 << 30
      ? point(bytes / (1 << 30), 'GB')
      : bytes >= 1 << 20
          ? point(bytes / (1 << 20), 'MB')
          : '${bytes ~/ 1024} KB';
}
