package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.SolidColor
import com.interbus.ondaplayer.data.LibraryConfig
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.NormalizeMode
import com.interbus.ondaplayer.data.PlaybackConfig
import com.interbus.ondaplayer.data.LyricsConfig
import com.interbus.ondaplayer.data.LyricsTextSize
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.lyrics.LyricsRepository
import com.interbus.ondaplayer.lyrics.WordLyricsClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ───────────────────────── Ajustes (central) ─────────────────────────

/** Uma opção que a busca dos Ajustes encontra. */
private class SettingsEntry(val title: String, val where: String, val route: Route, val words: String = "")

private fun page(id: SettingsPageId) = Route.SettingsPage(id)

private val searchIndex: List<SettingsEntry> = listOf(
    SettingsEntry("Tema", "Aparência", page(SettingsPageId.Appearance), "cor preto amoled verde lodo grafite escuro"),
    SettingsEntry("Blur da capa", "Aparência", page(SettingsPageId.Appearance), "desfoque fundo"),
    SettingsEntry("Animação de entrada", "Aparência", page(SettingsPageId.Appearance), "cascata movimento"),
    SettingsEntry("Início simples", "Aparência", page(SettingsPageId.Appearance), "favoritos favorita tela inicial"),
    SettingsEntry("Boas-vindas com nome", "Aparência", page(SettingsPageId.Appearance), "saudação nome bom dia"),
    SettingsEntry("Barra de navegação", "Aparência", Route.NavSettings, "abas hotbar ordem esconder"),
    SettingsEntry("Sem pausa entre músicas", "Reprodução", page(SettingsPageId.Playback), "gapless"),
    SettingsEntry("Transição suave", "Reprodução", page(SettingsPageId.Playback), "fade crossfade entrada saída"),
    SettingsEntry("Normalização de volume", "Reprodução", page(SettingsPageId.Playback), "replaygain volume igual"),
    SettingsEntry("Retomar ao abrir", "Reprodução", page(SettingsPageId.Playback), "continuar fila"),
    SettingsEntry("Pausar ao tirar o fone", "Reprodução", page(SettingsPageId.Playback), "desconectar bluetooth fone"),
    SettingsEntry("Timer padrão", "Reprodução", page(SettingsPageId.Playback), "dormir sleep"),
    SettingsEntry("Pular silêncios", "Reprodução", page(SettingsPageId.Playback), "silêncio"),
    SettingsEntry("Alta resolução para FLAC", "Qualidade de áudio", page(SettingsPageId.Quality), "24 bits hi-res motor onda"),
    SettingsEntry("Saída de áudio", "Qualidade de áudio", page(SettingsPageId.Quality), "taxa khz"),
    SettingsEntry("Equalizador", "Audio Lab", Route.Labs, "eq graves preset"),
    SettingsEntry("Preset ao abrir o app", "Audio Lab", page(SettingsPageId.AudioLab), "plano último"),
    SettingsEntry("Ignorar áudios curtos", "Pastas e biblioteca", page(SettingsPageId.Library), "toques 30 segundos"),
    SettingsEntry("Áudios do WhatsApp", "Pastas e biblioteca", page(SettingsPageId.Library), "whatsapp voz mensagem"),
    SettingsEntry("Pastas ignoradas", "Pastas e biblioteca", page(SettingsPageId.Library), "esconder pasta"),
    SettingsEntry("Procurar músicas de novo", "Pastas e biblioteca", page(SettingsPageId.Library), "reescanear atualizar"),
    SettingsEntry("Letras sincronizadas", "Letras", Route.LyricsSettings, "karaokê palavra"),
    SettingsEntry("Buscar letras online", "Letras", Route.LyricsSettings, "lrclib internet"),
    SettingsEntry("Permitir acesso à rede", "Rede e privacidade", page(SettingsPageId.Privacy), "internet"),
    SettingsEntry("Onda Vault", "Rede e privacidade", page(SettingsPageId.Vault), "cofre esconder biometria digital"),
    SettingsEntry("Limpar histórico", "Rede e privacidade", page(SettingsPageId.Privacy), "recentes mais tocadas"),
    SettingsEntry("Modo leve", "Bateria e desempenho", page(SettingsPageId.Performance), "economia bateria"),
    SettingsEntry("Limpar cache", "Bateria e desempenho", page(SettingsPageId.Performance), "capas memória"),
    SettingsEntry("Exportar backup", "Backup", page(SettingsPageId.Backup), "salvar json"),
    SettingsEntry("Importar backup", "Backup", page(SettingsPageId.Backup), "restaurar json"),
    SettingsEntry("Versão", "Sobre", page(SettingsPageId.About), "novidades github"),
    SettingsEntry("Perguntas frequentes", "Sobre", page(SettingsPageId.About), "ajuda dúvidas"),
)

private fun String.folded(): String =
    java.text.Normalizer.normalize(lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

@Composable
fun SettingsHomeScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val lyrics by OndaSettings.lyrics.collectAsState()
    val network by OndaSettings.network.collectAsState()
    val look by OndaSettings.appearance.collectAsState()
    val play by OndaSettings.playback.collectAsState()
    val labs by OndaSettings.labs.collectAsState()
    val libCfg by OndaSettings.library.collectAsState()
    val light by OndaSettings.lightMode.collectAsState()
    val libState by LibraryRepository.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val version = remember { appVersion(context) }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        BackHeader(null, nav.back)
        ScreenTitle("Ajustes", null)

        SettingsSearchField(query, { query = it }, Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp))

        val needle = query.trim().folded()
        if (needle.isNotEmpty()) {
            val hits = searchIndex.filter { e -> "${e.title} ${e.where} ${e.words}".folded().contains(needle) }
            GroupLabel(if (hits.isEmpty()) "Nada encontrado" else plural(hits.size, "resultado", "resultados"))
            if (hits.isNotEmpty()) SettingsGroup {
                hits.forEachIndexed { i, e ->
                    if (i > 0) RowDivider()
                    LinkRow(null, e.title, e.where) { nav.open(e.route) }
                }
            }
            Spacer(Modifier.height(140.dp))
            return@Column
        }

        GroupLabel("Ouvir")
        SettingsGroup {
            LinkRow(OndaIcons.Palette, "Aparência", "${look.theme.label} · blur ${look.blur.label.lowercase()}") { nav.open(page(SettingsPageId.Appearance)) }
            RowDivider()
            LinkRow(OndaIcons.PlayCircle, "Reprodução", play.summary()) { nav.open(page(SettingsPageId.Playback)) }
            RowDivider()
            LinkRow(OndaIcons.Wave, "Qualidade de áudio", if (labs.engine) "Motor Onda ligado" else "Decodificador do sistema") { nav.open(page(SettingsPageId.Quality)) }
            RowDivider()
            LinkRow(OndaIcons.Flask, "Audio Lab", if (play.labsStartFlat) "Abre sempre no Plano" else "Abre com o último preset · ${labs.preset}") { nav.open(page(SettingsPageId.AudioLab)) }
        }

        GroupLabel("Músicas")
        SettingsGroup {
            val shown = (libState as? LibraryState.Ready)?.library?.tracks?.size
            LinkRow(OndaIcons.Folder, "Pastas e biblioteca", libCfg.summary(shown)) { nav.open(page(SettingsPageId.Library)) }
            RowDivider()
            LinkRow(OndaIcons.Lyrics, "Letras", lyrics.summary()) { nav.open(Route.LyricsSettings) }
        }

        GroupLabel("Sistema")
        SettingsGroup {
            val vault = if (libCfg.vault.isNotEmpty()) " · Vault protegido" else ""
            LinkRow(OndaIcons.Shield, "Rede e privacidade", (if (network) "Rede ligada" else "Rede desligada") + vault) { nav.open(page(SettingsPageId.Privacy)) }
            RowDivider()
            LinkRow(OndaIcons.Battery, "Bateria e desempenho", "Modo leve: ${light.label.lowercase()}" + if (OndaLook.light) " · ativo agora" else "") { nav.open(page(SettingsPageId.Performance)) }
            RowDivider()
            LinkRow(OndaIcons.Upload, "Backup", "Exportar e importar .json") { nav.open(page(SettingsPageId.Backup)) }
            RowDivider()
            LinkRow(OndaIcons.Wave, "Ver o tutorial", "As boas-vindas do Onda Player de novo") { OndaSettings.setOnboarded(false) }
            RowDivider()
            LinkRow(OndaIcons.Info, "Sobre", "Versão $version · JoojDevs") { nav.open(page(SettingsPageId.About)) }
        }
        Spacer(Modifier.height(140.dp))
    }
}

private fun PlaybackConfig.summary(): String = buildList {
    add(if (normalize == NormalizeMode.Off) "Sem normalização" else "Normalização ${normalize.label.lowercase()}")
    add(if (resume) "retoma ao abrir" else "começa do zero")
}.joinToString(" · ")

private fun LibraryConfig.summary(shown: Int?): String = buildList {
    if (shown != null) add(plural(shown, "música", "músicas"))
    if (skipShort) add("sem áudios curtos")
    if (hideDuplicates) add("sem repetidas")
    if (ignored.isNotEmpty()) add(plural(ignored.size, "pasta ignorada", "pastas ignoradas"))
    if (hiddenTracks.isNotEmpty()) add(plural(hiddenTracks.size, "faixa oculta", "faixas ocultas"))
}.joinToString(" · ").ifEmpty { "Todas as músicas do aparelho" }

@Composable
private fun SettingsSearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(OndaColors.Surface)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(26.dp)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Muted)
        Box(Modifier.weight(1f).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text("Buscar nos ajustes", style = OndaType.Body.copy(color = OndaColors.Faint, fontWeight = FontWeight.Normal))
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = OndaType.Body.copy(fontWeight = FontWeight.Normal),
                cursorBrush = SolidColor(OndaColors.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                OndaIcons.Close, "Limpar busca",
                Modifier.size(32.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onChange("") }.padding(7.dp),
                tint = OndaColors.Muted,
            )
        }
    }
}

private fun LyricsConfig.summary(): String = when {
    !synced -> "Texto fixo"
    wordByWord -> "Palavra por palavra quando disponível"
    else -> "Linha por linha"
}

// ───────────────────────── Ajustes › Letras ─────────────────────────

@Composable
fun LyricsSettingsScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by OndaSettings.lyrics.collectAsState()
    val network by OndaSettings.network.collectAsState()
    var saved by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { saved = withContext(Dispatchers.IO) { LyricsRepository.savedCount(context) } }

    fun update(block: (LyricsConfig) -> LyricsConfig) = OndaSettings.updateLyrics(block)

    // Deitado: a prévia fica parada à esquerda e os ajustes rolam à direita (como no artefato).
    val land = isLandscape
    val head: @Composable () -> Unit = {
        BackHeader("Ajustes", nav.back)
        Text(
            "Letras",
            style = OndaType.Display.copy(fontSize = OndaType.Display.fontSize * (if (land) 0.7f else 0.94f)),
            modifier = Modifier.padding(start = 20.dp, top = if (land) 6.dp else 18.dp, end = 20.dp),
        )
        LyricsPreview(cfg, Modifier.padding(start = 20.dp, end = 20.dp, top = if (land) 12.dp else 20.dp))
    }
    androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().statusBarsPadding()) {
    if (land) Column(Modifier.weight(0.42f).fillMaxSize().then(StartInsets).verticalScroll(rememberScrollState())) { head() }
    Column(Modifier.weight(if (land) 0.58f else 1f).fillMaxSize().verticalScroll(rememberScrollState())) {
        if (!land) head()

        GroupLabel("Letras ao vivo")
        SettingsGroup {
            SwitchRow("Mostrar letras sincronizadas", "A letra acompanha a música no player", cfg.synced) { v ->
                update { it.copy(synced = v) }
            }
            RowDivider()
            SwitchRow(
                "Palavra por palavra quando disponível",
                "Se a letra não tiver tempo por palavra, mostra linha por linha",
                cfg.wordByWord,
                enabled = cfg.synced,
            ) { v -> update { it.copy(wordByWord = v) } }
            RowDivider()
            SwitchRow(
                "Brilho na palavra cantada",
                "Desligue para economizar bateria",
                cfg.glow,
                enabled = cfg.synced && cfg.wordByWord,
            ) { v -> update { it.copy(glow = v) } }
        }

        GroupLabel("Tamanho do texto")
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsTextSize.entries.forEach { s ->
                Chip(s.label, cfg.textSize == s) { update { it.copy(textSize = s) } }
            }
        }

        GroupLabel("Onde buscar · nesta ordem")
        SettingsGroup {
            SwitchRow(
                "1. Buscar online",
                "Com internet, vem primeiro (Better Lyrics, depois LRCLIB). Sem internet, usa a cópia salva e depois o arquivo",
                cfg.useOnline,
            ) { v ->
                update { it.copy(useOnline = v) }
            }
            RowDivider()
            SwitchRow("2. Arquivo .lrc ou .ttml", "Com o mesmo nome, na pasta da música", cfg.useFiles) { v ->
                update { it.copy(useFiles = v) }
            }
            RowDivider()
            SwitchRow("3. Letra dentro do arquivo", "Tags do MP3, FLAC e M4A. O arquivo nunca é alterado", cfg.useEmbedded) { v ->
                update { it.copy(useEmbedded = v) }
            }
        }
        WordLyricsClient.lastStatus?.let { st ->
            Text(
                "Última busca de letra cantada: $st",
                style = OndaType.Tiny,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp),
            )
        }
        if (cfg.useOnline && !network) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)
                    .clip(RoundedCornerShape(18.dp)).background(OndaColors.Accent.copy(alpha = 0.10f))
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "A busca online precisa da rede, que está desligada em Rede e privacidade.",
                    style = OndaType.Small.copy(color = OndaColors.Text),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Permitir",
                    style = OndaType.Button.copy(color = OndaColors.AccentOnBg),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) {
                        OndaSettings.setNetworkAllowed(true)
                    }.padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
        }

        GroupLabel("No aparelho")
        SettingsGroup {
            SwitchRow("Guardar letras no aparelho", "As letras da internet ficam salvas para ver sem rede", cfg.saveOffline) { v ->
                update { it.copy(saveOffline = v) }
            }
        }
        if (saved > 0) {
            PillButton(
                "Apagar letras salvas (${saved})", null,
                {
                    scope.launch {
                        LyricsRepository.clearSaved(context)
                        saved = 0
                    }
                },
                modifier = Modifier.padding(start = 20.dp, top = 14.dp),
                background = OndaColors.Surface3, content = OndaColors.Text, height = 46.dp,
            )
        }
        Spacer(Modifier.height(140.dp))
    }
    }
}

/** Prévia que muda na hora com os ajustes (igual ao canvas do design). */
@Composable
private fun LyricsPreview(cfg: LyricsConfig, modifier: Modifier = Modifier) {
    val words = remember { listOf("Que ", "a ", "noite ", "é ", "curta ", "pra ", "quem ", "sabe ", "escutar") }
    val karaoke = cfg.synced && cfg.wordByWord
    val text = buildAnnotatedString {
        words.forEachIndexed { i, w ->
            val style = when {
                !cfg.synced -> SpanStyle(color = OndaColors.Text.copy(alpha = 0.92f))
                !karaoke -> SpanStyle(color = OndaColors.Text)
                i < 4 -> SpanStyle(color = OndaColors.Text)
                i == 4 -> SpanStyle(
                    color = OndaColors.AccentOnBg,
                    shadow = if (cfg.glow) Shadow(OndaColors.Accent.copy(alpha = 0.55f), Offset.Zero, 22f) else null,
                )
                else -> SpanStyle(color = OndaColors.Text.copy(alpha = 0.42f))
            }
            withStyle(style) { append(w) }
        }
    }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(OndaColors.Surface)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(18.dp),
    ) {
        Text(
            "PRÉVIA · " + when {
                !cfg.synced -> "TEXTO FIXO"
                karaoke -> "PALAVRA POR PALAVRA"
                else -> "LINHA POR LINHA"
            },
            style = OndaType.Label.copy(color = OndaColors.AccentOnBg),
        )
        Text(
            text,
            style = OndaType.Title.copy(
                fontSize = cfg.textSize.sp.sp,
                lineHeight = (cfg.textSize.sp * 1.3f).sp,
                fontWeight = FontWeight.Bold,
            ),
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            when {
                !cfg.synced -> "A letra aparece inteira, sem acompanhar a música."
                karaoke -> "Quando a letra não tiver tempo por palavra, o Onda Player usa linha por linha."
                else -> "A linha inteira acende quando começa a ser cantada."
            },
            style = OndaType.Tiny,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

// ───────────────────────── Peças ─────────────────────────

@Composable
internal fun GroupLabel(text: String) {
    SectionLabel(text, Modifier.padding(start = 24.dp, end = 20.dp, top = 26.dp, bottom = 10.dp))
}

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(RoundedCornerShape(24.dp))
            .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp))
            .glassRim(RoundedCornerShape(24.dp)),
        content = content,
    )
}

@Composable
internal fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(OndaColors.Line))
}

@Composable
internal fun LinkRow(icon: ImageVector?, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface3), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = OndaColors.Text)
            }
        }
        Column(Modifier.weight(1f).padding(start = if (icon != null) 12.dp else 0.dp)) {
            Text(title, style = OndaType.Body)
            Text(subtitle, style = OndaType.Tiny)
        }
        Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val alpha = if (enabled) 1f else 0.45f
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = OndaType.Body.copy(color = OndaColors.Text.copy(alpha = alpha)))
            Text(subtitle, style = OndaType.Tiny.copy(color = OndaColors.Muted.copy(alpha = alpha)))
        }
        OndaSwitch(checked, onChange, enabled = enabled)
    }
}
