package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ln

/** As 5 abas da barra. O Início não pode ser desligado. */
enum class OndaTab(val key: String, val label: String) {
    Inicio("inicio", "Início"),
    Pastas("pastas", "Pastas"),
    Albuns("albuns", "Álbuns"),
    Artistas("artistas", "Artistas"),
    Playlists("playlists", "Playlists");

    companion object {
        fun fromKey(k: String): OndaTab? = entries.firstOrNull { it.key == k }
    }
}

data class TabsConfig(
    val order: List<OndaTab> = OndaTab.entries.toList(),
    val hidden: Set<OndaTab> = emptySet(),
) {
    val visible: List<OndaTab> get() = order.filter { it == OndaTab.Inicio || it !in hidden }
}

/** Ajustes do Onda Labs. As 10 bandas de referência são convertidas para as bandas do aparelho. */
data class LabsConfig(
    val eqEnabled: Boolean = true,
    val preset: String = "Plano",
    val gains: List<Float> = EqPresets.flat,
    val bass: Int = 0,
    val fadeOut: Boolean = false,
    val fadeSeconds: Int = 6,
    val skipSilence: Boolean = false,
    /** Motor Onda: FLAC decodificado em Kotlin e entregue ao AudioTrack (24 bits em float). */
    val engine: Boolean = true,
) {
    /** Ganho em dB numa frequência qualquer, interpolado em escala logarítmica. */
    fun gainAt(hz: Float): Float {
        val refs = EqPresets.frequencies
        if (hz <= refs.first()) return gains.first()
        if (hz >= refs.last()) return gains.last()
        for (i in 0 until refs.size - 1) {
            val a = refs[i]
            val b = refs[i + 1]
            if (hz in a..b) {
                val t = ((ln(hz) - ln(a)) / (ln(b) - ln(a)))
                return gains[i] + (gains[i + 1] - gains[i]) * t
            }
        }
        return 0f
    }
}

object EqPresets {
    val frequencies = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val labels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    val flat = List(10) { 0f }
    const val CUSTOM = "Personalizado"
    val all: Map<String, List<Float>> = linkedMapOf(
        "Plano" to flat,
        "Quente" to listOf(3f, 3f, 2f, 1f, 0f, -1f, -1f, 0f, 1f, 1f),
        "Graves" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Vocal" to listOf(-2f, -1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f),
        "Brilho" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 3f, 4f, 5f),
    )
    const val MAX_DB = 12f
}

/** Tamanho do texto das letras (todas as linhas do mesmo tamanho, para a rolagem não pular). */
enum class LyricsTextSize(val key: String, val label: String, val sp: Float) {
    Small("p", "Pequeno", 20f),
    Medium("m", "Médio", 24f),
    Large("g", "Grande", 28f);

    companion object {
        fun fromKey(k: String?): LyricsTextSize = entries.firstOrNull { it.key == k } ?: Medium
    }
}

/** Ajustes › Letras. */
data class LyricsConfig(
    /** Letra acompanha a música. Desligado: texto fixo, sem ler a posição do player. */
    val synced: Boolean = true,
    /** Palavra por palavra quando a letra tiver tempo por palavra; senão, linha por linha. */
    val wordByWord: Boolean = true,
    val glow: Boolean = true,
    val textSize: LyricsTextSize = LyricsTextSize.Medium,
    /** Onde buscar, nesta ordem. */
    val useFiles: Boolean = true,
    val useEmbedded: Boolean = true,
    val useOnline: Boolean = true,
    /** Guarda no aparelho as letras que vieram da internet. */
    val saveOffline: Boolean = true,
) {
    /** Muda quando muda DE ONDE a letra vem (aí vale buscar de novo). */
    val sourcesKey: String get() = "$useFiles$useEmbedded$useOnline"
}

object OndaSettings {
    private lateinit var prefs: SharedPreferences
    private var ready = false
    private val _labs = MutableStateFlow(LabsConfig())
    val labs: StateFlow<LabsConfig> = _labs
    private val _tabs = MutableStateFlow(TabsConfig())
    val tabs: StateFlow<TabsConfig> = _tabs
    private val _lyrics = MutableStateFlow(LyricsConfig())
    val lyrics: StateFlow<LyricsConfig> = _lyrics

    /** Ajustes › Rede e privacidade. Desligado por padrão: nada sai do aparelho. */
    private val _network = MutableStateFlow(false)
    val network: StateFlow<Boolean> = _network

    /** Fim do timer de dormir (epoch ms) ou null. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        prefs = context.applicationContext.getSharedPreferences("onda_settings", Context.MODE_PRIVATE)
        val gains = prefs.getString("eq_gains", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 10 } ?: EqPresets.flat
        _labs.value = LabsConfig(
            eqEnabled = prefs.getBoolean("eq_enabled", true),
            preset = prefs.getString("eq_preset", "Plano") ?: "Plano",
            gains = gains,
            bass = prefs.getInt("bass", 0),
            fadeOut = prefs.getBoolean("fade_out", false),
            fadeSeconds = prefs.getInt("fade_seconds", 6),
            skipSilence = prefs.getBoolean("skip_silence", false),
            engine = prefs.getBoolean("engine", true),
        )
        val order = prefs.getString("tabs_order", null)?.split(',')?.mapNotNull { OndaTab.fromKey(it) }
            ?.takeIf { it.toSet() == OndaTab.entries.toSet() } ?: OndaTab.entries.toList()
        val hidden = prefs.getString("tabs_hidden", "")!!.split(',').mapNotNull { OndaTab.fromKey(it) }.toSet() - OndaTab.Inicio
        _tabs.value = TabsConfig(order, hidden)
        _lyrics.value = LyricsConfig(
            synced = prefs.getBoolean("lyrics_synced", true),
            wordByWord = prefs.getBoolean("lyrics_word", true),
            glow = prefs.getBoolean("lyrics_glow", true),
            textSize = LyricsTextSize.fromKey(prefs.getString("lyrics_size", null)),
            useFiles = prefs.getBoolean("lyrics_src_files", true),
            useEmbedded = prefs.getBoolean("lyrics_src_embedded", true),
            useOnline = prefs.getBoolean("lyrics_src_online", true),
            saveOffline = prefs.getBoolean("lyrics_save", true),
        )
        _network.value = prefs.getBoolean("network_allowed", false)
        ready = true
    }

    fun updateLyrics(block: (LyricsConfig) -> LyricsConfig) {
        val next = block(_lyrics.value)
        _lyrics.value = next
        if (!ready) return
        prefs.edit()
            .putBoolean("lyrics_synced", next.synced)
            .putBoolean("lyrics_word", next.wordByWord)
            .putBoolean("lyrics_glow", next.glow)
            .putString("lyrics_size", next.textSize.key)
            .putBoolean("lyrics_src_files", next.useFiles)
            .putBoolean("lyrics_src_embedded", next.useEmbedded)
            .putBoolean("lyrics_src_online", next.useOnline)
            .putBoolean("lyrics_save", next.saveOffline)
            .apply()
    }

    fun setNetworkAllowed(allowed: Boolean) {
        _network.value = allowed
        if (!ready) return
        prefs.edit().putBoolean("network_allowed", allowed).apply()
    }

    fun updateLabs(block: (LabsConfig) -> LabsConfig) {
        val next = block(_labs.value)
        _labs.value = next
        if (!ready) return
        prefs.edit()
            .putBoolean("eq_enabled", next.eqEnabled)
            .putString("eq_preset", next.preset)
            .putString("eq_gains", next.gains.joinToString(","))
            .putInt("bass", next.bass)
            .putBoolean("fade_out", next.fadeOut)
            .putInt("fade_seconds", next.fadeSeconds)
            .putBoolean("skip_silence", next.skipSilence)
            .putBoolean("engine", next.engine)
            .apply()
    }

    fun updateTabs(block: (TabsConfig) -> TabsConfig) {
        val next = block(_tabs.value).let { it.copy(hidden = it.hidden - OndaTab.Inicio) }
        _tabs.value = next
        if (!ready) return
        prefs.edit()
            .putString("tabs_order", next.order.joinToString(",") { it.key })
            .putString("tabs_hidden", next.hidden.joinToString(",") { it.key })
            .apply()
    }

    fun setSleepTimer(minutes: Int?) {
        _sleepAt.value = minutes?.let { System.currentTimeMillis() + it * 60_000L }
    }
}
