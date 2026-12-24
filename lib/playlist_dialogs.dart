import 'package:flutter/material.dart';

import 'dialogs.dart';
import 'icons.dart';
import 'playlist_cover.dart';
import 'playlists.dart';
import 'shell.dart';
import 'song.dart';
import 'theme.dart';
import 'widgets.dart';

/// "Adicionar à playlist": escolhe uma ou cria outra já com a música dentro.
Future<void> pickPlaylist(ShellState shell, Song song) async {
  final context = shell.context;
  if (Playlists.all.value.isEmpty) return createPlaylistWith(context, song);
  final store = shell.widget.store;
  final id = await showDialog<int>(
    context: context,
    builder: (context) => LumeDialog(
      title: 'Adicionar à playlist',
      content: SizedBox(
        width: double.maxFinite,
        child: ListView(
          shrinkWrap: true,
          children: [
            for (final p in Playlists.all.value)
              Tap(
                onTap: () => Navigator.pop(context, p.id),
                label: p.name,
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: 7, horizontal: 4),
                  child: Row(
                    children: [
                      SizedBox.square(dimension: 42, child: PlaylistCover(songs: p.songs(store.shelves), file: p.cover)),
                      const SizedBox(width: 12),
                      Expanded(child: Text(p.name, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.body)),
                      const SizedBox(width: 8),
                      Text(p.ids.contains(song.id) ? 'já está' : '${p.songs(store.shelves).length}', style: context.c.tiny),
                    ],
                  ),
                ),
              ),
            Tap(
              onTap: () => Navigator.pop(context, 0),
              label: 'Nova playlist',
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: 7, horizontal: 4),
                child: Row(
                  children: [
                    SizedBox.square(dimension: 42, child: Center(child: Drawn(Glyphs.plus, size: 20, color: context.c.accentOnBg))),
                    const SizedBox(width: 12),
                    Expanded(child: Text('Nova playlist', style: context.c.body.copyWith(color: context.c.accentOnBg))),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
      actions: [DialogAction('Cancelar', () => Navigator.pop(context))],
    ),
  );
  if (id == null || !context.mounted) return;
  if (id == 0) return createPlaylistWith(context, song);
  await addToPlaylist(context, id, song);
}

Future<void> addToPlaylist(BuildContext context, int id, Song song) async {
  final p = Playlists.find(id);
  if (p == null) return;
  if (p.ids.contains(song.id)) return say(context, '“${song.title}” já está em “${p.name}”.');
  await Playlists.add(id, [song.id]);
  if (context.mounted) say(context, 'Adicionada a “${p.name}”.', undo: () => Playlists.remove(id, [song.id]));
}

Future<void> createPlaylistWith(BuildContext context, Song song) async {
  final name = await askName(context, 'Nova playlist', confirm: 'Criar');
  if (name == null) return;
  final id = await Playlists.save(name: name, ids: [song.id]);
  final made = id == null ? null : Playlists.find(id);
  if (context.mounted) say(context, made == null ? 'Não consegui criar a playlist.' : 'Criada “${made.name}” com “${song.title}”.');
}

/// "Carregar playlist": lê um .m3u8, mostra o que foi achado e só então cria.
Future<void> loadPlaylist(BuildContext context) async {
  final found = await Playlists.load();
  if (found == null || !context.mounted) return;
  final (:name, found: here, :missing, :names) = found;
  if (here + missing == 0) return say(context, 'Esse arquivo não parece uma playlist (.m3u8).');
  final yes = await showDialog<bool>(
    context: context,
    builder: (context) => LumeDialog(
      title: name,
      content: SingleChildScrollView(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              '$here de ${here + missing} músicas estão neste celular.'
              '${missing == 0 ? '' : missing == 1 ? ' A que falta fica marcada e entra sozinha quando você copiar o arquivo.' : ' As $missing que faltam ficam marcadas e entram sozinhas quando você copiar os arquivos.'}',
              style: context.c.small,
            ),
            for (final line in names) Padding(padding: const EdgeInsets.only(top: 6), child: Text(line, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.tiny)),
            if (missing > names.length) Padding(padding: const EdgeInsets.only(top: 6), child: Text('e mais ${missing - names.length}…', style: context.c.tiny)),
          ],
        ),
      ),
      actions: [
        DialogAction('Cancelar', () => Navigator.pop(context)),
        DialogAction('Restaurar playlist', () => Navigator.pop(context, true), color: context.c.accentOnBg),
      ],
    ),
  );
  if (yes != true) return;
  await Playlists.restore();
  if (context.mounted) say(context, 'Playlist “$name” restaurada.');
}

/// Falso se a pessoa desistiu.
Future<bool> confirmDeletePlaylist(BuildContext context, String name) =>
    askYes(context, 'Apagar “$name”?', 'Só a playlist some. As músicas continuam no aparelho e no Lume.', yes: 'Apagar');
