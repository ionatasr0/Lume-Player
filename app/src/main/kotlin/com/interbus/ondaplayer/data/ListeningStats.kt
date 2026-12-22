package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Tempo ouvido e quantas vezes tocou de verdade (30 s ou metade da faixa, o que vier antes). */
data class Heard(val ms: Long = 0L, val plays: Int = 0) {
    operator fun plus(o: Heard) = Heard(ms + o.ms, plays + o.plays)
}

/**
 * Relógio da escuta, sem nada do Android: recebe "o que toca agora" e devolve quanto a faixa anterior
 * tocou desde o último aviso. Conta tempo de parede com a música andando; pausa e pulo não contam.
 */
class ListenClock {
    private var at = 0L
    private var id: Long? = null
    private var key: String? = null
    private var duration = 0L
    private var running = false
    private var heardInItem = 0L
    private var counted = false

    class Tick(val id: Long, val heard: Heard)

    fun update(now: Long, newId: Long?, newKey: String?, durationMs: Long, playing: Boolean): Tick? {
        val last = id
        var out: Tick? = null
        if (running && last != null) {
            // Um aviso chega no máximo a cada 30 s; muito mais que isso é o aparelho dormindo.
            val dt = (now - at).coerceIn(0L, MAX_GAP_MS)
            heardInItem += dt
            var plays = 0
            if (!counted && heardInItem >= countAfter()) { counted = true; plays = 1 }
            // Repetindo a mesma faixa: cada volta completa abre uma contagem nova.
            if (counted && duration > 0 && heardInItem >= duration) { heardInItem -= duration; counted = false }
            if (dt > 0 || plays > 0) out = Tick(last, Heard(dt, plays))
        }
        if (newKey != key) { heardInItem = 0L; counted = false }
        at = now; id = newId; key = newKey; duration = durationMs; running = playing
        return out
    }

    private fun countAfter() = if (duration > 0) minOf(30_000L, duration / 2) else 30_000L

    private companion object { const val MAX_GAP_MS = 90_000L }
}

/**
 * Consumo de música: por dia, quanto cada faixa tocou. Fica só no aparelho, num registro por mês,
 * para gravar pouco de cada vez. Chamar [sync] sempre da thread principal.
 */
object ListeningStats {
    const val PREFS = "onda_stats"
    private const val MONTH = "m-"

    private var prefs: SharedPreferences? = null
    private val clock = ListenClock()
    private var month: YearMonth = YearMonth.now()
    /** Mês atual: dia do mês → faixa → escuta. */
    private var days = HashMap<Int, HashMap<Long, Heard>>()
    private var lastWrite = 0L
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "onda-escuta").apply { isDaemon = true } }

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        month = YearMonth.now()
        days = parse(p.getString(MONTH + month, null))
    }

    @Synchronized
    fun reload(context: Context) {
        flush()
        prefs = null
        init(context)
    }

    /** O que está tocando agora. [save] grava já (pausa, troca de faixa, fim do serviço). */
    @Synchronized
    fun sync(id: Long?, key: String?, durationMs: Long, playing: Boolean, save: Boolean = false) {
        if (prefs == null) return
        val now = SystemClock.elapsedRealtime()
        val tick = clock.update(now, id, key, durationMs, playing)
        if (tick != null) {
            val today = LocalDate.now()
            val current = YearMonth.from(today)
            if (current != month) {
                write()
                month = current
                days = parse(prefs?.getString(MONTH + month, null))
            }
            val day = days.getOrPut(today.dayOfMonth) { HashMap() }
            day[tick.id] = (day[tick.id] ?: Heard()) + tick.heard
        }
        if (tick != null && (save || now - lastWrite >= 60_000L)) {
            lastWrite = now
            write()
        }
    }

    /** Todos os dias guardados. Lê do disco: chamar fora da thread principal. */
    fun all(): Map<LocalDate, Map<Long, Heard>> {
        val p = prefs ?: return emptyMap()
        flush()
        val out = java.util.TreeMap<LocalDate, Map<Long, Heard>>()
        for ((k, v) in p.all) {
            if (!k.startsWith(MONTH) || v !is String) continue
            val m = runCatching { YearMonth.parse(k.removePrefix(MONTH)) }.getOrNull() ?: continue
            parse(v).forEach { (d, tracks) -> runCatching { out[m.atDay(d)] = tracks } }
        }
        return out
    }

    @Synchronized
    fun clear() {
        days = HashMap()
        val p = prefs ?: return
        writer.execute { p.edit().clear().apply() }
    }

    fun flush() {
        synchronized(this) { write() }
        runCatching { writer.submit {}.get(2, TimeUnit.SECONDS) }
    }

    private fun write() {
        val p = prefs ?: return
        if (days.isEmpty()) return
        // Cópia na hora; montar o texto e gravar fica com o outro fio.
        val copy = days.mapValues { HashMap(it.value) }
        val name = MONTH + month
        writer.execute {
            val root = JSONObject()
            copy.forEach { (d, tracks) ->
                val o = JSONObject()
                tracks.forEach { (id, h) -> o.put(id.toString(), "${h.ms},${h.plays}") }
                root.put(d.toString(), o)
            }
            p.edit().putString(name, root.toString()).apply()
        }
    }

    private fun parse(text: String?): HashMap<Int, HashMap<Long, Heard>> {
        val out = HashMap<Int, HashMap<Long, Heard>>()
        if (text.isNullOrEmpty()) return out
        runCatching {
            val root = JSONObject(text)
            root.keys().forEach { d ->
                val day = d.toIntOrNull() ?: return@forEach
                val o = root.optJSONObject(d) ?: return@forEach
                val tracks = HashMap<Long, Heard>()
                o.keys().forEach { id ->
                    val parts = o.optString(id).split(',')
                    val ms = parts.getOrNull(0)?.toLongOrNull()
                    if (ms != null) id.toLongOrNull()?.let { tracks[it] = Heard(ms, parts.getOrNull(1)?.toIntOrNull() ?: 0) }
                }
                out[day] = tracks
            }
        }
        return out
    }
}
