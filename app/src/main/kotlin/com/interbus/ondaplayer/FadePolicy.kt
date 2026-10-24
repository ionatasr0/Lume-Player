package com.interbus.ondaplayer

/**
 * Onda Labs — Fade de saída (0.200 b2: só na saída, a pedido). Nos últimos segundos da música o volume desce
 * até zero; a próxima começa no volume normal. Regras puras (testadas no JVM), curva de potência igual (seno).
 * Migrado de Java (Objetivo 2).
 */
internal object FadePolicy {
    const val MIN_MS = 500
    const val MAX_MS = 12_000
    const val DEFAULT_MS = 3_000

    @JvmStatic fun clamp(ms: Long): Int = Math.max(MIN_MS.toLong(), Math.min(MAX_MS.toLong(), ms)).toInt()

    /** 0..1 linear → 0..1 em curva suave. */
    @JvmStatic fun curve(x: Float): Float {
        val v = Math.max(0f, Math.min(1f, x))
        return Math.sin(v * Math.PI / 2).toFloat()
    }

    /**
     * Ganho agora: 1 durante a música, descendo nos últimos `fadeMs`.
     * Sem fade em músicas curtas (menos de 2× o fade) ou de duração desconhecida, e nunca no começo da faixa.
     */
    @JvmStatic fun gain(position: Long, duration: Long, fadeMs: Int): Float {
        val ms = clamp(fadeMs.toLong())
        if (duration <= ms * 2L || position < 0) return 1f
        val left = duration - position
        return if (left >= ms) 1f else curve(Math.max(0L, left) / ms.toFloat())
    }
}
