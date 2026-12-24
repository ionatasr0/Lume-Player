import 'package:flutter/foundation.dart';

import 'library.dart';
import 'player.dart';
import 'shelves.dart';
import 'song.dart';

enum StoreState { loading, denied, failed, ready }

/// As músicas do aparelho.
class SongStore extends ChangeNotifier {
  SongStore(this._player);

  final LumePlayer _player;

  StoreState state = StoreState.loading;
  Shelves shelves = Shelves();
  String problem = '';

  List<Song> get songs => shelves.songs;

  Future<void> load() async {
    // Procurando de novo, a lista antiga fica na tela até a nova chegar.
    if (songs.isEmpty) _go(StoreState.loading);
    try {
      if (!await Library.permission()) return _go(StoreState.denied);
      shelves = await Library.shelves();
      _player.learn(songs);
      _go(StoreState.ready);
    } catch (e) {
      problem = 'Não consegui ler as músicas: $e';
      _go(StoreState.failed);
    }
  }

  void _go(StoreState next) {
    state = next;
    notifyListeners();
  }
}
