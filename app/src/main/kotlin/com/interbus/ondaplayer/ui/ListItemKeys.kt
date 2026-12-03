package com.interbus.ondaplayer.ui

/** Mantém o ID ao mover itens e distingue ocorrências da mesma faixa na playlist. */
internal fun <T> List<T>.keysById(idOf: (T) -> String): List<String> {
    val occurrences = HashMap<String, Int>()
    return map { item ->
        val id = idOf(item)
        val occurrence = occurrences.getOrDefault(id, 0)
        occurrences[id] = occurrence + 1
        "$id:$occurrence"
    }
}
