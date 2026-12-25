import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'diary.dart';
import 'floating.dart';
import 'labs.dart';
import 'library.dart';
import 'look.dart';
import 'lyrics.dart';
import 'player.dart';
import 'playlists.dart';
import 'rest.dart';
import 'shell.dart';
import 'song_store.dart';
import 'theme.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  Diary.open();
  Smooth.start();
  // Celular de 4 GB: miniaturas abertas ocupam no máximo 28 MB; as seis imagens do player, uns 12 MB.
  PaintingBinding.instance.imageCache.maximumSizeBytes = 28 << 20;
  await (
    Look.load(),
    Library.autoRest().then((on) => Rest.auto.value = on),
    Library.amoledRest().then((on) => Rest.amoled.value = on),
    Library.looseScroll().then((on) => Lab.looseScroll.value = on),
    // Deita junto com o celular, respeitando o giro automático do Android; de ponta-cabeça, não.
    SystemChrome.setPreferredOrientations([DeviceOrientation.portraitUp, DeviceOrientation.landscapeLeft, DeviceOrientation.landscapeRight]),
    SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge),
  ).wait;
  LyricsLink.connect();
  LabsLink.connect();
  Playlists.connect();
  final player = LumePlayer()..connect();
  runApp(LumeApp(player: player, store: SongStore(player)));
}

/// A janelinha de "Abrir com": outro motor de tela, só com ela, por cima do app que mandou o arquivo.
@pragma('vm:entry-point')
Future<void> janelinha() async {
  WidgetsFlutterBinding.ensureInitialized();
  await (Look.load(), SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge)).wait;
  runApp(FloatingApp(player: LumePlayer()..connect()));
}

class LumeApp extends StatelessWidget {
  const LumeApp({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Lume Player',
        debugShowCheckedModeBanner: false,
        theme: ThemeData(
          brightness: Brightness.dark,
          fontFamily: 'Inter',
          splashFactory: InkRipple.splashFactory,
          snackBarTheme: const SnackBarThemeData(behavior: SnackBarBehavior.floating),
        ),
        // Trocar tema ou cor refaz só quem usa as cores.
        builder: (context, child) => SteadyInsets(
          child: ListenableBuilder(listenable: Look.now, builder: (context, _) => Tinted(palette: Look.now.palette, child: _Notices(child: child!))),
        ),
        home: Shell(player: player, store: store),
      );
}

/// Com o celular deitado, os avisos ficam no meio em vez de atravessar a tela. Girar com um aberto o acerta.
class _Notices extends StatelessWidget {
  const _Notices({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    final side = max(15.0, (MediaQuery.sizeOf(context).width - 560) / 2);
    final theme = Theme.of(context);
    return Theme(data: theme.copyWith(snackBarTheme: theme.snackBarTheme.copyWith(insetPadding: EdgeInsets.fromLTRB(side, 5, side, 10))), child: child);
  }
}
