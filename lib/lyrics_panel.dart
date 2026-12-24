import 'package:flutter/material.dart';

import 'icons.dart';
import 'lyrics.dart';
import 'lyrics_feed.dart';
import 'lyrics_view.dart';
import 'menu.dart';
import 'player.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// As letras dentro do player. O lado Kotlin busca (online primeiro) e escolhe; aqui se mostra.
class LyricsPanel extends StatefulWidget {
  const LyricsPanel({super.key, required this.player, required this.song, required this.feed});

  final LumePlayer player;
  final Song song;
  final LyricsFeed feed;

  @override
  State<LyricsPanel> createState() => _LyricsPanelState();
}

class _LyricsPanelState extends State<LyricsPanel> {
  /// "Depois" vale até fechar o app.
  static bool _later = false;

  LyricsAnswer? _answer;
  bool _visible = false;
  bool _asking = false;

  LyricsConfig get _config => LyricsLink.config.value;

  @override
  void initState() {
    super.initState();
    widget.feed.addListener(_changed);
    _answer = widget.feed.answerFor(widget.song.id);
    // Sem letra da última vez: pode ter aparecido um arquivo desde então.
    if (_answer != null && _answer!.lyrics == null) widget.feed.load(quiet: true);
    WidgetsBinding.instance.addPostFrameCallback((_) => mounted ? _offerOnline() : null);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final visible = TickerMode.valuesOf(context).enabled;
    if (visible == _visible) return;
    _visible = visible;
    // Com a letra à vista, a tela não apaga sozinha.
    LyricsLink.keepScreenOn(this, visible);
  }

  @override
  void didUpdateWidget(LyricsPanel old) {
    super.didUpdateWidget(old);
    _answer = widget.feed.answerFor(widget.song.id);
  }

  @override
  void dispose() {
    LyricsLink.keepScreenOn(this, false);
    widget.feed.removeListener(_changed);
    super.dispose();
  }

  void _changed() {
    final answer = widget.feed.answerFor(widget.song.id);
    final other = answer != _answer;
    setState(() => _answer = answer);
    if (other) _offerOnline();
  }

  Future<void> _load({bool quiet = false, bool force = false}) => widget.feed.load(quiet: quiet, force: force);

  /// Pergunta uma vez, só quando buscar online pode melhorar o que está na tela.
  Future<void> _offerOnline() async {
    final answer = _answer;
    final cfg = _config;
    if (answer == null || _asking || _later || cfg.asked || cfg.network || !cfg.online || !answer.couldImprove || !_visible) return;
    _asking = true;
    final c = context.c;
    final allow = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        backgroundColor: c.surface2,
        shape: const RoundedRectangleBorder(borderRadius: Corner.card),
        title: Text('Letras animadas online?', style: c.cardTitle),
        content: Text(
          'O Lume pode buscar letras animadas na internet (Better Lyrics e LRCLIB) sempre que possível, enviando o nome da música, artista, álbum e duração. '
          'Dá para mudar em Ajustes › Letras.',
          style: c.small.copyWith(color: Colors.white.withValues(alpha: 0.8), height: 1.45),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: Text('Não, só as locais', style: c.button)),
          TextButton(onPressed: () => Navigator.pop(context, true), child: Text('Sempre permitir', style: c.button.copyWith(color: c.accent))),
        ],
      ),
    );
    _asking = false;
    allow == null ? _later = true : await LyricsLink.answer(allow: allow);
  }

  Future<void> _pickFile() async {
    final ok = await LyricsLink.pickFile(widget.song.id);
    if (!mounted || ok == null) return;
    ok ? await _load(quiet: true) : say(context, 'Esse arquivo não parece uma letra (.lrc, .ttml ou texto)');
  }

  Future<void> _pickFolder() async {
    if (await LyricsLink.pickFolder() ?? false) await _load(quiet: true, force: true);
  }

  @override
  Widget build(BuildContext context) {
    final answer = _answer;
    final lyrics = answer?.lyrics;
    final loading = widget.feed.loadingFor(widget.song.id);
    final synced = lyrics != null && lyrics.rows.isNotEmpty && _config.synced;
    return Stack(
      fit: StackFit.expand,
      children: [
        AnimatedSwitcher(
          duration: const Duration(milliseconds: 240),
          layoutBuilder: (now, before) => Stack(fit: StackFit.expand, children: [...before, ?now]),
          child: KeyedSubtree(
            key: ValueKey((widget.song.id, lyrics?.source, synced, loading && lyrics == null)),
            child: lyrics == null
                ? loading
                    ? const _Searching()
                    : _none(context)
                : synced
                    // Letra do arquivo já tem o selo no topo; a automática assina embaixo.
                    ? SyncedLyrics(player: widget.player, lyrics: lyrics, config: _config, footer: lyrics.online ? _Credit(lyrics) : null)
                    : _plain(context, lyrics),
          ),
        ),
        if (lyrics != null)
          Align(
            alignment: Alignment.topRight,
            child: Padding(padding: const EdgeInsets.only(top: 4), child: Builder(builder: (context) => _badge(context, lyrics, () => _menu(context, answer!, synced)))),
          ),
      ],
    );
  }

  Widget _plain(BuildContext context, Lyrics lyrics) {
    final c = context.c;
    final size = _config.size.points - 2;
    return FadeEdges(
      child: ListView(
        padding: const EdgeInsets.symmetric(vertical: 40),
        children: [
          Text(lyrics.plain, style: c.title.copyWith(fontSize: size, height: 1.45, letterSpacing: -0.02 * size, color: c.text.withValues(alpha: 0.92))),
          Padding(padding: const EdgeInsets.only(top: 20), child: _Credit(lyrics)),
        ],
      ),
    );
  }

  Widget _badge(BuildContext context, Lyrics lyrics, VoidCallback open) {
    final c = context.c;
    final ink = Colors.white.withValues(alpha: lyrics.online ? 0.6 : 0.75);
    return Tap(
      onTap: open,
      label: 'Letra: ${lyrics.originLabel}. Tocar para escolher a letra ou ajustar a sincronia',
      // Área do dedo maior que o selo.
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 8, 0, 12),
        child: Container(
          height: 24,
          padding: const EdgeInsets.symmetric(horizontal: 10),
          decoration: BoxDecoration(color: c.text.withValues(alpha: lyrics.online ? 0.06 : 0.10), borderRadius: BorderRadius.circular(12)),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            spacing: 5,
            children: [
              if (lyrics.online) Drawn(Glyphs.more, size: 15, color: ink) else ...[Text(lyrics.originLabel, style: c.tiny.copyWith(color: ink)), Drawn(Glyphs.chevronDown, size: 11, color: ink)],
            ],
          ),
        ),
      ),
    );
  }

  void _menu(BuildContext anchor, LyricsAnswer answer, bool synced) => showLumeMenu(
        anchor,
        (context) => _LyricsMenu(
          song: widget.song,
          answer: answer,
          canShift: synced,
          reload: () {
            if (mounted) _load(quiet: true);
          },
          pickFile: _pickFile,
        ),
      );

  Widget _none(BuildContext context) {
    final c = context.c;
    final cfg = _config;
    final offer = cfg.online && !cfg.network;
    final soft = Colors.white.withValues(alpha: 0.15);
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        child: Column(
          children: [
            Text('Sem letra para esta música', textAlign: TextAlign.center, style: c.cardTitle),
            const SizedBox(height: 8),
            Text(
              offer
                  ? 'O Lume pode buscar a letra online (Better Lyrics e LRCLIB). Para isso, permita o acesso à rede. Só as letras usam a internet.'
                  : cfg.online && cfg.internet
                      ? 'Não achamos a letra no aparelho nem online. Coloque um .lrc com o mesmo nome ao lado da música, ou escolha o arquivo.'
                      : 'O Lume procura um .lrc com o mesmo nome ao lado da música e a letra embutida no arquivo. Para ler os .lrc, autorize a pasta das suas músicas uma vez.',
              textAlign: TextAlign.center,
              style: c.small.copyWith(color: Colors.white.withValues(alpha: 0.8), height: 1.4),
            ),
            const SizedBox(height: 18),
            if (offer) ...[
              Pill('Permitir busca online', null, () => LyricsLink.allowNetwork(true), bg: c.accent, ink: c.accentInk, height: 46),
              const SizedBox(height: 10),
            ],
            Pill('Autorizar pasta de músicas', null, _pickFolder, bg: offer ? soft : c.text, ink: offer ? c.text : c.bg, height: 46),
            const SizedBox(height: 10),
            Pill('Escolher arquivo .lrc', null, _pickFile, bg: soft, ink: c.text, height: 46),
          ],
        ),
      ),
    );
  }
}

/// A rodinha só aparece se a busca demorar: letra guardada abre sem piscar nada.
class _Searching extends StatelessWidget {
  const _Searching();

  @override
  Widget build(BuildContext context) => Center(
        child: TweenAnimationBuilder(
          tween: Tween<double>(begin: 0, end: 1),
          duration: const Duration(milliseconds: 600),
          curve: const Interval(0.5, 1),
          builder: (context, opacity, child) => Opacity(opacity: opacity, child: child),
          child: SizedBox.square(dimension: 36, child: CircularProgressIndicator(strokeWidth: 2, color: context.c.text.withValues(alpha: 0.6), semanticsLabel: 'Buscando a letra')),
        ),
      );
}

/// De onde veio a letra, no fim dela.
class _Credit extends StatelessWidget {
  const _Credit(this.lyrics);

  final Lyrics lyrics;

  @override
  Widget build(BuildContext context) => Text(
        lyrics.online ? '${lyrics.originLabel} · ${lyrics.source}' : lyrics.source,
        style: context.c.tiny.copyWith(fontSize: lyrics.online ? 10.2 : 12, color: Colors.white.withValues(alpha: lyrics.online ? 0.45 : 0.6)),
      );
}

/// Qual letra usar, escolher um arquivo e ajustar a sincronia.
class _LyricsMenu extends StatefulWidget {
  const _LyricsMenu({required this.song, required this.answer, required this.canShift, required this.reload, required this.pickFile});

  final Song song;
  final LyricsAnswer answer;
  final bool canShift;
  final VoidCallback reload;
  final VoidCallback pickFile;

  @override
  State<_LyricsMenu> createState() => _LyricsMenuState();
}

class _LyricsMenuState extends State<_LyricsMenu> {
  static const _step = 500;

  late int _shift = widget.answer.shift;
  late bool _hasTrack = widget.answer.choice == LyricsChoice.track;

  @override
  void initState() {
    super.initState();
    LyricsLink.hasTrack(widget.song.id).then((has) {
      if (mounted && has != _hasTrack) setState(() => _hasTrack = has);
    });
  }

  Future<void> _run(Future<void> action) async {
    Navigator.pop(context);
    await action;
    widget.reload();
  }

  /// O menu fica aberto: dá para tocar várias vezes até acertar.
  Future<void> _slide(int ms) async {
    setState(() => _shift = ms);
    await LyricsLink.shift(widget.song.id, ms);
    widget.reload();
  }

  @override
  Widget build(BuildContext context) {
    final answer = widget.answer;
    final options = [LyricsChoice.auto, if (_hasTrack) LyricsChoice.track, if (answer.hasFile) LyricsChoice.chosen];
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const MenuLabel('Qual letra'),
        MenuChoices([for (final o in options) o.label], options.indexOf(answer.choice), (i) {
          options[i] == answer.choice ? Navigator.pop(context) : _run(LyricsLink.choose(widget.song.id, options[i]));
        }),
        MenuItem('Escolher arquivo .lrc…', Glyphs.file, () {
          Navigator.pop(context);
          widget.pickFile();
        }),
        if (answer.hasFile) MenuItem('Remover arquivo escolhido', Glyphs.close, () => _run(LyricsLink.clearFile(widget.song.id))),
        if (widget.canShift) ...[
          const MenuDivider(),
          MenuLabel('Sincronia · ${shiftLabel(_shift)}'),
          MenuSegments(const ['Mais cedo', 'Mais tarde'], -1, (i) => _slide(_shift + (i == 0 ? -_step : _step))),
          if (_shift != 0) MenuItem('Zerar sincronia', Glyphs.refresh, () => _slide(0)),
        ],
      ],
    );
  }
}
