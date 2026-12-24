import 'dart:async';
import 'dart:math';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'diary.dart';

/// Todos os ajustes do Labs, com os mesmos nomes do LabsConfig do Lume. Não muda: [change] faz outro.
@immutable
class Labs {
  const Labs(this._v);

  final Map<Object?, Object?> _v;

  int n(String key) => _v[key]! as int;
  bool on(String key) => _v[key]! as bool;
  String text(String key) => _v[key]! as String;

  bool get eqEnabled => on('eqEnabled');
  String get preset => text('preset');
  List<double> get gains => _v['gains']! as List<double>;
  bool get proEq => on('proEq');
  List<double> get proGains => _v['proGains']! as List<double>;
  String get proPreset => text('proPreset');
  bool get slowed => on('slowed');

  /// 0 nenhum, 1 nightcore, 2 festa ao lado, 3 imersivo.
  int get funMode => n('funMode');

  /// Pedido pela pessoa; se o Android aceitou, quem diz é a saída de som.
  bool get bitPerfect => on('bitPerfect');

  Labs change(Map<String, Object?> changes) => Labs({..._v, ...changes});

  /// Efeitos que mudam a cara do som: o equalizador, os graves e o perfil do fone ficam de fora.
  static const _natural = <String, Object?>{
    'funMode': 0, 'slowed': false, 'reverb': 0, 'surround': false, 'echo': 0, 'chorus': 0, 'exciter': 0, 'deEsser': 0, //
    'toneBass': 0, 'toneTreble': 0, 'vintage': 0, 'night': 0, 'crossfeed': 0, 'width': 100, 'karaoke': false,
  };

  bool get hasEffects => _natural.entries.any((e) => _v[e.key] != e.value);
  bool get changesSound => hasEffects || n('bass') > 0 || proEq || (eqEnabled && gains.any((g) => g != 0));

  /// Só estas chaves de agora, para poder desfazer.
  Map<String, Object?> only(Iterable<String> keys) => {for (final k in keys) k: _v[k]};

  /// Velocidade de agora, como o player calcula: o Nightcore manda; senão, vale o Slowed.
  int get speed => funMode == 1 ? 125 : slowed ? n('slowSpeed').clamp(50, 100) : 100;

  /// Efeitos ligados, na ordem em que aparecem na parte Efeitos.
  List<String> get effects => [
        ...switch (funMode) { 1 => ['Nightcore'], 2 => ['Festa ao lado'], 3 => ['Imersivo'], _ => const <String>[] },
        if (slowed) 'Slowed ${times(n('slowSpeed'))}',
        if (n('reverb') > 0) 'Reverb ${n('reverb')}%',
        if (on('surround')) '8D',
        if (n('echo') > 0) 'Eco',
        if (n('chorus') > 0) 'Chorus',
        if (n('exciter') > 0) 'Brilho',
        if (n('deEsser') > 0) 'Menos "S"',
        if (n('toneBass') != 0 || n('toneTreble') != 0) 'Tom',
        ...switch (n('vintage')) { 1 => ['Vinil'], 2 => ['Fita cassete'], 3 => ['Rádio AM'], _ => const <String>[] },
        if (n('night') > 0) 'Volume noturno',
      ];

  List<String> get stage => [
        if (n('crossfeed') > 0) 'Crossfeed',
        if (n('width') != 100) n('width') == 0 ? 'Mono' : 'Largura ${n('width')}%',
        if (on('karaoke')) 'Karaokê',
      ];

  /// Tudo o que está mudando o som agora.
  List<String> get active => [
        if (eqEnabled && !proEq && gains.any((g) => g != 0)) 'EQ $preset',
        // Os graves passam pelo equalizador e o perfil do fone, pelo Modo Pro: sem eles, não mudam o som.
        if (n('bass') > 0 && eqEnabled) 'Graves ${n('bass') ~/ 10}%',
        if (proEq) 'Modo Pro',
        ...effects,
        if (text('hpMine').isNotEmpty && proEq) 'Perfil do fone',
        ...stage,
      ];
}

/// "0,85×".
String times(int percent) => '${(percent / 100).toStringAsFixed(2).replaceAll('.', ',')}×';

/// "+2,5", "−3", "0".
String decibels(double v) => v == 0 ? '0' : '${v > 0 ? '+' : '−'}${v.abs().toStringAsFixed(1).replaceAll('.', ',').replaceFirst(',0', '')}';

/// As 32 bandas do Modo Pro, de 20 Hz a 20 kHz (as mesmas do motor).
final proHertz = [for (var i = 0; i < 32; i++) 20 * pow(1000, i / 31).toDouble()];
const eqLabels = ['31', '62', '125', '250', '500', '1k', '2k', '4k', '8k', '16k'];

/// "250", "1,6k", "20k".
String hertz(double hz) => hz >= 10000
    ? '${(hz / 1000).round()}k'
    : hz >= 1000
        ? '${(hz / 1000).toStringAsFixed(1).replaceAll('.', ',').replaceFirst(',0', '')}k'
        : '${hz.round()}';

/// Um estilo do app. [pro] é a mesma curva nas 32 bandas.
typedef EqPreset = ({String name, List<double> gains, List<double> pro});
typedef SavedEq = ({String name, List<double> gains});

/// As equalizações salvas, separadas: 10 bandas e Modo Pro. As regras são as do EqLibrary do Lume.
class EqLibrary {
  const EqLibrary({this.simple = const [], this.pro = const []});

  static const custom = 'Personalizado';
  static const _maxItems = 30;
  static const maxName = 30;

  final List<SavedEq> simple;
  final List<SavedEq> pro;

  List<SavedEq> list({required bool pro}) => pro ? this.pro : simple;
  EqLibrary _with(bool pro, List<SavedEq> items) => pro ? EqLibrary(simple: simple, pro: items) : EqLibrary(simple: items, pro: this.pro);

  static String clean(String name) => name.replaceAll(RegExp(r'[\t\r\n]+'), ' ').trim();
  static bool _same(String a, String b) => clean(a).toLowerCase() == clean(b).toLowerCase();

  SavedEq? find(String name, {required bool pro}) => list(pro: pro).where((e) => _same(e.name, name)).firstOrNull;

  /// Com um nome que já existe, atualiza no mesmo lugar.
  EqLibrary save(String name, List<double> gains, {required bool pro}) {
    final item = (name: clean(name), gains: gains);
    final now = list(pro: pro);
    return _with(pro, find(name, pro: pro) == null ? [...now, item] : [for (final e in now) _same(e.name, name) ? item : e]);
  }

  EqLibrary remove(String name, {required bool pro}) => _with(pro, [for (final e in list(pro: pro)) if (!_same(e.name, name)) e]);
  EqLibrary rename(String from, String to, {required bool pro}) =>
      _with(pro, [for (final e in list(pro: pro)) _same(e.name, from) ? (name: clean(to), gains: e.gains) : e]);

  /// O que impede salvar com esse nome; nulo se pode. [renaming] é o nome atual, quando for renomear.
  String? problem(String name, {required bool pro, String? renaming}) {
    final it = clean(name);
    final existing = find(it, pro: pro);
    final reserved = [custom, if (!pro) for (final p in LabsLink.presets) p.name];
    if (it.isEmpty) return 'Dê um nome para a equalização.';
    if (it.length > maxName) return 'Use até $maxName letras.';
    if (reserved.any((r) => _same(r, it))) return '"$it" já é um nome do app. Escolha outro.';
    if (renaming != null && existing != null && !_same(existing.name, renaming)) return 'Já existe uma equalização com esse nome.';
    if (renaming == null && existing == null && list(pro: pro).length >= _maxItems) return 'Já são $_maxItems equalizações salvas. Apague uma para salvar outra.';
    return null;
  }

  /// O primeiro "Minha EQ 1" livre.
  String suggest({required bool pro}) {
    final base = pro ? 'Minha EQ Pro' : 'Minha EQ';
    var n = 1;
    while (find('$base $n', pro: pro) != null) {
      n++;
    }
    return '$base $n';
  }
}

/// Um fone medido pelo projeto AutoEq.
class Phone {
  const Phone(this.name, this.type, [this.source = '']);

  /// A chave guardada é "nome|tipo".
  static Phone? parse(String key) {
    final at = key.lastIndexOf('|');
    return at <= 0 ? null : Phone(key.substring(0, at), key.substring(at + 1));
  }

  final String name;
  final String type;
  final String source;

  String get key => '$name|$type';
  bool get typical => name == '__tipico__';
  String get kind => const {'in': 'In-ear', 'over': 'Over-ear', 'bud': 'Earbud'}[type] ?? type;
  String get label => typical ? '$kind típico' : name;
}

/// Fala com o OndaSettings do Lume, no lado Kotlin. Quem aplica no som é o motor.
abstract final class LabsLink {
  static const _calls = MethodChannel('lume/labs');
  static const _states = EventChannel('lume/labs/state');

  /// Nulo até o Kotlin contar como está.
  static final labs = ValueNotifier<Labs?>(null);
  static final saved = ValueNotifier(const EqLibrary());

  /// Na ordem do Lume: Plano, JM-1 e os outros.
  static List<EqPreset> presets = const [];
  static int sdk = 0;

  static Map<String, Object?> _waiting = {};
  static bool _sending = false;

  static void connect() => _states.receiveBroadcastStream().listen(
        (s) => receive(s! as Map<Object?, Object?>),
        onError: (Object e) => Diary.note('ERRO nos ajustes do Labs: $e'),
      );

  @visibleForTesting
  static void receive(Map<Object?, Object?> s) {
    if (s['presets'] case final List<Object?> list) {
      sdk = s['sdk']! as int;
      final all = [
        for (final p in list.cast<Map<Object?, Object?>>()) (name: p['name']! as String, gains: p['gains']! as List<double>, pro: p['pro']! as List<double>),
      ];
      presets = [...all.where((p) => p.name == 'Plano'), ...all.where((p) => p.name == 'JM-1'), ...all.where((p) => p.name != 'Plano' && p.name != 'JM-1')];
    }
    if (s['saved'] case final Map<Object?, Object?> m) {
      List<SavedEq> read(Object? items) => [for (final e in (items! as List<Object?>).cast<Map<Object?, Object?>>()) (name: e['name']! as String, gains: e['gains']! as List<double>)];
      saved.value = EqLibrary(simple: read(m['simple']), pro: read(m['pro']));
    }
    if (s['labs'] case final Map<Object?, Object?> m) {
      // O eco de um ajuste que já ficou para trás não pode puxar o controle de volta sob o dedo.
      if (!_sending) labs.value = Labs(m);
    }
  }

  /// Muda na tela na hora. Para o motor vai um recado de cada vez, sempre com o valor mais novo.
  static void change(Map<String, Object?> changes) {
    final now = labs.value;
    if (now == null) return;
    labs.value = now.change(changes);
    _waiting.addAll(changes);
    if (!_sending) _flush();
  }

  static Future<void> _flush() async {
    _sending = true;
    Map<Object?, Object?>? now;
    while (_waiting.isNotEmpty) {
      final next = _waiting;
      _waiting = {};
      // A resposta é como ficou de verdade no motor.
      now = await _tell<Map<Object?, Object?>>('set', next);
    }
    _sending = false;
    if (now != null) labs.value = Labs(now);
  }

  static Future<T?> _tell<T>(String method, [Map<String, Object?>? args]) async {
    try {
      return await _calls.invokeMethod<T>(method, args);
    } catch (e) {
      Diary.note('ERRO no Labs ($method): $e');
      return null;
    }
  }

  static void setLibrary(EqLibrary library) {
    saved.value = library;
    List<Object?> pack(List<SavedEq> items) => [for (final e in items) {'name': e.name, 'gains': Float64List.fromList(e.gains)}];
    _tell('library', {'simple': pack(library.simple), 'pro': pack(library.pro)});
  }

  static void copyToPro() => _tell('copyToPro');

  static Future<List<Phone>> phones(String query) async {
    final list = await _calls.invokeListMethod<Map<Object?, Object?>>('phones', {'query': query}).catchError((Object _) => null);
    return [for (final p in list ?? const <Map<Object?, Object?>>[]) Phone(p['name']! as String, p['type']! as String, p['source']! as String)];
  }

  /// O Kotlin calcula a curva e liga o Modo Pro com ela.
  static Future<void> usePhone(String mine, {String target = '', int amount = 100}) => _tell('phone', {'mine': mine, 'target': target, 'amount': amount});

  // ───────── ajustes que mexem em mais de uma coisa ─────────

  static void style(String name, List<double> gains) => change({'preset': name, 'gains': gains, 'eqEnabled': true});
  static void proStyle(String name, List<double> gains) => change({'proEq': true, 'proGains': gains, 'proPreset': name});

  static List<double> _put(List<double> gains, int band, double db) => Float64List.fromList(gains)..[band] = db.clamp(-12, 12);
  static void setBand(int band, double db) => change({'preset': EqLibrary.custom, 'eqEnabled': true, 'gains': _put(labs.value!.gains, band, db)});
  static void setProBand(int band, double db) => change({'proPreset': '', 'proEq': true, 'proGains': _put(labs.value!.proGains, band, db)});
  static void zeroPro() => change({'proGains': Float64List(32), 'proPreset': ''});

  /// Nightcore acelera e Slowed desacelera: ligar um desliga o outro.
  static void fun(int mode) => change({'funMode': labs.value!.funMode == mode ? 0 : mode, if (mode == 1) 'slowed': false});
  static void slow(bool on) => change({'slowed': on, if (on && labs.value!.funMode == 1) 'funMode': 0});

  /// Desligam de uma vez e devolvem como estava, para o Desfazer.
  static Map<String, Object?> effectsOff() {
    final before = labs.value!.only(Labs._natural.keys);
    change(Labs._natural);
    return before;
  }

  static Map<String, Object?> allOff() {
    const eq = {'eqEnabled': false, 'proEq': false, 'bass': 0};
    final before = labs.value!.only([...Labs._natural.keys, ...eq.keys]);
    change({...Labs._natural, ...eq});
    return before;
  }
}
