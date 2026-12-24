package com.interbus.ondaplayer.lyrics

/** O que aparece na lista da letra: um verso ou uma pausa sem voz. */
sealed interface LyricRow {
    val timeMs: Long

    /** `endMs` = quando a voz para (-1 = a letra não diz). */
    data class Verse(val line: LyricLine, val endMs: Long) : LyricRow {
        override val timeMs: Long get() = line.timeMs
    }

    data class Pause(override val timeMs: Long, val endMs: Long) : LyricRow
}

object LyricRows {
    /** Pausas menores que isso não ganham bolinha: o verso continua aceso. */
    const val MIN_PAUSE_MS = 3_000L

    /**
     * Intercala os versos com as pausas. O fim da voz vem do TTML, da linha vazia do LRC ou da
     * marca final do Enhanced LRC. Sem nada disso não dá para saber, e não há pausa.
     */
    fun build(synced: List<LyricLine>): List<LyricRow> {
        val rows = ArrayList<LyricRow>(synced.size)
        // Até onde a voz já vai. Começa em 0: a introdução também é pausa.
        var voiceEnd = 0L
        for ((i, line) in synced.withIndex()) {
            if (line.text.isBlank()) continue
            if (voiceEnd >= 0 && line.timeMs - voiceEnd >= MIN_PAUSE_MS) rows += LyricRow.Pause(voiceEnd, line.timeMs)
            val next = synced.getOrNull(i + 1)
            val end = when {
                line.endMs >= 0 -> line.endMs
                next != null && next.text.isBlank() -> next.timeMs
                else -> line.words.lastOrNull()?.endMs ?: -1L
            }
            rows += LyricRow.Verse(line, end)
            voiceEnd = if (end < 0) -1L else maxOf(voiceEnd, end)
        }
        return rows
    }
}
