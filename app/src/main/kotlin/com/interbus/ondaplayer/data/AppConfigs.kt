package com.interbus.ondaplayer.data

/**
 * Ajustes › Aparência › Tema. Preto e Claro usam a cor de destaque escolhida em Aparência;
 * o Retrô tem as próprias cores (ferrugem, branco café) e as fontes (Shrikhand e Space Mono).
 */
enum class ThemeChoice(val key: String, val label: String) {
    Amoled("amoled", "Preto"),
    Claro("claro", "Claro"),
    Retro("retro", "Retrô");

    companion object {
        /**
         * Temas que o usuário pode escolher. O Retrô está guardado até ser adaptado à interface nova:
         * o desenho dele continua no código e volta quando entrar nesta lista.
         */
        val available: List<ThemeChoice> = listOf(Amoled, Claro)

        /** Grafite, Verde lodo e Glass saíram: quem tinha um deles fica no Preto; o Glass claro vira Claro. */
        fun fromKey(k: String?): ThemeChoice = when (k) {
            "glass_claro" -> Claro
            // Quem usava um tema guardado (Retrô) fica no Preto.
            else -> available.firstOrNull { it.key == k } ?: Amoled
        }
    }
}

/** Cores de destaque escolhíveis (Preto e Claro). A primeira é o lilás do orbe do Lume, o padrão. */
val ACCENT_CHOICES: List<Int> = listOf(
    0xFFB79CF0, 0xFF6FB3D9, 0xFFF08BB5, 0xFFE8734A, 0xFFF2D04A, 0xFFE05A5A, 0xFFEDEBF5,
).map { it.toInt() }

/** O verde antigo era o padrão: quem ficou com ele passa para o lilás. */
const val ACCENT_OLD_GREEN: Int = 0xFFC9F27A.toInt()

val ACCENT_DEFAULT: Int = ACCENT_CHOICES.first()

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

/** Ajustes › Aparência. */
data class AppearanceConfig(
    val theme: ThemeChoice = ThemeChoice.Amoled,
    /** Cor de destaque (ARGB) no Preto e no Claro. O Retrô ignora. */
    val accent: Int = ACCENT_DEFAULT,
    /** Coleção: último modo usado (Álbuns ou Artistas). */
    val colecaoView: HomeView = HomeView.Albuns,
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
    /** Quantos por linha no Início (em pé), botão "Organizar". Álbuns e artistas: 2 a 4; faixas: 1 (lista) a 4. */
    val albumCols: Int = 2,
    val trackCols: Int = 1,
    val artistCols: Int = 3,
    val homeSort: HomeSort = HomeSort.Recentes,
    /** Ordem decrescente (Z→A, mais novo primeiro). */
    val homeSortDesc: Boolean = true,
    /** Faixas por linha dentro de pastas e playlists: 1 (lista) a 4. */
    val collectionCols: Int = 1,
    /** Barra de tempo do player. A simples é o padrão (a antiga, que o pessoal preferia). */
    val seekStyle: SeekStyle = SeekStyle.Simples,
    /** Mostra a marca do fone no player ("HUAWEI FreeBuds…"); desligado, só o modelo. */
    val headphoneBrand: Boolean = false,
) {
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
    /** Lume Vault: pastas que só aparecem depois de desbloquear. */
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
