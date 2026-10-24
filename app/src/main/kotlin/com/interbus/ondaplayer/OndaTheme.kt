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

        @JvmStatic
        fun background(value: String?): Int = when (clean(value)) {
            "light" -> 0xFFFFFFFF.toInt()
            "classic" -> 0xFF101B16.toInt()
            else -> 0xFF000000.toInt()
        }
    }
}
