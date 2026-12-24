import 'dart:collection';
import 'dart:typed_data';

import 'package:flutter/services.dart';

import 'diary.dart';
import 'shelves.dart';
import 'song.dart';

typedef Places = ({String? problem, String now, List<String> folders, bool canReturn, bool whatsapp});

/// Fala com o lado Kotlin. As capas ficam guardadas pra não carregar de novo ao rolar.
class Library {
  static const _channel = MethodChannel('lume/library');

  static Future<bool> permission() async => await _channel.invokeMethod<bool>('permission') ?? false;

  static Future<Shelves> shelves() async => Shelves.fromMap((await _channel.invokeMapMethod<Object?, Object?>('songs'))!);

  static Future<void> saveFolderOrder(String path, String mode, {required bool descending}) => _channel
      .invokeMethod<void>('setFolderOrder', {'path': path, 'mode': mode, 'desc': descending})
      .catchError((Object e) => Diary.note('ERRO ao guardar a ordem da pasta: $e'));

  /// Quatro capas diferentes das primeiras músicas, num quadrado só.
  static Future<Uint8List?> mosaic(List<Song> songs) => _channel
      .invokeMethod<Uint8List>('mosaic', {'ids': Int64List.fromList([for (final s in songs.take(24)) s.id])})
      .catchError((Object _) => null);

  /// A capa em mosaico das listas, pequena. As últimas ficam na memória e todas em disco.
  static Future<Uint8List?> smallMosaic(List<Song> songs) {
    final key = mosaicKey(songs);
    final ready = _mosaics.remove(key) ??
        _channel
            .invokeMethod<Uint8List>('mosaic', {'ids': Int64List.fromList([for (final s in songs.take(24)) s.id]), 'px': 264, 'key': key})
            .catchError((Object _) => null);
    _mosaics[key] = ready;
    if (_mosaics.length > 60) _mosaics.remove(_mosaics.keys.first);
    return ready;
  }

  /// Muda se mudarem as primeiras músicas ou a capa de alguma delas.
  static String mosaicKey(List<Song> songs) => songs.take(24).map((s) => '${s.id}.${s.modified}').join(',');
  static final _mosaics = <String, Future<Uint8List?>>{};
  static void forgetMosaics() => _mosaics.clear();

  /// O que só o arquivo responde: tamanho, taxa, bits, canais, onde está.
  static Future<Map<String, Object?>?> fileDetails(Song song) =>
      _channel.invokeMapMethod<String, Object?>('fileDetails', {'id': song.id}).catchError((Object _) => null);

  /// Os ajustes que mexem no som. Com [deep], o arquivo também é aberto (canais e normalização).
  static Future<Map<String, Object?>?> soundPath(Song song, {required bool deep}) =>
      _channel.invokeMapMethod<String, Object?>('soundPath', {'id': song.id, 'deep': deep}).catchError((Object _) => null);

  /// Para onde o Android deixa a música ir; [problem] diz por que não dá.
  static Future<Places> places(Song song) async {
    final raw = await _channel.invokeMapMethod<String, Object?>('places', {'id': song.id}).catchError((Object _) => null);
    final problem = raw == null ? 'Não consegui ler as pastas.' : raw['problem'] as String?;
    return problem != null
        ? (problem: problem, now: '', folders: const <String>[], canReturn: false, whatsapp: false)
        : (problem: null, now: raw!['now']! as String, folders: (raw['folders']! as List<Object?>).cast<String>(), canReturn: raw['canReturn'] == true, whatsapp: raw['whatsapp'] == true);
  }

  /// Muda o arquivo de pasta ou, com [copy], deixa uma cópia lá e devolve o número dela.
  /// Lança [PlatformException] com o motivo; o código "desistiu" é o não na pergunta do Android.
  static Future<int?> moveFile(int id, String to, {bool copy = false}) => _channel.invokeMethod<int>(copy ? 'copyFile' : 'moveFile', {'id': id, 'to': to});

  /// Apaga o arquivo do aparelho, para sempre. Falha como [moveFile].
  static Future<void> deleteFile(int id) => _channel.invokeMethod<void>('deleteFile', {'id': id});

  /// Apaga uma cópia feita agora por [moveFile].
  static Future<void> undoCopy(int id) => _channel.invokeMethod<void>('undoCopy', {'id': id});

  /// A janelinha pediu para continuar no player do Lume: agora ou antes de o app abrir.
  static Future<void> onOpenPlayer(void Function() open) async {
    _channel.setMethodCallHandler((call) async {
      if (call.method == 'openPlayer') open();
    });
    if (await _channel.invokeMethod<bool>('wantsPlayer').catchError((Object _) => false) == true) open();
  }

  static Future<void> share(Song song) => _channel.invokeMethod<void>('share', {'id': song.id}).catchError((Object e) => Diary.note('ERRO ao compartilhar: $e'));

  /// O armazenamento onde a pasta mora e quantas vezes as músicas dela tocaram.
  static Future<({int total, int free, int plays})?> folderInfo(Folder folder) async {
    final raw = await _channel
        .invokeMapMethod<String, int>('folderInfo', {'path': folder.path, 'ids': Int64List.fromList([for (final s in folder.songs) s.id])})
        .catchError((Object _) => null);
    return raw == null ? null : (total: raw['total']!, free: raw['free']!, plays: raw['plays']!);
  }

  static Future<Map<String, Object?>> look() async =>
      await _channel.invokeMapMethod<String, Object?>('look').catchError((Object _) => null) ?? const {};

  static Future<void> saveLook(Map<String, Object?> look) =>
      _channel.invokeMethod<void>('setLook', look).catchError((Object e) => Diary.note('ERRO ao guardar os ajustes: $e'));

  /// Lado das miniaturas em pixels: nas linhas e nas grades.
  static const line = 132;
  static const tile = 320;

  /// Miniaturas prontas (o arquivo JPEG, não a imagem aberta), pra aparecer na hora ao rolar de volta.
  static final _small = LinkedHashMap<(int, int, int), Uint8List?>();
  static int _smallBytes = 0;
  static const _smallLimit = 8 << 20;
  static final _waiting = <_ArtRequest>[];
  static int _running = 0;

  static bool hasSmall(Song song, int px) => _small.containsKey((song.id, song.modified, px));

  static Uint8List? small(Song song, int px) {
    final key = (song.id, song.modified, px);
    if (!_small.containsKey(key)) return null;
    // Volta para o fim da fila: a mais velha sem uso é a que sai primeiro.
    final bytes = _small.remove(key);
    return _small[key] = bytes;
  }

  /// Pede uma miniatura. As pedidas por último (as que estão na tela) passam na frente,
  /// e quem já saiu da tela desiste com [ArtTicket.cancel].
  static ArtTicket askSmall(Song song, int px, void Function(Uint8List?) done) {
    final request = _ArtRequest(song, px, done);
    _waiting.add(request);
    _pump();
    return request;
  }

  static void _pump() {
    while (_running < 2 && _waiting.isNotEmpty) {
      final r = _waiting.removeLast();
      if (r.cancelled) continue;
      _running++;
      art(r.song, r.px).then((bytes) {
        _running--;
        _keep((r.song.id, r.song.modified, r.px), bytes);
        if (!r.cancelled) r.done(bytes);
        _pump();
      });
    }
  }

  static void _keep((int, int, int) key, Uint8List? bytes) {
    _smallBytes += (bytes?.length ?? 0) - (_small.remove(key)?.length ?? 0);
    _small[key] = bytes;
    while (_smallBytes > _smallLimit || _small.length > 3000) {
      _smallBytes -= _small.remove(_small.keys.first)?.length ?? 0;
    }
  }

  static Future<Uint8List?> art(Song song, int px) => _channel
      .invokeMethod<Uint8List>('art', {'id': song.id, 'px': px, 'modified': song.modified})
      .catchError((Object _) => null);

  /// A capa já desfocada, bem pequena.
  static Future<Uint8List?> backdrop(Song song, {String? file}) =>
      _channel.invokeMethod<Uint8List>('backdrop', {'id': song.id, 'file': file}).catchError((Object _) => null);

  static Future<bool> looseScroll() async =>
      await _channel.invokeMethod<bool>('looseScroll').catchError((Object _) => false) ?? false;

  static Future<void> setLooseScroll(bool on) => _channel.invokeMethod<void>('setLooseScroll', {'on': on});

  /// O modo de descanso entra sozinho.
  static Future<bool> autoRest() async => await _channel.invokeMethod<bool>('autoRest').catchError((Object _) => true) ?? true;

  static Future<void> setAutoRest(bool on) => _channel.invokeMethod<void>('setAutoRest', {'on': on});

  /// O descanso no jeito para tela AMOLED.
  static Future<bool> amoledRest() async => await _channel.invokeMethod<bool>('amoledRest').catchError((Object _) => false) ?? false;

  static Future<void> setAmoledRest(bool on) => _channel.invokeMethod<void>('setAmoledRest', {'on': on});

  /// Com [buttons], também os botões do Android embaixo.
  static Future<void> hideBars(bool on, {bool buttons = false}) => _channel.invokeMethod<void>('hideBars', {'on': on, 'buttons': buttons}).catchError((Object _) {});

  static Future<String> report() async => await _channel.invokeMethod<String>('report') ?? '';
}

abstract interface class ArtTicket {
  void cancel();
}

class _ArtRequest implements ArtTicket {
  _ArtRequest(this.song, this.px, this.done);

  final Song song;
  final int px;
  final void Function(Uint8List?) done;
  bool cancelled = false;

  @override
  void cancel() => cancelled = true;
}
