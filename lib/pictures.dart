import 'dart:typed_data';

import 'package:flutter/services.dart';

import 'icons.dart';
import 'menu.dart';
import 'shell.dart';
import 'shelves.dart';
import 'song.dart';
import 'widgets.dart';

/// O que está gravado no arquivo. [locked]: por que só o nome dele pode mudar; [problem]: por que nada pode.
typedef Tags = ({String file, String title, String artist, String album, String? locked, String? problem});

/// Edição das músicas e das imagens escolhidas; quem guarda é o lado Android.
abstract final class Edits {
  static const _channel = MethodChannel('lume/edit');

  static Future<Tags?> read(Song song) async {
    final raw = await _channel.invokeMapMethod<String, Object?>('read', {'id': song.id}).catchError((Object _) => null);
    return raw == null
        ? null
        : (file: raw['file']! as String, title: raw['title']! as String, artist: raw['artist']! as String, album: raw['album']! as String, locked: raw['locked'] as String?, problem: raw['problem'] as String?);
  }

  /// A imagem escolhida, já no tamanho de entrar no arquivo. Nulo se a pessoa desistiu e vazio se não abriu.
  static Future<Uint8List?> pickCover() => _channel.invokeMethod<Uint8List>('pickCover');

  /// Grava. Devolve o nome novo do arquivo, se mudou, e lança [PlatformException] com o motivo
  /// ("desistiu" é o não na pergunta do Android).
  static Future<String?> save(Song song, {required Tags before, required String name, required String title, required String artist, required String album, Uint8List? cover, bool noCover = false}) =>
      _channel.invokeMethod<String>('save', {
        'id': song.id, 'name': name, 'title': title, 'artist': artist, 'album': album, //
        'old_title': before.title, 'old_artist': before.artist, 'old_album': before.album, 'cover': cover, 'noCover': noCover,
      });

  static Future<bool?> pickAlbum(Album album) => _channel.invokeMethod<bool>('pickAlbum', {'album': album.id, 'ids': Int64List.fromList([for (final s in album.songs) s.id])});
  static Future<bool?> pickArtist(Artist artist) => _channel.invokeMethod<bool>('pickArtist', {'name': artist.name});
  static Future<void> clearAlbum(Album album) => _channel.invokeMethod<void>('clearAlbum', {'album': album.id});
  static Future<void> clearArtist(Artist artist) => _channel.invokeMethod<void>('clearArtist', {'name': artist.name});
}

/// Trocar a imagem do álbum e voltar à dos arquivos.
List<PageAction> albumPicture(ShellState shell, Album album) => [
      ('Trocar imagem do álbum', Glyphs.pencil, () => _swap(shell, () => Edits.pickAlbum(album), 'Imagem do álbum trocada.')),
      if (album.picked) ('Voltar à capa original', Glyphs.refresh, () => _swap(shell, () => Edits.clearAlbum(album).then((_) => true), 'O álbum voltou à capa original.')),
    ];

List<PageAction> artistPicture(ShellState shell, Artist artist) => [
      ('Trocar foto do artista', Glyphs.pencil, () => _swap(shell, () => Edits.pickArtist(artist), 'Foto do artista trocada.')),
      if (artist.photo != null) ('Tirar a foto escolhida', Glyphs.refresh, () => _swap(shell, () => Edits.clearArtist(artist).then((_) => true), 'O artista voltou a usar a capa do álbum mais novo.')),
    ];

Future<void> _swap(ShellState shell, Future<bool?> Function() change, String done) async {
  String? problem;
  bool? ok;
  try {
    ok = await change();
  } on PlatformException catch (e) {
    ok = false;
    problem = e.message;
  }
  if (ok == null || !shell.mounted) return;
  if (!ok) return say(shell.context, problem ?? 'Não consegui usar essa imagem.');
  await shell.widget.store.load();
  if (shell.mounted) say(shell.context, done);
}
