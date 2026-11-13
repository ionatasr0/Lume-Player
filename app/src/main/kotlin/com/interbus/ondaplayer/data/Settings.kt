package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ln
import org.json.JSONArray
import org.json.JSONObject

/**
 * As abas do Onda Max: streaming primeiro, e o que é do aparelho num lugar só.
 * O Início não pode ser desligado. (Chaves antigas — online, pastas, álbuns… — são ignoradas.)
 */
enum class OndaTab(val key: String, val label: String) {
    Inicio("max_inicio", "Início"),
    Buscar("max_buscar", "Buscar"),
    Biblioteca("max_biblioteca", "Biblioteca"),
    Aparelho("max_aparelho", "Aparelho");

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
    val eqLocked: Boolean = false,
    val bitPerfect: Boolean = false,
    val speed: Float = 1f,
    val reverb: ReverbSettings = ReverbSettings(),
    val crossfeed: CrossfeedSettings = CrossfeedSettings(),
    val fadeOut: Boolean = false,
    val fadeSeconds: Int = 6,
    val skipSilence: Boolean = false,
    /** Motor Onda: FLAC decodificado em Kotlin e entregue ao AudioTrack (24 bits em float). */
    val engine: Boolean = true,
) {
    val frequencies: List<Float> get() = EqPresets.frequenciesFor(gains.size)

    /** Ganho em dB numa frequência qualquer, interpolado em escala logarítmica. */
    fun gainAt(hz: Float): Float {
        val refs = frequencies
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
    fun frequenciesFor(bands: Int): List<Float> = when (bands) {
        15 -> listOf(25f,40f,63f,100f,160f,250f,400f,630f,1000f,1600f,2500f,4000f,6300f,10000f,16000f)
        31 -> listOf(20f,25f,31.5f,40f,50f,63f,80f,100f,125f,160f,200f,250f,315f,400f,500f,630f,800f,1000f,1250f,1600f,2000f,2500f,3150f,4000f,5000f,6300f,8000f,10000f,12500f,16000f,20000f)
        else -> frequencies
    }
    fun convert(gains: List<Float>, bands: Int): List<Float> {
        val curve = LabsConfig(gains = gains)
        return frequenciesFor(bands).map { curve.gainAt(it) }
    }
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
    /** Onde buscar a letra das músicas do aparelho, nesta ordem. O streaming sempre usa o LRCLIB. */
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

    /**
     * O Onda Max é streaming: a rede está sempre liberada (no Onda Player ela é uma chave
     * em Rede e privacidade). Fica aqui para o código de letras ser o mesmo nos dois apps.
     */
    val network: StateFlow<Boolean> = MutableStateFlow(true)

    /** Sem efeito no Max (a rede está sempre ligada); existe para as telas de letras serem as mesmas. */
    @Suppress("UNUSED_PARAMETER")
    fun setNetworkAllowed(allowed: Boolean) = Unit

    private val _presets = MutableStateFlow<Map<String, List<Float>>>(emptyMap())
    val presets: StateFlow<Map<String, List<Float>>> = _presets
    private val _spatialPresets=MutableStateFlow<Map<String,SpatialPreset>>(emptyMap())
    val spatialPresets: StateFlow<Map<String,SpatialPreset>> = _spatialPresets
    fun saveSpatialPreset(name:String,previous:String?=null) {
        val n=name.trim().take(60)
        if(n.isEmpty()) return
        val value=previous?.let{_spatialPresets.value[it]} ?: SpatialPreset(_labs.value.reverb,_labs.value.crossfeed)
        _spatialPresets.value=(_spatialPresets.value-listOfNotNull(previous))+(n to value)
        persistSpatialPresets()
    }
    fun deleteSpatialPreset(name:String) {_spatialPresets.value=_spatialPresets.value-name;persistSpatialPresets()}
    private fun persistSpatialPresets() {
        if(ready) prefs.edit().putString("spatial_presets",JSONObject().apply{_spatialPresets.value.forEach{(name,value)->put(name,SpatialPresetCodec.encode(value))}}.toString()).apply()
    }

    private val undo = ArrayDeque<Triple<String,List<Float>,Int>>()
    private val redo = ArrayDeque<Triple<String,List<Float>,Int>>()
    private var gesture: Triple<String,List<Float>,Int>? = null
    private val _history = MutableStateFlow(false to false)
    val history: StateFlow<Pair<Boolean,Boolean>> = _history

    fun beginEqEdit() { if(gesture == null) gesture = _labs.value.let { Triple(it.preset, it.gains, it.bass) } }
    fun endEqEdit(cancel: Boolean = false) {
        val before = gesture ?: return
        gesture = null
        if (cancel) updateLabs { it.copy(preset = before.first, gains = before.second, bass = before.third) }
        else if (before.second != _labs.value.gains || before.third != _labs.value.bass) { undo.addLast(before); redo.clear(); trimHistory() }
    }
    private fun trimHistory() { while (undo.size > 50) undo.removeFirst(); _history.value = undo.isNotEmpty() to redo.isNotEmpty() }
    fun editEq(name: String, gains: List<Float>, bass: Int = _labs.value.bass) {
        if (gesture == null && (_labs.value.gains != gains || _labs.value.bass != bass)) {
            undo.addLast(_labs.value.let { Triple(it.preset, it.gains, it.bass) }); redo.clear(); trimHistory()
        }
        updateLabs { it.copy(preset = name, gains = gains, bass = bass) }
    }
    fun undoEq() {
        if (undo.isEmpty()) return
        redo.addLast(_labs.value.let { Triple(it.preset, it.gains, it.bass) })
        val v = undo.removeLast(); updateLabs { it.copy(preset = v.first, gains = v.second, bass = v.third) }; trimHistory()
    }
    fun redoEq() {
        if (redo.isEmpty()) return
        undo.addLast(_labs.value.let { Triple(it.preset, it.gains, it.bass) })
        val v = redo.removeLast(); updateLabs { it.copy(preset = v.first, gains = v.second, bass = v.third) }; trimHistory()
    }
    fun savePreset(name: String, previous: String? = null) {
        val n = name.trim().take(60)
        if (n.isEmpty() || n in EqPresets.all || n == EqPresets.CUSTOM) return
        _presets.value = (_presets.value - listOfNotNull(previous)) + (n to _labs.value.gains.toList())
        persistPresets(); updateLabs { it.copy(preset = n) }
    }
    fun deletePreset(name: String) { _presets.value = _presets.value - name; persistPresets(); updateLabs { it.copy(preset = EqPresets.CUSTOM) } }
    private fun persistPresets() {
        if (ready) prefs.edit().putString("user_presets", JSONObject().apply {
            _presets.value.forEach { (name, gains) -> put(name, JSONArray(gains)) }
        }.toString()).apply()
    }

    /** Fim do timer de dormir (epoch ms) ou null. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt

    private val _appearance = MutableStateFlow(AppearanceConfig())
    val appearance: StateFlow<AppearanceConfig> = _appearance
    private val _playback = MutableStateFlow(PlaybackConfig())
    val playback: StateFlow<PlaybackConfig> = _playback
    private val _library = MutableStateFlow(LibraryConfig())
    val library: StateFlow<LibraryConfig> = _library
    private val _lightMode = MutableStateFlow(LightMode.Auto)
    val lightMode: StateFlow<LightMode> = _lightMode
    private val _online = MutableStateFlow(OnlineConfig())
    val online: StateFlow<OnlineConfig> = _online

    /** Onda Vault trancado. Não é salvo: tranca de novo quando o app sai da tela. */
    private val _vaultLocked = MutableStateFlow(true)
    val vaultLocked: StateFlow<Boolean> = _vaultLocked

    /** Arquivo de preferências, para o backup. */
    const val PREFS = "onda_settings"

    /** Relê tudo do disco (depois de importar um backup). */
    @Synchronized
    fun reload(context: Context) {
        ready = false
        init(context)
    }

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _appearance.value = AppearanceConfig(
            theme = ThemeChoice.fromKey(prefs.getString("look_theme", null)),
            blur = BlurLevel.fromKey(prefs.getString("look_blur", null)),
            animations = prefs.getBoolean("look_anim", true),
            welcome = prefs.getBoolean("look_welcome", false),
            name = prefs.getString("look_name", "").orEmpty(),
        )
        _playback.value = PlaybackConfig(
            resume = prefs.getBoolean("play_resume", true),
            pauseOnDisconnect = prefs.getBoolean("play_noisy", true),
            fadeIn = prefs.getBoolean("play_fade_in", false),
            normalize = NormalizeMode.fromKey(prefs.getString("play_normalize", null)),
            defaultTimer = prefs.getInt("play_timer", 30),
            labsStartFlat = prefs.getBoolean("labs_start_flat", false),
        )
        _library.value = LibraryConfig(
            skipShort = prefs.getBoolean("lib_skip_short", true),
            whatsapp = prefs.getBoolean("lib_whatsapp", false),
            ignored = prefs.getStringSet("lib_ignored", emptySet()).orEmpty().toSet(),
            vault = prefs.getStringSet("lib_vault", emptySet()).orEmpty().toSet(),
        )
        _lightMode.value = LightMode.fromKey(prefs.getString("perf_light", null))
        _online.value = OnlineConfig(
            wifiQuality = StreamQuality.fromKey(prefs.getString("online_wifi_quality", null)),
            mobileQuality = StreamQuality.fromKey(prefs.getString("online_mobile_quality", null)),
            historyPaused = prefs.getBoolean("online_history_paused", false),
        )
        val gains = prefs.getString("eq_gains", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size in listOf(10,15,31) && it.all(Float::isFinite) } ?: EqPresets.flat
        val spatial=runCatching {SpatialPresetCodec.decode(JSONObject(prefs.getString("spatial_config","{}") ?: "{}"))}.getOrDefault(SpatialPreset(ReverbSettings(),CrossfeedSettings()))
        runCatching {
            val stored=JSONObject(prefs.getString("spatial_presets","{}") ?: "{}")
            _spatialPresets.value=stored.keys().asSequence().mapNotNull { name->stored.optJSONObject(name)?.let{name to SpatialPresetCodec.decode(it)} }.toMap()
        }
        _labs.value = LabsConfig(
            reverb=spatial.reverb,crossfeed=spatial.crossfeed,
            eqEnabled = prefs.getBoolean("eq_enabled", true),
            preset = prefs.getString("eq_preset", "Plano") ?: "Plano",
            gains = gains.map { it.coerceIn(-12f,12f) },
            eqLocked = prefs.getBoolean("eq_locked", false),
            bitPerfect = prefs.getBoolean("bit_perfect", false),
            speed = com.interbus.ondaplayer.engine.PlaybackSpeed.sanitize(prefs.getFloat("speed", 1f)),
            bass = prefs.getInt("bass", 0),
            fadeOut = prefs.getBoolean("fade_out", false),
            fadeSeconds = prefs.getInt("fade_seconds", 6),
            skipSilence = prefs.getBoolean("skip_silence", false),
            engine = prefs.getBoolean("engine", true),
        )
        runCatching {
            val json = JSONObject(prefs.getString("user_presets", "{}") ?: "{}")
            _presets.value = json.keys().asSequence().mapNotNull { name ->
                val a = json.optJSONArray(name) ?: return@mapNotNull null
                if (a.length() !in listOf(10,15,31)) return@mapNotNull null
                val v = List(a.length()) { a.optDouble(it, 0.0).toFloat().let { if (it.isFinite()) it.coerceIn(-12f,12f) else 0f } }
                name to v
            }.toMap()
        }
        // Abas novas (como Online) entram no fim da ordem já escolhida pelo usuário.
        val saved = prefs.getString("tabs_order", null)?.split(',')?.mapNotNull { OndaTab.fromKey(it) }?.distinct().orEmpty()
        val order = if (saved.isEmpty()) OndaTab.entries.toList() else saved + OndaTab.entries.filter { it !in saved }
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
        // Audio Lab › "Ao abrir o app: sempre Plano". Só na memória: o último preset continua salvo.
        if (_playback.value.labsStartFlat) {
            _labs.value = _labs.value.copy(preset = "Plano", gains = EqPresets.flat, bass = 0)
        }
        ready = true
    }

    fun updateAppearance(block: (AppearanceConfig) -> AppearanceConfig) {
        val next = block(_appearance.value)
        _appearance.value = next
        if (!ready) return
        prefs.edit()
            .putString("look_theme", next.theme.key)
            .putString("look_blur", next.blur.key)
            .putBoolean("look_anim", next.animations)
            .putBoolean("look_welcome", next.welcome)
            .putString("look_name", next.name)
            .apply()
    }

    fun updatePlayback(block: (PlaybackConfig) -> PlaybackConfig) {
        val next = block(_playback.value)
        _playback.value = next
        if (!ready) return
        prefs.edit()
            .putBoolean("play_resume", next.resume)
            .putBoolean("play_noisy", next.pauseOnDisconnect)
            .putBoolean("play_fade_in", next.fadeIn)
            .putString("play_normalize", next.normalize.key)
            .putInt("play_timer", next.defaultTimer)
            .putBoolean("labs_start_flat", next.labsStartFlat)
            .apply()
    }

    fun updateLibrary(block: (LibraryConfig) -> LibraryConfig) {
        val next = block(_library.value)
        _library.value = next
        LibraryRepository.refilter()
        if (!ready) return
        prefs.edit()
            .putBoolean("lib_skip_short", next.skipShort)
            .putBoolean("lib_whatsapp", next.whatsapp)
            .putStringSet("lib_ignored", next.ignored)
            .putStringSet("lib_vault", next.vault)
            .apply()
    }

    fun updateOnline(block: (OnlineConfig) -> OnlineConfig) {
        val next = block(_online.value)
        _online.value = next
        if (!ready) return
        prefs.edit()
            .putString("online_wifi_quality", next.wifiQuality.key)
            .putString("online_mobile_quality", next.mobileQuality.key)
            .putBoolean("online_history_paused", next.historyPaused)
            .apply()
    }

    fun setLightMode(mode: LightMode) {
        _lightMode.value = mode
        if (!ready) return
        prefs.edit().putString("perf_light", mode.key).apply()
    }

    fun setVaultLocked(locked: Boolean) {
        if (_vaultLocked.value == locked) return
        _vaultLocked.value = locked
        LibraryRepository.refilter()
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

    fun updateLabs(block: (LabsConfig) -> LabsConfig) {
        val raw = block(_labs.value)
        val next = raw.copy(gains = raw.gains.takeIf { it.size in listOf(10,15,31) }?.map { if(it.isFinite()) it.coerceIn(-12f,12f) else 0f } ?: EqPresets.flat,
            reverb=raw.reverb.normalized(),crossfeed=raw.crossfeed.normalized(),
            bass = raw.bass.coerceIn(0,1000), speed = com.interbus.ondaplayer.engine.PlaybackSpeed.sanitize(raw.speed))
        _labs.value = next
        if (!ready) return
        prefs.edit()
            .putBoolean("eq_enabled", next.eqEnabled)
            .putBoolean("eq_locked", next.eqLocked)
            .putBoolean("bit_perfect", next.bitPerfect)
            .putFloat("speed", next.speed)
            .putString("spatial_config",SpatialPresetCodec.encode(SpatialPreset(next.reverb,next.crossfeed)).toString())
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

