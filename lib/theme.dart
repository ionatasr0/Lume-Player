import 'package:flutter/material.dart';

/// Temas do Lume. A chave é a mesma que o app original guarda.
enum LumeTheme {
  preto('amoled', 'Preto'),
  claro('claro', 'Claro');

  const LumeTheme(this.key, this.label);
  final String key;
  final String label;
}

/// Cores de destaque que dá para escolher. A primeira é a padrão.
const accentChoices = [
  Color(0xFFB79CF0), Color(0xFF6FB3D9), Color(0xFFF08BB5), Color(0xFFE8734A), Color(0xFFF2D04A), Color(0xFFE05A5A), Color(0xFFEDEBF5),
];

/// As cores e as letras de um tema, copiadas do Theme.kt do Lume.
class Palette {
  Palette._({
    required this.bg,
    required this.surface,
    required this.surface2,
    required this.surface3,
    required this.text,
    required this.soft,
    required this.muted,
    required this.faint,
    required this.line,
    required this.float,
    required this.light,
    required this.accent,
    required Color lilacOnBg,
  })  : accentInk = accent == accentChoices.first
            ? const Color(0xFF1B1240)
            : accent.computeLuminance() > 0.35
                ? const Color(0xFF141414)
                : Colors.white,
        accentOnBg = accent == accentChoices.first
            ? lilacOnBg
            : light
                ? Color.lerp(accent, Colors.black, 0.5)!
                : accent;

  factory Palette(LumeTheme theme, Color accent) => switch (theme) {
        LumeTheme.preto => Palette._(
            bg: const Color(0xFF000000),
            surface: const Color(0xFF0F0F0E),
            surface2: const Color(0xFF181816),
            surface3: const Color(0xFF21211E),
            text: const Color(0xFFF4F3EE),
            soft: const Color(0xFFB9B8B0),
            muted: const Color(0xFF9C9B94),
            faint: const Color(0xFF6E6D67),
            line: const Color(0x14FFFFFF),
            float: const Color(0xF21C1C1B),
            light: false,
            accent: accent,
            lilacOnBg: const Color(0xFFB79CF0),
          ),
        LumeTheme.claro => Palette._(
            bg: const Color(0xFFF6F5F0),
            surface: const Color(0xFFFFFFFF),
            surface2: const Color(0xFFEDECE6),
            surface3: const Color(0xFFE0DFD8),
            text: const Color(0xFF151513),
            soft: const Color(0xFF45443F),
            muted: const Color(0xFF6A6963),
            faint: const Color(0xFF9B9A92),
            line: const Color(0x1A000000),
            float: const Color(0xF7FFFFFF),
            light: true,
            accent: accent,
            lilacOnBg: const Color(0xFF5B3FC4),
          ),
      };

  /// A mesma paleta, para cartões por cima da capa desfocada do player: em vez de cinzas, véus.
  late final overCover = Palette._(
    bg: bg,
    surface: const Color(0x47000000),
    surface2: const Color(0x1FFFFFFF),
    surface3: const Color(0x33FFFFFF),
    text: text,
    soft: Colors.white,
    muted: const Color(0xD1FFF0E1),
    faint: const Color(0x4DFFFFFF),
    line: const Color(0x24FFFFFF),
    float: float,
    light: false,
    accent: accent,
    lilacOnBg: accent,
  );

  final Color bg, surface, surface2, surface3, text, soft, muted, faint, line;

  /// Cartão flutuante (o miniplayer sem as abas).
  final Color float;
  final bool light;

  /// Destaque para preencher, a tinta em cima dele e o destaque como texto sobre o fundo.
  final Color accent, accentInk, accentOnBg;

  // Bricolage nos títulos, Sora nos nomes, botões e números, Inter no texto pequeno.
  late final pageTitle = _font('Bricolage', 800, 36, text, spacing: -0.03, height: 40 / 36);
  late final hero = _font('Bricolage', 800, 38, text, spacing: -0.03, height: 42 / 38);
  late final title = _font('Bricolage', 800, 23, text, spacing: -0.02);
  late final cardTitle = _font('Sora', 700, 16, text, spacing: -0.01);
  late final body = _font('Sora', 600, 14.5, text, spacing: -0.005);
  late final button = _font('Sora', 700, 14, text);
  late final numbers = _font('Sora', 500, 12, muted).copyWith(fontFeatures: const [FontFeature.tabularFigures()]);
  late final small = _font('Inter', 400, 13, muted);
  late final tiny = _font('Inter', 400, 12, muted);

  static TextStyle _font(String family, int weight, double size, Color color, {double spacing = 0, double? height}) => TextStyle(
        fontFamily: family,
        fontSize: size,
        height: height,
        letterSpacing: spacing * size,
        color: color,
        decoration: TextDecoration.none,
      ).weight(weight);
}

extension Weight on TextStyle {
  /// As fontes são variáveis: o peso precisa ir nos dois lugares.
  TextStyle weight(int w) => copyWith(fontWeight: FontWeight.values[w ~/ 100 - 1], fontVariations: [FontVariation('wght', w.toDouble())]);
}

/// O vermelho de apagar.
const dangerRed = Color(0xFFE5675A);

/// Cantos do app.
abstract final class Corner {
  static const control = BorderRadius.all(Radius.circular(12));
  static const segment = BorderRadius.all(Radius.circular(14));
  static const segmentItem = BorderRadius.all(Radius.circular(10));
  static const card = BorderRadius.all(Radius.circular(14));
}

/// Entrega a paleta para quem está embaixo. O player embrulha a tela dele com a escura.
class Tinted extends InheritedWidget {
  const Tinted({super.key, required this.palette, required super.child});

  final Palette palette;

  static Palette of(BuildContext context) => context.dependOnInheritedWidgetOfExactType<Tinted>()!.palette;

  @override
  bool updateShouldNotify(Tinted old) => old.palette != palette;
}

extension PaletteContext on BuildContext {
  Palette get c => Tinted.of(this);
}
