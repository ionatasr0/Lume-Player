import 'dart:io';
import 'dart:math';
import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart' show OffsetLayer, RenderParagraph;
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lume_mini/floating.dart';
import 'package:lume_mini/dock.dart';
import 'package:lume_mini/art.dart';
import 'package:lume_mini/karaoke.dart';
import 'package:lume_mini/labs.dart';
import 'package:lume_mini/labs_widgets.dart';
import 'package:lume_mini/look.dart';
import 'package:lume_mini/pro_eq.dart';
import 'package:lume_mini/lyrics.dart';
import 'package:lume_mini/lyrics_glimpse.dart';
import 'package:lume_mini/lyrics_settings.dart';
import 'package:lume_mini/move_sheet.dart';
import 'package:lume_mini/song_editor.dart';
import 'package:lume_mini/main.dart';
import 'package:lume_mini/player.dart';
import 'package:lume_mini/player_screen.dart';
import 'package:lume_mini/playlist_editor.dart';
import 'package:lume_mini/playlists.dart';
import 'package:lume_mini/rest.dart';
import 'package:lume_mini/shell.dart';
import 'package:lume_mini/song_drawer.dart';
import 'package:lume_mini/song_store.dart';
import 'package:lume_mini/theme.dart';
import 'package:lume_mini/widgets.dart';

/// Com LUME_TELAS=pasta, cada parada do teste também vira uma imagem, para conferir a aparência.
final _shots = Platform.environment['LUME_TELAS'];

const _names = [
  ('Noite adentro', 'Marés'), ('Vidro', 'Lina Prado'), ('Canção do asfalto', 'Os Postes'), ('Azul demais', 'Marés'),
  ('Um título comprido demais para caber numa linha só da tela', 'Quarteto Imaginário'), ('Ciranda elétrica', 'Lina Prado'),
  ('Passo a passo', 'Tamborim'), ('Sol de março', 'Os Postes'), ('Lanterna', 'Marés'), ('Ímã', 'Tamborim'), ('Maré baixa', 'Marés'), ('Trem das sete', 'Os Postes'),
];

Map<String, Object?> _song(int i) {
  final (title, artist) = _names[i % _names.length];
  final flac = i.isEven;
  return {
    'id': i + 1, 'title': title, 'artist': artist, 'album': 'Álbum $i', 'albumId': i, 'durationMs': 185000 + i * 7000, 'uri': 'content://$i',
    'format': flac ? 'FLAC' : 'MP3', 'lossless': flac, 'added': 1000 - i, 'year': 2000 + i, 'track': i + 1, 'bytes': 30000000, 'words': 'faixa $i ${title.toLowerCase().replaceAll('ç', 'c').replaceAll('ã', 'a')}',
  };
}

String _plain(String s) => s.toLowerCase().replaceAll(RegExp('[áã]'), 'a').replaceAll('é', 'e').replaceAll('ç', 'c').replaceAll('í', 'i');

/// O que o lado Kotlin manda: 24 músicas; "Marés ao vivo" junta quatro delas num álbum só.
Map<String, Object?> _shelves() {
  final songs = [for (var i = 0; i < 24; i++) _song(i)];
  final sizes = {100: [0, 3, 8, 10], for (var i = 0; i < 24; i++) if (![0, 3, 8, 10].contains(i)) i: [i]};
  songs.forEach((s) => sizes[100]!.contains(songs.indexOf(s)) ? s['albumId'] = 100 : null);
  Map<String, Object?> album(int id, List<int> at) {
    final title = id == 100 ? 'Marés ao vivo' : songs[at.first]['album']! as String;
    final artist = songs[at.first]['artist']! as String;
    return {'id': id, 'title': title, 'artist': artist, 'year': songs[at.first]['year'], 'added': songs[at.first]['added'], 'words': _plain('$title $artist'), 'songs': Int32List.fromList(at)};
  }

  final albums = [for (final e in sizes.entries) album(e.key, e.value)];
  final names = {for (final s in songs) s['artist']! as String};
  return {
    'songs': songs,
    'albums': albums,
    'artists': [
      for (final n in names)
        {
          'name': n,
          'words': _plain(n),
          'albums': Int64List.fromList([for (final a in albums) if (a['artist'] == n) a['id']! as int]),
          'songs': Int32List.fromList([for (var i = 0; i < 24; i++) if (songs[i]['artist'] == n) i]),
        },
    ],
    'folders': [
      {'path': '/storage/emulated/0/Music', 'name': 'Music', 'songs': Int32List.fromList([for (var i = 0; i < 14; i++) i])},
      {'path': '/Download', 'name': 'Download', 'songs': Int32List.fromList([for (var i = 14; i < 23; i++) i])},
      {'path': '/storage/1A2B-3C4D/Discos/Vidro', 'name': 'Vidro (cartão)', 'songs': Int32List.fromList([23])},
    ],
  };
}

/// Uma letra como o Kotlin manda: introdução, versos palavra por palavra e um com voz de fundo.
Map<String, Object?> _words(String text, int at, int each) {
  final parts = text.split(' ');
  return {
    'texts': [for (final (i, p) in parts.indexed) i == parts.length - 1 ? p : '$p '],
    'starts': Int64List.fromList([for (var i = 0; i < parts.length; i++) at + i * each]),
    'ends': Int64List.fromList([for (var i = 0; i < parts.length; i++) at + (i + 1) * each]),
  };
}

Map<String, Object?> _lyrics({bool word = true, String origin = 'Online'}) {
  const lines = ['A rua acende devagar', 'e eu ainda sei teu nome', 'Noite adentro, sem pressa nenhuma de chegar a lugar nenhum', 'o rádio chia uma canção', 'que ninguém mais lembrou', 'Fica mais um pouco', 'fica até clarear', 'depois a gente vê'];
  return {
    'plain': lines.join('\n'),
    'source': origin == 'Online' ? 'Better Lyrics (online)' : 'Arquivo .lrc da pasta',
    'origin': origin,
    'originLabel': origin == 'Online' ? 'Letra automática' : 'Arquivo',
    'wordTiming': word,
    'rows': [
      {'at': 0, 'end': 50000},
      for (final (i, text) in lines.indexed)
        {
          'at': 50000 + i * 5000,
          'end': 54500 + i * 5000,
          'text': text,
          'words': word ? _words(text, 50000 + i * 5000, 4500 ~/ text.split(' ').length) : null,
          'back': i == 2 ? _words('sem pressa, oh', 63500, 900) : null,
        },
    ],
  };
}

Map<String, Object?> _answer(Map<String, Object?>? lyrics, {String choice = 'Auto', bool hasFile = false, int shift = 0, bool couldImprove = false}) =>
    {'lyrics': lyrics, 'choice': choice, 'hasFile': hasFile, 'shift': shift, 'couldImprove': couldImprove};

const _config = <String, Object?>{
  'synced': true, 'word': true, 'glow': true, 'size': 'm', 'files': true, 'embedded': true, 'online': true, 'save': true, 'network': true, 'asked': true, 'internet': true,
};

Map<String, Object?> _labs([Map<String, Object?> changes = const {}]) => {
      'eqEnabled': true, 'preset': 'Plano', 'gains': Float64List(10), 'bass': 0, 'fadeOut': false, 'fadeSeconds': 6, 'skipSilence': false, 'slowed': false, //
      'slowSpeed': 85, 'reverb': 0, 'surround': false, 'funMode': 0, 'proEq': false, 'proGains': Float64List(32), 'proPreset': '', 'reverbSize': 60, //
      'reverbDamp': 40, 'reverbPreDelay': 20, 'reverbType': 0, 'surroundSpeed': 35, 'surroundDepth': 100, 'crossfeed': 0, 'night': 0, 'vintage': 0, //
      'width': 100, 'karaoke': false, 'echo': 0, 'echoTime': 320, 'echoFeedback': 35, 'chorus': 0, 'exciter': 0, 'deEsser': 0, 'toneBass': 0, //
      'toneTreble': 0, 'hpMine': '', 'hpTarget': '', 'hpAmount': 100, 'hpNeutral': 'jm1', 'bitPerfect': false, ...changes,
    };

Map<String, Object?> _preset(String name, List<double> gains) => {
      'name': name,
      'gains': Float64List.fromList(gains),
      'pro': Float64List.fromList([for (var i = 0; i < 32; i++) gains[i * 10 ~/ 32]]),
    };

Future<Uint8List> _picture(int seed, int px) async {
  final recorder = ui.PictureRecorder();
  final canvas = Canvas(recorder);
  final size = px.toDouble();
  final hue = seed * 47.0 % 360;
  canvas.drawRect(
    Offset.zero & Size.square(size),
    Paint()..shader = ui.Gradient.linear(Offset.zero, Offset(size, size), [HSLColor.fromAHSL(1, hue, 0.6, 0.6).toColor(), HSLColor.fromAHSL(1, (hue + 60) % 360, 0.7, 0.25).toColor()]),
  );
  canvas.drawCircle(Offset(size * 0.5, size * 0.45), size * 0.25, Paint()..color = HSLColor.fromAHSL(1, (hue + 180) % 360, 0.6, 0.7).toColor());
  final image = await recorder.endRecording().toImage(px, px);
  return (await image.toByteData(format: ui.ImageByteFormat.png))!.buffer.asUint8List();
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final sent = <MethodCall>[];
  final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  late LumePlayer player;
  var answer = _answer(null);
  var adjustments = <String>[];
  var refuse = false;
  var wantsPlayer = false;
  Map<String, Object?> Function(Map<String, Object?>)? change;
  late Map<(int, int), Uint8List> art;
  final playing = <Object?, Object?>{
    'ids': Int64List.fromList([for (var i = 1; i <= 24; i++) i]),
    'keys': Int32List.fromList([for (var i = 1; i <= 24; i++) i]),
    'songs': const <Object?>[],
    'index': 0,
    'upcoming': Int32List.fromList([for (var i = 1; i < 24; i++) i]),
    // Parado: tocando, os relógios da tela nunca deixariam o teste sossegar.
    'playing': false,
    'positionMs': 62000,
    'durationMs': 185000,
    'speed': 1.0,
    'shuffle': false,
    'repeat': 2,
    'origin': 'Todas as músicas',
    'error': null,
  };

  setUpAll(() async {
    for (final (family, file) in const [('Inter', 'inter'), ('Sora', 'sora'), ('Bricolage', 'bricolage')]) {
      final bytes = File('assets/fonts/$file.ttf').readAsBytesSync();
      await (FontLoader(family)..addFont(Future.value(ByteData.sublistView(bytes)))).load();
    }
  });

  Future<void> settle(WidgetTester tester) async {
    // Imagem de verdade só abre fora do relógio falso do teste.
    for (var i = 0; i < 6; i++) {
      await tester.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 15)));
      await tester.pump(const Duration(milliseconds: 350));
    }
  }

  Future<void> shot(WidgetTester tester, String name) async {
    if (_shots == null) return;
    final view = tester.binding.renderViews.first;
    await tester.runAsync(() async {
      final layer = view.debugLayer! as OffsetLayer;
      final image = await layer.toImage(Offset.zero & tester.view.physicalSize);
      final png = (await image.toByteData(format: ui.ImageByteFormat.png))!;
      File('$_shots/$name.png').writeAsBytesSync(png.buffer.asUint8List());
    });
  }

  Future<void> open(WidgetTester tester, {bool music = true, Size size = const Size(1080, 2408), double ratio = 2.625, double bottom = 126, FakeViewPadding? insets}) async {
    sent.clear();
    change = null;
    // O que um teste deixou pronto é do relógio falso dele.
    Artwork.forget();
    Rest.auto.value = true;
    Rest.amoled.value = false;
    Rest.barsHidden.value = false;
    tester.view.physicalSize = size;
    tester.view.devicePixelRatio = ratio;
    tester.view.padding = tester.view.viewPadding = insets ?? FakeViewPadding(top: 80, bottom: bottom);
    addTearDown(tester.view.reset);
    art = {};
    await tester.runAsync(() async {
      for (var i = 1; i <= 24; i++) {
        art[(i, 132)] = await _picture(i, 132);
      }
      for (var i = 1; i <= 24; i++) {
        art[(i, 1024)] = await _picture(i, 600);
        art[(i, 96)] = await _picture(i, 12);
      }
    });
    messenger.setMockMethodCallHandler(const MethodChannel('lume/library'), (call) async {
      final args = call.arguments as Map<Object?, Object?>?;
      switch (call.method) {
        case 'permission':
          return true;
        case 'songs':
          return change == null ? _shelves() : change!(_shelves());
        case 'art':
          final px = args!['px']! as int;
          return art[(args['id']! as int, px == 320 ? 132 : px)];
        case 'backdrop':
          final png = art[(args!['id']! as int, 96)];
          return png;
        case 'report':
          return 'REGISTRO';
        case 'mosaic':
          return art[(1, 1024)];
        case 'fileDetails':
          return <String, Object?>{'bytes': 31457280, 'file': '01 - Noite adentro.flac', 'path': '/storage/emulated/0/Music/Marés/01 - Noite adentro.flac', 'folder': '/storage/emulated/0/Music', 'mime': 'audio/flac', 'rate': 44100, 'bits': 16, 'channels': 2, 'kbps': 912, 'plays': 3};
        case 'soundPath':
          return <String, Object?>{'adjustments': adjustments, 'bitPerfectWanted': false, 'sdk': 34, 'channels': args!['deep'] == true ? 2 : null};
        case 'share':
          sent.add(call);
        case 'places':
          return <String, Object?>{'now': 'Download', 'folders': ['Music', 'Music/Marés', 'Music/Samba', 'Podcasts/Samba'], 'canReturn': false, 'whatsapp': true};
        case 'moveFile':
          sent.add(call);
          if (refuse) throw PlatformException(code: 'desistiu');
        case 'deleteFile':
          sent.add(call);
          if (refuse) throw PlatformException(code: 'desistiu');
        case 'copyFile':
          sent.add(call);
          return 501;
        case 'undoCopy':
          sent.add(call);
        case 'wantsPlayer':
          return wantsPlayer;
        case 'folderInfo':
          return <String, int>{'total': 128 << 30, 'free': 41 << 30, 'plays': 87};
        case 'setFolderOrder':
        case 'setLook':
        case 'hideBars':
        case 'setAutoRest':
        case 'setAmoledRest':
          sent.add(call);
      }
      return null;
    });
    messenger.setMockMethodCallHandler(const MethodChannel('lume/player'), (call) async {
      if (call.method != 'pulse') sent.add(call);
      return call.method == 'engine'
          ? <String, Object?>{'active': true, 'codec': 'FLAC', 'bits': 24, 'rate': 48000, 'float': true, 'underruns': 0, 'output': 'Fone', 'api': 'AAudio'}
          : null;
    });
    LyricsLink.receive(_config);
    messenger.setMockMethodCallHandler(const MethodChannel('lume/lyrics'), (call) async {
      if (call.method != 'level') sent.add(call);
      return switch (call.method) { 'load' => answer, 'level' => -14.0, 'hasTrack' => true, 'saved' => {'count': 3, 'status': 'achou, com tempo por palavra'}, 'pickFile' => false, _ => null };
    });
    LabsLink.receive({
      'sdk': 34,
      'presets': [
        _preset('Plano', List.filled(10, 0)),
        _preset('Quente', const [3, 3, 2, 1, 0, -1, -1, 0, 1, 1]),
        _preset('V', const [6, 5, 3, 0, -3, -3, 0, 3, 5, 6]),
        _preset('JM-1', const [-5, -4.4, -2.5, -0.8, 0.1, 0.6, 0, -0.8, -1.2, 4.6]),
      ],
      'saved': {'simple': <Object?>[], 'pro': <Object?>[]},
      'labs': _labs(),
    });
    final engine = _labs();
    messenger.setMockMethodCallHandler(const MethodChannel('lume/labs'), (call) async {
      sent.add(call);
      // Como o Kotlin: guarda e devolve como ficou.
      if (call.method == 'set') {
        (call.arguments as Map).cast<String, Object?>().forEach((k, v) => engine[k] = v is List ? Float64List.fromList(v.cast<double>()) : v);
        return engine;
      }
      return call.method != 'phones'
          ? null
          : [
              if ((call.arguments as Map)['query'] == '') {'name': '__tipico__', 'type': 'bud', 'source': '120'},
              {'name': 'Sony WF-1000XM4', 'type': 'in', 'source': 'crinacle'},
              {'name': 'HUAWEI FreeBuds 4i', 'type': 'in', 'source': 'Rtings'},
            ];
    });
    // Como o Kotlin: guarda e devolve tudo como ficou.
    adjustments = [];
    var lists = <Map<String, Object?>>[
      {'id': 71, 'name': 'Estrada', 'ids': Int64List.fromList([1, 3, 5, 7, 9]), 'missing': 0, 'cover': null},
      {'id': 72, 'name': 'Domingo de chuva', 'ids': Int64List.fromList([2, 999, 4]), 'missing': 2, 'cover': null},
    ];
    final stars = <int>{71};
    Map<String, Object?> all() => {'playlists': [for (final p in lists) {...p}], 'starred': Int64List.fromList(stars.toList())};
    Playlists.receive(all());
    Playlists.receive({'top': Int64List.fromList([2, 1, 4]), 'recent': Int64List.fromList([1, 2, 3, 4, 5])});
    messenger.setMockMethodCallHandler(const MethodChannel('lume/playlists'), (call) async {
      sent.add(call);
      final a = (call.arguments as Map?)?.cast<String, Object?>() ?? {};
      final at = lists.indexWhere((p) => p['id'] == a['id']);
      List<int> ids() => at < 0 ? const [] : lists[at]['ids']! as List<int>;
      switch (call.method) {
        case 'save':
          final id = a['id'] ?? 90 + lists.length;
          final name = (a['name']! as String).trim();
          final now = {'id': id, 'name': name.isEmpty ? 'Nova playlist' : name, 'ids': a['ids'], 'missing': 0, 'cover': a['cover']};
          at < 0 ? lists.add(now) : lists[at] = now;
          return {...all(), 'saved': id};
        case 'add':
          lists[at]['ids'] = Int64List.fromList([...ids(), ...a['ids']! as List<int>]);
        case 'remove':
          lists[at]['ids'] = Int64List.fromList([for (final i in ids()) if (!(a['ids']! as List<int>).contains(i)) i]);
        case 'rename':
          lists[at]['name'] = a['name'];
        case 'delete':
          lists = [for (final p in lists) if (p['id'] != a['id']) p];
        case 'star':
          stars.contains(a['id']) ? stars.remove(a['id']) : stars.add(a['id']! as int);
        case 'restore':
          lists.add({'id': 80, 'name': 'Festa', 'ids': Int64List.fromList([1, 2, 3]), 'missing': 2, 'cover': null});
        case 'load':
          return {'name': 'Festa', 'found': 3, 'missing': 2, 'names': ['Tamborim · Samba da laje', 'Marés · Onda curta']};
        case 'export':
          return true;
        case 'pickCover' || 'dropCover':
          return null;
      }
      return all();
    });
    Look.now
      ..theme = LumeTheme.preto
      ..change(theme: LumeTheme.preto, artists: false, albumColumns: 2, artistColumns: 3, insideColumns: 1, columns: 1, sort: SongSort.recentes, descending: true);
    player = LumePlayer();
    await tester.pumpWidget(LumeApp(player: player, store: SongStore(player)));
    await settle(tester);
    if (music) {
      player.apply(playing);
      await settle(tester);
    }
    sent.clear();
  }

  ShellState shell(WidgetTester tester) => tester.state<ShellState>(find.byType(Shell));

  testWidgets('tocar uma faixa da lista toca a partir dela', (tester) async {
    await open(tester, music: false);
    await tester.tap(find.text('Vidro').first);
    final call = sent.singleWhere((c) => c.method == 'play');
    expect((call.arguments as Map)['start'], 1);
    expect((call.arguments as Map)['from'], 'Todas as músicas');
    await settle(tester);
  });

  testWidgets('filtro de pasta e Organizar', (tester) async {
    await open(tester);
    await shot(tester, '1-faixas');
    await tester.tap(find.text('Download'));
    await settle(tester);
    await tester.tap(find.text('Tocar'));
    expect(((sent.last.arguments as Map)['ids'] as List).length, 9);
    await tester.tap(find.text('Tudo'));
    await tester.tap(find.text('Organizar'));
    await settle(tester);
    await shot(tester, '2-organizar');
    await tester.tap(find.text('3×3'));
    await tester.tap(find.text('Nome'));
    expect(Look.now.columns, 3);
    expect(Look.now.descending, isFalse);
    await tester.tapAt(const Offset(30, 800));
    await settle(tester);
    await shot(tester, '3-grade3');
    Look.now.change(columns: 2);
    await settle(tester);
    await shot(tester, '3-grade2');
    Look.now.change(columns: 4);
    await settle(tester);
    await shot(tester, '3-grade4');
  });

  testWidgets('segurar a faixa abre as opções', (tester) async {
    await open(tester);
    await tester.longPress(find.text('Canção do asfalto').first);
    await settle(tester);
    await shot(tester, '4-menu');
    await tester.tap(find.text('A seguir'));
    expect(sent.last.method, 'playNext');
    expect((sent.last.arguments as Map)['ids'], [3]);
    await settle(tester);
    expect(find.text('A seguir'), findsNothing);
  });

  testWidgets('busca ignora acento e toca o que achou', (tester) async {
    await open(tester);
    await tester.tap(find.bySemanticsLabel('Buscar'));
    await settle(tester);
    await tester.enterText(find.byType(TextField), 'cançao');
    await settle(tester);
    await shot(tester, '5-busca');
    expect(find.text('Canção do asfalto'), findsNWidgets(2));
    await tester.enterText(find.byType(TextField), 'zzz');
    await settle(tester);
    expect(find.text('Nada encontrado para “zzz”.'), findsOneWidget);
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(find.byType(TextField), findsNothing);
  });

  testWidgets('o player abre pelo miniplayer, troca de painel e fecha arrastando', (tester) async {
    await open(tester);
    final s = shell(tester);
    await tester.tap(find.bySemanticsLabel(RegExp('Abrir o player')).first);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 120));
    await shot(tester, '6-player-abrindo');
    await settle(tester);
    expect(s.playerSlide.covering, isTrue);
    await shot(tester, '7-player');
    expect(tester.getCenter(find.bySemanticsLabel('Fechar player')).dy, lessThan(80));
    await tester.tap(find.text('Letras'));
    await settle(tester);
    await shot(tester, '8-painel');
    expect(find.text('Sem letra para esta música'), findsOneWidget);
    await tester.tap(find.text('Player'));
    await settle(tester);

    // Um tantinho e volta; depois, longe o bastante para fechar.
    var hand = await tester.startGesture(const Offset(200, 300));
    await hand.moveBy(const Offset(0, 30));
    await hand.moveBy(const Offset(0, 60));
    await tester.pump(const Duration(seconds: 1));
    expect(s.playerSlide.covering, isFalse);
    await hand.up();
    await settle(tester);
    expect(s.playerSlide.covering, isTrue);
    hand = await tester.startGesture(const Offset(200, 300));
    await hand.moveBy(const Offset(0, 30));
    await hand.moveBy(const Offset(0, 300));
    await tester.pump(const Duration(seconds: 1));
    await hand.up();
    await settle(tester);
    expect(s.playerSlide.isOpen, isFalse);
    expect(s.playerSlide.shown, isFalse);
  });

  testWidgets('a barra de tempo pula para onde o dedo toca', (tester) async {
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    final bar = tester.getRect(find.bySemanticsLabel('Posição da música'));
    await tester.tapAt(Offset(bar.left + bar.width / 2, bar.center.dy));
    final call = sent.singleWhere((c) => c.method == 'seek');
    expect((call.arguments as Map)['ms'], closeTo(92500, 600));
  });

  testWidgets('voltar fecha a fila, depois o player, depois a aba', (tester) async {
    await open(tester);
    final s = shell(tester);
    s.goTo(LumeTab.labs);
    await settle(tester);
    expect(s.tab.value, LumeTab.labs);
    s.openPlayer();
    await settle(tester);
    await tester.tap(find.text('Fila'));
    await settle(tester);
    expect(s.queueSlide.covering, isTrue);
    await shot(tester, '9-fila');
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(s.queueSlide.shown, isFalse);
    expect(s.playerSlide.covering, isTrue);
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(s.playerSlide.shown, isFalse);
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(s.tab.value, LumeTab.faixas);
    expect(find.text('Vidro'), findsWidgets);
  });

  testWidgets('tocando, o tempo anda e trocar de faixa atualiza as telas', (tester) async {
    await open(tester);
    player.apply({...playing, 'playing': true});
    shell(tester).openPlayer();
    await settle(tester);
    expect(find.bySemanticsLabel('Pausar'), findsOneWidget);
    player.apply({...playing, 'playing': true, 'index': 1, 'positionMs': 0, 'upcoming': Int32List.fromList([2, 3])});
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    await settle(tester);
    expect(find.descendant(of: find.byType(PlayerScreen), matching: find.text('Lina Prado')), findsOneWidget);
    // Acabou a fila: o player sai e a lista volta.
    player.apply({...playing, 'index': -1, 'ids': Int64List(0), 'keys': Int32List(0), 'upcoming': Int32List(0)});
    await settle(tester);
    expect(find.byType(PlayerScreen), findsNothing);
    expect(shell(tester).playerSlide.covering, isFalse);
    expect(find.text('Faixas'), findsOneWidget);
  });

  testWidgets('favorita e timer', (tester) async {
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Favoritar'));
    expect(sent.last.method, 'favorite');
    player.apply({'favorites': Int64List.fromList([1])});
    await settle(tester);
    expect(find.bySemanticsLabel('Remover das favoritas'), findsOneWidget);
    await tester.tap(find.bySemanticsLabel('Mais opções'));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel(RegExp('Timer para dormir')));
    await settle(tester);
    await shot(tester, '10-timer');
    await tester.tap(find.text('30'));
    expect((sent.last.arguments as Map)['minutes'], 30);
    await settle(tester);
  });

  testWidgets('tema claro e cor mudam na hora e são guardados', (tester) async {
    await open(tester);
    await tester.tap(find.bySemanticsLabel('Ajustes'));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Claro'));
    await tester.tap(find.bySemanticsLabel('Cor de destaque 4'));
    await settle(tester);
    await shot(tester, '11-ajustes-claro');
    expect(sent.last.method, 'setLook');
    expect((sent.last.arguments as Map)['theme'], 'claro');
    expect((sent.last.arguments as Map)['accent'], 0xFFE8734A.toSigned(32));
    await tester.drag(find.text('Letras').last, const Offset(0, -500));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel(RegExp('Diagnóstico')));
    await settle(tester);
    expect(find.textContaining('saída Fone por AAudio em 32 bits', findRichText: true), findsWidgets);
    await shot(tester, '12-diagnostico-claro');
    await tester.binding.handlePopRoute();
    await settle(tester);
    await tester.binding.handlePopRoute();
    await settle(tester);
    await shot(tester, '13-faixas-claro');
    shell(tester).openPlayer();
    await settle(tester);
    await shot(tester, '14-player-claro');
  });

  testWidgets('letra grande do Android não quebra as telas', (tester) async {
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await open(tester);
    await shot(tester, '15-letra-grande');
    Look.now.change(columns: 3);
    await settle(tester);
    shell(tester).openPlayer();
    await settle(tester);
    await shot(tester, '16-letra-grande-player');
  });

  testWidgets('Coleção: álbuns, artistas, e do álbum para o artista', (tester) async {
    await open(tester);
    final s = shell(tester);
    s.goTo(LumeTab.colecao);
    await settle(tester);
    await shot(tester, '20-albuns');
    expect(find.text('21 álbuns'), findsOneWidget);
    expect(find.text('Tocando'), findsOneWidget);
    await tester.tap(find.text('Marés ao vivo'));
    await settle(tester);
    await shot(tester, '21-album');
    // A tela do álbum toca o disco inteiro, na ordem, a partir da faixa tocada.
    await tester.scrollUntilVisible(find.text('Lanterna'), 200, scrollable: find.byType(Scrollable).last);
    await settle(tester);
    await shot(tester, '22-album-rolado');
    await tester.tap(find.text('Lanterna'));
    expect((sent.last.arguments as Map)['ids'], [1, 4, 9, 11]);
    expect((sent.last.arguments as Map)['start'], 2);
    expect((sent.last.arguments as Map)['from'], 'Marés ao vivo');
    s.openArtist('Marés');
    await settle(tester);
    await shot(tester, '23-artista');
    expect(find.textContaining('álbuns · 8 músicas'), findsOneWidget);
    s.openArtist('Marés');
    await settle(tester);
    // Pedir de novo a mesma tela não empilha: dois "voltar" bastam.
    await tester.binding.handlePopRoute();
    await settle(tester);
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(find.text('Coleção'), findsOneWidget);
    await tester.tap(find.text('Artistas'));
    await settle(tester);
    await shot(tester, '24-artistas');
    expect(find.text('5 artistas'), findsOneWidget);
    expect((sent.last.arguments as Map)['artists'], isTrue);
  });

  testWidgets('Pastas: lugares, estrela, ordem, pesquisa e detalhes', (tester) async {
    await open(tester);
    shell(tester).goTo(LumeTab.pastas);
    await settle(tester);
    expect(find.text('Cartão SD'), findsOneWidget);
    expect(find.text('Memória interna'), findsOneWidget);
    await tester.tap(find.bySemanticsLabel('Favoritar Music'));
    expect((sent.last.arguments as Map)['path'], '/storage/emulated/0/Music');
    player.apply({'starred': <Object?>['/storage/emulated/0/Music']});
    await settle(tester);
    await shot(tester, '30-pastas');
    await tester.longPress(find.text('Music'));
    await settle(tester);
    await shot(tester, '31-detalhes');
    expect(find.text('87'), findsOneWidget);
    await tester.tap(find.bySemanticsLabel('Fechar'));
    await settle(tester);

    await tester.tap(find.text('Music'));
    await settle(tester);
    await shot(tester, '32-pasta');
    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    await tester.tap(find.bySemanticsLabel(RegExp('^Ordenar')));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Duração'));
    await settle(tester);
    await shot(tester, '33-pasta-menu');
    expect(sent.last.method, 'setFolderOrder');
    expect(sent.last.arguments, {'path': '/storage/emulated/0/Music', 'mode': 'duracao', 'desc': true});
    await tester.tapAt(const Offset(30, 800));
    await settle(tester);
    await tester.tap(find.text('Tocar'));
    expect(((sent.last.arguments as Map)['ids'] as List).first, 14);

    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    await tester.tap(find.text('Pesquisar aqui'));
    await settle(tester);
    await tester.enterText(find.byType(TextField), 'vidro');
    await settle(tester);
    await shot(tester, '34-pasta-pesquisa');
    expect(find.text('Vidro'), findsNWidgets(2));
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(find.byType(TextField), findsNothing);
    Look.now.change(insideColumns: 3);
    await settle(tester);
    await shot(tester, '35-pasta-grade');
  });

  testWidgets('do player para o álbum: o player desce', (tester) async {
    await open(tester);
    final s = shell(tester)..openPlayer();
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    await shot(tester, '40-menu-player');
    await tester.tap(find.text('Ir para o álbum'));
    await settle(tester);
    expect(s.playerSlide.shown, isFalse);
    expect(find.text('Marés ao vivo'), findsOneWidget);
  });

  testWidgets('fila: arrastar muda a ordem, solta em cima toca, toque longo sobe', (tester) async {
    await open(tester);
    final s = shell(tester)..openPlayer();
    await settle(tester);
    s.queueSlide.open();
    await settle(tester);
    final first = tester.getCenter(find.bySemanticsLabel('Mudar a ordem').first);
    const row = Offset(0, 68);
    int key(int at) => player.upcoming[at].key;

    var hand = await tester.startGesture(first);
    await tester.pump(const Duration(milliseconds: 600));
    await hand.moveBy(row * 2.1);
    await tester.pump(const Duration(milliseconds: 200));
    await shot(tester, '41-fila-arrastando');
    expect(find.text('Arraste até aqui'), findsOneWidget);
    await hand.up();
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 200));
    await tester.pump();
    expect([key(0), key(1), key(2)], [3, 4, 2]);
    expect(sent.last.arguments, {'key': 2, 'target': 4});
    await settle(tester);

    hand = await tester.startGesture(first + row);
    await tester.pump(const Duration(milliseconds: 600));
    await hand.moveTo(tester.getCenter(find.text('Arraste até aqui')));
    await tester.pump(const Duration(milliseconds: 200));
    await shot(tester, '42-fila-tocar-agora');
    expect(find.text('Solte para tocar agora'), findsOneWidget);
    await hand.up();
    await settle(tester);
    expect(sent.last.method, 'playNow');
    expect(sent.last.arguments, {'key': 4});

    await tester.longPressAt(first + row * 2 - const Offset(200, 0));
    await settle(tester);
    expect(sent.last.method, 'move');
    expect(key(0), 2);

    // Na borda de baixo a lista anda sozinha e o arrasto continua valendo.
    final last = tester.view.physicalSize.height / tester.view.devicePixelRatio - 20;
    hand = await tester.startGesture(first);
    await tester.pump(const Duration(milliseconds: 600));
    await hand.moveTo(Offset(first.dx, last));
    for (var i = 0; i < 300; i++) {
      await tester.pump(const Duration(milliseconds: 16));
    }
    await hand.up();
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 200));
    await tester.pump();
    expect(player.upcoming.last.key, 2);
    await settle(tester);

    // A fila mudou no meio do arrasto: ele é largado, sem mexer em nada.
    hand = await tester.startGesture(first + row);
    await tester.pump(const Duration(milliseconds: 600));
    player.apply({...playing, 'index': 1, 'upcoming': Int32List.fromList([2, 3, 4])});
    sent.clear();
    await tester.pump();
    await hand.moveBy(row);
    await hand.up();
    await settle(tester);
    expect(sent, isEmpty);
    expect(find.text('Tocando agora'), findsOneWidget);
  });

  testWidgets('busca mostra artistas e álbuns', (tester) async {
    await open(tester);
    await tester.tap(find.bySemanticsLabel('Buscar'));
    await settle(tester);
    await tester.enterText(find.byType(TextField), 'mares');
    await settle(tester);
    await shot(tester, '43-busca-tudo');
    await tester.tap(find.text('Marés ao vivo'));
    await settle(tester);
    expect(find.textContaining('4 músicas'), findsOneWidget);
  });

  testWidgets('telas novas no tema claro e com letra grande', (tester) async {
    await open(tester);
    Look.now.change(theme: LumeTheme.claro);
    final s = shell(tester)..goTo(LumeTab.colecao);
    await settle(tester);
    await shot(tester, '50-albuns-claro');
    s.openAlbum(100);
    await settle(tester);
    await shot(tester, '51-album-claro');
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await settle(tester);
    await shot(tester, '52-album-grande');
    s.openFolder('/storage/emulated/0/Music');
    await settle(tester);
    await shot(tester, '53-pasta-grande');
    s.goTo(LumeTab.pastas);
    await settle(tester);
    await shot(tester, '54-pastas-grande');
    await tester.longPress(find.text('Music'));
    await settle(tester);
    await shot(tester, '55-detalhes-grande');
  });

  Future<void> openLyrics(WidgetTester tester) async {
    shell(tester).openPlayer();
    await settle(tester);
    await tester.tap(find.text('Letras'));
    await settle(tester);
  }

  testWidgets('letra palavra por palavra: segue a música, toca no verso e solta o relógio', (tester) async {
    answer = _answer(_lyrics());
    await open(tester);
    await openLyrics(tester);
    expect(sent.any((c) => c.method == 'keepOn' && (c.arguments as Map)['on'] == true), isTrue);
    await shot(tester, '60-letra');
    expect(find.byType(KaraokeLine), findsNWidgets(2));
    player.apply({...playing, 'playing': true, 'positionMs': 63900});
    for (var i = 0; i < 60; i++) {
      await tester.pump(const Duration(milliseconds: 16));
    }
    await shot(tester, '61-letra-tocando');
    player.apply({...playing, 'positionMs': 65600});
    await settle(tester);
    // O verso já é outro, mas a voz de fundo do anterior continua cantando.
    await shot(tester, '62-letra-fundo');
    expect(find.byType(KaraokeLine), findsNWidgets(2));
    await tester.tap(find.text('que ninguém mais lembrou'));
    expect((sent.last.arguments as Map)['ms'], 70000);
    player.apply({...playing, 'positionMs': 20000});
    await settle(tester);
    await shot(tester, '63-letra-pausa');
    expect(find.byType(PauseDot), findsOneWidget);
    // O player desce: a tela pode apagar.
    shell(tester).playerSlide.close();
    await settle(tester);
    expect((sent.lastWhere((c) => c.method == 'keepOn').arguments as Map)['on'], isFalse);
  });

  testWidgets('a quebra de linha não muda quando o verso acende', (tester) async {
    answer = _answer(_lyrics());
    await open(tester);
    await openLyrics(tester);
    final lit = tester.getSize(find.byType(KaraokeLine).first).height;
    player.apply({...playing, 'positionMs': 70000});
    await settle(tester);
    expect(tester.getSize(find.textContaining('Noite adentro, sem')).height, lit);
  });

  testWidgets('menu da letra: escolher, sincronia e arquivo', (tester) async {
    answer = _answer(_lyrics(word: false, origin: 'File'), hasFile: true);
    await open(tester);
    await openLyrics(tester);
    await shot(tester, '64-letra-linha');
    await tester.tap(find.bySemanticsLabel(RegExp('^Letra: Arquivo')));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Mais cedo'));
    await settle(tester);
    expect(sent.lastWhere((c) => c.method == 'shift').arguments, {'id': 1, 'ms': -500});
    expect(find.text('Sincronia · −0,5 s'), findsOneWidget);
    await shot(tester, '65-letra-menu');
    await tester.tap(find.text('Da faixa'));
    await settle(tester);
    expect(sent.lastWhere((c) => c.method == 'choose').arguments, {'id': 1, 'choice': 'Track'});
    expect(sent.last.method, 'load');
  });

  testWidgets('sem letra e a pergunta da busca online', (tester) async {
    answer = _answer(null, couldImprove: true);
    await open(tester);
    LyricsLink.receive({..._config, 'network': false, 'asked': false});
    await openLyrics(tester);
    await shot(tester, '66-letra-pergunta');
    await tester.tap(find.text('Sempre permitir'));
    await settle(tester);
    expect(sent.lastWhere((c) => c.method == 'answer').arguments, {'allow': true});
    // O Kotlin confirma a permissão: busca de novo, agora com rede.
    sent.clear();
    answer = _answer(_lyrics());
    LyricsLink.receive(_config);
    await settle(tester);
    expect(sent.where((c) => c.method == 'load'), hasLength(1));
    expect(find.byType(KaraokeLine), findsWidgets);
  });

  testWidgets('sem letra: escolher um arquivo que não é letra avisa', (tester) async {
    answer = _answer(null);
    await open(tester);
    await openLyrics(tester);
    await shot(tester, '67-sem-letra');
    await tester.tap(find.text('Escolher arquivo .lrc'));
    await settle(tester);
    expect(find.textContaining('não parece uma letra'), findsOneWidget);
  });

  testWidgets('a letra que chega atrasada entra; a de outra música não', (tester) async {
    answer = _answer(null);
    await open(tester);
    await openLyrics(tester);
    answer = _answer(_lyrics());
    LyricsLink.receive({'arrived': 2});
    await settle(tester);
    expect(find.text('Sem letra para esta música'), findsOneWidget);
    LyricsLink.receive({'arrived': 1});
    await settle(tester);
    expect(find.text('Sem letra para esta música'), findsNothing);
  });

  testWidgets('Ajustes de letra', (tester) async {
    answer = _answer(_lyrics());
    await open(tester);
    await tester.tap(find.bySemanticsLabel('Ajustes'));
    await settle(tester);
    await tester.tap(find.text('Palavra por palavra quando disponível'));
    await settle(tester);
    await shot(tester, '68-ajustes-letras');
    await tester.tap(find.text('Palavra por palavra quando disponível'));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Grande'));
    await settle(tester);
    expect((sent.lastWhere((c) => c.method == 'set').arguments as Map)['word'], isFalse);
    expect((sent.last.arguments as Map)['size'], 'g');
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await settle(tester);
    await openLyrics(tester);
    await shot(tester, '69-letra-grande');
  });

  // Prévia da letra e modo de descanso.

  Iterable<Object?> told(String method) => sent.where((c) => c.method == method).map((c) => (c.arguments as Map)['on']);

  Future<Rest> openPlaying(WidgetTester tester, {Map<String, Object?>? lyrics, Map<String, Object?> state = const {}}) async {
    answer = _answer(lyrics);
    await open(tester);
    player.apply({...playing, 'playing': true, ...state});
    shell(tester).openPlayer();
    await settle(tester);
    return shell(tester).rest;
  }

  KaraokeLine verse(WidgetTester tester) => tester.widget(find.byType(KaraokeLine));

  /// Nada do player encosta em nada nem sai da tela.
  void fits(WidgetTester tester) {
    final screen = tester.view.physicalSize / tester.view.devicePixelRatio;
    final glimpse = tester.getRect(find.byType(LyricsGlimpse));
    expect(glimpse.bottom, lessThanOrEqualTo(tester.getRect(find.byType(SeekBar)).top + 0.5));
    expect(glimpse.left, greaterThanOrEqualTo(0));
    expect(glimpse.right, lessThanOrEqualTo(screen.width));
    expect(tester.takeException(), isNull);
  }

  testWidgets('prévia: só o verso de agora, muda com a música e abre a letra', (tester) async {
    answer = _answer(_lyrics());
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    await shot(tester, '130-previa');
    // Verso grande: inteiro, em duas linhas.
    expect(verse(tester).text, 'Noite adentro, sem pressa nenhuma de chegar a lugar nenhum');
    expect(tester.getSize(find.byType(KaraokeLine)).height, greaterThan(40));
    expect(find.text('o rádio chia uma canção'), findsNothing);
    fits(tester);
    final title = tester.getTopLeft(find.text('Marés').hitTestable());
    player.apply({...playing, 'positionMs': 70000});
    await settle(tester);
    // O nome não pula quando o tamanho do verso muda.
    expect(tester.getTopLeft(find.text('Marés').hitTestable()), title);
    expect(verse(tester).text, 'que ninguém mais lembrou');
    expect(find.text('Fica mais um pouco'), findsNothing);
    expect(find.text('o rádio chia uma canção'), findsNothing);
    await shot(tester, '138-previa-curta');
    // Introdução: ninguém canta, nada escrito, e o nome no mesmo lugar.
    player.apply({...playing, 'positionMs': 20000});
    await settle(tester);
    await shot(tester, '131-previa-introducao');
    expect(find.text('A rua acende devagar'), findsNothing);
    expect(tester.getTopLeft(find.text('Marés').hitTestable()), title);
    expect(find.text('e eu ainda sei teu nome'), findsNothing);
    player.apply({...playing, 'positionMs': 90000});
    await settle(tester);
    expect(verse(tester).text, 'depois a gente vê');
    sent.clear();
    await tester.tap(find.byType(LyricsGlimpse));
    await settle(tester);
    expect(find.byType(KaraokeLine), findsWidgets);
    // A letra é a mesma: não foi buscada de novo.
    expect(sent.where((c) => c.method == 'load'), isEmpty);
    await tester.tap(find.text('Player'));
    await settle(tester);
    expect(verse(tester).text, 'depois a gente vê');
  });

  testWidgets('prévia palavra por palavra: anda com a música, no descanso também, e para com ela', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics(), state: {'positionMs': 75000});
    expect(verse(tester).text, 'Fica mais um pouco');
    // Os dois relógios são de verdade: basta que as palavras andem com o do player.
    var before = verse(tester).clock.value;
    await tester.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 60)));
    await tester.pump(const Duration(milliseconds: 16));
    expect(verse(tester).clock.value, greaterThan(before));
    player.apply({...playing, 'playing': true, 'positionMs': 62800});
    await tester.pump(const Duration(milliseconds: 300));
    await tester.pump(const Duration(milliseconds: 300));
    await shot(tester, '136-previa-palavras');
    rest.enter();
    await settle(tester);
    await shot(tester, '137-descanso-palavras');
    before = verse(tester).clock.value;
    await tester.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 60)));
    await tester.pump(const Duration(milliseconds: 16));
    expect(verse(tester).clock.value, greaterThan(before));
    player.apply({...playing, 'positionMs': 63500});
    await settle(tester);
    expect(verse(tester).clock.value, 63500);
    // Depois da última palavra, nenhum quadro à toa até o próximo verso.
    player.apply({...playing, 'playing': true, 'positionMs': 184000});
    await settle(tester);
    before = verse(tester).clock.value;
    await tester.pump(const Duration(milliseconds: 16));
    expect(tester.binding.hasScheduledFrame, isFalse);
    // Quem escolheu linha por linha não vê palavra nenhuma acender.
    LyricsLink.receive({..._config, 'word': false});
    await settle(tester);
    expect(find.byType(KaraokeLine), findsNothing);
    expect(find.text('depois a gente vê'), findsOneWidget);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('prévia some sem letra, com letra sem tempo e com a sincronia desligada', (tester) async {
    answer = _answer(null);
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    expect(tester.getSize(find.byType(LyricsGlimpse)).height, 0);
    answer = _answer({..._lyrics(), 'rows': <Object?>[]});
    LyricsLink.receive({'arrived': 1});
    await settle(tester);
    expect(tester.getSize(find.byType(LyricsGlimpse)).height, 0);
    answer = _answer(_lyrics());
    LyricsLink.receive({'arrived': 1});
    await settle(tester);
    expect(tester.getSize(find.byType(LyricsGlimpse)).height, greaterThan(48));
    LyricsLink.receive({..._config, 'synced': false});
    await settle(tester);
    expect(tester.getSize(find.byType(LyricsGlimpse)).height, 0);
  });

  testWidgets('a prévia não pergunta da busca online; o painel Letras, sim', (tester) async {
    answer = _answer(null, couldImprove: true);
    await open(tester);
    LyricsLink.receive({..._config, 'network': false, 'asked': false});
    shell(tester).openPlayer();
    await settle(tester);
    expect(find.text('Letras animadas online?'), findsNothing);
    await tester.tap(find.text('Letras'));
    await settle(tester);
    expect(find.text('Letras animadas online?'), findsOneWidget);
    await tester.tap(find.text('Não, só as locais'));
    await settle(tester);
  });

  testWidgets('descanso: entra depois de 8 s sem toque e o primeiro toque só acorda', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    // Um toque recomeça a conta.
    await tester.pump(const Duration(seconds: 5));
    await tester.tapAt(const Offset(200, 200));
    await tester.pump(const Duration(milliseconds: 7800));
    expect(rest.on, isFalse);
    await tester.pump(const Duration(milliseconds: 300));
    expect(rest.on, isTrue);
    await tester.pump(const Duration(milliseconds: 16));
    await tester.pump(const Duration(milliseconds: 250));
    await shot(tester, '132-descanso-entrando');
    await settle(tester);
    await shot(tester, '133-descanso');
    fits(tester);
    expect(told('hideBars'), [true]);
    expect(told('keepOn'), [true]);
    expect(find.bySemanticsLabel('Pausar').hitTestable(), findsNothing);
    // Onde o botão de pausar estava e vai voltar: nem o primeiro toque nem o segundo do toque duplo valem.
    sent.clear();
    final spot = Offset(205, tester.view.physicalSize.height / tester.view.devicePixelRatio - 175);
    await tester.tapAt(spot);
    await tester.pump(const Duration(milliseconds: 80));
    expect(rest.on, isFalse);
    await tester.tapAt(spot);
    await settle(tester);
    expect(sent.where((c) => !{'hideBars', 'keepOn'}.contains(c.method)), isEmpty);
    expect(told('hideBars'), [false]);
    expect(told('keepOn'), [false]);
    // Acordado, o mesmo lugar é o botão.
    await tester.tapAt(spot);
    await tester.pump();
    expect(sent.last.method, 'toggle');
  });

  testWidgets('descanso: arrastar para acordar não desce o player nem mexe na barra', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    rest.enter();
    await settle(tester);
    sent.clear();
    await tester.dragFrom(const Offset(200, 300), const Offset(0, 400));
    await settle(tester);
    expect(rest.on, isFalse);
    expect(shell(tester).playerSlide.covering, isTrue);
    rest.enter();
    await settle(tester);
    await tester.dragFrom(tester.getCenter(find.byType(SeekBar)), const Offset(100, 0));
    await settle(tester);
    expect(rest.on, isFalse);
    expect(sent.where((c) => c.method == 'seek'), isEmpty);
  });

  testWidgets('descanso: a lua entra na hora, e pausar por fora sai', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    await tester.tap(find.bySemanticsLabel('Modo de descanso'));
    await tester.pump();
    expect(rest.on, isTrue);
    await settle(tester);
    // Trocar de música não sai.
    player.apply({...playing, 'playing': true, 'index': 1, 'positionMs': 0});
    await settle(tester);
    expect(rest.on, isTrue);
    await shot(tester, '134-descanso-outra');
    // Pausou pelo fone.
    player.apply({...playing, 'index': 1});
    await settle(tester);
    expect(rest.on, isFalse);
    expect(rest.blocking, isFalse);
    expect(told('hideBars'), [true, false]);
    // Pausada, a lua só avisa.
    await tester.tap(find.bySemanticsLabel('Modo de descanso'));
    await settle(tester);
    expect(rest.on, isFalse);
    expect(find.text('O descanso entra com a música tocando'), findsOneWidget);
    await tester.pump(const Duration(seconds: 20));
    expect(rest.on, isFalse);
  });

  testWidgets('descanso: não entra com menu, fila, outro painel, dedo na tela ou player fechado', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    const long = Duration(seconds: 12);
    await tester.tap(find.bySemanticsLabel('Mais opções').hitTestable().first);
    await settle(tester);
    await tester.pump(long);
    expect(rest.on, isFalse, reason: 'menu');
    await tester.binding.handlePopRoute();
    await settle(tester);
    shell(tester).queueSlide.open();
    await settle(tester);
    await tester.pump(long);
    expect(rest.on, isFalse, reason: 'fila');
    shell(tester).queueSlide.close();
    await settle(tester);
    await tester.tap(find.text('Labs').hitTestable().last);
    await settle(tester);
    await tester.pump(long);
    expect(rest.on, isFalse, reason: 'painel');
    await tester.tap(find.text('Player'));
    await settle(tester);
    final hand = await tester.startGesture(tester.getCenter(find.byType(SeekBar)));
    await hand.moveBy(const Offset(30, 0));
    await tester.pump(long);
    expect(rest.on, isFalse, reason: 'barra');
    await hand.up();
    await tester.pump(const Duration(seconds: 7));
    expect(rest.on, isFalse);
    await tester.pump(const Duration(milliseconds: 1100));
    expect(rest.on, isTrue);
    await settle(tester);
    // O voltar também só acorda; o segundo fecha.
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(rest.on, isFalse);
    expect(shell(tester).playerSlide.covering, isTrue);
    rest.enter();
    await settle(tester);
    shell(tester).playerSlide.close();
    await settle(tester);
    expect(rest.on, isFalse);
    expect(told('hideBars').last, isFalse);
    expect(told('keepOn').last, isFalse);
    await tester.pump(long);
    expect(rest.on, isFalse, reason: 'fechado');
  });

  testWidgets('descanso: sair do app acorda, e a chave dos Ajustes deixa só a lua', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    rest.enter();
    await settle(tester);
    for (final s in [AppLifecycleState.inactive, AppLifecycleState.hidden, AppLifecycleState.paused]) {
      tester.binding.handleAppLifecycleStateChanged(s);
    }
    expect(rest.on, isFalse);
    for (final s in [AppLifecycleState.hidden, AppLifecycleState.inactive, AppLifecycleState.resumed]) {
      tester.binding.handleAppLifecycleStateChanged(s);
    }
    await settle(tester);
    expect(rest.blocking, isFalse);
    shell(tester).playerSlide.close();
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Ajustes'));
    await settle(tester);
    await tester.scrollUntilVisible(find.text('Descanso automático'), 120, scrollable: find.byType(Scrollable).last);
    await settle(tester);
    await shot(tester, '135-ajustes-descanso');
    await tester.tap(find.text('Descanso automático'));
    await settle(tester);
    expect(told('setAutoRest'), [false]);
    await tester.tap(find.text('Descanso para tela AMOLED'));
    await settle(tester);
    expect(told('setAmoledRest'), [true]);
    expect(Rest.amoled.value, isTrue);
    shell(tester).openPlayer();
    await settle(tester);
    await tester.pump(const Duration(seconds: 20));
    expect(rest.on, isFalse);
    await tester.tap(find.bySemanticsLabel('Modo de descanso'));
    await tester.pump();
    expect(rest.on, isTrue);
    await settle(tester);
  });

  testWidgets('a barra de status some sem a tela pular', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    final before = tester.getRect(find.byType(PlayerTopBar));
    rest.enter();
    tester.view.padding = tester.view.viewPadding = const FakeViewPadding(bottom: 126);
    await settle(tester);
    expect(tester.getRect(find.byType(PlayerTopBar)), before);
    rest.leave();
    await tester.pump(const Duration(milliseconds: 100));
    expect(tester.getRect(find.byType(PlayerTopBar)), before);
    // A barra volta logo depois.
    tester.view.padding = tester.view.viewPadding = const FakeViewPadding(top: 80, bottom: 126);
    await settle(tester);
    expect(tester.getRect(find.byType(PlayerTopBar)), before);
  });

  /// A cor de um ponto da tela, em pontos lógicos.
  Future<List<Color>> colors(WidgetTester tester, List<Offset> at) async => (await tester.runAsync(() async {
        final image = await (tester.binding.renderViews.first.debugLayer! as OffsetLayer).toImage(Offset.zero & tester.view.physicalSize);
        final px = (await image.toByteData())!.buffer.asUint8List();
        final ratio = tester.view.devicePixelRatio;
        return [
          for (final o in at)
            () {
              final i = ((o.dy * ratio).round() * image.width + (o.dx * ratio).round()) * 4;
              return Color.fromARGB(255, px[i], px[i + 1], px[i + 2]);
            }(),
        ];
      }))!;

  testWidgets('o fundo é igual no player e no descanso, e só tem as cores da capa', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    final screen = tester.view.physicalSize / tester.view.devicePixelRatio;
    // Beiradas onde nada além do fundo é desenhado, nem antes nem depois.
    final spots = [const Offset(4, 6), Offset(screen.width - 4, 6), for (final y in [0.72, 0.8, 0.9, 0.99]) ...[Offset(4, screen.height * y), Offset(screen.width - 4, screen.height * y)]];
    Future<void> plain(int id, Color color) async => tester.runAsync(() async {
          for (final px in [96, 1024]) {
            final recorder = ui.PictureRecorder();
            Canvas(recorder).drawColor(color, BlendMode.src);
            final image = await recorder.endRecording().toImage(px, px);
            art[(id, px)] = (await image.toByteData(format: ui.ImageByteFormat.png))!.buffer.asUint8List();
          }
        });
    await plain(5, const Color(0xFF000000));
    await plain(6, const Color(0xFFFFFFFF));
    await plain(7, const Color(0xFFC02020));

    Future<List<Color>> both(int index) async {
      player.apply({...playing, 'playing': true, 'index': index});
      await settle(tester);
      final before = await colors(tester, spots);
      rest.enter();
      await settle(tester);
      expect(await colors(tester, spots), before);
      return before;
    }

    Future<void> wake() async {
      await tester.tapAt(const Offset(200, 400));
      await settle(tester);
      expect(rest.blocking, isFalse);
    }

    await both(0);
    await wake();
    for (final c in await both(4)) {
      expect(c, const Color(0xFF000000));
    }
    await wake();
    // Capa branca: escuro o bastante para o texto claro, e sem cor nenhuma.
    for (final c in await both(5)) {
      expect(1.05 / (c.computeLuminance() + 0.05), greaterThan(7));
      expect(max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)), lessThan(0.01));
    }
    await shot(tester, '139-descanso-branca');
    await wake();
    await shot(tester, '139-player-branca');
    // Capa vermelha: o mesmo tom de vermelho, só mais escuro.
    for (final c in await both(6)) {
      expect(c.r, greaterThan(0.1));
      expect(c.g, lessThan(c.r / 4));
      expect(c.g, closeTo(c.b, 0.01));
    }
  });

  testWidgets('descanso AMOLED: fundo apagado, escurece, muda de lugar e volta exato', (tester) async {
    Future<List<Rect>> spots() async => [tester.getRect(find.byType(LyricsGlimpse)), tester.getRect(find.byType(SeekBar))];
    final rest = await openPlaying(tester, lyrics: _lyrics());
    final before = await spots();
    Rest.amoled.value = true;
    rest.enter();
    tester.view.padding = tester.view.viewPadding = FakeViewPadding.zero;
    await settle(tester);
    final hide = sent.lastWhere((c) => c.method == 'hideBars').arguments as Map;
    expect(hide, {'on': true, 'buttons': true});
    expect(rest.shade, 0);
    await shot(tester, '150-amoled');
    for (final c in await colors(tester, const [Offset(200, 6), Offset(3, 300), Offset(400, 700), Offset(200, 900)])) {
      expect(c, const Color(0xFF000000));
    }
    fits(tester);
    final screen = Offset.zero & (tester.view.physicalSize / tester.view.devicePixelRatio);
    final seen = <Rect>{};
    for (var i = 0; i < 9; i++) {
      final now = (await spots())[1];
      seen.add(now);
      expect(screen.contains(now.topLeft) && screen.contains(now.bottomRight), isTrue);
      await tester.pump(Rest.stay);
      await settle(tester);
      await tester.pump(const Duration(seconds: 5));
    }
    expect(seen.length, greaterThan(6));
    expect(rest.shade, closeTo(0.5, 0.01));
    await shot(tester, '151-amoled-depois');
    // O toque acende tudo e devolve cada coisa ao lugar.
    tester.view.padding = tester.view.viewPadding = const FakeViewPadding(top: 80, bottom: 126);
    await tester.tapAt(const Offset(200, 400));
    await settle(tester);
    expect(rest.shade, 0);
    expect(rest.blocking, isFalse);
    expect(await spots(), before);
    expect(told('hideBars').last, isFalse);
  });

  // Galaxy A14: 1080×2408 na densidade de fábrica, com gestos ou três botões. E um celular bem pequeno.
  for (final (name, size, ratio, bottom, scale) in const [
    ('a14-gestos', Size(1080, 2408), 2.8125, 45.0, 1.0),
    ('a14-botoes', Size(1080, 2408), 2.8125, 135.0, 1.0),
    ('a14-zoom', Size(1080, 2408), 3.375, 162.0, 1.3),
    ('pequeno', Size(720, 1280), 2.0, 96.0, 1.0),
  ]) {
    testWidgets('prévia e descanso cabem: $name', (tester) async {
      tester.platformDispatcher.textScaleFactorTestValue = scale;
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      answer = _answer(_lyrics());
      await open(tester, size: size, ratio: ratio, bottom: bottom);
      final rest = shell(tester).rest;
      shell(tester).openPlayer();
      player.apply({...playing, 'playing': true, 'positionMs': 60000});
      await settle(tester);
      await shot(tester, '140-$name');
      fits(tester);
      rest.enter();
      await settle(tester);
      await shot(tester, '141-$name-descanso');
      expect(verse(tester).text, startsWith('Noite adentro'));
      fits(tester);
      await tester.pumpWidget(const SizedBox());
    });
  }

  // ───────── Celular deitado ─────────

  const lyingSize = Size(2408, 1080);
  const lyingInsets = FakeViewPadding(left: 80, top: 63, bottom: 63);

  void turn(WidgetTester tester, {required bool lying}) {
    tester.view.physicalSize = lying ? lyingSize : const Size(1080, 2408);
    tester.view.padding = tester.view.viewPadding = lying ? lyingInsets : const FakeViewPadding(top: 80, bottom: 126);
  }

  testWidgets('deitado: abas na lateral, grades com mais colunas e o miniplayer solto', (tester) async {
    await open(tester, size: lyingSize, insets: lyingInsets);
    await shot(tester, '200-faixas');
    final screen = tester.view.physicalSize / tester.view.devicePixelRatio;
    final pill = tester.getRect(find.byKey(shell(tester).spots.mini));
    expect(pill.width, lessThanOrEqualTo(560));
    expect(pill.bottom, lessThanOrEqualTo(screen.height - 24));
    // Os cinco ícones, um embaixo do outro, fora da câmera.
    final icons = [for (final t in LumeTab.values) tester.getRect(find.bySemanticsLabel(t.label).hitTestable().last)];
    for (final (i, r) in icons.indexed) {
      expect(r.left, greaterThanOrEqualTo(80 / 2.625 - 0.1));
      if (i > 0) expect(r.top, greaterThanOrEqualTo(icons[i - 1].bottom - 0.1));
    }
    for (final (i, t) in LumeTab.values.indexed.skip(1)) {
      await tester.tap(find.bySemanticsLabel(t.label).hitTestable().last);
      await settle(tester);
      expect(shell(tester).tab.value, t);
      await shot(tester, '20$i-${t.name}');
    }
    shell(tester).goTo(LumeTab.faixas);
    await settle(tester);
    Look.now.change(columns: 3);
    await settle(tester);
    await shot(tester, '205-faixas-grade');
    // Girar com uma aba aberta não troca de aba.
    shell(tester).goTo(LumeTab.pastas);
    await settle(tester);
    turn(tester, lying: false);
    await settle(tester);
    expect(shell(tester).tab.value, LumeTab.pastas);
    expect(shell(tester).pages.page, 2);
    turn(tester, lying: true);
    await settle(tester);
    expect(shell(tester).pages.page, 2);
  });

  testWidgets('deitado: álbum, artista, playlist, busca, ajustes, menus e folhas', (tester) async {
    await open(tester, size: lyingSize, insets: lyingInsets);
    final s = shell(tester);
    s.openAlbum(s.widget.store.shelves.albums.first.id);
    await settle(tester);
    await shot(tester, '210-album');
    s.openArtist('Marés');
    await settle(tester);
    await shot(tester, '211-artista');
    s.openPlaylist(71);
    await settle(tester);
    await shot(tester, '212-playlist');
    await tester.tap(find.bySemanticsLabel('Mais opções').hitTestable().first);
    await settle(tester);
    await shot(tester, '213-menu');
    s.goTo(LumeTab.faixas);
    Navigator.of(tester.element(find.byType(Shell)), rootNavigator: true).popUntil((r) => r.isFirst);
    await settle(tester);
    s.openSearch();
    await settle(tester);
    await shot(tester, '214-busca');
    s.goTo(LumeTab.faixas);
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Ajustes'));
    await settle(tester);
    await shot(tester, '215-ajustes');
    s.goTo(LumeTab.faixas);
    await settle(tester);
    await tester.longPress(find.text('Vidro').hitTestable().first);
    await settle(tester);
    await shot(tester, '216-opcoes');
    await tester.ensureVisible(find.text('Informações'));
    await tester.pump();
    await tester.tap(find.text('Informações').hitTestable());
    await settle(tester);
    await shot(tester, '217-informacoes');
  });

  testWidgets('deitado: criar playlist com a gaveta ao lado', (tester) async {
    await open(tester, size: lyingSize, insets: lyingInsets);
    shell(tester).editPlaylist(71);
    await settle(tester);
    await shot(tester, '220-editor');
    final drawer = tester.getRect(find.byType(SongDrawer));
    expect(drawer.left, greaterThan(400));
    // Tocar na gaveta adiciona.
    expect(find.textContaining('5 músicas'), findsWidgets);
    await tester.tap(find.descendant(of: find.byType(SongDrawer), matching: find.text('Vidro')).first);
    await settle(tester);
    final list = find.descendant(of: find.byType(PlaylistEditor), matching: find.byType(CustomScrollView)).first;
    // A playlist rolou até a que entrou.
    expect(find.descendant(of: list, matching: find.text('Vidro')), findsOneWidget);
    await tester.drag(list, const Offset(0, 800));
    await settle(tester);
    expect(find.textContaining('6 músicas'), findsWidgets);
    // Levar da playlist para a gaveta tira.
    final row = tester.getCenter(find.text('Noite adentro').hitTestable().first);
    final finger = await tester.startGesture(row);
    await tester.pump(const Duration(milliseconds: 600));
    for (var i = 1; i <= 6; i++) {
      await finger.moveTo(Offset.lerp(row, drawer.center, i / 6)!);
      await tester.pump(const Duration(milliseconds: 40));
    }
    await shot(tester, '221-editor-arrastar');
    await finger.up();
    await settle(tester);
    expect(find.textContaining('5 músicas'), findsWidgets);
    // Girar no meio da edição não perde nada.
    turn(tester, lying: false);
    await settle(tester);
    await shot(tester, '222-editor-em-pe');
    expect(find.textContaining('5 músicas'), findsWidgets);
    turn(tester, lying: true);
    await settle(tester);
    expect(find.textContaining('5 músicas'), findsWidgets);
  });

  testWidgets('deitado: levar a música até a aba Playlists', (tester) async {
    await open(tester, size: lyingSize, insets: lyingInsets);
    final from = tester.getCenter(find.text('Vidro').hitTestable().first);
    final to = tester.getCenter(find.bySemanticsLabel('Playlists').hitTestable().last);
    final finger = await tester.startGesture(from);
    await tester.pump(const Duration(milliseconds: 600));
    for (var i = 1; i <= 6; i++) {
      await finger.moveTo(Offset.lerp(from, to, i / 6)!);
      await tester.pump(const Duration(milliseconds: 40));
    }
    await settle(tester);
    await shot(tester, '223-bandeja');
    final spot = tester.getCenter(find.text('Estrada').hitTestable(at: Alignment.center).evaluate().isEmpty ? find.text('Estrada').last : find.text('Estrada').hitTestable().last);
    await finger.moveTo(Offset((to.dx + spot.dx) / 2, to.dy));
    await tester.pump(const Duration(milliseconds: 40));
    await finger.moveTo(spot);
    await tester.pump(const Duration(milliseconds: 40));
    await finger.up();
    await settle(tester);
    expect(sent.where((c) => c.method == 'add').single.arguments, containsPair('id', 71));
  });

  testWidgets('deitado: mover, editar, equalizador, ajustes de letra e janelinha', (tester) async {
    await open(tester, size: lyingSize, insets: lyingInsets);
    final s = shell(tester);
    final root = Navigator.of(tester.element(find.byType(Shell)));
    showMove(s, s.widget.store.songs.first);
    await settle(tester);
    await shot(tester, '250-mover');
    await tester.ensureVisible(find.text('Nova pasta'));
    await tester.tap(find.text('Nova pasta'));
    tester.view.viewInsets = const FakeViewPadding(bottom: 560);
    await settle(tester);
    await shot(tester, '251-mover-teclado');
    expect(tester.takeException(), isNull);
    tester.view.viewInsets = FakeViewPadding.zero;
    root.pop();
    await settle(tester);
    editSong(s, s.widget.store.songs.first);
    await settle(tester);
    await shot(tester, '252-editar');
    root.pop();
    await settle(tester);
    root.push(LiftRoute(const ProEqScreen(), name: 'equalizador'));
    await settle(tester);
    await shot(tester, '253-equalizador');
    root.pop();
    await settle(tester);
    s.openPage('letras', const LyricsSettings());
    await settle(tester);
    await shot(tester, '254-ajustes-letra');
    expect(tester.takeException(), isNull);
    messenger.setMockMethodCallHandler(const MethodChannel('lume/flutuante'), (call) async => call.method == 'open' ? <String, Object?>{'file': 'a.flac', 'folder': null, 'bytes': 3145728, 'known': false, 'waiting': 'Noite adentro'} : null);
    await tester.pumpWidget(const SizedBox());
    final p = LumePlayer();
    await tester.pumpWidget(FloatingApp(player: p));
    p.apply(playing);
    await settle(tester);
    await shot(tester, '255-janelinha');
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });

  testWidgets('deitado: a fila ao lado, e soltar à esquerda toca na hora', (tester) async {
    await open(tester, size: lyingSize, insets: lyingInsets);
    shell(tester).openPlayer();
    await settle(tester);
    shell(tester).queueSlide.open();
    await settle(tester);
    await shot(tester, '224-fila');
    final grip = tester.getCenter(find.bySemanticsLabel('Mudar a ordem').hitTestable().at(1));
    final finger = await tester.startGesture(grip);
    await tester.pump(const Duration(milliseconds: 600));
    await finger.moveTo(tester.getCenter(find.text('Arraste até aqui')));
    await tester.pump(const Duration(milliseconds: 200));
    expect(find.text('Solte para tocar agora'), findsOneWidget);
    await finger.up();
    await settle(tester);
    expect(find.text('Solte para tocar agora'), findsNothing);
  });

  for (final (name, size, ratio, insets, scale) in const [
    ('camera', lyingSize, 2.625, lyingInsets, 1.0),
    ('a14-botoes', lyingSize, 2.8125, FakeViewPadding(left: 80, top: 68, right: 135), 1.0),
    ('a14-zoom', lyingSize, 3.375, FakeViewPadding(top: 81, right: 162), 1.3),
    ('pequeno', Size(1280, 720), 2.0, FakeViewPadding(top: 48, right: 96), 1.0),
    ('tablet', Size(2560, 1600), 2.0, FakeViewPadding(top: 48, bottom: 48), 1.0),
  ]) {
    testWidgets('deitado, player e descanso: $name', (tester) async {
      tester.platformDispatcher.textScaleFactorTestValue = scale;
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      answer = _answer(_lyrics());
      await open(tester, size: size, ratio: ratio, insets: insets);
      final screen = Rect.fromLTRB(insets.left / ratio, insets.top / ratio, (size.width - insets.right) / ratio, (size.height - insets.bottom) / ratio);
      void inside(Finder f) {
        final r = tester.getRect(f);
        expect(r.left >= screen.left - 0.5 && r.top >= screen.top - 0.5 && r.right <= screen.right + 0.5 && r.bottom <= screen.bottom + 0.5, isTrue, reason: '$f em $r, fora de $screen');
      }

      shell(tester).openPlayer();
      player.apply({...playing, 'playing': true, 'positionMs': 60000});
      await settle(tester);
      await shot(tester, '230-$name');
      fits(tester);
      for (final f in [find.byType(LyricsGlimpse), find.byType(SeekBar), find.bySemanticsLabel('Pausar').hitTestable(), find.bySemanticsLabel('Fechar player').hitTestable(), find.bySemanticsLabel('Abrir a fila').hitTestable()]) {
        inside(f);
      }
      final seek = tester.getRect(find.byType(SeekBar));
      for (final pane in ['Letras', 'Labs']) {
        await tester.tap(find.bySemanticsLabel(pane).hitTestable().last);
        await settle(tester);
        await shot(tester, '231-$name-$pane');
        // Os controles não saem do lugar.
        expect(tester.getRect(find.byType(SeekBar)), seek);
      }
      await tester.tap(find.bySemanticsLabel('Player').hitTestable().last);
      await settle(tester);
      final rest = shell(tester).rest..enter();
      await settle(tester);
      await shot(tester, '232-$name-descanso');
      expect(rest.on, isTrue);
      fits(tester);
      inside(find.byType(SeekBar));
      inside(find.byType(LyricsGlimpse));
      rest.leave();
      await settle(tester);
      expect(tester.getRect(find.byType(SeekBar)), seek);
      Rest.amoled.value = true;
      rest.enter();
      await settle(tester);
      await shot(tester, '233-$name-amoled');
      for (final c in await colors(tester, [Offset(screen.right - 3, 3), Offset(screen.right - 3, size.height / ratio - 3)])) {
        expect(c, const Color(0xFF000000));
      }
      inside(find.byType(SeekBar));
      await tester.pumpWidget(const SizedBox());
    });
  }

  testWidgets('girar com o player aberto e no descanso: tudo continua', (tester) async {
    final rest = await openPlaying(tester, lyrics: _lyrics());
    turn(tester, lying: true);
    await settle(tester);
    expect(shell(tester).playerSlide.covering, isTrue);
    fits(tester);
    await tester.tap(find.bySemanticsLabel('Letras').hitTestable().last);
    await settle(tester);
    turn(tester, lying: false);
    await settle(tester);
    expect(find.byType(KaraokeLine), findsWidgets);
    await tester.tap(find.text('Player'));
    await settle(tester);
    rest.enter();
    await settle(tester);
    turn(tester, lying: true);
    await settle(tester);
    expect(rest.on, isTrue);
    await shot(tester, '240-descanso-girado');
    fits(tester);
    turn(tester, lying: false);
    await settle(tester);
    expect(rest.on, isTrue);
    await shot(tester, '241-descanso-de-volta');
    fits(tester);
    // Descer o player deitado volta para o miniplayer.
    rest.leave();
    turn(tester, lying: true);
    await settle(tester);
    shell(tester).playerSlide.close();
    await tester.pump(const Duration(milliseconds: 16));
    await tester.pump(const Duration(milliseconds: 120));
    await shot(tester, '242-voo');
    await settle(tester);
    expect(shell(tester).playerSlide.shown, isFalse);
    await tester.pumpWidget(const SizedBox());
  });

  Map<Object?, Object?> lastSet() => sent.lastWhere((c) => c.method == 'set').arguments as Map;

  Future<void> openLabs(WidgetTester tester) async {
    await open(tester);
    shell(tester).goTo(LumeTab.labs);
    await settle(tester);
  }

  testWidgets('o nome do fone aparece inteiro, com a marca', (tester) async {
    await open(tester);
    player
      ..apply({'output': {'kind': 'bluetooth', 'name': 'HUAWEI FreeBuds Lite 10i', 'bitPerfect': false}})
      ..heard.value = (id: 1, file: (codec: 'FLAC', bits: 24, rate: 192000));
    shell(tester).openPlayer();
    await settle(tester);
    await shot(tester, '70-fone');
    final name = tester.renderObject<RenderParagraph>(find.descendant(of: find.text('HUAWEI FreeBuds Lite 10i'), matching: find.byType(RichText)));
    expect(name.didExceedMaxLines, isFalse);
    expect(find.text('FLAC 24/192'), findsOneWidget);
    player.apply({'output': {'kind': 'speaker', 'name': '', 'bitPerfect': false}});
    await settle(tester);
    expect(find.text('FLAC, 24 bits, 192 kHz'), findsOneWidget);
  });

  testWidgets('Labs: estilos, bandas e voltar ao original', (tester) async {
    await openLabs(tester);
    await shot(tester, '71-labs');
    expect(find.text('Som natural: nenhum ajuste ligado.'), findsOneWidget);
    await tester.tap(find.text('JM-1'));
    await settle(tester);
    expect(lastSet()['preset'], 'JM-1');
    expect(find.text('O som neutro do Lume'), findsOneWidget);
    await shot(tester, '72-labs-jm1');
    // Arrastar a banda de 31 Hz até o topo.
    final band = find.bySemanticsLabel('31 hertz');
    final hand = await tester.startGesture(tester.getCenter(band));
    for (var i = 0; i < 10; i++) {
      await hand.moveBy(const Offset(0, -12));
      await tester.pump(const Duration(milliseconds: 16));
    }
    await hand.up();
    await settle(tester);
    expect(LabsLink.labs.value!.gains.first, 12);
    expect((lastSet()['gains']! as List).first, 12);
    expect(find.text('Personalizado'), findsOneWidget);
    await tester.tap(find.text('Voltar ao original'));
    await settle(tester);
    expect(LabsLink.labs.value!.changesSound, isFalse);
    await tester.tap(find.text('Desfazer'));
    await settle(tester);
    expect(LabsLink.labs.value!.changesSound, isTrue);
    // Escondeu o aviso sozinho: nada fica preso na tela.
    await tester.pump(const Duration(seconds: 6));
    await settle(tester);
    expect(find.text('Desfazer'), findsNothing);
  });

  testWidgets('Labs: um ajuste de cada vez para o motor, e o eco velho não puxa o controle', (tester) async {
    await open(tester);
    LabsLink.change({'bass': 100});
    LabsLink.change({'bass': 200});
    LabsLink.change({'bass': 300});
    LabsLink.receive({'labs': _labs({'bass': 100})});
    expect(LabsLink.labs.value!.n('bass'), 300);
    await settle(tester);
    expect([for (final c in sent) if (c.method == 'set') (c.arguments as Map)['bass']], [100, 300]);
    LabsLink.receive({'labs': _labs({'bass': 500})});
    expect(LabsLink.labs.value!.n('bass'), 500);
  });

  testWidgets('Labs: efeitos, nightcore no lugar do slowed e uma parte por vez', (tester) async {
    await openLabs(tester);
    await tester.scrollUntilVisible(find.text('Efeitos'), 200, scrollable: find.byType(Scrollable).last);
    await tester.tap(find.text('Efeitos'));
    await settle(tester);
    await shot(tester, '73-labs-efeitos');
    await tester.ensureVisible(find.text('Ligar o clássico'));
    await tester.tap(find.text('Ligar o clássico'));
    await settle(tester);
    expect(lastSet(), {'slowed': true, 'slowSpeed': 85, 'reverb': 45});
    await shot(tester, '74-labs-slowed');
    await tester.ensureVisible(find.text('Nightcore'));
    await settle(tester);
    await tester.tap(find.text('Nightcore'));
    await settle(tester);
    expect(LabsLink.labs.value!.slowed, isFalse);
    expect(LabsLink.labs.value!.speed, 125);
    await tester.ensureVisible(find.text('Reprodução'));
    await settle(tester);
    await tester.tap(find.text('Reprodução'));
    await settle(tester);
    expect(find.text('Modo diversão'), findsNothing);
    await shot(tester, '75-labs-reproducao');
    await tester.tap(find.text('Bit perfect'));
    await settle(tester);
    expect(lastSet(), {'bitPerfect': true});
    expect(find.text('Ligado, esperando um DAC ou fone USB'), findsOneWidget);
  });

  testWidgets('Labs: perfil do fone', (tester) async {
    await openLabs(tester);
    await tester.ensureVisible(find.text('Fone e palco'));
    await settle(tester);
    await tester.tap(find.text('Fone e palco'));
    await settle(tester);
    await tester.tap(find.text('Meu fone'));
    await settle(tester);
    await shot(tester, '76-labs-busca-fone');
    await tester.tap(find.text('HUAWEI FreeBuds 4i'));
    await settle(tester);
    expect(sent.last.arguments, {'mine': 'HUAWEI FreeBuds 4i|in', 'target': '', 'amount': 100});
    LabsLink.receive({'labs': _labs({'hpMine': 'HUAWEI FreeBuds 4i|in', 'proEq': true})});
    await settle(tester);
    expect(find.text('HUAWEI FreeBuds 4i · In-ear'), findsOneWidget);
    await shot(tester, '77-labs-fone');
  });

  testWidgets('Modo Pro: desenhar, salvar e a tela cheia', (tester) async {
    await openLabs(tester);
    LabsLink.change({'proEq': true});
    await settle(tester);
    await tester.ensureVisible(find.text('Desenhar'));
    await settle(tester);
    await tester.tap(find.text('Desenhar'));
    await settle(tester);
    final curve = find.byWidgetPredicate((w) => w is CustomPaint && w.painter.runtimeType.toString() == '_CurvePainter');
    final box = tester.getRect(curve);
    final hand = await tester.startGesture(box.topLeft + const Offset(4, 10));
    for (var i = 0; i < 12; i++) {
      await hand.moveBy(Offset(box.width / 12.5, 5));
      await tester.pump(const Duration(milliseconds: 16));
    }
    await hand.up();
    await settle(tester);
    final gains = LabsLink.labs.value!.proGains;
    // Descendo da esquerda para a direita, sem buraco nenhum no caminho.
    expect([for (var i = 1; i < 31; i++) gains[i] <= gains[i - 1]], everyElement(isTrue));
    expect(gains[2], greaterThan(5));
    await shot(tester, '78-labs-pro');
    Navigator.of(tester.element(find.byType(Shell))).push(LiftRoute(const ProEqScreen(), name: 'equalizador'));
    await settle(tester);
    await tester.tap(find.text('V').last);
    await settle(tester);
    expect(LabsLink.labs.value!.proPreset, 'V');
    await tester.tap(find.text('Salvar como meu').last);
    await settle(tester);
    await shot(tester, '80-labs-salvar');
    await tester.enterText(find.byType(TextField), 'Ônibus');
    await settle(tester);
    await tester.tap(find.text('Salvar'));
    await settle(tester);
    expect(LabsLink.saved.value.pro.single.name, 'Ônibus');
    expect(LabsLink.labs.value!.proPreset, 'Ônibus');
    await shot(tester, '79-labs-tela-cheia');
    await tester.tap(find.text('Apagar').last);
    await settle(tester);
    expect(LabsLink.saved.value.pro, isEmpty);
    await tester.tap(find.text('Desfazer').last);
    await settle(tester);
    expect(LabsLink.saved.value.pro, hasLength(1));
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(find.byType(ProEqScreen), findsNothing);
  });

  testWidgets('Labs no player e em letra grande, tema claro', (tester) async {
    await open(tester);
    LabsLink.change({'preset': 'V', 'gains': LabsLink.presets.last.gains, 'echo': 20});
    shell(tester).openPlayer();
    await settle(tester);
    await tester.tap(find.text('Labs'));
    await settle(tester);
    await shot(tester, '81-player-labs');
    await tester.drag(find.text('Graves reforçados'), const Offset(0, -500));
    await settle(tester);
    await shot(tester, '82-player-labs-2');
    await tester.drag(find.text('Slowed'), const Offset(0, 900));
    await settle(tester);
    Look.now.change(theme: LumeTheme.claro);
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await settle(tester);
    await shot(tester, '84-player-labs-claro');
    await tester.tap(find.bySemanticsLabel('Abrir o Labs completo'));
    await settle(tester);
    expect(shell(tester).tab.value, LumeTab.labs);
    expect(find.byType(EqBands), findsOneWidget);
    await shot(tester, '83-labs-claro-grande');
  });

  Future<void> toPlaylists(WidgetTester tester) async {
    shell(tester).goTo(LumeTab.playlists);
    await settle(tester);
  }

  DrawerMotion drawer(WidgetTester tester) => tester.widget<SongDrawer>(find.byType(SongDrawer)).motion;
  Set<int> chosen(WidgetTester tester) => tester.widget<SongDrawer>(find.byType(SongDrawer)).chosen;
  Finder inDrawer(Finder f) => find.descendant(of: find.byType(SongDrawer), matching: f);
  List<int> idsOf(int id) => Playlists.find(id)!.ids;

  /// Arrasta aos poucos, como um dedo, e deixa as animações andarem no caminho.
  Future<void> carry(WidgetTester tester, Offset from, List<Offset> stops, {bool hold = true}) async {
    final hand = await tester.startGesture(from);
    if (hold) await tester.pump(const Duration(milliseconds: 600));
    var at = from;
    for (final stop in stops) {
      for (var i = 1; i <= 10; i++) {
        await hand.moveTo(Offset.lerp(at, stop, i / 10)!);
        await tester.pump(const Duration(milliseconds: 40));
      }
      at = stop;
    }
    await tester.pump(const Duration(milliseconds: 300));
    await hand.up();
    await settle(tester);
  }

  testWidgets('aba Playlists, página, remover com volta e apagar', (tester) async {
    await open(tester);
    await toPlaylists(tester);
    expect(find.text('Suas playlists'), findsOneWidget);
    expect(find.text('2 ausentes'), findsOneWidget);
    await shot(tester, '85-playlists');
    await tester.tap(find.text('Mais tocadas'));
    await settle(tester);
    expect(find.text('Playlist automática'), findsOneWidget);
    await shot(tester, '86-mais-tocadas');
    await tester.binding.handlePopRoute();
    await settle(tester);
    await tester.tap(find.text('Favoritas'));
    await settle(tester);
    expect(find.textContaining('Toque no coração'), findsOneWidget);
    await shot(tester, '87-favoritas-vazia');
    await tester.binding.handlePopRoute();
    await settle(tester);
    await tester.tap(find.text('Estrada'));
    await settle(tester);
    await shot(tester, '88-playlist');
    await tester.scrollUntilVisible(find.text('Canção do asfalto').last, 200, scrollable: find.byType(Scrollable).last);
    await settle(tester);
    await tester.longPress(find.text('Canção do asfalto').last);
    await settle(tester);
    await shot(tester, '89-playlist-menu-faixa');
    await tester.tap(find.text('Remover da playlist'));
    await settle(tester);
    expect(idsOf(71), [1, 5, 7, 9]);
    await tester.tap(find.text('Desfazer'));
    await settle(tester);
    expect(idsOf(71), [1, 3, 5, 7, 9]);
    await tester.binding.handlePopRoute();
    await settle(tester);
    await tester.tap(find.text('Estrada'));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    await shot(tester, '90-playlist-menu');
    await tester.tap(find.text('Apagar playlist'));
    await settle(tester);
    await shot(tester, '91-playlist-apagar');
    await tester.tap(find.text('Apagar'));
    await settle(tester);
    expect(Playlists.find(71), isNull);
    expect(find.text('Suas playlists'), findsOneWidget);
  });

  testWidgets('a gaveta sobe, desce, para no meio e desce pela lista', (tester) async {
    await open(tester);
    await toPlaylists(tester);
    await tester.tap(find.text('Nova'));
    await settle(tester);
    expect(drawer(tester).stop, DrawerStop.half);
    await shot(tester, '92-criar');
    final half = drawer(tester).now;
    final head = tester.getCenter(find.text('Adicionar músicas'));

    // Cola no dedo.
    final hand = await tester.startGesture(head);
    await hand.moveBy(const Offset(0, -30));
    await tester.pump();
    final at = drawer(tester).now;
    await hand.moveBy(const Offset(0, -100));
    await tester.pump();
    expect(drawer(tester).now, closeTo(at + 100, 0.5));
    await hand.moveBy(const Offset(0, -150));
    await tester.pump(const Duration(milliseconds: 200));
    await hand.up();
    await settle(tester);
    expect(drawer(tester).stop, DrawerStop.full);
    await shot(tester, '93-gaveta-cheia');

    // Rolar a lista rola a lista.
    final list = tester.getCenter(find.byType(SongDrawer)) + const Offset(0, 40);
    await tester.timedDragFrom(list, const Offset(0, -300), const Duration(milliseconds: 300));
    await settle(tester);
    expect(drawer(tester).stop, DrawerStop.full);
    // De volta ao alto e além: a lista chega ao fim e a gaveta desce no mesmo gesto.
    await tester.timedDragFrom(list, const Offset(0, 1200), const Duration(milliseconds: 1600));
    await settle(tester);
    await tester.timedDragFrom(list, const Offset(0, 330), const Duration(milliseconds: 1200));
    await settle(tester);
    expect(drawer(tester).stop, isNot(DrawerStop.full));

    await tester.tap(find.text('Adicionar músicas'));
    await settle(tester);
    if (drawer(tester).stop == DrawerStop.half) {
      await tester.tap(find.text('Adicionar músicas'));
      await settle(tester);
    }
    expect(drawer(tester).stop, DrawerStop.closed);
    await shot(tester, '94-gaveta-fechada');
    await tester.fling(find.text('Adicionar músicas'), const Offset(0, -120), 1500);
    await settle(tester);
    expect(drawer(tester).stop, isNot(DrawerStop.closed));
    drawer(tester).settle(DrawerStop.half);
    await tester.pump();
    expect(drawer(tester).now, half);
  });

  testWidgets('criar uma playlist: tocar, abrir um álbum, buscar e salvar', (tester) async {
    await open(tester);
    await toPlaylists(tester);
    await tester.tap(find.text('Nova'));
    await settle(tester);
    await tester.tap(inDrawer(find.text('Vidro')).first);
    await tester.tap(inDrawer(find.text('Noite adentro')).first);
    await settle(tester);
    expect(chosen(tester), {2, 1});
    await shot(tester, '95-gaveta-escolhidas');
    await tester.tap(inDrawer(find.text('Álbuns')));
    await settle(tester);
    await tester.enterText(inDrawer(find.byType(TextField)), 'ao vivo');
    await settle(tester);
    expect(drawer(tester).stop, DrawerStop.full);
    await shot(tester, '96-gaveta-albuns');
    expect(inDrawer(find.text('1 de 4')), findsOneWidget);
    // Tocar no álbum abre; o marcador põe todas.
    await tester.tap(inDrawer(find.text('Marés ao vivo')));
    await settle(tester);
    await shot(tester, '97-gaveta-dentro');
    await tester.tap(inDrawer(find.text('Pôr todas')));
    await settle(tester);
    expect(chosen(tester), {2, 1, 4, 9, 11});
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(inDrawer(find.text('4 de 4')).evaluate().isNotEmpty || inDrawer(find.text('Marés ao vivo')).evaluate().isNotEmpty, isTrue);
    await tester.tap(find.bySemanticsLabel('Tirar todas de Marés ao vivo'));
    await settle(tester);
    expect(chosen(tester), {2});
    await tester.tap(find.text('Desfazer'));
    await settle(tester);
    expect(chosen(tester), {2, 1, 4, 9, 11});
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(drawer(tester).stop, DrawerStop.half);
    // Sair com coisa mudada pergunta antes.
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(find.text('Sair sem salvar?'), findsOneWidget);
    await shot(tester, '98-sair-sem-salvar');
    await tester.tap(find.text('Continuar editando'));
    await settle(tester);
    await tester.enterText(find.byType(TextField).first, 'Viagem');
    await tester.tap(find.text('Criar'));
    await settle(tester);
    expect(find.byType(PlaylistEditor), findsNothing);
    final made = Playlists.all.value.last;
    expect(made.name, 'Viagem');
    expect(made.ids, [2, 1, 4, 9, 11]);
    await shot(tester, '99-criada');
  });

  testWidgets('arrastar: da gaveta para o lugar certo, mudar a ordem e tirar', (tester) async {
    await open(tester);
    shell(tester).editPlaylist(71);
    await settle(tester);
    await shot(tester, '100-editar');
    Offset row(String title) => tester.getCenter(find.text(title).first);

    // A alça leva a primeira para baixo da terceira.
    final first = row('Noite adentro');
    final third = row('Um título comprido demais para caber numa linha só da tela');
    await carry(tester, Offset(34, first.dy), [Offset(34, third.dy + 6)], hold: false);
    List<int> order() {
      tester.widget<SongDrawer>(find.byType(SongDrawer));
      return [...chosen(tester)];
    }

    expect(order(), [3, 5, 1, 7, 9]);

    // Segurar na linha e soltar na gaveta tira; dá para voltar atrás.
    final low = tester.getCenter(find.text('Adicionar músicas'));
    await carry(tester, row('Canção do asfalto'), [low]);
    expect(order(), [5, 1, 7, 9]);
    await tester.tap(find.text('Desfazer'));
    await settle(tester);
    expect(order(), [3, 5, 1, 7, 9]);

    // Da gaveta: ela sai da frente e volta.
    drawer(tester).settle(DrawerStop.half);
    await settle(tester);
    final from = tester.getCenter(inDrawer(find.text('Vidro')).first);
    final hand = await tester.startGesture(from);
    await tester.pump(const Duration(milliseconds: 600));
    for (var i = 1; i <= 12; i++) {
      await hand.moveTo(Offset.lerp(from, first, i / 12)!);
      await tester.pump(const Duration(milliseconds: 40));
    }
    await tester.pump(const Duration(milliseconds: 500));
    expect(drawer(tester).stop, DrawerStop.closed);
    await shot(tester, '101-arrastando');
    await hand.up();
    await settle(tester);
    expect(order(), [2, 3, 5, 1, 7, 9]);
    expect(drawer(tester).stop, DrawerStop.half);
    drawer(tester).settle(DrawerStop.closed);

    // O mesmo em 4×4, e sem salvar nada muda.
    await tester.tap(find.bySemanticsLabel('Ver a playlist em 4 por linha'));
    await settle(tester);
    await shot(tester, '102-editar-grade');
    final grid = find.descendant(of: find.byType(PlaylistEditor), matching: find.text('Vidro')).first;
    final to = find.descendant(of: find.byType(PlaylistEditor), matching: find.text('Noite adentro')).first;
    await carry(tester, tester.getCenter(grid) - const Offset(0, 40), [tester.getCenter(to) - const Offset(0, 40)]);
    expect(order(), [3, 5, 1, 2, 7, 9]);
    expect(idsOf(71), [1, 3, 5, 7, 9]);
    await tester.tap(find.text('Salvar'));
    await settle(tester);
    expect(idsOf(71), [3, 5, 1, 2, 7, 9]);
  });

  testWidgets('salvar não perde as músicas que não estão no aparelho', (tester) async {
    await open(tester);
    shell(tester).editPlaylist(72);
    await settle(tester);
    await tester.tap(find.text('Inverter'));
    await tester.pump();
    await tester.tap(find.text('Salvar'));
    await settle(tester);
    expect(idsOf(72), [4, 2, 999]);
  });

  testWidgets('adicionar pelo menu, criar pelo menu e carregar de um arquivo', (tester) async {
    await open(tester);
    await tester.longPress(find.text('Vidro').first);
    await settle(tester);
    await tester.tap(find.text('Adicionar à playlist'));
    await settle(tester);
    await shot(tester, '103-adicionar');
    await tester.tap(find.text('Estrada'));
    await settle(tester);
    expect(idsOf(71), [1, 3, 5, 7, 9, 2]);
    expect(find.text('Adicionada a “Estrada”.'), findsOneWidget);
    await tester.longPress(find.text('Vidro').first);
    await settle(tester);
    await tester.tap(find.text('Adicionar à playlist'));
    await settle(tester);
    expect(find.text('já está'), findsNWidgets(2));
    await tester.tap(find.text('Nova playlist'));
    await settle(tester);
    await tester.enterText(find.byType(TextField), 'Manhã');
    await tester.tap(find.text('Criar'));
    await settle(tester);
    expect(Playlists.all.value.last.ids, [2]);
    await toPlaylists(tester);
    await tester.tap(find.bySemanticsLabel('Carregar playlist de um arquivo'));
    await settle(tester);
    await shot(tester, '104-carregar');
    await tester.tap(find.text('Restaurar playlist'));
    await settle(tester);
    expect(find.text('Festa'), findsOneWidget);
  });

  testWidgets('informações da música e caminho do som', (tester) async {
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    await tester.tap(find.bySemanticsLabel(RegExp('^Caminho do som')));
    await settle(tester);
    expect(find.text('Motor Lume'), findsOneWidget);
    await shot(tester, '105-caminho');
    await tester.tap(find.bySemanticsLabel('Fechar').last);
    await settle(tester);
    adjustments = ['Equalizador', 'Eco'];
    await tester.tap(find.bySemanticsLabel(RegExp('^Caminho do som')));
    await settle(tester);
    expect(find.text('Seus ajustes mudam o som'), findsOneWidget);
    expect(find.text('2 ligados'), findsOneWidget);
    await tester.tap(find.text('Abrir o Labs'));
    await settle(tester);
    expect(shell(tester).tab.value, LumeTab.labs);
    shell(tester).goTo(LumeTab.faixas);
    await settle(tester);
    await tester.longPress(find.text('Canção do asfalto').first);
    await settle(tester);
    await tester.tap(find.text('Informações'));
    await settle(tester);
    expect(find.text('30,0 MB'), findsOneWidget);
    expect(find.text('Sem perdas'), findsOneWidget);
    await shot(tester, '106-info');
    await tester.tap(find.text('Mais detalhes'));
    await settle(tester);
    await shot(tester, '107-info-mais');
    await tester.ensureVisible(find.text('Tocar a seguir'));
    await settle(tester);
    await tester.tap(find.bySemanticsLabel('Compartilhar'));
    expect(sent.last.method, 'share');
  });

  testWidgets('playlists e informações em letra grande, tema claro', (tester) async {
    await open(tester);
    Look.now.change(theme: LumeTheme.claro);
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await toPlaylists(tester);
    await shot(tester, '108-playlists-claro');
    shell(tester).editPlaylist(71);
    await settle(tester);
    drawer(tester).settle(DrawerStop.half);
    await settle(tester);
    await shot(tester, '109-editar-claro');
    await tester.tap(find.bySemanticsLabel('Ver a gaveta em 4 por linha'));
    await settle(tester);
    await shot(tester, '110-editar-claro-grade');
    await tester.binding.handlePopRoute();
    await settle(tester);
    expect(find.byType(PlaylistEditor), findsNothing);
    shell(tester).goTo(LumeTab.faixas);
    await settle(tester);
    await tester.longPress(find.text('Vidro').first);
    await settle(tester);
    await tester.tap(find.text('Informações'));
    await settle(tester);
    await shot(tester, '111-info-claro');
  });

  testWidgets('o miniplayer cresce com o dedo e volta no mesmo gesto', (tester) async {
    await open(tester);
    final s = shell(tester);
    final pill = tester.getRect(find.byType(MiniPlayer));
    var hand = await tester.startGesture(pill.center);
    // Segurar forte não abre nada sozinho.
    await tester.pump(const Duration(seconds: 1));
    expect(s.playerSlide.shown, isFalse);
    for (var i = 0; i < 12; i++) {
      await hand.moveBy(const Offset(0, -25));
      await tester.pump(const Duration(milliseconds: 16));
      if (i == 3) await shot(tester, '120-capa-subindo-cedo');
    }
    await shot(tester, '121-capa-subindo');
    final half = s.playerSlide.position.value;
    expect(half, inInclusiveRange(0.3, 0.5));
    // Sem soltar, desce de novo: fecha.
    for (var i = 0; i < 12; i++) {
      await hand.moveBy(const Offset(0, 25));
      await tester.pump(const Duration(milliseconds: 16));
    }
    await hand.up();
    await settle(tester);
    expect(s.playerSlide.isOpen, isFalse);
    expect(s.playerSlide.shown, isFalse);

    hand = await tester.startGesture(pill.center);
    for (var i = 0; i < 14; i++) {
      await hand.moveBy(const Offset(0, -25));
      await tester.pump(const Duration(milliseconds: 16));
    }
    await tester.pump(const Duration(milliseconds: 300));
    await hand.up();
    for (var i = 0; i < 4; i++) {
      await tester.pump(const Duration(milliseconds: 40));
      await shot(tester, '122-capa-pousando-$i');
    }
    await settle(tester);
    expect(s.playerSlide.covering, isTrue);
    // Das letras, a capa volta do cabeçalho.
    await tester.tap(find.text('Letras'));
    await settle(tester);
    s.playerSlide.close();
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    await shot(tester, '123-capa-das-letras');
    await settle(tester);
    expect(s.playerSlide.shown, isFalse);
  });

  testWidgets('descer o player não pisca: nenhum quadro perde a capa', (tester) async {
    await open(tester);
    final s = shell(tester);
    s.openPlayer();
    await settle(tester);
    Future<Uint8List> frame() async => (await tester.runAsync(() async {
          final image = await (tester.binding.renderViews.first.debugLayer! as OffsetLayer).toImage(Offset.zero & tester.view.physicalSize, pixelRatio: 0.25);
          final data = await image.toByteData();
          image.dispose();
          return data!.buffer.asUint8List();
        }))!;
    // Diferença média, só onde a capa e a barra de cima ficam (metade de cima da tela).
    double jump(Uint8List a, Uint8List b) {
      var sum = 0;
      for (var i = 0; i < a.length ~/ 2; i++) {
        sum += (a[i] - b[i]).abs();
      }
      return sum / (a.length ~/ 2);
    }

    final jumps = <String>[];
    var worst = 0.0;
    var last = await frame();
    void note(String when, double j) {
      worst = max(worst, j);
      jumps.add('$when ${j.toStringAsFixed(1)}');
    }

    final hand = await tester.startGesture(const Offset(200, 250));
    await hand.moveBy(const Offset(0, 19));
    for (var i = 0; i < 10; i++) {
      await hand.moveBy(const Offset(0, 1));
      await tester.pump(const Duration(milliseconds: 8));
      final now = await frame();
      note('desce$i', jump(last, now));
      last = now;
    }
    // Solta: volta ao lugar e pousa.
    await hand.up();
    for (var i = 0; i < 60; i++) {
      await tester.pump(const Duration(milliseconds: 8));
      final now = await frame();
      note('pousa$i', jump(last, now));
      last = now;
    }
    expect(s.playerSlide.covering, isTrue);
    expect(worst, lessThan(4), reason: jumps.join(', '));
  });

  testWidgets('segurar e deslizar para baixo fecha o player de qualquer canto', (tester) async {
    await open(tester);
    final s = shell(tester);
    s.openPlayer();
    await settle(tester);
    final spots = {
      'capa': const Offset(200, 250),
      'título': tester.getCenter(find.byType(FitTitle)),
      'coração': tester.getCenter(find.bySemanticsLabel('Favoritar').last),
      'tocar': tester.getCenter(find.bySemanticsLabel('Tocar').last),
      'tempo': tester.getCenter(find.bySemanticsLabel('Posição da música')),
      'painéis': tester.getCenter(find.text('Labs').last),
      'fila': tester.getCenter(find.text('Fila')),
    };
    for (final MapEntry(key: name, value: at) in spots.entries) {
      s.openPlayer();
      await settle(tester);
      final hand = await tester.startGesture(at);
      await tester.pump(const Duration(seconds: 1));
      for (var i = 0; i < 12; i++) {
        await hand.moveBy(const Offset(0, 25));
        await tester.pump(const Duration(milliseconds: 16));
      }
      await hand.up();
      await settle(tester);
      expect(s.playerSlide.shown, isFalse, reason: name);
    }
  });

  testWidgets('no Labs do player, puxar a lista do começo fecha', (tester) async {
    await open(tester);
    final s = shell(tester);
    s.openPlayer();
    await settle(tester);
    await tester.tap(find.text('Labs').last);
    await settle(tester);
    final hand = await tester.startGesture(tester.getCenter(find.text('Equalizador').last));
    for (var i = 0; i < 12; i++) {
      await hand.moveBy(const Offset(0, 25));
      await tester.pump(const Duration(milliseconds: 16));
    }
    await hand.up();
    await settle(tester);
    expect(s.playerSlide.shown, isFalse);
  });

  testWidgets('deslizar fecha a folha e o menu, mesmo por cima do texto', (tester) async {
    await open(tester);
    await tester.longPress(find.text('Canção do asfalto').first);
    await settle(tester);
    expect(find.text('Informações'), findsOneWidget);
    await tester.dragFrom(const Offset(200, 700), const Offset(0, 60));
    await settle(tester);
    expect(find.text('Informações'), findsNothing);
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await settle(tester);
    await tester.longPress(find.text('Canção do asfalto').first);
    await settle(tester);
    await tester.tap(find.text('Informações'));
    await settle(tester);
    // Um tantinho e volta; depois, fecha.
    await tester.drag(find.text('Tamanho'), const Offset(0, 60), warnIfMissed: false);
    await settle(tester);
    expect(find.text('Tamanho'), findsOneWidget);
    await tester.drag(find.text('Tamanho'), const Offset(0, 300), warnIfMissed: false);
    await settle(tester);
    expect(find.text('Tamanho'), findsNothing);
  });

  testWidgets('na gaveta, segurar a cabeça e deslizar também fecha', (tester) async {
    await open(tester);
    shell(tester).editPlaylist(71);
    await settle(tester);
    drawer(tester).settle(DrawerStop.half);
    await settle(tester);
    final head = tester.getCenter(find.bySemanticsLabel('Fechar a gaveta de músicas'));
    final hand = await tester.startGesture(head);
    await tester.pump(const Duration(seconds: 1));
    for (var i = 0; i < 12; i++) {
      await hand.moveBy(const Offset(0, 30));
      await tester.pump(const Duration(milliseconds: 16));
    }
    await hand.up();
    await settle(tester);
    expect(drawer(tester).stop, DrawerStop.closed);
  });

  testWidgets('excluir a faixa do aparelho', (tester) async {
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    Iterable<Object?> deleted() => sent.where((c) => c.method == 'deleteFile').map((c) => (c.arguments as Map)['id']);
    Future<void> ask() async {
      await tester.tap(find.bySemanticsLabel('Mais opções').last);
      await settle(tester);
      await shot(tester, '160-menu-excluir');
      await tester.ensureVisible(find.text('Excluir do aparelho'));
      await tester.tap(find.text('Excluir do aparelho'));
      await settle(tester);
      expect(find.text('Excluir do aparelho?'), findsOneWidget);
      expect(find.textContaining('Noite adentro”, de Marés'), findsOneWidget);
    }

    // Cancelar aqui nem chega ao Android.
    await ask();
    await shot(tester, '161-excluir');
    await tester.tap(find.text('Cancelar'));
    await settle(tester);
    expect(deleted(), isEmpty);
    // Não no aviso do Android: a música continua na lista.
    refuse = true;
    await ask();
    await tester.tap(find.text('Excluir'));
    await settle(tester);
    expect(deleted(), [1]);
    expect(find.text('Nada foi excluído.'), findsOneWidget);
    expect(shell(tester).widget.store.songs.any((s) => s.id == 1), isTrue);
    // Sim: a lista é lida de novo (as estantes usam posições, então outra ocupa o lugar) e, sem mais nada na fila, o player se fecha.
    refuse = false;
    await ask();
    change = (shelves) => {...shelves, 'songs': [for (final s in shelves['songs']! as List) (s as Map)['id'] == 1 ? {...s, 'id': 900, 'title': 'Outra'} : s]};
    await tester.tap(find.text('Excluir'));
    player.apply({...playing, 'ids': Int64List(0), 'keys': Int32List(0), 'upcoming': Int32List(0), 'index': 0, 'playing': false});
    await settle(tester);
    expect(deleted(), [1, 1]);
    expect(find.textContaining('foi excluída do aparelho'), findsOneWidget);
    expect(shell(tester).widget.store.songs.any((s) => s.id == 1), isFalse);
    expect(shell(tester).playerSlide.shown, isFalse);
    expect(tester.takeException(), isNull);
    await shot(tester, '162-excluida');
  });

  testWidgets('mover e copiar para outra pasta', (tester) async {
    refuse = true;
    await open(tester);
    shell(tester).openPlayer();
    await settle(tester);
    Future<void> sheet() async {
      await tester.tap(find.bySemanticsLabel('Mais opções').last);
      await settle(tester);
      await tester.tap(find.text('Mover de pasta'));
      await settle(tester);
    }

    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    await shot(tester, '124-menu-mover');
    await tester.tapAt(const Offset(20, 700));
    await settle(tester);
    await sheet();
    expect(find.textContaining('agora em Download'), findsOneWidget);
    expect(find.text('Music › Samba'), findsOneWidget);
    await tester.tap(find.text('Mover aqui'), warnIfMissed: false);
    expect(sent.where((c) => c.method == 'moveFile'), isEmpty);
    await tester.tap(find.text('Marés').last);
    await settle(tester);
    await shot(tester, '125-mover');
    await tester.tap(find.text('Mover aqui'));
    await settle(tester);
    expect(find.textContaining('Nada mudou'), findsOneWidget);
    refuse = false;
    await tester.tap(find.text('Mover aqui'));
    await settle(tester);
    expect(sent.last.arguments, {'id': 1, 'to': 'Music/Marés'});
    expect(find.text('Movida para Marés'), findsOneWidget);
    // De Download não tem volta.
    expect(find.text('Desfazer'), findsNothing);
    await sheet();
    await tester.tap(find.text('Nova pasta'));
    await settle(tester);
    await tester.enterText(find.byType(TextField).last, 'a/b');
    await tester.pump();
    expect(find.textContaining('Sem /'), findsOneWidget);
    await tester.enterText(find.byType(TextField).last, 'Viagem');
    await tester.pump();
    await tester.tap(find.text('Criar'));
    await tester.tap(find.text('Copiar'));
    await settle(tester);
    await tester.tap(find.text('Copiar aqui'));
    await settle(tester);
    expect(sent.last.arguments, {'id': 1, 'to': 'Music/Viagem'});
    await shot(tester, '126-copiada');
    await tester.tap(find.text('Desfazer'));
    await settle(tester);
    expect(sent.last.method, 'undoCopy');
    expect(sent.last.arguments, {'id': 501});
  });

  testWidgets('vindo da janelinha, o player já abre', (tester) async {
    wantsPlayer = true;
    addTearDown(() => wantsPlayer = false);
    await open(tester);
    expect(shell(tester).playerSlide.isOpen, isTrue);
  });

  testWidgets('a janelinha: toca, soma à fila, mostra o arquivo e fecha', (tester) async {
    await open(tester);
    final calls = <String>[];
    var fail = false;
    messenger.setMockMethodCallHandler(const MethodChannel('lume/flutuante'), (call) async {
      calls.add(call.method);
      switch (call.method) {
        case 'open':
          if (fail) throw PlatformException(code: 'lume', message: 'Não consegui abrir este arquivo.');
          return <String, Object?>{'file': 'AUD-0001 - Onda curta.flac', 'folder': null, 'bytes': 31457280, 'known': false, 'waiting': 'Noite adentro'};
        case 'cover':
          return art[(3, 132)];
        case 'openInLume':
          throw PlatformException(code: 'lume', message: 'Não consegui guardar este arquivo.');
      }
      return null;
    });
    Future<void> window(LumeTheme theme, double scale) async {
      Look.now.change(theme: theme);
      tester.platformDispatcher.textScaleFactorTestValue = scale;
      await tester.pumpWidget(const SizedBox());
      final p = LumePlayer();
      await tester.pumpWidget(ColoredBox(color: const Color(0xFF2F5D50), child: FloatingApp(player: p)));
      p.apply({
        ...playing,
        'ids': Int64List.fromList([-1]),
        'keys': Int32List.fromList([0]),
        'songs': [{'id': -1, 'title': 'Onda curta', 'artist': 'Marés', 'album': 'Sal', 'albumId': 0, 'durationMs': 185000, 'uri': 'content://x/1'}],
        'upcoming': Int32List(0),
      });
      await settle(tester);
    }

    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await window(LumeTheme.preto, 1);
    await shot(tester, '127-janelinha');
    expect(find.textContaining('está pausada'), findsOneWidget);
    await tester.tap(find.bySemanticsLabel('Avançar 10 segundos'));
    expect((sent.last.arguments as Map)['ms'], 72000);
    await tester.tap(find.bySemanticsLabel('Tocar'));
    expect(sent.last.method, 'toggle');
    await tester.tap(find.bySemanticsLabel(RegExp('^Detalhes do arquivo')));
    await settle(tester);
    expect(find.text('30,0 MB'), findsOneWidget);
    expect(find.text('Pasta'), findsNothing);
    await tester.tap(find.text('Adicionar à fila'));
    await settle(tester);
    expect(find.text('Na fila'), findsOneWidget);
    await tester.tap(find.text('Abrir no Lume'));
    await settle(tester);
    expect(find.text('Não consegui guardar este arquivo.'), findsOneWidget);
    await shot(tester, '128-janelinha-detalhes');
    await tester.drag(find.text('Onda curta'), const Offset(0, 300));
    await settle(tester);
    expect(calls.last, 'close');
    await window(LumeTheme.claro, 1.6);
    await shot(tester, '129-janelinha-clara');
    fail = true;
    await window(LumeTheme.preto, 1);
    expect(find.text('Não consegui abrir este arquivo.'), findsOneWidget);
    await shot(tester, '130-janelinha-erro');
  });

  Future<TestGesture> lift(WidgetTester tester, Offset from, {Offset by = const Offset(30, 0)}) async {
    final hand = await tester.startGesture(from);
    await tester.pump(const Duration(milliseconds: 600));
    await hand.moveBy(by);
    await tester.pump(const Duration(milliseconds: 16));
    return hand;
  }

  testWidgets('segurar e deslizar leva a música até a playlist', (tester) async {
    await open(tester);
    final s = shell(tester);
    final row = tester.getCenter(find.text('Vidro').first);
    var hand = await lift(tester, row);
    expect(s.songDrag.song?.title, 'Vidro');
    expect(find.text('Soltar numa playlist'), findsNothing);
    final tab = tester.getCenter(find.bySemanticsLabel('Playlists'));
    await hand.moveTo(tab);
    await tester.pump(const Duration(milliseconds: 200));
    expect(find.text('Soltar numa playlist'), findsOneWidget);
    // No caminho até a playlist a bandeja não fecha.
    final to = tester.getCenter(find.text('Estrada').last);
    for (var i = 1; i <= 10; i++) {
      await hand.moveTo(Offset.lerp(tab, to, i / 10)!);
      await tester.pump(const Duration(milliseconds: 16));
      expect(find.text('Soltar numa playlist'), findsOneWidget);
    }
    await settle(tester);
    await shot(tester, '131-arrastar-playlist');
    await hand.up();
    await settle(tester);
    expect(sent.last.method, 'add');
    expect((sent.last.arguments as Map)['id'], 71);
    expect((sent.last.arguments as Map)['ids'], [2]);
    expect(find.text('Adicionada a “Estrada”.'), findsOneWidget);
    expect(s.songDrag.song, isNull);
    await tester.tap(find.text('Desfazer'));
    await settle(tester);
    expect(sent.last.method, 'remove');

    // Solta no meio da tela: nada acontece, nem o menu.
    sent.clear();
    hand = await lift(tester, row, by: const Offset(0, 120));
    await hand.up();
    await settle(tester);
    expect(sent, isEmpty);
    expect(find.text('Informações'), findsNothing);

    // Nova playlist.
    hand = await lift(tester, row);
    await hand.moveTo(tab);
    await tester.pump(const Duration(milliseconds: 200));
    await hand.moveTo(tester.getCenter(find.text('Nova playlist').last));
    await tester.pump(const Duration(milliseconds: 200));
    await hand.up();
    await settle(tester);
    expect(find.byType(TextField), findsOneWidget);
  });

  testWidgets('levar a música até Pastas abre a mudança de pasta', (tester) async {
    await open(tester);
    final hand = await lift(tester, tester.getCenter(find.text('Vidro').first));
    await hand.moveTo(tester.getCenter(find.bySemanticsLabel('Pastas')));
    await settle(tester);
    expect(find.text('Soltar para mudar de pasta'), findsOneWidget);
    await shot(tester, '132-arrastar-pasta');
    await hand.up();
    await settle(tester);
    expect(find.text('Mover para'), findsOneWidget);
    expect(find.textContaining('Vidro, agora em'), findsOneWidget);
  });

  testWidgets('num álbum, sem a barra, a bandeja abre direto; na grade vai a capa', (tester) async {
    await open(tester);
    final s = shell(tester);
    s.openAlbum(100);
    await settle(tester);
    final hand = await lift(tester, tester.getCenter(find.text('Azul demais').last));
    await settle(tester);
    expect(find.text('Soltar numa playlist'), findsOneWidget);
    await hand.moveTo(tester.getCenter(find.text('Mover de pasta')));
    await settle(tester);
    await shot(tester, '133-arrastar-album');
    await hand.up();
    await settle(tester);
    expect(find.text('Mover para'), findsOneWidget);
    await tester.tap(find.text('Cancelar'));
    await settle(tester);
    s.goTo(LumeTab.faixas);
    Look.now.change(columns: 2);
    addTearDown(() => Look.now.change(columns: 1));
    await settle(tester);
    final tile = await lift(tester, tester.getCenter(find.text('Vidro').first));
    expect(s.songDrag.square, isTrue);
    // A lista muda com o dedo no meio: a música não fica pendurada.
    Look.now.change(columns: 1);
    await tester.pump();
    await tester.pump();
    expect(s.songDrag.song, isNull);
    await tile.up();
  });

  Map<String, Object?> tags({String? locked, String? problem}) =>
      {'file': '02 - Vidro.mp3', 'title': 'Vidro', 'artist': 'Lina Prado', 'album': 'Álbum 1', 'locked': locked, 'problem': problem};

  testWidgets('editar informações: muda, troca a capa e grava', (tester) async {
    await open(tester);
    var no = true;
    var now = tags();
    messenger.setMockMethodCallHandler(const MethodChannel('lume/edit'), (call) async {
      sent.add(call);
      switch (call.method) {
        case 'read':
          return now;
        case 'pickCover':
          return art[(5, 132)];
        case 'save':
          if (no) throw PlatformException(code: 'desistiu');
          return '02 - Vidro fosco.mp3';
      }
      return null;
    });
    Future<void> menu([String title = 'Vidro']) async {
      await tester.longPress(find.text(title).first);
      await settle(tester);
    }

    await menu();
    expect(find.text('Mover de pasta'), findsOneWidget);
    await shot(tester, '134-menu-faixa');
    await tester.tap(find.text('Editar informações'));
    await settle(tester);
    // Sem mudar nada, não há o que gravar.
    await tester.tap(find.text('Salvar'), warnIfMissed: false);
    await settle(tester);
    expect(sent.where((c) => c.method == 'save'), isEmpty);
    await tester.enterText(find.widgetWithText(TextField, 'Título'), 'Vidro fosco');
    await tester.enterText(find.widgetWithText(TextField, 'Nome do arquivo'), '02 - Vidro fosco');
    await tester.tap(find.text('Trocar capa'));
    await settle(tester);
    await shot(tester, '135-editar');
    await tester.tap(find.text('Salvar'));
    await settle(tester);
    expect(find.textContaining('Sem a permissão do Android'), findsOneWidget);
    no = false;
    // A biblioteca volta com o título novo e outra capa.
    change = (m) {
      final song = (m['songs']! as List)[1] as Map<String, Object?>;
      song['title'] = 'Vidro fosco';
      song['modified'] = 77;
      art[(2, 132)] = art[(5, 132)]!;
      return m;
    };
    await tester.tap(find.text('Salvar'));
    await settle(tester);
    final saved = sent.lastWhere((c) => c.method == 'save').arguments as Map;
    expect((saved['title'], saved['artist'], saved['name'], saved['old_title'], saved['noCover']), ('Vidro fosco', 'Lina Prado', '02 - Vidro fosco', 'Vidro', false));
    expect(saved['cover'], art[(5, 132)]);
    expect(find.textContaining('agora se chama “02 - Vidro fosco.mp3”'), findsOneWidget);
    expect(find.text('Vidro fosco'), findsWidgets);
    await shot(tester, '136-editada');

    now = tags(locked: 'WMA: não dá.');
    change = null;
    Look.now.change(theme: LumeTheme.claro);
    addTearDown(() => Look.now.change(theme: LumeTheme.preto));
    tester.platformDispatcher.textScaleFactorTestValue = 1.6;
    addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
    await settle(tester);
    await menu('Vidro fosco');
    await tester.ensureVisible(find.text('Editar informações'));
    await settle(tester);
    await tester.tap(find.text('Editar informações'));
    await settle(tester);
    expect(find.textContaining('só o nome do arquivo'), findsOneWidget);
    await shot(tester, '137-editar-claro');
  });

  testWidgets('trocar a imagem do álbum e a foto do artista', (tester) async {
    await open(tester);
    final photo = File('${Directory.systemTemp.createTempSync('lume').path}/foto.png')..writeAsBytesSync(art[(6, 1024)]!);
    addTearDown(() => photo.parent.deleteSync(recursive: true));
    bool? reply = true;
    messenger.setMockMethodCallHandler(const MethodChannel('lume/edit'), (call) async {
      sent.add(call);
      return call.method.startsWith('pick') ? reply : null;
    });
    final s = shell(tester);
    s.goTo(LumeTab.colecao);
    await settle(tester);
    await tester.longPress(find.text('Marés ao vivo').first);
    await settle(tester);
    expect(find.text('Voltar à capa original'), findsNothing);
    change = (m) {
      for (final a in (m['albums']! as List).cast<Map<String, Object?>>()) {
        if (a['id'] == 100) a['picked'] = true;
      }
      for (final x in (m['songs']! as List).cast<Map<String, Object?>>()) {
        if (x['albumId'] == 100) x['modified'] = 55;
      }
      for (final a in (m['artists']! as List).cast<Map<String, Object?>>()) {
        if (a['name'] == 'Marés') a['photo'] = photo.path;
      }
      for (final id in [1, 4, 9, 11]) {
        art[(id, 132)] = art[(6, 132)]!;
        art[(id, 1024)] = art[(6, 1024)]!;
        art[(id, 96)] = art[(6, 96)]!;
      }
      return m;
    };
    await tester.tap(find.text('Trocar imagem do álbum'));
    await settle(tester);
    expect((sent.last.arguments as Map)['album'], 100);
    expect((sent.last.arguments as Map)['ids'], [1, 4, 9, 11]);
    expect(find.text('Imagem do álbum trocada.'), findsOneWidget);
    await shot(tester, '138-album-trocado');
    s.openAlbum(100);
    await settle(tester);
    await shot(tester, '139-album-pagina');
    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    await tester.tap(find.text('Voltar à capa original'));
    await settle(tester);
    expect(sent.last.method, 'clearAlbum');
    s.openArtist('Marés');
    for (var i = 0; i < 4; i++) {
      await settle(tester);
    }
    await shot(tester, '140-artista');
    await tester.tap(find.bySemanticsLabel('Mais opções').last);
    await settle(tester);
    expect(find.text('Tirar a foto escolhida'), findsOneWidget);
    reply = false;
    await tester.tap(find.text('Trocar foto do artista'));
    await settle(tester);
    expect(find.text('Não consegui usar essa imagem.'), findsOneWidget);
    s.goTo(LumeTab.colecao);
    Look.now.change(artists: true);
    addTearDown(() => Look.now.change(artists: false));
    for (var i = 0; i < 4; i++) {
      await settle(tester);
    }
    await shot(tester, '141-artistas');
  });
}
