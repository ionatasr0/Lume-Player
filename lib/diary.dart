import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/scheduler.dart';

/// A caixa-preta: anota o que aconteceu, pra gente entender travadas e fechamentos.
/// Fica só no aparelho; sai daqui apenas se o usuário copiar.
class Diary {
  static final _file = File('${Directory.systemTemp.path}/diario.txt');
  static final List<String> lines = [];
  static List<String> before = const [];

  static void open() {
    try {
      if (_file.existsSync()) {
        final old = _file.readAsLinesSync();
        before = old.length > 60 ? old.sublist(old.length - 60) : old;
      }
      _file.writeAsStringSync('');
    } on FileSystemException {
      // Sem arquivo, o diário vale só enquanto o app está aberto.
    }
    note('App aberto');
    final oldHandler = FlutterError.onError;
    FlutterError.onError = (details) {
      note('ERRO na tela: ${details.exceptionAsString()}');
      oldHandler?.call(details);
    };
    PlatformDispatcher.instance.onError = (e, s) {
      final where = s.toString().split('\n').take(4).join(' | ');
      note('ERRO: $e $where');
      return true;
    };
  }

  static void note(String text) {
    final t = DateTime.now();
    String two(int n) => n.toString().padLeft(2, '0');
    final line = '${two(t.hour)}:${two(t.minute)}:${two(t.second)} $text';
    lines.add(line);
    if (lines.length > 150) lines.removeAt(0);
    try {
      _file.writeAsStringSync('$line\n', mode: FileMode.append);
    } on FileSystemException {
      // Idem.
    }
  }
}

/// Um trecho sendo medido: do quadro [from] ao [to] (nulo enquanto continua).
class Measure {
  Measure._(this.name, this.from);
  final String name;
  final int from;
  int? to;
}

/// Mede os quadros desenhados em cada situação: rolando, abrindo o player, trocando de painel…
class Smooth {
  static final _open = <Measure>[];
  static final _tallies = <String, _Tally>{};

  static double get hz {
    final displays = PlatformDispatcher.instance.displays;
    final rate = displays.isEmpty ? 60.0 : displays.first.refreshRate;
    return rate > 0 ? rate : 60;
  }

  static int get _frame => PlatformDispatcher.instance.frameData.frameNumber;

  static Measure begin(String name) {
    final m = Measure._(name, _frame);
    _open.add(m);
    return m;
  }

  static void end(Measure m) => m.to ??= _frame;

  /// Os tempos chegam em lotes, até um segundo depois: por isso cada quadro é achado pelo número.
  static void start() => SchedulerBinding.instance.addTimingsCallback((timings) {
        if (_open.isEmpty) return;
        final budget = 1000 / hz;
        for (final t in timings) {
          final build = t.buildDuration.inMicroseconds / 1000;
          final raster = t.rasterDuration.inMicroseconds / 1000;
          final cost = build > raster ? build : raster;
          for (final m in _open) {
            if (t.frameNumber <= m.from || t.frameNumber > (m.to ?? t.frameNumber)) continue;
            final tally = _tallies.putIfAbsent(m.name, _Tally.new);
            tally.frames++;
            if (cost > budget) tally.late++;
            if (cost > tally.worst) {
              tally.worst = cost;
              tally.worstBuild = build;
              tally.worstRaster = raster;
            }
          }
        }
        final last = timings.last.frameNumber;
        _open.removeWhere((m) => m.to != null && m.to! <= last);
      });

  static void reset() => _tallies.clear();

  static String get summary => _tallies.isEmpty
      ? 'Role as faixas, abra o player e troque de painel pra medir.'
      : [
          'Tela a ${hz.round()} Hz',
          for (final MapEntry(key: name, value: t) in _tallies.entries)
            '$name: ${t.frames} quadros, ${t.late} atrasados (${(t.late * 100 / t.frames).toStringAsFixed(1).replaceAll('.', ',')}%), '
                'pior ${t.worst.round()} ms (montar ${t.worstBuild.round()}, desenhar ${t.worstRaster.round()})',
        ].join('\n');
}

class _Tally {
  int frames = 0;
  int late = 0;
  double worst = 0;
  double worstBuild = 0;
  double worstRaster = 0;
}

/// Escolhas de teste.
class Lab {
  static final looseScroll = ValueNotifier(false);
}
