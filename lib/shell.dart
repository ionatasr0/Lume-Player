import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import 'art.dart';
import 'collection_tab.dart';
import 'collection_page.dart';
import 'dock.dart';
import 'flight.dart';
import 'folders_tab.dart';
import 'icons.dart';
import 'labs_screen.dart';
import 'landscape.dart';
import 'library.dart';
import 'look.dart';
import 'motion.dart';
import 'player.dart';
import 'player_screen.dart';
import 'playlist_editor.dart';
import 'playlist_page.dart';
import 'playlists.dart';
import 'playlists_tab.dart';
import 'queue_screen.dart';
import 'rest.dart';
import 'search_screen.dart';
import 'slide.dart';
import 'song_drag.dart';
import 'song_store.dart';
import 'theme.dart';
import 'tracks_screen.dart';

enum LumeTab {
  faixas('Faixas'),
  colecao('Coleção'),
  pastas('Pastas'),
  playlists('Playlists'),
  labs('Labs');

  const LumeTab(this.label);
  final String label;

  Glyph get glyph => switch (this) { faixas => Glyphs.note, colecao => Glyphs.disc, pastas => Glyphs.folder, playlists => Glyphs.playlist, labs => Glyphs.flask };
}

/// O corpo do app: as abas, a barra com o miniplayer e, por cima, o player e a fila.
class Shell extends StatefulWidget {
  const Shell({super.key, required this.player, required this.store});

  final LumePlayer player;
  final SongStore store;

  static ShellState of(BuildContext context) => context.findAncestorStateOfType<ShellState>()!;

  @override
  State<Shell> createState() => ShellState();
}

class ShellState extends State<Shell> with TickerProviderStateMixin, WidgetsBindingObserver {
  late final playerSlide = Slide(this, 'Abrir e fechar o player', enter: Motion.spring(0.88, 260), exit: Motion.spring(1, 380));
  late final queueSlide = Slide(this, 'Abrir e fechar a fila', enter: Motion.spring(0.88, 300), exit: Motion.spring(1, 400));
  late final _slides = Listenable.merge([playerSlide, queueSlide]);

  /// A música que o dedo está levando.
  late final songDrag = SongDrag(this);

  /// O caminho da capa entre o miniplayer e o player.
  final spots = CoverSpots();

  late final rest = Rest(this, player: widget.player, slide: playerSlide, queue: queueSlide);

  final pages = PageController();
  final tab = ValueNotifier(LumeTab.faixas);

  /// Telas abertas por cima das abas (busca, ajustes…).
  late final _depth = _Depth();
  final _navigator = GlobalKey<NavigatorState>();
  bool _jumping = false;

  /// A barra de abas aparece: nenhuma tela aberta por cima delas.
  bool get showsTabs => _depth.count.value == 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    widget.player.nowId.addListener(_prepareArt);
    widget.store.load();
    Library.onOpenPlayer(_wantPlayer);
  }

  /// Vem da janelinha: se o motor ainda não contou o que toca, espera.
  void _wantPlayer() {
    if (!mounted) return;
    if (widget.player.current != null) return openPlayer();
    void wait() {
      widget.player.nowId.removeListener(wait);
      WidgetsBinding.instance.addPostFrameCallback((_) => mounted ? openPlayer() : null);
    }

    widget.player.nowId.addListener(wait);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    Artwork.sideways = landscape(context);
    Artwork.coverSize = PlayerScreen.coverRect(context).size * MediaQuery.devicePixelRatioOf(context);
  }

  @override
  void didHaveMemoryPressure() => Artwork.forget();

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    widget.player.nowId.removeListener(_prepareArt);
    rest.dispose();
    playerSlide.dispose();
    queueSlide.dispose();
    pages.dispose();
    songDrag.dispose();
    super.dispose();
  }

  /// A capa e o fundo da próxima já ficam prontos: pular não espera imagem.
  void _prepareArt() {
    if (widget.player.nowId.value == null) {
      queueSlide.close();
      playerSlide.close();
      return;
    }
    Future<void>.delayed(const Duration(milliseconds: 900), () {
      if (!mounted) return;
      final next = widget.player.upcoming.firstOrNull;
      if (next != null) Artwork.prepare(next.song);
    });
  }

  void openPlayer() {
    if (widget.player.current != null) playerSlide.open();
  }

  /// [name] evita empilhar a mesma tela em cima dela mesma.
  void openPage(String name, Widget page) {
    if (_depth.top != name) _navigator.currentState!.push(LiftRoute(Sides(child: page), name: name));
  }

  void openSearch() => openPage('busca', SearchScreen(player: widget.player, store: widget.store));

  /// Do player para a aba Labs inteira.
  void openLabs() {
    playerSlide.close();
    goTo(LumeTab.labs);
  }

  /// Do player ou da fila, os dois descem e a tela aparece por baixo.
  void _reveal(String name, Widget page) {
    queueSlide.close();
    playerSlide.close();
    openPage(name, page);
  }

  void openAlbum(int id) => _reveal('album $id', AlbumPage(player: widget.player, store: widget.store, id: id));
  void openArtist(String name) => _reveal('artista $name', ArtistPage(player: widget.player, store: widget.store, name: name));
  void openFolder(String path) => _reveal('pasta $path', FolderPage(player: widget.player, store: widget.store, path: path));

  void openPlaylist(int id) => _reveal('playlist $id', PlaylistPage(player: widget.player, store: widget.store, id: id));
  void openSmart(SmartList list) => _reveal('lista ${list.name}', SmartPage(player: widget.player, store: widget.store, list: list));
  void newPlaylist() => openPage(PlaylistEditor.route, PlaylistEditor(player: widget.player, store: widget.store));
  void editPlaylist(int id) => openPage(PlaylistEditor.route, PlaylistEditor(player: widget.player, store: widget.store, id: id));

  void goTo(LumeTab to) {
    _navigator.currentState?.popUntil((r) => r.isFirst);
    if (tab.value == to) return;
    tab.value = to;
    _slidePages(to.index);
  }

  Future<void> _slidePages(int to) async {
    _jumping = true;
    // Aba longe: pula para a vizinha e só desliza o último passo, sem montar as do meio.
    final gap = to - pages.page!.round();
    if (gap.abs() > 1) pages.jumpToPage(to - gap.sign);
    await pages.animateToPage(to, duration: const Duration(milliseconds: 320), curve: Curves.fastOutSlowIn);
    if (tab.value.index == to) _jumping = false;
  }

  bool get _canLeave => !queueSlide.isOpen && !playerSlide.isOpen && _depth.count.value == 0 && tab.value == LumeTab.faixas;

  void _back() {
    if (rest.on) {
      rest.leave();
    } else if (queueSlide.isOpen) {
      queueSlide.close();
    } else if (playerSlide.isOpen) {
      playerSlide.close();
    } else if (_depth.count.value > 0) {
      _navigator.currentState!.maybePop();
    } else {
      goTo(LumeTab.faixas);
    }
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return ListenableBuilder(
      listenable: Listenable.merge([_slides, _depth.count, tab]),
      builder: (context, child) => AnnotatedRegion<SystemUiOverlayStyle>(
        // Ícones do sistema escuros no tema claro, menos com o player ou a fila (sempre escuros) por cima.
        value: (c.light && !playerSlide.isOpen && !queueSlide.isOpen ? SystemUiOverlayStyle.dark : SystemUiOverlayStyle.light).copyWith(
          statusBarColor: Colors.transparent,
          systemNavigationBarColor: Colors.transparent,
          systemNavigationBarContrastEnforced: false,
          systemNavigationBarIconBrightness: c.light && !playerSlide.isOpen && !queueSlide.isOpen ? Brightness.dark : Brightness.light,
        ),
        child: PopScope(canPop: _canLeave, onPopInvokedWithResult: (left, _) => left ? null : _back(), child: child!),
      ),
      child: Scaffold(
        backgroundColor: c.bg,
        resizeToAvoidBottomInset: false,
        body: Stack(
          fit: StackFit.expand,
          children: [
            ListenableBuilder(
              listenable: _slides,
              child: Stack(
                fit: StackFit.expand,
                children: [
                  // Quem cuida do botão voltar é o PopScope de cima.
                  NotificationListener<NavigationNotification>(
                    onNotification: (_) => true,
                    child: Navigator(key: _navigator, observers: [_depth], onGenerateRoute: (_) => LiftRoute(Builder(builder: _tabs), name: 'abas')),
                  ),
                  Align(alignment: Alignment.bottomCenter, child: RepaintBoundary(child: ValueListenableBuilder(valueListenable: _depth.count, builder: (context, depth, _) => Dock(player: widget.player, showTabs: depth == 0, half: _depth.top == PlaylistEditor.route)))),
                ],
              ),
              builder: (context, child) {
                final covered = playerSlide.covering || queueSlide.covering;
                final busy = playerSlide.isOpen || queueSlide.isOpen;
                return Offstage(offstage: covered, child: TickerMode(enabled: !covered, child: IgnorePointer(ignoring: busy, child: child)));
              },
            ),
            ValueListenableBuilder(
                valueListenable: widget.player.nowId,
                builder: (context, id, _) => id == null
                    ? const SizedBox.shrink()
                    : Stack(
                        fit: StackFit.expand,
                        children: [
                          ListenableBuilder(
                            listenable: queueSlide,
                            child: Flight(
                              slide: playerSlide,
                              spots: spots,
                              player: widget.player,
                              top: Tinted(palette: Look.now.dark, child: PlayerTopBar(player: widget.player, slide: playerSlide, rest: rest.progress, openQueue: queueSlide.open)),
                              child: Tinted(palette: Look.now.dark, child: PlayerScreen(player: widget.player, slide: playerSlide, spots: spots, rest: rest)),
                            ),
                            builder: (context, child) => Offstage(offstage: queueSlide.covering, child: TickerMode(enabled: !queueSlide.covering, child: child!)),
                          ),
                          Tinted(palette: Look.now.dark, child: SlideOver(slide: queueSlide, child: QueueScreen(player: widget.player, slide: queueSlide))),
                        ],
                      ),
            ),
            RestGuard(rest),
            SongDragLayer(songDrag),
          ],
        ),
      ),
    );
  }

  Widget _tabs(BuildContext context) => Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (landscape(context)) const Rail(),
          // A mesma chave em pé e deitado: girar o celular não refaz as abas.
          Expanded(key: const ValueKey('abas'), child: _Beside(child: _pages())),
        ],
      );

  Widget _pages() => PageView(
        controller: pages,
        allowImplicitScrolling: true,
        onPageChanged: (i) {
          if (!_jumping) tab.value = LumeTab.values[i];
        },
        children: [
          TracksScreen(player: widget.player, store: widget.store),
          CollectionTab(player: widget.player, store: widget.store),
          FoldersTab(player: widget.player, store: widget.store),
          PlaylistsTab(player: widget.player, store: widget.store),
          LabsScreen(player: widget.player),
        ],
      );
}

/// O espaço das páginas, sem a lateral das abas.
class _Beside extends StatelessWidget {
  const _Beside({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    final data = MediaQuery.of(context);
    final rail = landscape(context) ? data.viewPadding.left + Rail.width : 0.0;
    return MediaQuery(data: data.copyWith(size: Size(data.size.width - rail, data.size.height)), child: Sides(left: false, child: child));
  }
}

/// Conta as telas abertas por cima das abas.
class _Depth extends NavigatorObserver {
  final count = ValueNotifier(0);

  /// O nome da tela que está por cima.
  String? top;

  // O navegador avisa no meio da montagem; quem escuta só pode mudar depois.
  void _add(int by) => WidgetsBinding.instance.addPostFrameCallback((_) => count.value += by);

  @override
  void didPush(Route<dynamic> route, Route<dynamic>? previousRoute) {
    top = route.settings.name;
    if (previousRoute != null) _add(1);
  }

  @override
  void didPop(Route<dynamic> route, Route<dynamic>? previousRoute) {
    top = previousRoute?.settings.name;
    _add(-1);
  }

  @override
  void didRemove(Route<dynamic> route, Route<dynamic>? previousRoute) => _add(-1);
}

/// Abrindo, a tela sobe de leve e aparece; voltando, desce e some.
class LiftRoute extends PageRouteBuilder<void> {
  LiftRoute(Widget page, {required String name})
      : super(
          settings: RouteSettings(name: name),
          transitionDuration: const Duration(milliseconds: 420),
          reverseTransitionDuration: const Duration(milliseconds: 200),
          pageBuilder: (context, _, _) => ColoredBox(color: context.c.bg, child: Material(type: MaterialType.transparency, child: page)),
          transitionsBuilder: (context, animation, _, child) => FadeTransition(
            opacity: CurvedAnimation(parent: animation, curve: const Interval(0, 0.52, curve: Curves.fastOutSlowIn), reverseCurve: Curves.linear),
            child: SlideTransition(
              position: CurvedAnimation(parent: animation, curve: _lift, reverseCurve: Curves.fastOutSlowIn).drive(Tween(begin: const Offset(0, 1 / 14), end: Offset.zero)),
              child: child,
            ),
          ),
        );

  static final _lift = SpringCurve(Motion.soft, 0.42);
}
