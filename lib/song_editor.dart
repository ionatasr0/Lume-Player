import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'icons.dart';
import 'landscape.dart';
import 'library.dart';
import 'look.dart';
import 'pictures.dart';
import 'shell.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// "Editar informações", por cima de tudo, também do player.
void editSong(ShellState shell, Song song) => Navigator.of(shell.context, rootNavigator: true).push(
      LiftRoute(Tinted(palette: Look.now.palette, child: Sides(child: SongEditor(shell, song))), name: 'editar'),
    );

class SongEditor extends StatefulWidget {
  const SongEditor(this.shell, this.song, {super.key});

  final ShellState shell;
  final Song song;

  @override
  State<SongEditor> createState() => _SongEditorState();
}

class _SongEditorState extends State<SongEditor> {
  final _title = TextEditingController();
  final _artist = TextEditingController();
  final _album = TextEditingController();
  final _name = TextEditingController();
  late final _all = Listenable.merge([_title, _artist, _album, _name]);

  Tags? _before;
  bool _read = false;
  Uint8List? _cover;
  bool _noCover = false;
  bool _saving = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    Edits.read(widget.song).then((tags) {
      if (!mounted) return;
      if (tags != null) {
        _title.text = tags.title;
        _artist.text = tags.artist;
        _album.text = tags.album;
        _name.text = _base(tags.file);
      }
      setState(() {
        _before = tags;
        _read = true;
        if (tags == null) _error = 'Não consegui ler este arquivo.';
      });
    });
  }

  @override
  void dispose() {
    for (final text in [_title, _artist, _album, _name]) {
      text.dispose();
    }
    super.dispose();
  }

  static String _base(String file) => file.lastIndexOf('.') > 0 ? file.substring(0, file.lastIndexOf('.')) : file;

  bool get _changed {
    final b = _before;
    return b != null && (_title.text.trim() != b.title || _artist.text.trim() != b.artist || _album.text.trim() != b.album || _name.text.trim() != _base(b.file) || _cover != null || _noCover);
  }

  Future<void> _pick() async {
    Uint8List? bytes;
    try {
      bytes = await Edits.pickCover();
    } on PlatformException catch (e) {
      if (mounted) setState(() => _error = e.message);
      return;
    }
    if (bytes == null || !mounted) return;
    setState(() {
      _error = bytes!.isEmpty ? 'Não deu para abrir essa imagem.' : null;
      if (bytes.isNotEmpty) {
        _cover = bytes;
        _noCover = false;
      }
    });
  }

  Future<void> _save() async {
    FocusScope.of(context).unfocus();
    setState(() {
      _saving = true;
      _error = null;
    });
    final shell = widget.shell;
    final String? renamed;
    try {
      renamed = await Edits.save(widget.song, before: _before!, name: _name.text, title: _title.text, artist: _artist.text, album: _album.text, cover: _cover, noCover: _noCover);
    } on PlatformException catch (e) {
      if (!mounted) return;
      return setState(() {
        _saving = false;
        _error = e.code == 'desistiu' ? 'Sem a permissão do Android o arquivo não pode ser mudado.' : e.message ?? 'Não deu para salvar.';
      });
    }
    if (shell.mounted) await shell.widget.store.load();
    if (!mounted) return;
    setState(() => _saving = false);
    Navigator.pop(context);
    if (shell.mounted) say(shell.context, renamed == null ? 'Informações salvas no arquivo.' : 'Salvo. O arquivo agora se chama “$renamed”.');
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    final padding = MediaQuery.viewPaddingOf(context);
    final before = _before;
    final open = before != null && before.problem == null && !_saving;
    final tags = open && before.locked == null;
    final ext = before == null || _base(before.file) == before.file ? '' : before.file.substring(_base(before.file).length);
    return PopScope(
      // Gravando, sair só esconderia o resultado.
      canPop: !_saving,
      child: ColoredBox(
        color: c.bg,
        child: ListView(
          padding: EdgeInsets.fromLTRB(20, padding.top + 12, 20, 24 + padding.bottom + MediaQuery.viewInsetsOf(context).bottom),
          children: [
            Row(
              children: [
                Btn(Glyphs.close, 'Fechar', () => _saving ? null : Navigator.pop(context), bg: c.surface2),
                const SizedBox(width: 14),
                Expanded(child: Text('Editar música', maxLines: 1, overflow: TextOverflow.ellipsis, style: c.title)),
              ],
            ),
            const SizedBox(height: 22),
            Row(
              children: [
                SizedBox.square(
                  dimension: 112,
                  child: ClipRRect(
                    borderRadius: Corner.card,
                    child: _cover != null
                        ? Image.memory(_cover!, fit: BoxFit.cover, cacheWidth: Library.tile, gaplessPlayback: true, semanticLabel: 'Capa nova')
                        : _noCover
                            ? ColoredBox(color: c.surface2, child: Center(child: Drawn(Glyphs.note, size: 32, color: c.muted)))
                            : Cover(widget.song, px: Library.tile, radius: 0),
                  ),
                ),
                const SizedBox(width: 16),
                Expanded(
                  child: _off(
                    !tags,
                    Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      spacing: 8,
                      children: [
                        _side(c, 'Trocar capa', Glyphs.pencil, _pick),
                        if (_cover != null || _noCover)
                          _side(c, 'Manter a capa', Glyphs.refresh, () => setState(() {
                                _cover = null;
                                _noCover = false;
                              }))
                        else
                          _side(c, 'Tirar capa', Glyphs.trash, () => setState(() => _noCover = true)),
                      ],
                    ),
                  ),
                ),
              ],
            ),
            if (before?.locked case final locked?)
              Container(
                margin: const EdgeInsets.only(top: 16),
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(color: c.surface2, borderRadius: Corner.control),
                child: Text('$locked Dá para mudar só o nome do arquivo.', style: c.small.copyWith(color: c.text)),
              ),
            const SizedBox(height: 6),
            _field(c, 'Título', _title, tags),
            _field(c, 'Artista', _artist, tags),
            _field(c, 'Álbum', _album, tags),
            _field(c, 'Nome do arquivo', _name, open, suffix: ext),
            const SizedBox(height: 14),
            Text('As informações são gravadas dentro do arquivo, sem mexer no som. O Android pede uma confirmação antes.', style: c.tiny),
            if (before?.problem ?? _error case final trouble?) Padding(padding: const EdgeInsets.only(top: 12), child: Text(trouble, style: c.small.copyWith(color: dangerRed))),
            const SizedBox(height: 20),
            ListenableBuilder(
              listenable: _all,
              builder: (context, _) => Row(
                spacing: 10,
                children: [
                  Expanded(child: Pill('Cancelar', null, () => _saving ? null : Navigator.pop(context), bg: c.surface2, ink: c.text, height: 48)),
                  Expanded(child: _off(!open || !_changed, Pill(_saving ? 'Salvando…' : _read ? 'Salvar' : 'Lendo…', null, _save, bg: c.accent, ink: c.accentInk, height: 48))),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _off(bool off, Widget child) => IgnorePointer(ignoring: off, child: Opacity(opacity: off ? 0.45 : 1, child: child));

  Widget _side(Palette c, String text, Glyph glyph, VoidCallback onTap) => Tap(
        onTap: onTap,
        label: text,
        color: c.surface2,
        press: 0.97,
        child: SizedBox(
          height: 44,
          child: Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [Drawn(glyph, size: 18, color: c.text), const SizedBox(width: 8), Flexible(child: Text(text, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.button))],
          ),
        ),
      );

  Widget _field(Palette c, String label, TextEditingController text, bool on, {String suffix = ''}) => Padding(
        padding: const EdgeInsets.only(top: 12),
        child: TextField(
          controller: text,
          enabled: on,
          textInputAction: TextInputAction.next,
          style: c.body.weight(400).copyWith(color: on ? c.text : c.muted),
          cursorColor: c.accentOnBg,
          decoration: InputDecoration(
            labelText: label,
            labelStyle: c.small,
            floatingLabelStyle: c.small.copyWith(color: c.muted),
            suffixText: suffix,
            suffixStyle: c.small,
            filled: true,
            fillColor: c.surface2,
            border: const OutlineInputBorder(borderRadius: Corner.control, borderSide: BorderSide.none),
          ),
        ),
      );
}
