package com.interbus.ondaplayer

/**
 * Regras da Sua Onda, sem tipos do Android (testáveis na JVM). Migrado de Java (Objetivo 2).
 *
 * Tempo ouvido: só conta o avanço real da posição enquanto o player estava tocando na amostra
 * anterior. Pausa, parada, falha, app aberto sem música, buffering e saltos (seek) não somam.
 *
 * Reprodução válida: ouvir pelo menos METADE da música, uma vez por vez que a faixa toca.
 * Se a duração for desconhecida, vale 4 minutos ouvidos.
 */
internal object ListenPolicy {
    /** Maior avanço aceito entre duas amostras (o ticker roda a cada 0,5 s). Acima disso é salto. */
    const val MAX_STEP_MS = 3000L
    const val UNKNOWN_DURATION_THRESHOLD_MS = 240_000L
    const val FLUSH_EVERY_MS = 15_000L

    @JvmStatic fun heardDelta(wasPlaying: Boolean, previousPosition: Long, position: Long): Long {
        if (!wasPlaying) return 0
        val delta = position - previousPosition
        return if (delta > 0 && delta <= MAX_STEP_MS) delta else 0
    }

    @JvmStatic fun validPlay(heardMs: Long, durationMs: Long): Boolean {
        if (heardMs <= 0) return false
        if (durationMs <= 0) return heardMs >= UNKNOWN_DURATION_THRESHOLD_MS
        return heardMs * 2 >= durationMs
    }

    @JvmStatic fun shouldFlush(pendingMs: Long): Boolean = pendingMs >= FLUSH_EVERY_MS

    /** Data local no formato aaaammdd. */
    @JvmStatic fun dayKey(year: Int, month1to12: Int, day: Int): Int = year * 10000 + month1to12 * 100 + day
}
