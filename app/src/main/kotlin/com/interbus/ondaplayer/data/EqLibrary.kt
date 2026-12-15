package com.interbus.ondaplayer.data

import java.util.Locale

/** Uma equalização salva pela pessoa: nome e ganhos em dB (10 bandas no EQ, 32 no Modo Pro). */
data class SavedEq(val name: String, val gains: List<Float>)

/**
 * As equalizações salvas, separadas por equalizador: [simple] (10 bandas) e [pro] (32 bandas).
 * Sem nada do Android, para os testes rodarem no computador.
 */
data class EqLibrary(val simple: List<SavedEq> = emptyList(), val pro: List<SavedEq> = emptyList()) {

    fun list(pro: Boolean): List<SavedEq> = if (pro) this.pro else simple

    fun find(pro: Boolean, name: String): SavedEq? = list(pro).firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    /** Salva com [name]; se já houver uma com esse nome, ela é atualizada no mesmo lugar. */
    fun saved(pro: Boolean, name: String, gains: List<Float>): EqLibrary {
        val clean = cleanName(name)
        val item = SavedEq(clean, gains)
        val current = list(pro)
        val i = current.indexOfFirst { it.name.equals(clean, ignoreCase = true) }
        val next = if (i >= 0) current.toMutableList().also { it[i] = item } else current + item
        return with(pro, next)
    }

    fun removed(pro: Boolean, name: String): EqLibrary =
        with(pro, list(pro).filterNot { it.name.equals(name.trim(), ignoreCase = true) })

    fun renamed(pro: Boolean, from: String, to: String): EqLibrary =
        with(pro, list(pro).map { if (it.name.equals(from.trim(), ignoreCase = true)) it.copy(name = cleanName(to)) else it })

    private fun with(pro: Boolean, items: List<SavedEq>) = if (pro) copy(pro = items) else copy(simple = items)

    companion object {
        const val MAX_ITEMS = 30
        const val MAX_NAME = 30

        /** Nomes que já são dos estilos do app (no EQ de 10 bandas) ou do estado "Personalizado". */
        private fun reserved(pro: Boolean): Set<String> =
            (if (pro) emptySet() else EqPresets.all.keys) + EqPresets.CUSTOM

        fun cleanName(name: String): String = name.replace(Regex("[\\t\\r\\n]+"), " ").trim()

        /**
         * O que impede salvar com [name] (null = pode). [renaming] é o nome atual quando a
         * pessoa está renomeando; sem ele, um nome repetido atualiza a equalização existente.
         */
        fun nameProblem(library: EqLibrary, pro: Boolean, name: String, renaming: String? = null): String? {
            val clean = cleanName(name)
            val lower = clean.lowercase(Locale.ROOT)
            val existing = library.find(pro, clean)
            return when {
                clean.isEmpty() -> "Dê um nome para a equalização."
                clean.length > MAX_NAME -> "Use até $MAX_NAME letras."
                reserved(pro).any { it.lowercase(Locale.ROOT) == lower } -> "\"$clean\" já é um nome do app. Escolha outro."
                renaming != null && existing != null && !existing.name.equals(renaming.trim(), ignoreCase = true) ->
                    "Já existe uma equalização com esse nome."
                renaming == null && existing == null && library.list(pro).size >= MAX_ITEMS ->
                    "Já são $MAX_ITEMS equalizações salvas. Apague uma para salvar outra."
                else -> null
            }
        }

        /** Primeiro "Minha EQ N" livre. */
        fun suggestName(library: EqLibrary, pro: Boolean): String {
            val base = if (pro) "Minha EQ Pro" else "Minha EQ"
            var n = 1
            while (library.find(pro, "$base $n") != null) n++
            return "$base $n"
        }

        /** Uma por linha: nome, tab, ganhos separados por vírgula. */
        fun encode(items: List<SavedEq>): String =
            items.joinToString("\n") { e -> cleanName(e.name) + "\t" + e.gains.joinToString(",") }

        /** Lê o que [encode] gravou; linhas estragadas ou com outro número de bandas são ignoradas. */
        fun decode(text: String?, bands: Int): List<SavedEq> {
            if (text.isNullOrBlank()) return emptyList()
            return text.lines().mapNotNull { line ->
                val tab = line.lastIndexOf('\t')
                if (tab <= 0) return@mapNotNull null
                val name = cleanName(line.substring(0, tab))
                val gains = line.substring(tab + 1).split(',').mapNotNull { it.trim().toFloatOrNull() }
                if (name.isEmpty() || gains.size != bands) null
                else SavedEq(name, gains.map { it.coerceIn(-EqPresets.MAX_DB, EqPresets.MAX_DB) })
            }.distinctBy { it.name.lowercase(Locale.ROOT) }.take(MAX_ITEMS)
        }
    }
}
