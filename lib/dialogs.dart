import 'package:flutter/material.dart';

import 'theme.dart';

/// Uma janela com as cores do app.
class LumeDialog extends StatelessWidget {
  const LumeDialog({super.key, required this.title, this.content, required this.actions});

  final String title;
  final Widget? content;
  final List<Widget> actions;

  @override
  Widget build(BuildContext context) => AlertDialog(
        backgroundColor: context.c.light ? context.c.surface : context.c.surface2,
        shape: const RoundedRectangleBorder(borderRadius: Corner.card),
        title: Text(title, maxLines: 2, overflow: TextOverflow.ellipsis, style: context.c.cardTitle),
        content: content,
        actions: actions,
      );
}

class DialogAction extends StatelessWidget {
  const DialogAction(this.text, this.onTap, {super.key, this.color});

  final String text;
  final VoidCallback? onTap;
  final Color? color;

  @override
  Widget build(BuildContext context) =>
      TextButton(onPressed: onTap, child: Text(text, style: context.c.button.copyWith(color: onTap == null ? context.c.muted : color ?? context.c.soft)));
}

/// Verdadeiro só se a pessoa confirmou.
Future<bool> askYes(BuildContext context, String title, String text, {required String yes, String no = 'Cancelar'}) async =>
    await showDialog<bool>(
      context: context,
      builder: (context) => LumeDialog(
        title: title,
        content: Text(text, style: context.c.small),
        actions: [
          DialogAction(no, () => Navigator.pop(context, false)),
          DialogAction(yes, () => Navigator.pop(context, true), color: dangerRed),
        ],
      ),
    ) ??
    false;

/// Pede um nome; nulo se a pessoa desistiu. [problem] impede de confirmar e [note] só avisa.
Future<String?> askName(
  BuildContext context,
  String title, {
  String confirm = 'Salvar',
  String initial = '',
  String? Function(String name)? problem,
  String? Function(String name)? note,
  int? most,
}) =>
    showDialog<String>(context: context, builder: (context) => _NameDialog(title, confirm, initial, problem, note, most));

class _NameDialog extends StatefulWidget {
  const _NameDialog(this.title, this.confirm, this.initial, this.problem, this.note, this.most);

  final String title;
  final String confirm;
  final String initial;
  final String? Function(String name)? problem;
  final String? Function(String name)? note;
  final int? most;

  @override
  State<_NameDialog> createState() => _NameDialogState();
}

class _NameDialogState extends State<_NameDialog> {
  late final _name = TextEditingController(text: widget.initial)..selection = TextSelection(baseOffset: 0, extentOffset: widget.initial.length);

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = context.c;
    return ListenableBuilder(
      listenable: _name,
      builder: (context, _) {
        final problem = widget.problem?.call(_name.text);
        final text = _name.text.trim().isEmpty ? null : problem ?? widget.note?.call(_name.text);
        final done = problem == null ? () => Navigator.pop(context, _name.text) : null;
        return LumeDialog(
          title: widget.title,
          content: TextField(
            controller: _name,
            autofocus: true,
            maxLength: widget.most,
            onSubmitted: (_) => done?.call(),
            style: c.body,
            cursorColor: c.accentOnBg,
            decoration: InputDecoration(
              counterText: '',
              hintText: 'Nome',
              hintStyle: c.body.copyWith(color: c.faint),
              filled: true,
              fillColor: c.light ? c.surface2 : c.surface3,
              border: const OutlineInputBorder(borderRadius: Corner.control, borderSide: BorderSide.none),
              helperText: text,
              helperMaxLines: 3,
              helperStyle: c.tiny.copyWith(color: problem == null ? c.muted : dangerRed),
            ),
          ),
          actions: [DialogAction('Cancelar', () => Navigator.pop(context)), DialogAction(widget.confirm, done, color: c.accentOnBg)],
        );
      },
    );
  }
}
