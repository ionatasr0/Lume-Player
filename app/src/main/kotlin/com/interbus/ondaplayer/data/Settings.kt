package com.interbus.ondaplayer.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * As abas da barra. O Início não pode ser desligado. Álbuns e Artistas saíram da barra: agora
 * são modos do próprio Início (Álbuns / Faixas / Artistas), e o Labs ganhou o lugar.
 */
enum class OndaTab(val key: String, val label: String) {
    Inicio("inicio", "Início"),
    Pastas("pastas", "Pastas"),
    Playlists("playlists", "Playlists"),
    Labs("labs", "Labs"),
    Albuns("albuns", "Álbuns"),
    Artistas("artistas", "Artistas");

    /** Só aparecem na barra com o Início simples ligado. */
    val simpleOnly: Boolean get() = this == Albuns || this == Artistas

    companion object {
        fun fromKey(k: String): OndaTab? = entries.firstOrNull { it.key == k }
    }
}

data class TabsConfig(
    val order: List<OndaTab> = OndaTab.entries.filterNot { it.simpleOnly },
    val hidden: Set<OndaTab> = emptySet(),
) {
    val visible: List<OndaTab> get() = order.filter { it == OndaTab.Inicio || it !in hidden }

    /** Abas da barra: no Início simples, Álbuns e Artistas entram logo depois do Início. */
    fun visibleFor(simple: Boolean): List<OndaTab> =
        if (!simple) visible
        else visible.toMutableList().apply { addAll(indexOf(OndaTab.Inicio) + 1, listOf(OndaTab.Albuns, OndaTab.Artistas)) }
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
    /** Slowed: velocidade e tom juntos, em % (ex.: 85 = 0,85×). */
    val slowed: Boolean = false,
    val slowSpeed: Int = 85,
    /** Reverb, 0 a 100. */
    val reverb: Int = 0,
    /** Surround 8D: o som gira em volta da cabeça. */
    val surround: Boolean = false,
    /** Modo diversão: 0 nenhum, 1 nightcore, 2 festa ao lado, 3 imersivo. */
    val funMode: Int = 0,
    /** Modo Pro: equalizador de 32 bandas (dB, de -12 a +12). */
    val proEq: Boolean = false,
    val proGains: List<Float> = List(32) { 0f },
    /** Equalização salva que está no Modo Pro agora ("" = curva solta, sem nome). */
    val proPreset: String = "",
    /** Reverb: sala (0 quarto … 100 catedral), abafamento (0 … 100) e pré-delay em ms. */
    val reverbSize: Int = 60,
    val reverbDamp: Int = 40,
    val reverbPreDelay: Int = 20,
    /** Surround 8D: velocidade do giro e intensidade, 0 a 100. */
    val surroundSpeed: Int = 35,
    val surroundDepth: Int = 100,
    /** Crossfeed para fone: 0 desligado, 1 suave, 2 médio, 3 forte. */
    val crossfeed: Int = 0,
    /** Volume noturno: 0 desligado, 1 leve, 2 forte. */
    val night: Int = 0,
    /** Retrô: 0 desligado, 1 vinil, 2 fita, 3 rádio AM. */
    val vintage: Int = 0,
    /** Largura estéreo em %: 0 mono, 100 normal, 200 bem aberto. */
    val width: Int = 100,
    /** Karaokê: tira a voz do centro. */
    val karaoke: Boolean = false,
    /** Tipo do reverb: 0 placa (estúdio), 1 salão de concerto. */
    val reverbType: Int = 0,
    /** Eco: quantidade 0 a 100, tempo em ms (60 a 800) e repetições 0 a 85. */
    val echo: Int = 0,
    val echoTime: Int = 320,
    val echoFeedback: Int = 35,
    /** Chorus, exciter e de-esser: 0 a 100. */
    val chorus: Int = 0,
    val exciter: Int = 0,
    val deEsser: Int = 0,
    /** Tom: grave e agudo em dB, de -12 a +12. */
    val toneBass: Int = 0,
    val toneTreble: Int = 0,
    /** Perfil de fone (AutoEq): o meu fone e o fone a imitar ("" = som neutro), chaves "nome|tipo", e a intensidade. */
    val hpMine: String = "",
    val hpTarget: String = "",
    val hpAmount: Int = 100,
    /** Neutro usado na última vez que a curva do fone foi calculada: "jm1" (atual) ou "harman" (antigo). */
    val hpNeutral: String = HP_NEUTRAL_JM1,
) {
    companion object {
        const val HP_NEUTRAL_JM1 = "jm1"
    }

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
        "Mais graves" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Mais médios" to listOf(-2f, -1f, 0f, 2f, 4f, 4f, 4f, 2f, 0f, -1f),
        "Mais agudos" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 3f, 4f, 5f),
        "Vocal" to listOf(-2f, -1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f),
        // Formas clássicas de equalizador, vistas de lado: V (graves e agudos em cima, médios embaixo),
        // U (a mesma ideia, mais larga e suave), M (dois picos, nos médios-graves e médios-agudos) e W.
        "V" to listOf(6f, 5f, 3f, 0f, -3f, -3f, 0f, 3f, 5f, 6f),
        "U" to listOf(4f, 4f, 3f, 1f, -1f, -1f, 0f, 2f, 3f, 4f),
        "M" to listOf(-3f, -1f, 3f, 4f, 1f, -1f, 1f, 4f, 3f, -2f),
        "W" to listOf(4f, 2f, -2f, -3f, 0f, 3f, 0f, -3f, 2f, 4f),
        // A curva JM-1 (o neutro do app) vista como EQ: a diferença Harman → JM-1 lida nas 10 bandas.
        "JM-1" to HeadphoneFit.let { fit ->
            frequencies.map { hz -> (fit.at(fit.JM1_FROM_HARMAN, hz.toDouble()) * 10f).roundToInt() / 10f }
        },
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

    /** Equalizações salvas pela pessoa (EQ de 10 bandas e Modo Pro). Ficam fora do LabsConfig: salvar uma não mexe no som. */
    private val _eqLibrary = MutableStateFlow(EqLibrary())
    val eqLibrary: StateFlow<EqLibrary> = _eqLibrary
    private val labsHandler by lazy { Handler(Looper.getMainLooper()) }
    private var labsDirty = false
    private val saveLabs = Runnable { flushLabs() }
    private val _tabs = MutableStateFlow(TabsConfig())
    val tabs: StateFlow<TabsConfig> = _tabs
    private val _lyrics = MutableStateFlow(LyricsConfig())
    val lyrics: StateFlow<LyricsConfig> = _lyrics

    /** Ajustes › Rede e privacidade. Desligado por padrão: nada sai do aparelho. */
    private val _network = MutableStateFlow(false)
    val network: StateFlow<Boolean> = _network
    /** Já respondeu à pergunta "Letras animadas online?". */
    private val _onlineAsked = MutableStateFlow(false)
    val onlineAsked: StateFlow<Boolean> = _onlineAsked

    /** Fim do timer de dormir (epoch ms) ou null. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt

    /** Tutorial de boas-vindas já visto. Falso na primeira abertura; "Ver o tutorial" em Ajustes volta a ligar. */
    private val _onboarded = MutableStateFlow(true)
    val onboarded: StateFlow<Boolean> = _onboarded
    fun setOnboarded(done: Boolean) {
        _onboarded.value = done
        if (ready) prefs.edit().putBoolean("onboarded_v1", done).apply()
    }

    private val _appearance = MutableStateFlow(AppearanceConfig())
    val appearance: StateFlow<AppearanceConfig> = _appearance
    private val _playback = MutableStateFlow(PlaybackConfig())
    val playback: StateFlow<PlaybackConfig> = _playback
    private val _library = MutableStateFlow(LibraryConfig())
    val library: StateFlow<LibraryConfig> = _library
    private val _lightMode = MutableStateFlow(LightMode.Auto)
    val lightMode: StateFlow<LightMode> = _lightMode

    /** Onda Vault trancado. Não é salvo: tranca de novo quando o app sai da tela. */
    private val _vaultLocked = MutableStateFlow(true)
    val vaultLocked: StateFlow<Boolean> = _vaultLocked

    /** Arquivo de preferências, para o backup. */
    const val PREFS = "onda_settings"

    /** Relê tudo do disco (depois de importar um backup). */
    @Synchronized
    fun reload(context: Context) {
        if (labsDirty) labsHandler.removeCallbacks(saveLabs)
        labsDirty = false
        ready = false
        init(context)
    }

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _onboarded.value = prefs.getBoolean("onboarded_v1", false)
        // A "Mini imersiva" é a nova capa padrão. Quem ficou com a "Imersiva" só porque era o padrão
        // antigo (o valor é gravado junto com qualquer ajuste de aparência) passa a ela uma vez;
        // depois disso a escolha da pessoa é respeitada.
        if (!prefs.getBoolean("cover_mini_migrated", false)) {
            val edit = prefs.edit().putBoolean("cover_mini_migrated", true)
            if (prefs.getString("look_player_cover", null) == "imersiva") edit.putString("look_player_cover", "mini")
            edit.apply()
        }
        // Faixas passou a ser a primeira opção do Início (uma vez só; depois vale a escolha do usuário).
        if (!prefs.getBoolean("home_faixas_migrated", false)) {
            prefs.edit().putBoolean("home_faixas_migrated", true).putString("look_home_view", "faixas").apply()
        }
        _appearance.value = AppearanceConfig(
            theme = ThemeChoice.fromKey(prefs.getString("look_theme", null)),
            blur = BlurLevel.fromKey(prefs.getString("look_blur", null)),
            animations = prefs.getBoolean("look_anim", true),
            welcome = prefs.getBoolean("look_welcome", false),
            name = prefs.getString("look_name", "").orEmpty(),
            playerCover = PlayerCoverStyle.fromKey(prefs.getString("look_player_cover", null)),
            retroSleeve = prefs.getBoolean("look_retro_sleeve", true),
            homeView = HomeView.fromKey(prefs.getString("look_home_view", null)),
            albumCols = prefs.getInt("look_cols_albums", 2).coerceIn(2, 4),
            trackCols = prefs.getInt("look_cols_tracks", 1).coerceIn(1, 4),
            artistCols = prefs.getInt("look_cols_artists", 3).coerceIn(2, 4),
            homeSort = HomeSort.fromKey(prefs.getString("look_home_sort", null)),
            homeSortDesc = prefs.getBoolean("look_home_desc", true),
            seekStyle = SeekStyle.fromKey(prefs.getString("look_seek", null)),
            homeStyle = HomeStyle.fromKey(prefs.getString("look_home_style", null)),
            shelfFavorites = prefs.getBoolean("look_shelf_favorites", true),
            shelfRecent = prefs.getBoolean("look_shelf_recent", true),
            shelfForgotten = prefs.getBoolean("look_shelf_forgotten", true),
            shelfTop = prefs.getBoolean("look_shelf_top", true),
            collectionCols = prefs.getInt("look_cols_collection", 1).coerceIn(1, 4),
            shelfAlbumCols = prefs.getInt("look_cols_shelf_albums", 3).coerceIn(2, 4),
        )
        _playback.value = PlaybackConfig(
            resume = prefs.getBoolean("play_resume", true),
            pauseOnDisconnect = prefs.getBoolean("play_noisy", true),
            fadeIn = prefs.getBoolean("play_fade_in", false),
            normalize = NormalizeMode.fromKey(prefs.getString("play_normalize", null)),
            defaultTimer = prefs.getInt("play_timer", 30),
            labsStartFlat = prefs.getBoolean("labs_start_flat", false),
            bitPerfect = prefs.getBoolean("play_bit_perfect", false),
        )
        _library.value = LibraryConfig(
            skipShort = prefs.getBoolean("lib_skip_short", true),
            whatsapp = prefs.getBoolean("lib_whatsapp", false),
            ignored = prefs.getStringSet("lib_ignored", emptySet()).orEmpty().toSet(),
            vault = prefs.getStringSet("lib_vault", emptySet()).orEmpty().toSet(),
            hideDuplicates = prefs.getBoolean("lib_hide_dupes", false),
            hiddenTracks = prefs.getStringSet("lib_hidden_tracks", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
        )
        _lightMode.value = LightMode.fromKey(prefs.getString("perf_light", null))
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
            slowed = prefs.getBoolean("fx_slowed", false),
            slowSpeed = prefs.getInt("fx_slow_speed", 85),
            reverb = prefs.getInt("fx_reverb", 0),
            surround = prefs.getBoolean("fx_surround", false),
            funMode = prefs.getInt("fx_fun", 0),
            proEq = prefs.getBoolean("pro_eq", false),
            proGains = prefs.getString("pro_gains", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 32 } ?: List(32) { 0f },
            proPreset = prefs.getString("pro_preset", "") ?: "",
            reverbSize = prefs.getInt("fx_rev_size", 60),
            reverbDamp = prefs.getInt("fx_rev_damp", 40),
            reverbPreDelay = prefs.getInt("fx_rev_pre", 20),
            surroundSpeed = prefs.getInt("fx_8d_speed", 35),
            surroundDepth = prefs.getInt("fx_8d_depth", 100),
            crossfeed = prefs.getInt("fx_crossfeed", 0),
            night = prefs.getInt("fx_night", 0),
            vintage = prefs.getInt("fx_vintage", 0),
            width = prefs.getInt("fx_width", 100),
            karaoke = prefs.getBoolean("fx_karaoke", false),
            reverbType = prefs.getInt("fx_rev_type", 0),
            echo = prefs.getInt("fx_echo", 0),
            echoTime = prefs.getInt("fx_echo_time", 320),
            echoFeedback = prefs.getInt("fx_echo_fb", 35),
            chorus = prefs.getInt("fx_chorus", 0),
            exciter = prefs.getInt("fx_exciter", 0),
            deEsser = prefs.getInt("fx_deesser", 0),
            toneBass = prefs.getInt("fx_tone_bass", 0),
            toneTreble = prefs.getInt("fx_tone_treble", 0),
            hpMine = prefs.getString("hp_mine", "") ?: "",
            hpTarget = prefs.getString("hp_target", "") ?: "",
            hpAmount = prefs.getInt("hp_amount", 100),
            // Perfis feitos antes da JM-1 não têm a chave: continuam como estavam até a pessoa atualizar.
            hpNeutral = prefs.getString("hp_neutral", null)
                ?: if (prefs.getString("hp_mine", "").isNullOrBlank()) LabsConfig.HP_NEUTRAL_JM1 else "harman",
        )
        // Ordem salva (abas que não existem mais são ignoradas) + as abas novas no fim.
        val saved = prefs.getString("tabs_order", null)?.split(',')?.mapNotNull { OndaTab.fromKey(it) }?.distinct().orEmpty()
        val order = (saved + OndaTab.entries).distinct().filterNot { it.simpleOnly }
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
        _eqLibrary.value = EqLibrary(
            simple = EqLibrary.decode(prefs.getString("eq_saved", null), 10),
            pro = EqLibrary.decode(prefs.getString("pro_saved", null), 32),
        )
        _network.value = prefs.getBoolean("network_allowed", false)
        _onlineAsked.value = prefs.getBoolean("lyrics_online_asked", false)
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
            .putString("look_player_cover", next.playerCover.key)
            .putBoolean("look_retro_sleeve", next.retroSleeve)
            .putString("look_home_view", next.homeView.key)
            .putInt("look_cols_albums", next.albumCols)
            .putInt("look_cols_tracks", next.trackCols)
            .putInt("look_cols_artists", next.artistCols)
            .putString("look_home_sort", next.homeSort.key)
            .putBoolean("look_home_desc", next.homeSortDesc)
            .putString("look_seek", next.seekStyle.key)
            .putString("look_home_style", next.homeStyle.key)
            .putBoolean("look_shelf_favorites", next.shelfFavorites)
            .putBoolean("look_shelf_recent", next.shelfRecent)
            .putBoolean("look_shelf_forgotten", next.shelfForgotten)
            .putBoolean("look_shelf_top", next.shelfTop)
            .putInt("look_cols_collection", next.collectionCols)
            .putInt("look_cols_shelf_albums", next.shelfAlbumCols)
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
            .putBoolean("play_bit_perfect", next.bitPerfect)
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
            .putBoolean("lib_hide_dupes", next.hideDuplicates)
            .putStringSet("lib_hidden_tracks", next.hiddenTracks.map { it.toString() }.toSet())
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

    fun answerOnlineLyrics(allow: Boolean) {
        _onlineAsked.value = true
        prefs.edit().putBoolean("lyrics_online_asked", true).apply()
        setNetworkAllowed(allow)
    }

    fun setNetworkAllowed(allowed: Boolean) {
        _network.value = allowed
        if (!ready) return
        prefs.edit().putBoolean("network_allowed", allowed).apply()
    }

    @Synchronized
    fun updateLabs(block: (LabsConfig) -> LabsConfig) {
        val previous = _labs.value
        val next = block(previous)
        if (next == previous) return
        _labs.value = next
        if (!ready) return
        labsDirty = true
        labsHandler.removeCallbacks(saveLabs)
        labsHandler.postDelayed(saveLabs, 250)
    }

    @Synchronized
    internal fun flushLabs() {
        if (!ready || !labsDirty) return
        labsHandler.removeCallbacks(saveLabs)
        labsDirty = false
        val next = _labs.value
        prefs.edit()
            .putBoolean("eq_enabled", next.eqEnabled)
            .putString("eq_preset", next.preset)
            .putString("eq_gains", next.gains.joinToString(","))
            .putInt("bass", next.bass)
            .putBoolean("fade_out", next.fadeOut)
            .putInt("fade_seconds", next.fadeSeconds)
            .putBoolean("skip_silence", next.skipSilence)
            .putBoolean("engine", next.engine)
            .putBoolean("fx_slowed", next.slowed)
            .putInt("fx_slow_speed", next.slowSpeed)
            .putInt("fx_reverb", next.reverb)
            .putBoolean("fx_surround", next.surround)
            .putInt("fx_fun", next.funMode)
            .putBoolean("pro_eq", next.proEq)
            .putString("pro_gains", next.proGains.joinToString(","))
            .putString("pro_preset", next.proPreset)
            .putInt("fx_rev_size", next.reverbSize)
            .putInt("fx_rev_damp", next.reverbDamp)
            .putInt("fx_rev_pre", next.reverbPreDelay)
            .putInt("fx_8d_speed", next.surroundSpeed)
            .putInt("fx_8d_depth", next.surroundDepth)
            .putInt("fx_crossfeed", next.crossfeed)
            .putInt("fx_night", next.night)
            .putInt("fx_vintage", next.vintage)
            .putInt("fx_width", next.width)
            .putBoolean("fx_karaoke", next.karaoke)
            .putInt("fx_rev_type", next.reverbType)
            .putInt("fx_echo", next.echo)
            .putInt("fx_echo_time", next.echoTime)
            .putInt("fx_echo_fb", next.echoFeedback)
            .putInt("fx_chorus", next.chorus)
            .putInt("fx_exciter", next.exciter)
            .putInt("fx_deesser", next.deEsser)
            .putInt("fx_tone_bass", next.toneBass)
            .putInt("fx_tone_treble", next.toneTreble)
            .putString("hp_mine", next.hpMine)
            .putString("hp_target", next.hpTarget)
            .putInt("hp_amount", next.hpAmount)
            .putString("hp_neutral", next.hpNeutral)
            .apply()
    }

    @Synchronized
    fun updateEqLibrary(block: (EqLibrary) -> EqLibrary) {
        val next = block(_eqLibrary.value)
        if (next == _eqLibrary.value) return
        _eqLibrary.value = next
        if (!ready) return
        prefs.edit()
            .putString("eq_saved", EqLibrary.encode(next.simple))
            .putString("pro_saved", EqLibrary.encode(next.pro))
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
