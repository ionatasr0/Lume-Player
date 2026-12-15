package com.interbus.ondaplayer.data

import android.content.Context
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Banco de fones do Onda, montado a partir do projeto AutoEq de Jaakko Pasanen (licença MIT,
 * texto em assets/AUTOEQ_LICENSE.txt), guardado em assets/fones.bin (gzip). Cada linha: nome|tipo|fonte da medição|48 valores em
 * décimos de dB da correção até a curva Harman (o neutro do app, a JM-1, sai disso em HeadphoneFit).
 * Fica dentro do app: funciona sem internet.
 */
object HeadphoneDb {
    class Entry(val name: String, val type: String, val source: String, val curve: FloatArray) {
        /** Chave salva nos ajustes: nome e tipo (o mesmo modelo pode ter versão in-ear e over-ear). */
        val key: String get() = "$name|$type"
        val typical: Boolean get() = name == TYPICAL
        val label: String get() = if (typical) "${typeLabel(type)} típico" else name
    }

    const val TYPICAL = "__tipico__"

    fun typeLabel(type: String) = when (type) { "in" -> "In-ear"; "over" -> "Over-ear"; "bud" -> "Earbud"; else -> type }

    @Volatile private var cache: List<Entry>? = null

    /**
     * O arquivo é gzip com extensão .bin: com .gz o empacotador do Android descompacta e renomeia
     * o asset sozinho. Se faltar ou vier estragado, a lista fica vazia em vez de derrubar o app.
     */
    suspend fun load(context: Context): List<Entry> = cache ?: withContext(Dispatchers.IO) {
        cache ?: runCatching { readAll(context) }.getOrElse { emptyList() }.also { if (it.isNotEmpty()) cache = it }
    }

    private fun readAll(context: Context): List<Entry> =
        GZIPInputStream(context.assets.open("fones.bin")).bufferedReader().useLines { seq ->
            seq.mapNotNull { line ->
                val p = line.split('|')
                if (p.size < 4) return@mapNotNull null
                val v = p[3].split(',').mapNotNull { it.toIntOrNull() }
                if (v.size != HeadphoneFit.POINTS) return@mapNotNull null
                Entry(p[0], p[1], p[2], FloatArray(v.size) { v[it] / 10f })
            }.toList()
        }

    fun find(all: List<Entry>, key: String): Entry? = if (key.isEmpty()) null else all.firstOrNull { it.key == key }

    /** Busca por palavras, sem ligar para maiúsculas e acentos: "sony xm4" acha "Sony WH-1000XM4". */
    fun search(all: List<Entry>, query: String, limit: Int = 150): List<Entry> {
        val words = norm(query).split(' ').filter { it.isNotBlank() }
        val real = all.filter { !it.typical }
        if (words.isEmpty()) return real.take(limit)
        return real.filter { e -> val n = norm(e.name); words.all { n.contains(it) } }.take(limit)
    }

    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

    /** Os 32 ganhos do EQ Pro para o par escolhido; roda fora da thread da tela. */
    suspend fun gains(mine: Entry, target: Entry?, amountPercent: Int): List<Float> = withContext(Dispatchers.Default) {
        val c = HeadphoneFit.curve(mine.curve, target?.curve, amountPercent.coerceIn(0, 100) / 100f)
        HeadphoneFit.fit(c).toList()
    }
}
