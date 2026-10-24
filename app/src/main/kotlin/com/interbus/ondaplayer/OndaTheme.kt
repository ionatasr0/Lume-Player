package com.interbus.ondaplayer

/** Native launch palette, matching design-tokens.css. No Android dependencies. */
internal class OndaTheme private constructor() {
    companion object {
        // @JvmStatic preserves OndaTheme.clean/background calls from existing Java.
        @JvmStatic
        fun clean(value: String?): String = when (value) {
            "light" -> "light"
            "classic" -> "classic"
            else -> "dark"
        }

        /** Objetivo 2: a cor de fundo vem da paleta oficial (os mesmos três valores de antes). */
        @JvmStatic
        fun background(value: String?): Int = OndaPalette.forTheme(value).background
    }
}
