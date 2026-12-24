import 'package:flutter/material.dart';

import 'library.dart';
import 'order.dart';
import 'theme.dart';

enum SongSort {
  nome('az', 'Nome'),
  recentes('recentes', 'Recentes'),
  ano('ano', 'Ano');

  const SongSort(this.key, this.label);
  final String key;
  final String label;
}

/// As escolhas de aparência. Quem guarda é o lado Android, no mesmo lugar do Lume.
class Look extends ChangeNotifier {
  Look._(Map<String, Object?> saved) {
    theme = LumeTheme.values.firstWhere((t) => t.key == saved['theme'], orElse: () => LumeTheme.preto);
    accent = saved['accent'] == null ? accentChoices.first : Color(saved['accent']! as int);
    columns = (saved['cols'] as int? ?? 1).clamp(1, 4);
    sort = SongSort.values.firstWhere((s) => s.key == saved['sort'], orElse: () => SongSort.recentes);
    descending = saved['desc'] as bool? ?? true;
    albumColumns = (saved['albumCols'] as int? ?? 2).clamp(2, 4);
    artistColumns = (saved['artistCols'] as int? ?? 3).clamp(2, 4);
    insideColumns = (saved['insideCols'] as int? ?? 1).clamp(1, 4);
    artists = saved['artists'] as bool? ?? false;
    _folderOrders = {...?(saved['folderOrders'] as Map<Object?, Object?>?)?.cast<String, Object?>()};
    _paint();
  }

  static Future<void> load() async => now = Look._(await Library.look());

  static Look now = Look._(const {});

  late LumeTheme theme;
  late Color accent;

  /// Faixas por linha: 1 é a lista.
  late int columns;
  late int albumColumns;
  late int artistColumns;

  /// Dentro das pastas.
  late int insideColumns;

  /// A Coleção mostra artistas em vez de álbuns.
  late bool artists;
  late SongSort sort;
  late bool descending;

  /// As cores das telas, e as do player, das letras e da fila, sempre escuras por cima da capa.
  late Palette palette;
  late Palette dark;

  void _paint() {
    palette = Palette(theme, accent);
    dark = theme == LumeTheme.preto ? palette : Palette(LumeTheme.preto, accent);
  }

  late final Map<String, Object?> _folderOrders;

  ({FolderSort sort, bool descending}) folderOrder(String path) {
    final sort = FolderSort.values.firstWhere((s) => s.key == _folderOrders[path], orElse: () => FolderSort.titulo);
    return (sort: sort, descending: _folderOrders['desc:$path'] as bool? ?? sort.startsDescending);
  }

  /// Cada pasta guarda a sua. Escolher outra ordem volta ao sentido natural dela.
  void orderFolder(String path, FolderSort sort, {bool? descending}) {
    final down = descending ?? sort.startsDescending;
    _folderOrders[path] = sort.key;
    _folderOrders['desc:$path'] = down;
    Library.saveFolderOrder(path, sort.key, descending: down);
    notifyListeners();
  }

  void change({LumeTheme? theme, Color? accent, int? columns, SongSort? sort, bool? descending, int? albumColumns, int? artistColumns, int? insideColumns, bool? artists}) {
    this.theme = theme ?? this.theme;
    this.accent = accent ?? this.accent;
    this.columns = columns ?? this.columns;
    this.sort = sort ?? this.sort;
    this.descending = descending ?? this.descending;
    this.albumColumns = albumColumns ?? this.albumColumns;
    this.artistColumns = artistColumns ?? this.artistColumns;
    this.insideColumns = insideColumns ?? this.insideColumns;
    this.artists = artists ?? this.artists;
    if (theme != null || accent != null) _paint();
    Library.saveLook({
      'theme': this.theme.key,
      'accent': this.accent.toARGB32().toSigned(32),
      'cols': this.columns,
      'sort': this.sort.key,
      'desc': this.descending,
      'albumCols': this.albumColumns,
      'artistCols': this.artistColumns,
      'insideCols': this.insideColumns,
      'artists': this.artists,
    });
    notifyListeners();
  }
}
