package com.interbus.ondaplayer

import java.util.ArrayList
import java.util.Collections
import java.util.Random

/** 0.14.2.1 — regras puras dos controles extras (Aleatório pela notificação e Temporizador). Migrado de Java (Objetivo 2). */
internal object PlayerModesPolicy {
    /** Temporizador: o volume desce suavemente nos últimos 12 s antes de pausar. */
    const val FADE_MS = 12000L
    const val MAX_MINUTES = 720L

    /** Aleatório ligado: a faixa atual continua tocando e fica primeiro; as outras são embaralhadas. */
    @JvmStatic fun shuffle(ids: List<String>, current: String?, random: Random): MutableList<String> {
        val rest = ArrayList<String>()
        var found = false
        for (id in ids) {
            if (!found && id == current) { found = true; continue }
            rest.add(id)
        }
        Collections.shuffle(rest, random)
        if (found && current != null) rest.add(0, current)
        return rest
    }

    /** Aleatório desligado: volta à ordem guardada; faixas que entraram depois ficam no fim, na ordem atual. */
    @JvmStatic fun restore(ids: List<String>, order: List<String>): MutableList<String> {
        val remaining = ArrayList(ids)
        val result = ArrayList<String>()
        for (id in order) {
            val at = remaining.indexOf(id)
            if (at >= 0) result.add(remaining.removeAt(at))
        }
        result.addAll(remaining)
        return result
    }

    @JvmStatic fun validMinutes(minutes: Long): Boolean = minutes in 1..MAX_MINUTES
    @JvmStatic fun deadline(now: Long, minutes: Long): Long = if (validMinutes(minutes)) now + minutes * 60000L else 0
    @JvmStatic fun expired(now: Long, deadline: Long): Boolean = deadline > 0 && now >= deadline

    /** Multiplicador de volume (1 → 0) conforme o fim se aproxima. */
    @JvmStatic fun sleepGain(now: Long, deadline: Long): Float {
        if (deadline <= 0) return 1f
        val left = deadline - now
        if (left >= FADE_MS) return 1f
        if (left <= 0) return 0f
        return left.toFloat() / FADE_MS
    }

    /** Segundos restantes para o app mostrar (nunca negativo). */
    @JvmStatic fun remainingSeconds(now: Long, deadline: Long): Double = if (deadline <= 0) 0.0 else Math.max(0L, deadline - now) / 1000.0
}
