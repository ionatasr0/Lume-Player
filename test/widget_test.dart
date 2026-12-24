import 'package:flutter/painting.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lume_mini/icons.dart';
import 'package:lume_mini/look.dart';
import 'package:lume_mini/labs.dart';
import 'package:lume_mini/lyrics.dart';
import 'package:lume_mini/order.dart';
import 'package:lume_mini/queue_list.dart';
import 'package:lume_mini/shelves.dart';
import 'package:lume_mini/song.dart';

void main() {
  test('tempo', () {
    expect(clock(const Duration(seconds: 7)), '0:07');
    expect(clock(const Duration(seconds: 3725)), '1:02:05');
  });

  test('linha do arquivo só diz o que se sabe', () {
    const flac = Song(id: 1, title: '', artist: '', albumId: 0, durationMs: 0, uri: '', format: 'FLAC', lossless: true);
    const m4a = Song(id: 1, title: '', artist: '', albumId: 0, durationMs: 0, uri: '', format: 'AAC', m4a: true);
    const mp3 = Song(id: 1, title: '', artist: '', albumId: 0, durationMs: 0, uri: '', format: 'MP3');
    expect(fileLine(flac, null), 'FLAC, sem perdas');
    expect(fileLine(m4a, null), 'M4A');
    expect(fileLine(mp3, null), 'MP3, com compressão');
    expect(fileLine(flac, (codec: 'FLAC', bits: 16, rate: 44100)), 'FLAC, 16 bits, 44,1 kHz');
    expect(fileLine(flac, (codec: 'FLAC', bits: 24, rate: 48000)), 'FLAC, 24 bits, 48 kHz');
    expect(fileLine(m4a, (codec: 'ALAC', bits: 16, rate: 44100)), 'ALAC, 16 bits, 44,1 kHz');
    expect(fileLine(mp3, (codec: 'MP3', bits: 16, rate: 44100)), 'MP3, 44,1 kHz');
    expect(fileLine(m4a, (codec: 'HE-AAC', bits: 16, rate: 22050)), 'HE-AAC, com compressão');
    expect(khz(22050), '22,05 kHz');
  });

  test('arquivo bem curto, para caber o nome do fone', () {
    const song = Song(id: 1, title: '', artist: '', albumId: 0, durationMs: 0, uri: '', format: 'FLAC', lossless: true);
    expect(shortFileLine(song, (codec: 'FLAC', bits: 16, rate: 44100)), 'FLAC 16/44,1');
    expect(shortFileLine(song, (codec: 'MP3', bits: 16, rate: 44100)), 'MP3, 44,1 kHz');
    expect(shortFileLine(song, null), 'FLAC, sem perdas');
  });

  test('busca sem acento', () => expect(fold('Canção É Ñ'), 'cancao e n'));

  test('organizar', () {
    Song s(int id, String title, int added, int year) => Song(id: id, title: title, artist: '', albumId: 0, durationMs: 0, uri: '', added: added, year: year);
    final songs = [s(1, 'beta', 30, 2001), s(2, '"Alfa"', 10, 2003), s(3, 'Gama', 20, 2002)];
    List<int> ids(SongSort sort, bool down) => [for (final x in arrange(songs, sort, descending: down)) x.id];
    expect(ids(SongSort.nome, false), [2, 1, 3]);
    expect(ids(SongSort.recentes, true), [1, 3, 2]);
    expect(ids(SongSort.ano, true), [2, 3, 1]);
  });

  test('ordem dentro da pasta', () {
    Song s(int id, String title, String artist, String album, int track, int ms) =>
        Song(id: id, title: title, artist: artist, album: album, albumId: 0, durationMs: ms, uri: '', track: track, added: id);
    final songs = [s(1, 'c', 'Sol de março', 'x', 1, 5), s(2, 'b', 'Sol', 'y', 10, 9), s(3, 'a', 'Sol', 'y', 2, 7)];
    List<int> ids(FolderSort sort) => [for (final x in sort.apply(songs, descending: sort.startsDescending)) x.id];
    expect(ids(FolderSort.titulo), [3, 2, 1]);
    expect(ids(FolderSort.artista), [3, 2, 1]);
    expect(ids(FolderSort.album), [1, 3, 2]);
    expect(ids(FolderSort.recentes), [3, 2, 1]);
    expect(ids(FolderSort.duracao), [2, 3, 1]);
  });

  test('onde a pasta está guardada', () {
    Folder f(String path) => Folder(path: path, name: path.split('/').last, songs: const []);
    expect(f('/storage/emulated/0/Music/Rock').humanPlace, 'Memória interna · Music');
    expect(f('/Download').humanPlace, 'Memória interna');
    expect(f('/storage/1A2B-3C4D/Música/Discos/A').humanPlace, 'Cartão SD · Música › Discos');
  });

  test('arrasto da fila: vizinhas abrem espaço e a borda rola', () {
    expect([for (var i = 0; i < 5; i++) slotShift(i, 1, 3)], [0, 0, -1, -1, 0]);
    expect([for (var i = 0; i < 5; i++) slotShift(i, 3, 1)], [0, 1, 1, 0, 0]);
    expect(edgeScroll(pointerY: 300, viewport: 600, row: 68, seconds: 0.016), 0);
    expect(edgeScroll(pointerY: 0, viewport: 600, row: 68, seconds: 0.016), lessThan(-10));
    expect(edgeScroll(pointerY: 600, viewport: 600, row: 68, seconds: 0.016), greaterThan(10));
  });

  test('sílabas viram palavras e enchem no ritmo', () {
    final words = joinWords(['Pa', 'la', 'vra ', 'só', ' fim'], [100, 200, 300, 600, 9000], [200, 300, 500, -1, -1], 9400);
    expect([for (final w in words) w.text], ['Palavra', 'só', 'fim']);
    expect(words[0].starts, [100, 200, 300]);
    expect(words[0].ends, [2, 4, 7]);
    // Sem fim marcado, a palavra não fica enchendo até a próxima chegar.
    expect([for (final w in words) w.end], [500, 3100, 9400]);
    expect(words[0].progress(100), 0);
    expect(words[0].progress(200), closeTo(2 / 7, 0.001));
    expect(words[0].progress(400), closeTo(5.5 / 7, 0.001));
    expect(words[0].progress(500), 1);
  });

  test('verso da vez, voz de fundo e sincronia', () {
    final l = Lyrics(rows: const [LyricRow(at: 0, end: 4000, pause: true), LyricRow(at: 4000, end: 6000), LyricRow(at: 6500, end: -1)]);
    expect([for (final t in [-1, 0, 3999, 4000, 6499, 99999]) l.rowAt(t)], [-1, 0, 0, 1, 1, 2]);
    final row = LyricRow(at: 0, end: 100, back: joinWords(['uh'], [80], [300], 300), backEnd: 300);
    expect([for (final t in [79, 80, 299, 300]) row.backSings(t)], [false, true, true, false]);
    expect([shiftLabel(0), shiftLabel(500), shiftLabel(-1000)], ['0 s', '+0,5 s', '−1,0 s']);
  });

  test('intensidade sobe no trecho forte e assenta no silêncio', () {
    final t = IntensityTracker();
    for (var i = 0; i < 100; i++) {
      t.step(0.033, -20);
    }
    expect(t.value, lessThan(0.05));
    for (var i = 0; i < 15; i++) {
      t.step(0.033, -8);
    }
    expect(t.value, greaterThan(0.7));
    for (var i = 0; i < 150; i++) {
      t.step(0.033, -99);
    }
    expect(t.value, lessThan(0.05));
  });

  test('equalizações salvas', () {
    var l = const EqLibrary().save(' Minha\tEQ 1 ', const [1], pro: false);
    expect(l.simple.single.name, 'Minha EQ 1');
    expect(l.suggest(pro: false), 'Minha EQ 2');
    l = l.save('minha eq 1', const [2], pro: false);
    expect(l.simple.single.gains, [2]);
    expect(l.problem('Personalizado', pro: false), contains('nome do app'));
    expect(l.problem('Minha EQ 1', pro: false), isNull);
    l = l.save('Outra', const [3], pro: false);
    expect(l.problem('Outra', pro: false, renaming: 'Minha EQ 1'), contains('Já existe'));
    expect([for (final e in l.rename('outra', 'Nova', pro: false).simple) e.name], ['minha eq 1', 'Nova']);
    expect(l.remove('OUTRA', pro: false).simple, hasLength(1));
  });

  test('bandas e valores do Labs', () {
    expect([hertz(proHertz.first), hertz(proHertz[16]), hertz(proHertz.last), hertz(1000)], ['20', '707', '20k', '1k']);
    expect([decibels(0), decibels(2.5), decibels(-3)], ['0', '+2,5', '−3']);
    expect(times(85), '0,85×');
    expect(Phone.parse('Sony|XM|in')!.name, 'Sony|XM');
  });

  test('todos os ícones têm desenho dentro do quadrado', () {
    for (final g in [
      Glyphs.plus, Glyphs.star, Glyphs.starFilled, Glyphs.person, Glyphs.note, Glyphs.disc, Glyphs.folder, Glyphs.flask, Glyphs.search, Glyphs.sliders, Glyphs.play, Glyphs.pause, Glyphs.next, Glyphs.previous,
      Glyphs.shuffle, Glyphs.repeat, Glyphs.repeatOne, Glyphs.heart, Glyphs.heartFilled, Glyphs.more, Glyphs.moreVert, Glyphs.back, Glyphs.chevronDown,
      Glyphs.chevronRight, Glyphs.queue, Glyphs.timer, Glyphs.grip, Glyphs.close, Glyphs.wave, Glyphs.lyrics, Glyphs.refresh, Glyphs.grid, Glyphs.rows,
      Glyphs.playNext, Glyphs.addQueue, Glyphs.headphones, Glyphs.speaker, Glyphs.file,
    ]) {
      final box = g.stroke.getBounds().expandToInclude(g.hasFill ? g.fill.getBounds() : g.stroke.getBounds());
      expect(box.longestSide, greaterThan(8));
      expect(const Rect.fromLTRB(0, 0, 24, 24).contains(box.center), isTrue);
    }
  });

  test('artista desconhecido', () {
    final s = Song.fromMap(const {'id': 1, 'artist': '<unknown>', 'uri': 'content://x'});
    expect(s.artist, 'Artista desconhecido');
  });
}
