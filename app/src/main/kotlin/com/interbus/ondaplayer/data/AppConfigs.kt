package com.interbus.ondaplayer.data

/**
 * Ajustes › Aparência › Tema. Nos quatro primeiros o destaque é o verde do Onda;
 * o Retrô troca o destaque (ferrugem), as cores (branco café) e as fontes (Shrikhand e Space Mono).
 */
enum class ThemeChoice(val key: String, val label: String) {
    Grafite("grafite", "Grafite"),
    Amoled("amoled", "Preto AMOLED"),
    Lodo("lodo", "Verde lodo"),
    Claro("claro", "Claro"),
    Retro("retro", "Retrô"),
    /** Vidro: cartões e barras translúcidos sobre um fundo com luzes, borda fina de luz e a "lágrima" em 3 peças. */
    Glass("glass", "Glass"),
    GlassClaro("glass_claro", "Glass claro");

    companion object {
        fun fromKey(k: String?): ThemeChoice = entries.firstOrNull { it.key == k } ?: Grafite
    }
}

/** Intensidade do desfoque da capa no fundo do player, do álbum e da fila. */
enum class BlurLevel(val key: String, val label: String, val factor: Float) {
    Off("off", "Sem blur", 0f),
    Leve("leve", "Leve", 0.45f),
    Medio("medio", "Médio", 1f),
    Forte("forte", "Forte", 1.6f);

    companion object {
        fun fromKey(k: String?): BlurLevel = entries.firstOrNull { it.key == k } ?: Medio
    }
}

/** Como a capa aparece no player (tela em pé, temas que não são o Retrô). */
enum class PlayerCoverStyle(val key: String, val label: String) {
    /** Capa de ponta a ponta, mais baixa que a Imersiva, dissolvendo no fundo (padrão). */
    Mini("mini", "Mini imersiva"),
    /** Capa quadrada inteira, sem cortes, por cima do fundo borrado. */
    Classica("classica", "Clássica");
    // A "Imersiva" saiu do app: quem tinha ela salva cai na Mini imersiva (o fromKey abaixo).

    companion object {
        fun fromKey(k: String?): PlayerCoverStyle = entries.firstOrNull { it.key == k } ?: Mini
    }
}

/** Barra de tempo do player: a simples (fio com bolinha) ou a ondinha (forma tirada do áudio). */
enum class SeekStyle(val key: String, val label: String) {
    Simples("simples", "Simples"),
    Ondinha("ondinha", "Ondinha");

    companion object {
        fun fromKey(k: String?): SeekStyle = entries.firstOrNull { it.key == k } ?: Simples
    }
}

/** O que a parede do Início mostra. */
enum class HomeView(val key: String, val label: String) {
    Faixas("faixas", "Faixas"),
    Albuns("albuns", "Álbuns"),
    Artistas("artistas", "Artistas");

    companion object {
        fun fromKey(k: String?): HomeView = entries.firstOrNull { it.key == k } ?: Faixas
    }
}

/** Ordem do Início (botão "Organizar"). */
enum class HomeSort(val key: String, val label: String) {
    Nome("az", "Nome"),
    Recentes("recentes", "Recentes"),
    Ano("ano", "Ano");

    companion object {
        fun fromKey(k: String?): HomeSort = entries.firstOrNull { it.key == k } ?: Recentes
    }
}

/** Jeito do Início: o de sempre ou a coleção em estantes. */
enum class HomeStyle(val key: String, val label: String) {
    Padrao("padrao", "Padrão"),
    Estantes("estantes", "Estantes");

    companion object {
        fun fromKey(k: String?): HomeStyle = entries.firstOrNull { it.key == k } ?: Padrao
    }
}

/** Ajustes › Aparência. */
data class AppearanceConfig(
    val theme: ThemeChoice = ThemeChoice.Grafite,
    val blur: BlurLevel = BlurLevel.Medio,
    /** Itens entrando em cascata ao abrir as telas. */
    val animations: Boolean = true,
    /** Saudação no topo do Início. */
    val welcome: Boolean = false,
    val name: String = "",
    /** Capa no player: mini imersiva (padrão), clássica (capa inteira) ou imersiva. */
    val playerCover: PlayerCoverStyle = PlayerCoverStyle.Mini,
    /** No Retrô: capa em encarte (com borda e sombra) ou do jeito padrão, de ponta a ponta. */
    val retroSleeve: Boolean = true,
    /** Início: álbuns (grade), faixas (lista) ou artistas. */
    val homeView: HomeView = HomeView.Faixas,
    /** Quantos por linha no Início (em pé), botão "Organizar". Álbuns e artistas: 2 a 4; faixas: 1 (lista) a 4. */
    val albumCols: Int = 2,
    val trackCols: Int = 1,
    val artistCols: Int = 3,
    val homeSort: HomeSort = HomeSort.Recentes,
    /** Ordem decrescente (Z→A, mais novo primeiro). */
    val homeSortDesc: Boolean = true,
    val homeStyle: HomeStyle = HomeStyle.Padrao,
    /** Seções da aba Álbuns das Estantes: o usuário liga e desliga. */
    val shelfFavorites: Boolean = true,
    val shelfRecent: Boolean = true,
    val shelfForgotten: Boolean = true,
    val shelfTop: Boolean = true,
    /** Álbuns por linha nas Estantes (faixas e artistas usam os mesmos do resto do app). */
    val shelfAlbumCols: Int = 3,
    /** Faixas por linha dentro de pastas e playlists: 1 (lista) a 4. */
    val collectionCols: Int = 1,
    /** Barra de tempo do player. A simples é o padrão (a antiga, que o pessoal preferia). */
    val seekStyle: SeekStyle = SeekStyle.Simples,
) {
    /** No estilo Padrão, Álbuns e Artistas ganham abas próprias na barra. */
    val barLibrary: Boolean get() = homeStyle == HomeStyle.Padrao

    fun colsFor(v: HomeView): Int = when (v) {
        HomeView.Albuns -> albumCols
        HomeView.Faixas -> trackCols
        HomeView.Artistas -> artistCols
    }
}

/** Normalização de volume pelas tags ReplayGain. */
enum class NormalizeMode(val key: String, val label: String) {
    Off("off", "Desligada"),
    Track("track", "Por música"),
    Album("album", "Por álbum");

    companion object {
        fun fromKey(k: String?): NormalizeMode = entries.firstOrNull { it.key == k } ?: Track
    }
}

/** Ajustes › Reprodução. O fade de saída e os segundos continuam no [LabsConfig]. */
data class PlaybackConfig(
    /** Ao abrir o app, devolve a última fila parada na mesma música. */
    val resume: Boolean = true,
    /** Pausa quando o fone desconecta. */
    val pauseOnDisconnect: Boolean = true,
    /** A música começa baixinho e sobe (mesmos segundos do fade de saída). */
    val fadeIn: Boolean = false,
    val normalize: NormalizeMode = NormalizeMode.Track,
    /** Opção destacada no timer para dormir do player. */
    val defaultTimer: Int = 30,
    /** Audio Lab: ao abrir o app, volta para o preset Plano em vez do último usado. */
    val labsStartFlat: Boolean = false,
    /** Bit perfect: com um DAC USB, o som sai do jeito que está no arquivo (sem EQ, efeitos nem normalização). */
    val bitPerfect: Boolean = false,
)

/** Ajustes › Pastas e biblioteca. Caminhos no formato de [Track.folderPath]. */
data class LibraryConfig(
    /** Esconde áudios com menos de 30 s (toques, notificações, vinhetas). */
    val skipShort: Boolean = true,
    /** Mostra os áudios e mensagens de voz do WhatsApp. */
    val whatsapp: Boolean = false,
    val ignored: Set<String> = emptySet(),
    /** Onda Vault: pastas que só aparecem depois de desbloquear. */
    val vault: Set<String> = emptySet(),
    /** Esconde cópias repetidas da mesma música, deixando a de melhor qualidade. Nada é apagado. */
    val hideDuplicates: Boolean = false,
    /** Faixas ocultas pelo menu ⋮ (id do MediaStore). Voltam em Ajustes › Pastas e biblioteca. */
    val hiddenTracks: Set<Long> = emptySet(),
) {
    companion object {
        const val SHORT_MS = 30_000L
    }
}

/** Modo leve: menos desfoque e sem animações de entrada. */
enum class LightMode(val key: String, val label: String) {
    Auto("auto", "Automático"),
    Always("always", "Sempre"),
    Never("never", "Nunca");

    companion object {
        fun fromKey(k: String?): LightMode = entries.firstOrNull { it.key == k } ?: Auto
    }
}

/** Uma pasta caber no filtro: ela mesma ou qualquer subpasta. */
fun String.isInFolder(folder: String): Boolean =
    this == folder || (folder != "/" && startsWith("$folder/"))
