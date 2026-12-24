import 'package:flutter/material.dart';

import 'icons.dart';
import 'library.dart';
import 'player.dart';
import 'shell.dart';
import 'song.dart';
import 'sheet.dart';
import 'theme.dart';
import 'widgets.dart';

/// Caminho do som: do arquivo até a saída, em quatro passos.
void showSoundPath(ShellState shell, LumePlayer player, Song song) => showSheet(shell, _SoundPath(shell, player, song));

typedef _Output = ({String kind, String name, bool bitPerfect});

class _SoundPath extends StatefulWidget {
  const _SoundPath(this.shell, this.player, this.song);

  final ShellState shell;
  final LumePlayer player;
  final Song song;

  @override
  State<_SoundPath> createState() => _SoundPathState();
}

class _SoundPathState extends State<_SoundPath> {
  List<String> _adjustments = const [];
  bool _wanted = false;
  int _sdk = 0;

  /// Nulo até o arquivo ser aberto; 0 se não deu para ler.
  int? _channels;

  @override
  void initState() {
    super.initState();
    widget.player.output.addListener(_ask);
    _ask();
  }

  @override
  void dispose() {
    widget.player.output.removeListener(_ask);
    super.dispose();
  }

  /// Primeiro o que já se sabe; o arquivo demora um pouco mais.
  Future<void> _ask() async {
    for (final deep in const [false, true]) {
      final raw = await Library.soundPath(widget.song, deep: deep);
      if (!mounted) return;
      setState(() {
        _adjustments = (raw?['adjustments'] as List<Object?>? ?? const []).cast<String>();
        _wanted = raw?['bitPerfectWanted'] == true;
        _sdk = raw?['sdk'] as int? ?? 0;
        if (deep) _channels = raw?['channels'] as int? ?? 0;
      });
    }
  }

  /// Um aviso só, o que mais pesa no som; os passos explicam o resto.
  ({String title, String text, bool good}) _verdict(SoundFile file, _Output out) {
    final channels = _channels;
    return switch (null) {
      _ when _adjustments.isNotEmpty => (title: 'Seus ajustes mudam o som', text: 'É de propósito. Desligue os ajustes se quiser ouvir como está no arquivo.', good: false),
      _ when out.kind == 'bluetooth' => (
          title: 'O Bluetooth comprime o som',
          text: 'É normal e quase não se nota.${switch (file.lossless) { true => ' Para ouvir o arquivo inteiro, use um fone com fio.', false => ' O arquivo também já tem compressão.', null => '' }}',
          good: false,
        ),
      _ when file.lossless == false => (
          title: 'O arquivo já tem compressão',
          text: 'Parte do som foi descartada quando ele foi criado, para ocupar menos espaço. Nenhum ajuste está mexendo no som.',
          good: false,
        ),
      _ when file.codec == null => (title: 'Toque a música para conferir', text: 'O caminho completo aparece depois que o Lume abre o arquivo.', good: false),
      _ when channels == null => (title: 'Conferindo o arquivo', text: 'Só um instante.', good: false),
      _ when file.lossless == null => (title: 'Nenhum ajuste mexe no som', text: 'Só não dá para saber se este arquivo já veio com compressão.', good: false),
      _ when channels > 2 => (title: 'Som juntado em dois canais', text: 'O arquivo tem $channels canais e o Lume toca em estéreo.', good: false),
      _ when !file.exact => (title: 'Quase igual ao arquivo', text: 'O Lume trabalha com até 24 bits de precisão, e este arquivo tem ${file.bits}.', good: false),
      _ when out.bitPerfect => (title: 'Nada se perdeu até a saída', text: 'A música sai do app igual ao arquivo original e segue sem conversão.', good: true),
      _ => (title: 'Nada se perdeu até aqui', text: 'A música sai do app igual ao arquivo original.', good: true),
    };
  }

  static String _fileText(SoundFile f) => switch (null) {
        _ when f.lossless == false => 'Ocupa menos espaço, com parte do som descartada.',
        _ when f.lossless == null => 'O Lume não sabe dizer se este arquivo tem compressão.',
        _ when f.codec == null => 'Guarda o som inteiro, sem perdas.',
        _ when f.bits == 16 && f.rate == 44100 => 'A mesma qualidade de um CD.',
        _ when f.bits > 16 || (f.bits == 16 && f.rate > 44100) => 'Guarda mais detalhe que um CD, sem perdas.',
        _ => 'Guarda o som inteiro, sem perdas.',
      };

  String _decoderText(SoundFile f) => switch (null) {
        _ when f.codec == null => 'Ainda não abriu esta faixa.',
        _ when (_channels ?? 0) > 2 => 'Abre o arquivo e junta os $_channels canais em estéreo.',
        _ when f.codec == 'HE-AAC' => 'Abre a parte principal do HE-AAC. Os agudos extras desse formato ficam de fora.',
        _ when f.lossless == false => 'Descomprime o ${f.label} para tocar.',
        _ when f.exact => 'Abre o arquivo sem mudar a taxa nem os bits.',
        _ => 'Abre o arquivo sem mudar a taxa.',
      };

  String _outputText(_Output out) {
    if (out.bitPerfect) return 'Bit perfect confirmado: o Android entrega o som sem converter.';
    final base = out.kind == 'bluetooth' ? 'Comprimido para viajar sem fio.' : 'O Android pode converter a taxa no caminho até aqui.';
    if (!_wanted) return base;
    return '$base ${_sdk < 34 ? 'O bit perfect está ligado, mas precisa do Android 14 ou mais novo.' : out.kind == 'usb' ? 'O bit perfect está ligado, mas o Android não confirmou neste aparelho USB.' : 'O bit perfect está ligado, mas só funciona com DAC ou fone USB.'}';
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final song = widget.song;
    return ListenableBuilder(
      listenable: Listenable.merge([widget.player.output, widget.player.heard]),
      builder: (context, _) {
        final out = widget.player.output.value;
        final heard = widget.player.heard.value;
        final file = SoundFile(song, heard?.id == song.id ? heard!.file : null);
        final verdict = _verdict(file, out);
        return SingleChildScrollView(
          padding: EdgeInsets.fromLTRB(20, 18, 20, 24 + MediaQuery.viewPaddingOf(context).bottom),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Expanded(child: Text('Caminho do som', style: c.title.copyWith(fontSize: 26))),
                  Transform.translate(offset: const Offset(10, 0), child: Btn(Glyphs.close, 'Fechar', () => Navigator.pop(context))),
                ],
              ),
              const SizedBox(height: 14),
              Row(
                children: [
                  SizedBox.square(dimension: 52, child: Cover(song)),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      spacing: 2,
                      children: [
                        Text(song.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body),
                        Text(song.artist, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.small),
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 20),
              Container(
                padding: const EdgeInsets.all(16),
                decoration: BoxDecoration(color: c.surface, borderRadius: Corner.control),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  spacing: 4,
                  children: [
                    Text(verdict.title, style: c.cardTitle.copyWith(color: verdict.good ? c.accentOnBg : null)),
                    Text(verdict.text, style: c.small.copyWith(height: 20 / 13)),
                  ],
                ),
              ),
              const SizedBox(height: 24),
              _Step(Glyphs.file, 'Arquivo', file.line, _fileText(file)),
              _Step(Glyphs.chip, 'Decodificador', 'Motor Lume', _decoderText(file)),
              _Step(
                Glyphs.sliders,
                'Ajustes de som',
                switch (_adjustments.length) { 0 => 'Nenhum ligado', 1 => '1 ligado', final n => '$n ligados' },
                out.bitPerfect
                    ? 'O bit perfect deixa equalizador e efeitos de fora.'
                    : _adjustments.isEmpty
                        ? 'Equalizador e efeitos mudariam o som aqui.'
                        : '${_adjustments.join(', ')}.',
                action: TextAction('Abrir o Labs', () {
                  Navigator.pop(context);
                  widget.shell.openLabs();
                }, color: c.accentOnBg),
              ),
              _Step(out.kind == 'speaker' ? Glyphs.speaker : Glyphs.headphones, 'Saída', out.name, _outputText(out), last: true),
            ],
          ),
        );
      },
    );
  }
}

/// Um passo: o ícone, com um fio até o próximo, e as três linhas de texto.
class _Step extends StatelessWidget {
  const _Step(this.glyph, this.label, this.value, this.text, {this.last = false, this.action});

  final Glyph glyph;
  final String label;
  final String value;
  final String text;
  final bool last;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Stack(
      children: [
        if (!last) Positioned(left: 21, top: 44, bottom: 0, width: 2, child: ColoredBox(color: c.surface3)),
        Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Container(width: 44, height: 44, alignment: Alignment.center, decoration: BoxDecoration(color: c.surface, borderRadius: Corner.control), child: Drawn(glyph, size: 22, color: c.accentOnBg)),
            const SizedBox(width: 14),
            Expanded(
              child: Padding(
                padding: EdgeInsets.only(bottom: last ? 0 : action == null ? 22 : 10),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(label, style: c.tiny),
                    const SizedBox(height: 2),
                    Text(value, maxLines: 2, overflow: TextOverflow.ellipsis, style: c.body),
                    const SizedBox(height: 2),
                    Text(text, style: c.small.copyWith(height: 19 / 13)),
                    if (action != null) Transform.translate(offset: const Offset(-8, 0), child: action),
                  ],
                ),
              ),
            ),
          ],
        ),
      ],
    );
  }
}
