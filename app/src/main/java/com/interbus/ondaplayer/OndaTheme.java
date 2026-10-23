package com.interbus.ondaplayer;

/** Espelho mínimo dos fundos de design-tokens.css para a janela nativa, antes da WebView. */
final class OndaTheme {
  private OndaTheme() {}
  static String clean(String value) {
    return "light".equals(value)?"light":"classic".equals(value)?"classic":"dark";
  }
  static int background(String value) {
    switch(clean(value)) {
      case "light": return 0xFFFFFFFF;
      case "classic": return 0xFF101B16;
      default: return 0xFF000000;
    }
  }
}
