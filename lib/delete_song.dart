import 'package:flutter/services.dart';

import 'dialogs.dart';
import 'library.dart';
import 'shell.dart';
import 'song.dart';
import 'widgets.dart';

/// "Excluir do aparelho": pergunta aqui, com o nome da música, e depois o Android confirma.
Future<void> deleteSong(ShellState shell, Song song) async {
  final yes = await askYes(
    shell.context,
    'Excluir do aparelho?',
    '“${song.title}”, de ${song.artist}.\n\nO arquivo é apagado do celular, não só do Lume. Não dá para desfazer.',
    yes: 'Excluir',
  );
  if (!yes || !shell.mounted) return;
  try {
    await Library.deleteFile(song.id);
  } on PlatformException catch (e) {
    if (shell.mounted) say(shell.context, e.code == 'desistiu' ? 'Nada foi excluído.' : e.message ?? 'O Android não deixou excluir o arquivo.');
    return;
  }
  if (!shell.mounted) return;
  shell.widget.store.load();
  say(shell.context, '“${song.title}” foi excluída do aparelho.');
}
