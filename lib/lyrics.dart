import 'dart:async';
import 'dart:math';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import 'diary.dart';

/// Uma palavra na tela: pode juntar várias sílabas com tempo próprio ("Pa", "la", "vra").
class LyricUnit {
  const LyricUnit(this.text, this.starts, this.ends, this.end);

  final String text;

  /// Quando cada sílaba começa, e em que letra da palavra ela termina.
  final List<int> starts;
  final List<int> ends;

  /// Quando a palavra acaba de ser cantada.
  final int end;

  int get start => starts.first;

  /// Quanto da palavra já foi cantado, de 0 a 1.
  double progress(int t) {
    if (t <= start) return 0;
    if (t >= end) return 1;
    var k = starts.length - 1;
    while (k > 0 && starts[k] > t) {
      k--;
    }
    final to = k + 1 < starts.length ? starts[k + 1] : end;
    final from = k == 0 ? 0 : ends[k - 1];
    final part = ((t - starts[k]) / max(to - starts[k], 1)).clamp(0.0, 1.0);
    return ((from + (ends[k] - from) * part) / max(text.length, 1)).clamp(0.0, 1.0);
  }
}

/// Junta as partes com tempo em palavras, separadas pelos espaços. [lineEnd] é quando a linha acaba.
List<LyricUnit> joinWords(List<String> texts, List<int> starts, List<int> ends, int lineEnd) {
  final groups = <List<({String text, int at, int stop})>>[];
  var open = <({String text, int at, int stop})>[];
  void close() {
    if (open.isNotEmpty) groups.add(open);
    open = [];
  }

  for (var i = 0; i < texts.length; i++) {
    final raw = texts[i];
    if (raw.isEmpty) continue;
    final core = raw.trim();
    if (raw.trimLeft().length < raw.length) close();
    if (core.isNotEmpty) open.add((text: core, at: starts[i], stop: ends[i]));
    if (raw.trimRight().length < raw.length) close();
  }
  close();
  return [
    for (final (i, g) in groups.indexed)
      LyricUnit(
        g.map((p) => p.text).join(),
        [for (final p in g) p.at],
        [for (var n = 1; n <= g.length; n++) g.take(n).fold(0, (sum, p) => sum + p.text.length)],
        max(
          // Sem o fim marcado, uma pausa grande não faz a palavra encher devagar para sempre.
          g.last.stop >= 0 ? g.last.stop : min(i + 1 < groups.length ? groups[i + 1].first.at : lineEnd, g.first.at + 2500),
          g.last.at + 120,
        ),
      ),
  ];
}

/// Um verso, ou uma pausa sem voz ([pause]).
class LyricRow {
  const LyricRow({required this.at, required this.end, this.text = '', this.words = const [], this.back = const [], this.backEnd = -1, this.pause = false});

  final int at;

  /// Quando a voz para; -1 se a letra não diz.
  final int end;
  final String text;

  /// Vazio se a letra só tem o tempo da linha.
  final List<LyricUnit> words;

  /// A voz de fundo, cantada junto.
  final List<LyricUnit> back;
  final int backEnd;
  final bool pause;

  String get backText => back.map((w) => w.text).join(' ');

  bool backSings(int t) => back.isNotEmpty && backEnd >= 0 && t >= back.first.start && t < backEnd;
}

class Lyrics {
  Lyrics({this.rows = const [], this.plain = '', this.source = '', this.origin = '', this.originLabel = '', this.wordTiming = false});

  factory Lyrics.fromMap(Map<Object?, Object?> m) {
    final raw = (m['rows']! as List<Object?>).cast<Map<Object?, Object?>>();
    final rows = <LyricRow>[];
    for (final (i, r) in raw.indexed) {
      final at = r['at']! as int;
      final end = r['end']! as int;
      final text = r['text'] as String?;
      if (text == null) {
        rows.add(LyricRow(at: at, end: end, pause: true));
        continue;
      }
      List<LyricUnit> join(Object? words, int lineEnd) {
        if (words is! Map) return const [];
        return joinWords((words['texts'] as List).cast(), words['starts'] as List<int>, words['ends'] as List<int>, lineEnd);
      }

      final next = i + 1 < raw.length ? raw[i + 1]['at']! as int : at + 5000;
      final words = join(r['words'], end >= 0 ? end : next);
      final backStops = (r['back'] as Map?)?['ends'] as List<int>?;
      final backEnd = backStops == null || backStops.last < 0 ? end : backStops.last;
      rows.add(LyricRow(
        at: at,
        end: end,
        // O mesmo texto com e sem animação: a quebra de linha não pode mudar quando o verso acende.
        text: words.isEmpty ? text : words.map((w) => w.text).join(' '),
        words: words,
        back: join(r['back'], backEnd),
        backEnd: backEnd,
      ));
    }
    return Lyrics(
      rows: rows,
      plain: m['plain']! as String,
      source: m['source']! as String,
      origin: m['origin']! as String,
      originLabel: m['originLabel']! as String,
      wordTiming: m['wordTiming']! as bool,
    );
  }

  /// Vazia se a letra é só texto.
  final List<LyricRow> rows;
  final String plain;
  final String source;
  final String origin;
  final String originLabel;
  final bool wordTiming;

  /// O verso acende um tiquinho antes da voz.
  static const early = 150;

  bool get online => origin == 'Online';

  /// O último verso (ou pausa) que já começou em [t]; -1 antes do primeiro.
  int rowAt(int t) {
    var low = 0, high = rows.length - 1, found = -1;
    while (low <= high) {
      final mid = (low + high) >> 1;
      if (rows[mid].at <= t) {
        found = mid;
        low = mid + 1;
      } else {
        high = mid - 1;
      }
    }
    return found;
  }
}

/// Qual letra a pessoa quer para uma música.
enum LyricsChoice {
  auto('Auto', 'Letra automática'),
  track('Track', 'Da faixa'),
  chosen('Chosen', 'Arquivo escolhido');

  const LyricsChoice(this.key, this.label);
  final String key;
  final String label;
}

/// A resposta do lado Kotlin para uma música, com ou sem letra.
typedef LyricsAnswer = ({Lyrics? lyrics, LyricsChoice choice, bool hasFile, int shift, bool couldImprove});

enum LyricsSize {
  pequeno('p', 'Pequeno', 20),
  medio('m', 'Médio', 24),
  grande('g', 'Grande', 28);

  const LyricsSize(this.key, this.label, this.points);
  final String key;
  final String label;
  final double points;
}

class LyricsConfig {
  const LyricsConfig({
    this.synced = true,
    this.word = true,
    this.glow = true,
    this.size = LyricsSize.medio,
    this.files = true,
    this.embedded = true,
    this.online = true,
    this.save = true,
    this.network = false,
    this.asked = false,
    this.internet = true,
  });

  factory LyricsConfig.fromMap(Map<Object?, Object?> m) => LyricsConfig(
        synced: m['synced']! as bool,
        word: m['word']! as bool,
        glow: m['glow']! as bool,
        size: LyricsSize.values.firstWhere((s) => s.key == m['size'], orElse: () => LyricsSize.medio),
        files: m['files']! as bool,
        embedded: m['embedded']! as bool,
        online: m['online']! as bool,
        save: m['save']! as bool,
        network: m['network']! as bool,
        asked: m['asked']! as bool,
        internet: m['internet']! as bool,
      );

  final bool synced;
  final bool word;
  final bool glow;
  final LyricsSize size;

  /// De onde a letra pode vir.
  final bool files;
  final bool embedded;
  final bool online;
  final bool save;

  /// A pessoa deixou usar a rede; já respondeu à pergunta; o aparelho tem internet agora.
  final bool network;
  final bool asked;
  final bool internet;

  LyricsConfig change({bool? synced, bool? word, LyricsSize? size, bool? files, bool? embedded, bool? online, bool? save, bool? network}) => LyricsConfig(
        synced: synced ?? this.synced,
        word: word ?? this.word,
        glow: glow,
        size: size ?? this.size,
        files: files ?? this.files,
        embedded: embedded ?? this.embedded,
        online: online ?? this.online,
        save: save ?? this.save,
        network: network ?? this.network,
        asked: asked,
        internet: internet,
      );

  /// Mudou isto, vale buscar a letra de novo.
  Object get sources => (files, embedded, online, network, internet);

  String get summary => !synced
      ? 'Texto fixo'
      : word
          ? 'Palavra por palavra quando disponível'
          : 'Linha por linha';
}

/// Fala com o LyricsRepository do Lume, no lado Kotlin.
abstract final class LyricsLink {
  static const _calls = MethodChannel('lume/lyrics');
  static const _states = EventChannel('lume/lyrics/state');

  static final config = ValueNotifier(const LyricsConfig());
  static final _arrived = StreamController<int>.broadcast();

  /// A busca online passou do prazo e terminou depois: o id da música que ganhou letra.
  static Stream<int> get arrived => _arrived.stream;

  static void connect() => _states.receiveBroadcastStream().listen(
        (s) => receive(s! as Map<Object?, Object?>),
        onError: (Object e) => Diary.note('ERRO nos ajustes de letra: $e'),
      );

  @visibleForTesting
  static void receive(Map<Object?, Object?> s) => s['arrived'] is int ? _arrived.add(s['arrived']! as int) : config.value = LyricsConfig.fromMap(s);

  static Future<void> _tell(String method, [Map<String, Object?>? args]) =>
      _calls.invokeMethod<void>(method, args).catchError((Object e) => Diary.note('ERRO nas letras ($method): $e'));

  static Future<LyricsAnswer> load(int id, {bool force = false}) async {
    try {
      final m = (await _calls.invokeMapMethod<String, Object?>('load', {'id': id, 'force': force}))!;
      final lyrics = m['lyrics'] as Map<Object?, Object?>?;
      return (
        lyrics: lyrics == null ? null : Lyrics.fromMap(lyrics),
        choice: LyricsChoice.values.firstWhere((c) => c.key == m['choice'], orElse: () => LyricsChoice.auto),
        hasFile: m['hasFile']! as bool,
        shift: m['shift']! as int,
        couldImprove: m['couldImprove']! as bool,
      );
    } catch (e) {
      Diary.note('ERRO ao buscar a letra: $e');
      return (lyrics: null, choice: LyricsChoice.auto, hasFile: false, shift: 0, couldImprove: false);
    }
  }

  /// Muda na hora aqui; o Kotlin guarda e confirma.
  static void save(LyricsConfig c) {
    config.value = c;
    _tell('set', {
      'synced': c.synced,
      'word': c.word,
      'glow': c.glow,
      'size': c.size.key,
      'files': c.files,
      'embedded': c.embedded,
      'online': c.online,
      'save': c.save,
    });
  }

  static void allowNetwork(bool allow) {
    config.value = config.value.change(network: allow);
    _tell('network', {'allow': allow});
  }

  static Future<void> answer({required bool allow}) => _tell('answer', {'allow': allow});
  static Future<void> choose(int id, LyricsChoice choice) => _tell('choose', {'id': id, 'choice': choice.key});
  static Future<void> shift(int id, int ms) => _tell('shift', {'id': id, 'ms': ms});
  static Future<void> clearFile(int id) => _tell('clearFile', {'id': id});
  static Future<void> clearSaved() => _tell('clearSaved');
  static final _awake = <Object>{};

  /// A tela não apaga enquanto alguém ([who]) pedir: um sair não desliga o pedido do outro.
  static void keepScreenOn(Object who, bool on) {
    final before = _awake.isNotEmpty;
    on ? _awake.add(who) : _awake.remove(who);
    if (_awake.isNotEmpty != before) _tell('keepOn', {'on': !before});
  }

  static Future<bool> hasTrack(int id) async => await _calls.invokeMethod<bool>('hasTrack', {'id': id}).catchError((Object _) => false) ?? false;

  /// Nulo se a pessoa desistiu; falso se o arquivo não é uma letra.
  static Future<bool?> pickFile(int id) => _calls.invokeMethod<bool>('pickFile', {'id': id}).catchError((Object _) => null);
  static Future<bool?> pickFolder() => _calls.invokeMethod<bool>('pickFolder').catchError((Object _) => null);

  static Future<({int count, String? status})> saved() async {
    final m = await _calls.invokeMapMethod<String, Object?>('saved').catchError((Object _) => null);
    return (count: m?['count'] as int? ?? 0, status: m?['status'] as String?);
  }

  static Future<double> level() async => await _calls.invokeMethod<double>('level').catchError((Object _) => -99.0) ?? -99;
}

/// "+0,5 s", "−1,0 s", "0 s".
String shiftLabel(int ms) => ms == 0 ? '0 s' : '${ms > 0 ? '+' : '−'}${ms.abs() ~/ 1000},${ms.abs() % 1000 ~/ 100} s';

/// Intensidade da música, de 0 a 1: o volume de agora comparado com o jeito da própria música.
/// A conta do LyricsIntensity do Lume.
class IntensityTracker {
  double _average = double.nan;
  double _peak = double.nan;
  double value = 0;

  double step(double seconds, double db) {
    if (db < -50) return value += (0 - value) * min(seconds / 0.5, 1);
    _average = _average.isNaN ? db : _average + (db - _average) * min(seconds / 8, 1);
    _peak = max(_peak.isNaN || db > _peak ? db : _peak - 0.3 * seconds, _average);
    final target = pow(((db - _average) / max(3, _peak - _average)).clamp(0.0, 1.0), 1.3).toDouble();
    // Sobe rápido e desce devagar: sem piscar a cada batida.
    return value += (target - value) * min(seconds / (target > value ? 0.12 : 0.55), 1);
  }
}
