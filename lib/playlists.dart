import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'diary.dart';
import 'icons.dart';
import 'shelves.dart';
import 'song.dart';

class Playlist {
  Playlist({required this.id, required this.name, required this.ids, this.missing = 0, this.cover});

  final int id;
  final String name;
  final List<int> ids;

  /// Quantas músicas de uma playlist carregada de arquivo ainda não estão no aparelho.
  final int missing;

  /// A foto escolhida, num arquivo do app.
  final String? cover;

  Shelves? _from;
  List<Song> _songs = const [];

  /// A mesma lista enquanto a biblioteca não muda.
  List<Song> songs(Shelves shelves) {
    if (identical(_from, shelves)) return _songs;
    _from = shelves;
    return _songs = shelves.pick(ids);
  }

  bool _same(Playlist o) => id == o.id && name == o.name && missing == o.missing && cover == o.cover && listEquals(ids, o.ids);
}

/// As listas que se montam sozinhas.
enum SmartList {
  fav('Favoritas', 'Toque no coração do player para guardar suas favoritas aqui.'),
  added('Adicionadas', 'Nenhuma música nova nos últimos 30 dias.'),
  top('Mais tocadas', 'Comece a ouvir e esta lista se monta sozinha.'),
  recent('Recentes', 'Comece a ouvir e esta lista se monta sozinha.');

  const SmartList(this.label, this.empty);
  final String label;
  final String empty;

  Glyph get glyph => switch (this) { fav => Glyphs.heartFilled, added => Glyphs.plus, top => Glyphs.wave, recent => Glyphs.timer };

  static final _made = <SmartList, (Object, List<Song>)>{};

  /// Só é refeita quando muda o que a alimenta; o dia entra na conta das adicionadas.
  List<Song> songs(Shelves shelves, Set<int> favorites) {
    final now = DateTime.now().millisecondsSinceEpoch ~/ 1000;
    final history = Playlists.history.value;
    final from = (shelves, switch (this) { fav => favorites, added => now ~/ 86400, top => history.top, recent => history.recent });
    if (_made[this] case (final Object made, final List<Song> list) when made == from) return list;
    final list = switch (this) {
      fav => shelves.pick(favorites),
      added => shelves.songs.where((s) => s.added >= now - 30 * 86400).toList()..sort((a, b) => b.added.compareTo(a.added)),
      top => shelves.pick(history.top),
      recent => shelves.pick(history.recent),
    };
    _made[this] = (from, list);
    return list;
  }
}

/// O que um arquivo .m3u8 trouxe, antes de virar playlist.
typedef PlaylistPreview = ({String name, int found, int missing, List<String> names});

/// O espelho das playlists, que moram no lado Android com as mesmas chaves do Lume.
abstract final class Playlists {
  static const _commands = MethodChannel('lume/playlists');
  static const _states = EventChannel('lume/playlists/state');
  static StreamSubscription<Object?>? _subscription;

  static final all = ValueNotifier<List<Playlist>>(const []);

  /// As favoritadas.
  static final starred = ValueNotifier<Set<int>>(const {});
  static final history = ValueNotifier<({List<int> top, List<int> recent})>((top: const [], recent: const []));

  static void connect() => _subscription ??= _states.receiveBroadcastStream().listen(
        (state) => receive(state as Map<Object?, Object?>),
        onError: (Object e) => Diary.note('ERRO na ligação das playlists: $e'),
      );

  static void receive(Map<Object?, Object?> s) {
    if (s['top'] case final List<int> top) history.value = (top: top, recent: s['recent']! as List<int>);
    if (s['starred'] case final List<int> ids) starred.value = ids.toSet();
    if (s['playlists'] case final List<Object?> raw) {
      final before = {for (final p in all.value) p.id: p};
      all.value = [
        for (final m in raw.cast<Map<Object?, Object?>>())
          if (Playlist(id: m['id']! as int, name: m['name']! as String, ids: m['ids']! as List<int>, missing: m['missing']! as int, cover: m['cover'] as String?) case final now)
            // A que não mudou continua a mesma: a tela dela não carrega a capa de novo.
            before[now.id]?._same(now) ?? false ? before[now.id]! : now,
      ];
    }
  }

  static Playlist? find(int id) => all.value.where((p) => p.id == id).firstOrNull;

  /// Manda uma mudança; a resposta é tudo como ficou.
  static Future<Map<String, Object?>?> _change(String method, Map<String, Object?> args) async {
    try {
      final state = await _commands.invokeMapMethod<String, Object?>(method, args);
      if (state != null) receive(state);
      return state;
    } on PlatformException catch (e) {
      Diary.note('ERRO na playlist ($method): ${e.message}');
      return null;
    }
  }

  static Int64List _ids(Iterable<int> ids) => Int64List.fromList(ids.toList());

  /// [id] nulo cria uma nova. Devolve o número dela, ou nulo se não deu.
  static Future<int?> save({int? id, required String name, required List<int> ids, String? cover}) async =>
      (await _change('save', {'id': id, 'name': name, 'ids': _ids(ids), 'cover': cover}))?['saved'] as int?;

  static Future<void> add(int id, Iterable<int> songs) => _change('add', {'id': id, 'ids': _ids(songs)});
  static Future<void> remove(int id, Iterable<int> songs) => _change('remove', {'id': id, 'ids': _ids(songs)});
  static Future<void> rename(int id, String name) => _change('rename', {'id': id, 'name': name});
  static Future<void> delete(int id) => _change('delete', {'id': id});
  static Future<void> star(int id) => _change('star', {'id': id});

  static Future<T?> _ask<T>(String method, [Map<String, Object?>? args]) async {
    try {
      return await _commands.invokeMethod<T>(method, args);
    } on PlatformException catch (e) {
      Diary.note('ERRO na playlist ($method): ${e.message}');
      return null;
    }
  }

  /// O caminho da foto; vazio se não deu para usar e nulo se a pessoa desistiu.
  static Future<String?> pickCover() => _ask('pickCover');

  /// Uma foto escolhida que não vai ser usada.
  static Future<void> dropCover(String path) => _ask<void>('dropCover', {'path': path});

  /// Num arquivo .m3u8, onde a pessoa escolher. Nulo se ela desistiu.
  static Future<bool?> export({int? id, required String name, required List<int> ids}) => _ask('export', {'id': id, 'name': name, 'ids': _ids(ids)});

  /// Lê um .m3u8. [found] e [missing] zerados querem dizer que não era uma playlist.
  static Future<PlaylistPreview?> load() async {
    final raw = await _ask<Map<Object?, Object?>>('load');
    if (raw == null) return null;
    return (
      name: raw['name'] as String? ?? '',
      found: raw['found'] as int? ?? 0,
      missing: raw['missing'] as int? ?? 0,
      names: (raw['names'] as List<Object?>? ?? const []).cast<String>(),
    );
  }

  /// Cria a playlist que [load] leu.
  static Future<void> restore() => _change('restore', const {});
}
