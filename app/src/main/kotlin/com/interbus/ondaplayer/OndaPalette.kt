package com.interbus.ondaplayer

/**
 * Objetivo 2 — as cores oficiais dos temas Escuro, Clássico e Branco para telas nativas (Compose),
 * copiadas de design-tokens.css (o visual aprovado). OndaPaletteTest confere cada valor contra o CSS.
 * Valores ARGB (0xAARRGGBB) em Int, prontos para Color(…) ou setBackgroundColor(…).
 */
internal data class OndaPalette(
    val background: Int,
    val surface: Int,
    val surface2: Int,
    val surface3: Int,
    val border: Int,
    val text: Int,
    val text2: Int,
    val text3: Int,
    val brand: Int,
    val action: Int,
    val onAction: Int,
    val danger: Int,
    val success: Int,
    val warning: Int,
    /** A barra de status e a de navegação usam ícones escuros só no tema Branco. */
    val lightSystemBars: Boolean,
) {
    companion object {
        private fun argb(rgb: Long): Int = (0xFF000000L or rgb).toInt()

        @JvmField val DARK = OndaPalette(
            background = argb(0x000000), surface = argb(0x141414), surface2 = argb(0x161616), surface3 = argb(0x1C1C1C), border = argb(0x262626),
            text = argb(0xFFFFFF), text2 = argb(0xA3A3A3), text3 = argb(0x8F8F8F), brand = argb(0xC8E77A),
            action = argb(0xFFFFFF), onAction = argb(0x0A0A0A), danger = argb(0xFFB4AB), success = argb(0xB8DCAB), warning = argb(0xF1D48A),
            lightSystemBars = false)
        @JvmField val CLASSIC = OndaPalette(
            background = argb(0x101B16), surface = argb(0x16291E), surface2 = argb(0x1A2F23), surface3 = argb(0x20382A), border = argb(0x365340),
            text = argb(0xF3F7EF), text2 = argb(0xB7C7B5), text3 = argb(0xA5B8A3), brand = argb(0xC8E77A),
            action = argb(0xF3F7EF), onAction = argb(0x101B16), danger = argb(0xFFB4AB), success = argb(0xB8DCAB), warning = argb(0xF1D48A),
            lightSystemBars = false)
        @JvmField val LIGHT = OndaPalette(
            background = argb(0xFFFFFF), surface = argb(0xF7F7F7), surface2 = argb(0xF2F2F2), surface3 = argb(0xECECEC), border = argb(0xCECECE),
            text = argb(0x111111), text2 = argb(0x525252), text3 = argb(0x626262), brand = argb(0x47651B),
            action = argb(0x111111), onAction = argb(0xFFFFFF), danger = argb(0xA52622), success = argb(0x2E6127), warning = argb(0x715400),
            lightSystemBars = true)

        /** Tema salvo ou recebido (texto) → paleta; valores desconhecidos usam o Escuro, como OndaTheme.clean. */
        @JvmStatic fun forTheme(theme: String?): OndaPalette = when (OndaTheme.clean(theme)) {
            "light" -> LIGHT
            "classic" -> CLASSIC
            else -> DARK
        }
    }
}
