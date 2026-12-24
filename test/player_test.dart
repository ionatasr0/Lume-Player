import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lume_mini/player.dart';
import 'package:lume_mini/song.dart';

Map<String, Object?> song(int id) => {'id': id, 'title': 'Faixa $id', 'artist': 'A', 'durationMs': 1000, 'uri': 'content://$id'};

Map<String, Object?> state({List<int>? ids, int index = 0, required List<int> upcoming, bool shuffle = false, String? error}) => {
      if (ids != null) ...{
        'ids': Int64List.fromList(ids),
        'keys': Int32List.fromList([for (var i = 0; i < ids.length; i++) 10 + i]),
        'songs': [for (final id in ids.toSet()) song(id)],
      },
      'index': index,
      'upcoming': Int32List.fromList(upcoming),
      'playing': false,
      'positionMs': 400,
      'durationMs': 1000,
      'speed': 1.0,
      'shuffle': shuffle,
      'repeat': 2,
      'origin': 'Faixas',
      'error': error,
    };

/// O relógio de um teste não pode continuar perguntando ao motor durante o próximo.
LumePlayer fresh() {
  final p = LumePlayer();
  addTearDown(p.dispose);
  return p;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  final sent = <MethodCall>[];
  setUp(() {
    sent.clear();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(const MethodChannel('lume/player'), (call) async {
      sent.add(call);
      return null;
    });
  });

  test('segue a ordem do motor, inclusive no aleatório e com música repetida', () {
    final p = fresh()..apply(state(ids: [1, 2, 1], index: 1, upcoming: [2, 0], shuffle: true));
    expect(p.current!.song.id, 2);
    expect(p.upcoming.map((e) => e.key), [12, 10]);
    expect(p.loop, Loop.all);
    expect(p.position, const Duration(milliseconds: 400));
  });

  test('troca de faixa sem reenviar a fila', () {
    final p = fresh()..apply(state(ids: [1, 2], upcoming: [1]));
    p.apply(state(index: 1, upcoming: []));
    expect(p.current!.song.title, 'Faixa 2');
    expect(p.upcoming, isEmpty);
  });

  test('arrastar muda na hora e manda as chaves', () async {
    final p = fresh()..apply(state(ids: [1, 2, 3, 4], upcoming: [1, 2, 3]));
    await p.move(0, 2);
    expect(p.upcoming.map((e) => e.song.id), [3, 4, 2]);
    expect(sent.single.arguments, {'key': 11, 'target': 13});
  });

  test('a biblioteca completa os dados da fila restaurada', () {
    final p = fresh()..apply(state(ids: [1], upcoming: []));
    expect(p.current!.song.format, '');
    p.learn([Song.fromMap({...song(1), 'format': 'FLAC'})]);
    expect(p.current!.song.format, 'FLAC');
  });

  test('mostra e limpa o erro do motor', () {
    final p = fresh()..apply(state(ids: [1], upcoming: [], error: 'não abriu'));
    expect(p.error, 'não abriu');
    p.apply(state(upcoming: []));
    expect(p.error, isNull);
  });

  test('recados avulsos não mexem na fila', () {
    final p = fresh()..apply(state(ids: [1, 2], upcoming: [1]));
    p.apply({'output': {'kind': 'usb', 'name': 'DAC', 'bitPerfect': true}});
    p.apply({'favorites': Int64List.fromList([2])});
    p.apply({'sleepAt': 1000});
    expect(p.output.value, (kind: 'usb', name: 'DAC', bitPerfect: true));
    expect(p.favorites.value, {2});
    expect(p.sleepAt.value, isNotNull);
    p.apply({'sleepAt': 0});
    expect(p.sleepAt.value, isNull);
    expect(p.current!.song.id, 1);
    expect(p.upcoming, hasLength(1));
  });

  test('os números do arquivo só valem quando o motor já está na faixa certa', () async {
    var asked = 0;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(const MethodChannel('lume/player'), (call) async {
      asked++;
      // Na primeira pergunta o motor ainda conta da faixa anterior.
      return {'id': asked == 1 ? 1 : 2, 'positionMs': 500, 'underruns': 0, 'active': true, 'codec': 'FLAC', 'bits': asked == 1 ? 24 : 16, 'rate': 44100};
    });
    final p = fresh()..apply({...state(ids: [1, 2], index: 1, upcoming: []), 'playing': true});
    await Future<void>.delayed(const Duration(milliseconds: 450));
    expect(asked, 1);
    expect(p.heard.value, isNull);
    await Future<void>.delayed(const Duration(milliseconds: 350));
    expect(p.heard.value!.file.bits, 16);
    p.apply({...state(index: 0, upcoming: [1])});
    expect(p.heard.value, isNull);
  });
}
