import 'dart:async';

import 'package:flutter/foundation.dart';

import 'lyrics.dart';
import 'player.dart';

/// A letra da música atual, buscada uma vez só para a prévia e para o painel Letras.
class LyricsFeed extends ChangeNotifier {
  LyricsFeed(this._player) {
    _player.addListener(_refresh);
    LyricsLink.config.addListener(_configured);
    // A busca online demorou e ficou a letra do arquivo: quando a online chega, troca.
    _arrivals = LyricsLink.arrived.listen((id) {
      if (id == _songId) load(quiet: true);
    });
  }

  final LumePlayer _player;
  late final StreamSubscription<int> _arrivals;
  LyricsAnswer? _answer;
  int? _songId;
  Object? _sources;
  bool _loading = true;
  bool _visible = false;
  bool _gone = false;
  int _request = 0;

  bool get visible => _visible;

  /// Só busca com o player à vista.
  set visible(bool value) {
    if (value == _visible) return;
    _visible = value;
    _refresh();
  }

  /// Nula enquanto a de [songId] não chega.
  LyricsAnswer? answerFor(int songId) => songId == _songId ? _answer : null;
  bool loadingFor(int songId) => songId != _songId || _loading;

  void _configured() {
    notifyListeners();
    _refresh();
  }

  /// Busca quando mudou a música ou de onde a letra pode vir.
  void _refresh() {
    final id = _player.current?.song.id;
    final sources = LyricsLink.config.value.sources;
    if (!_visible || id == null || (id == _songId && sources == _sources)) return;
    final other = id != _songId;
    _songId = id;
    _sources = sources;
    if (other) _answer = null;
    load(quiet: !other);
    if (other) notifyListeners();
  }

  Future<void> load({bool quiet = false, bool force = false}) async {
    final id = _songId;
    if (id == null) return;
    final request = ++_request;
    if (!quiet) _loading = true;
    final answer = await LyricsLink.load(id, force: force);
    if (_gone || request != _request) return;
    _answer = answer;
    _loading = false;
    notifyListeners();
  }

  @override
  void dispose() {
    _gone = true;
    _player.removeListener(_refresh);
    LyricsLink.config.removeListener(_configured);
    _arrivals.cancel();
    super.dispose();
  }
}
