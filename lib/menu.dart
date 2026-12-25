import 'dart:math';

import 'package:flutter/material.dart';

import 'delete_song.dart';
import 'icons.dart';
import 'move_sheet.dart';
import 'player.dart';
import 'playlist_dialogs.dart';
import 'shell.dart';
import 'song.dart';
import 'song_editor.dart';
import 'song_info.dart';
import 'theme.dart';
import 'widgets.dart';

/// Abre um menu grudado no botão de [anchor]. As cores são as da tela que abriu: escuras no player.
Future<void> showLumeMenu(BuildContext anchor, WidgetBuilder content) {
  final box = anchor.findRenderObject()! as RenderBox;
  final navigator = Navigator.of(anchor, rootNavigator: true);
  final origin = box.localToGlobal(Offset.zero, ancestor: navigator.context.findRenderObject());
  return navigator.push(_MenuRoute(origin & box.size, anchor.c, content));
}

class _MenuRoute extends PopupRoute<void> {
  _MenuRoute(this.anchor, this.palette, this.content);

  final Rect anchor;
  final Palette palette;
  final WidgetBuilder content;

  @override
  Color? get barrierColor => null;
  @override
  bool get barrierDismissible => true;
  @override
  String get barrierLabel => 'Fechar menu';
  @override
  Duration get transitionDuration => const Duration(milliseconds: 140);
  @override
  Duration get reverseTransitionDuration => const Duration(milliseconds: 90);

  @override
  Widget buildPage(BuildContext context, Animation<double> animation, Animation<double> _) {
    final c = palette;
    final padding = MediaQuery.viewPaddingOf(context);
    final right = anchor.center.dx > MediaQuery.sizeOf(context).width / 2;
    final menu = CustomSingleChildLayout(
      delegate: _MenuPlace(anchor, padding),
      child: FadeTransition(
        opacity: animation,
        child: ScaleTransition(
          scale: animation.drive(Tween(begin: 0.86, end: 1.0).chain(CurveTween(curve: Curves.easeOutCubic))),
          alignment: right ? Alignment.topRight : Alignment.topLeft,
          child: Tinted(
            palette: c,
            child: Material(
              color: c.light ? c.surface : c.surface2,
              shape: RoundedRectangleBorder(
                borderRadius: Corner.card,
                side: c.light ? BorderSide(color: c.text.withValues(alpha: 0.10)) : BorderSide.none,
              ),
              clipBehavior: Clip.antiAlias,
              child: ConstrainedBox(
                constraints: const BoxConstraints(minWidth: 236, maxWidth: 300),
                child: SingleChildScrollView(
                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 8),
                  child: Builder(builder: content),
                ),
              ),
            ),
          ),
        ),
      ),
    );
    // Deslizar também fecha, dentro ou fora; o menu que rola só fecha por fora.
    return GestureDetector(
      behavior: HitTestBehavior.translucent,
      excludeFromSemantics: true,
      onVerticalDragStart: (_) => _leave(),
      onHorizontalDragStart: (_) => _leave(),
      child: menu,
    );
  }

  void _leave() {
    if (isCurrent) navigator?.pop();
  }
}

/// Embaixo do botão; se não couber, em cima. Nunca sai da tela.
class _MenuPlace extends SingleChildLayoutDelegate {
  _MenuPlace(this.anchor, this.padding);

  final Rect anchor;
  final EdgeInsets padding;

  @override
  BoxConstraints getConstraintsForChild(BoxConstraints box) => box.loosen().deflate(padding + const EdgeInsets.all(8));

  @override
  Offset getPositionForChild(Size size, Size child) {
    final least = padding.left + 8, most = size.width - padding.right - 8 - child.width;
    final x = anchor.left <= most ? anchor.left : anchor.right - child.width;
    final bottom = size.height - padding.bottom - 8 - child.height;
    final y = anchor.bottom <= bottom ? anchor.bottom : anchor.top - child.height;
    return Offset(x.clamp(least, max(least, most)), y.clamp(padding.top + 8, bottom));
  }

  @override
  bool shouldRelayout(_MenuPlace old) => old.anchor != anchor || old.padding != padding;
}

Color _tile(Palette c) => c.light ? c.surface2 : c.surface3;

class MenuLabel extends StatelessWidget {
  const MenuLabel(this.text, {super.key});
  final String text;

  @override
  Widget build(BuildContext context) => Padding(padding: const EdgeInsets.fromLTRB(10, 6, 10, 6), child: Text(text, style: context.c.tiny));
}

class MenuItem extends StatelessWidget {
  const MenuItem(this.label, this.glyph, this.onTap, {super.key, this.trailing, this.open, this.danger = false});

  final String label;
  final Glyph glyph;
  final VoidCallback onTap;
  final String? trailing;

  /// Para o que abre mais opções logo abaixo: se está aberto.
  final bool? open;

  /// Apaga ou tira alguma coisa: em vermelho.
  final bool danger;

  @override
  Widget build(BuildContext context) => Tap(
        onTap: onTap,
        label: trailing == null ? label : '$label, $trailing',
        child: SizedBox(
          height: 46,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Row(
              children: [
                Drawn(glyph, size: 18, color: danger ? dangerRed : context.c.muted),
                const SizedBox(width: 12),
                Expanded(child: Text(label, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.body.copyWith(fontSize: 13.5, color: danger ? dangerRed : null))),
                if (trailing != null)
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 104),
                    child: Text(trailing!, maxLines: 1, overflow: TextOverflow.ellipsis, style: context.c.body.copyWith(fontSize: 12.5, color: context.c.accentOnBg)),
                  ),
                if (open != null)
                  Padding(
                    padding: const EdgeInsets.only(left: 6),
                    child: AnimatedRotation(
                      turns: open! ? 0.5 : 0,
                      duration: const Duration(milliseconds: 180),
                      child: Drawn(Glyphs.chevronDown, size: 14, color: context.c.accentOnBg),
                    ),
                  ),
              ],
            ),
          ),
        ),
      );
}

/// Escolha única: o escolhido fica na cor de destaque.
class MenuSegments extends StatelessWidget {
  const MenuSegments(this.options, this.selected, this.onPick, {super.key});

  final List<String> options;
  final int selected;
  final ValueChanged<int> onPick;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return DecoratedBox(
      decoration: BoxDecoration(color: _tile(c), borderRadius: Corner.segment),
      child: Padding(
        padding: const EdgeInsets.all(3),
        child: Row(
          spacing: 2,
          children: [
            for (final (i, option) in options.indexed)
              Expanded(
                child: AnimatedContainer(
                  duration: const Duration(milliseconds: 180),
                  height: 44,
                  decoration: BoxDecoration(color: i == selected ? c.accent : c.accent.withValues(alpha: 0), borderRadius: Corner.segmentItem),
                  child: Semantics(
                    selected: i == selected,
                    child: Tap(
                      onTap: () => onPick(i),
                      label: option,
                      radius: Corner.segmentItem,
                      child: Center(
                        child: Text(option, maxLines: 1, style: c.body.copyWith(fontSize: 12.5, color: i == selected ? c.accentInk : c.text)),
                      ),
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

/// Escolha única com nomes compridos: um embaixo do outro.
class MenuChoices extends StatelessWidget {
  const MenuChoices(this.options, this.selected, this.onPick, {super.key});

  final List<String> options;
  final int selected;
  final ValueChanged<int> onPick;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Container(
      padding: const EdgeInsets.all(4),
      decoration: BoxDecoration(color: _tile(c), borderRadius: Corner.segment),
      child: Column(
        spacing: 2,
        children: [
          for (final (i, option) in options.indexed)
            Semantics(
              selected: i == selected,
              child: Tap(
                onTap: () => onPick(i),
                label: option,
                color: i == selected ? c.accent : Colors.transparent,
                radius: Corner.segmentItem,
                child: SizedBox(
                  height: 44,
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 14),
                    child: Row(
                      children: [
                        Expanded(child: Text(option, maxLines: 1, overflow: TextOverflow.ellipsis, style: c.body.copyWith(fontSize: 13, color: i == selected ? c.accentInk : c.text))),
                        if (i == selected) Drawn(Glyphs.check, size: 16, color: c.accentInk),
                      ],
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

/// Lista, 2×2, 3×3 ou 4×4, com o desenho de cada um.
class MenuGrids extends StatelessWidget {
  const MenuGrids(this.selected, this.onPick, {super.key, this.from = 1});

  final int selected;
  final ValueChanged<int> onPick;

  /// Capas só existem em grade: aí começa em 2.
  final int from;

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return Row(
      spacing: 6,
      children: [
        for (var n = from; n <= 4; n++)
          Expanded(
            child: Semantics(
              selected: n == selected,
              child: Tap(
                onTap: () => onPick(n),
                label: n == 1 ? 'Lista' : '$n por $n',
                color: _tile(c),
                child: Container(
                  height: 74,
                  decoration: BoxDecoration(borderRadius: Corner.control, border: Border.all(width: 2, color: n == selected ? c.accent : Colors.transparent)),
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.center,
                    children: [
                      CustomPaint(size: const Size.square(26), painter: _GridPainter(n, n == selected ? c.accent : c.muted)),
                      const SizedBox(height: 6),
                      Text(n == 1 ? 'Lista' : '$n×$n', style: c.tiny.copyWith(fontSize: 11, color: c.text)),
                    ],
                  ),
                ),
              ),
            ),
          ),
      ],
    );
  }
}

class _GridPainter extends CustomPainter {
  _GridPainter(this.n, this.color);
  final int n;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()..color = color;
    void box(double x, double y, double w, double h) =>
        canvas.drawRRect(RRect.fromRectAndRadius(Rect.fromLTWH(x, y, w, h), const Radius.circular(2)), paint);
    if (n == 1) {
      final h = (size.height - 8) / 3;
      for (var r = 0; r < 3; r++) {
        box(0, r * (h + 4), size.width, h);
      }
      return;
    }
    final side = (size.width - (n - 1) * 2) / n;
    for (var y = 0; y < n; y++) {
      for (var x = 0; x < n; x++) {
        box(x * (side + 2), y * (side + 2), side, side);
      }
    }
  }

  @override
  bool shouldRepaint(_GridPainter old) => old.n != n || old.color != color;
}

typedef PageAction = (String label, Glyph glyph, VoidCallback run);

/// Opções de uma faixa: as ações rápidas do Lume, a playlist, os caminhos para o álbum e o artista e
/// as informações. [extra] é o que só vale na tela de onde o menu abriu.
void trackMenu(BuildContext anchor, LumePlayer player, Song song, {List<PageAction> extra = const []}) {
  final shell = Shell.of(anchor);
  showLumeMenu(anchor, (context) {
    final c = context.c;
    Widget quick(String label, Glyph glyph, VoidCallback run, {bool on = false}) => Expanded(
          child: Tap(
            onTap: () {
              Navigator.pop(context);
              run();
            },
            label: label,
            color: _tile(c),
            child: SizedBox(
              height: 62,
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Drawn(glyph, size: 20, color: on ? c.accentOnBg : c.text),
                  const SizedBox(height: 5),
                  Text(label, maxLines: 1, style: c.tiny.copyWith(fontSize: 11, color: c.text)),
                ],
              ),
            ),
          ),
        );
    final liked = player.favorites.value.contains(song.id);
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        Row(
          spacing: 4,
          children: [
            quick('A seguir', Glyphs.playNext, () => player.playNext([song])),
            quick('Fila', Glyphs.addQueue, () => player.addToQueue([song])),
            quick(liked ? 'Favorita' : 'Favoritar', liked ? Glyphs.heartFilled : Glyphs.heart, () => player.favorite(song), on: liked),
          ],
        ),
        const SizedBox(height: 4),
        MenuItem('Adicionar à playlist', Glyphs.plus, () {
          Navigator.pop(context);
          pickPlaylist(shell, song);
        }),
        ...placeItems(context, shell, song),
        MenuItem('Informações', Glyphs.info, () {
          Navigator.pop(context);
          showSongInfo(shell, song);
        }),
        ...fileItems(context, shell, song),
        for (final (label, glyph, run) in extra)
          MenuItem(label, glyph, danger: label.startsWith('Remover da'), () {
            Navigator.pop(context);
            run();
          }),
        deleteItem(context, shell, song),
      ],
    );
  });
}

/// O que mexe no arquivo da música, para qualquer menu dela.
List<Widget> fileItems(BuildContext context, ShellState shell, Song song) => [
      MenuItem('Mover de pasta', Glyphs.folder, trailing: shell.widget.store.shelves.folderOf(song)?.name, () {
        Navigator.pop(context);
        showMove(shell, song);
      }),
      MenuItem('Editar informações', Glyphs.pencil, () {
        Navigator.pop(context);
        editSong(shell, song);
      }),
    ];

/// Sempre a última do menu, longe do que se toca mais.
Widget deleteItem(BuildContext context, ShellState shell, Song song) => MenuItem('Excluir do aparelho', Glyphs.trash, danger: true, () {
      Navigator.pop(context);
      deleteSong(shell, song);
    });

/// Um menu só com [actions].
void pageMenu(BuildContext anchor, List<PageAction> actions) => showLumeMenu(
      anchor,
      (context) => Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          for (final (label, glyph, run) in actions)
            MenuItem(label, glyph, () {
              Navigator.pop(context);
              run();
            }),
        ],
      ),
    );

/// "Ir para o álbum" e "Ir para o artista", para qualquer menu de música.
List<Widget> placeItems(BuildContext context, ShellState shell, Song song) {
  void go(VoidCallback open) {
    Navigator.pop(context);
    open();
  }

  return [
    MenuItem('Ir para o álbum', Glyphs.disc, () => go(() => shell.openAlbum(song.albumId))),
    MenuItem('Ir para o artista', Glyphs.person, () => go(() => shell.openArtist(song.artist))),
  ];
}

class MenuDivider extends StatelessWidget {
  const MenuDivider({super.key});

  @override
  Widget build(BuildContext context) =>
      Container(height: 1, margin: const EdgeInsets.symmetric(horizontal: 10, vertical: 6), color: context.c.text.withValues(alpha: 0.10));
}
