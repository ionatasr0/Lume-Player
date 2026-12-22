package com.interbus.ondaplayer.ui

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Backup
import com.interbus.ondaplayer.data.BlurLevel
import com.interbus.ondaplayer.data.Folder
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.PlaylistBackup
import com.interbus.ondaplayer.data.LightMode
import com.interbus.ondaplayer.data.NormalizeMode
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.ThemeChoice
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.engine.OndaEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Abre a categoria certa de Ajustes. */
@Composable
fun SettingsPageScreen(page: SettingsPageId) {
    when (page) {
        SettingsPageId.Appearance -> AppearancePage()
        SettingsPageId.Playback -> PlaybackPage()
        SettingsPageId.Quality -> QualityPage()
        SettingsPageId.AudioLab -> AudioLabPage()
        SettingsPageId.Library -> LibraryPage()
        SettingsPageId.Privacy -> PrivacyPage()
        SettingsPageId.Vault -> VaultPage()
        SettingsPageId.Performance -> PerformancePage()
        SettingsPageId.Backup -> BackupPage()
        SettingsPageId.About -> AboutPage()
    }
}

// ───────────────────────── Peças das páginas ─────────────────────────

@Composable
private fun SettingsPageFrame(title: String, back: String? = "Ajustes", intro: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        BackHeader(back, nav.back)
        Text(
            title,
            style = OndaType.PageTitle,
            modifier = Modifier.padding(start = 20.dp, top = 18.dp, end = 20.dp),
        )
        if (intro != null) {
            Text(
                intro,
                style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize * 0.93f),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
            )
        }
        content()
        Spacer(Modifier.height(LocalBottomSpace.current))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { o -> Chip(label(o), o == selected) { onPick(o) } }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // O valor fica com no máximo 60% da linha e quebra em até duas linhas: um valor comprido
        // ("Motor Lume · FLAC · 24 bits · 44,1 kHz") não espreme mais o título letra por letra.
        Text(title, style = OndaType.Body, modifier = Modifier.weight(0.4f).padding(end = 12.dp))
        Text(
            value, style = OndaType.Small.copy(color = OndaColors.Soft), maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.6f, fill = false),
        )
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String?, accent: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val alpha = if (enabled) 1f else 0.45f
        // AccentOnBg: no tema Claro o verde de preenchimento sumia no cartão branco.
        Text(title, style = OndaType.Body.copy(color = (if (accent) OndaColors.AccentOnBg else OndaColors.Text).copy(alpha = alpha)))
        if (subtitle != null) Text(subtitle, style = OndaType.Tiny.copy(color = OndaColors.Muted.copy(alpha = alpha)))
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, style = OndaType.Tiny, modifier = modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp))
}

/** Mensagem curta depois de uma ação (backup salvo, cache limpo…). */
@Composable
private fun Feedback(text: String?) {
    if (text == null) return
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp).clip(newCorner(OndaShapes.card, 18.dp))
            .background(OndaColors.Accent.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 12.dp),
    ) { Text(text, style = OndaType.Small.copy(color = OndaColors.Text)) }
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OndaColors.Surface2,
        title = { Text(title, style = OndaType.CardTitle) },
        text = { Text(text, style = OndaType.Small) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm, style = OndaType.Button.copy(color = OndaColors.AccentOnBg)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", style = OndaType.Button) } },
    )
}

/** Lista de pastas para escolher (Pastas ignoradas e Lume Vault). */
@Composable
private fun FolderPickerDialog(title: String, folders: List<Folder>, onPick: (Folder) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OndaColors.Surface2,
        title = { Text(title, style = OndaType.CardTitle) },
        text = {
            if (folders.isEmpty()) {
                Text("Nenhuma outra pasta com músicas.", style = OndaType.Small)
            } else {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    folders.forEach { f ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onPick(f) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                        ) {
                            Text(f.name, style = OndaType.Body)
                            Text("${f.path} · ${plural(f.tracks.size, "música", "músicas")}", style = OndaType.Tiny)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar", style = OndaType.Button) } },
    )
}

@Composable
private fun FolderListRow(name: String, path: String, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Folder, null, Modifier.size(20.dp), tint = OndaColors.AccentOnBg)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(name, style = OndaType.Body)
            Text(path, style = OndaType.Tiny)
        }
        Icon(
            OndaIcons.Close, "Tirar $name",
            Modifier.size(44.dp).clip(newCorner(OndaShapes.control, 22.dp)).clickable(role = Role.Button, onClick = onRemove).padding(12.dp),
            tint = OndaColors.Muted,
        )
    }
}

private fun folderName(path: String): String = path.trimEnd('/').substringAfterLast('/').ifEmpty { "Armazenamento" }

internal fun appVersion(context: Context): String = runCatching {
    @Suppress("DEPRECATION")
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull() ?: "—"

private fun outputRate(context: Context): String {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val hz = am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: return "—"
    return khz(hz)
}

private fun khz(hz: Int): String {
    val k = hz / 1000f
    return if (k == k.toInt().toFloat()) "${k.toInt()} kHz" else String.format(Locale.ROOT, "%.1f kHz", k)
}

private fun megabytes(bytes: Long): String =
    if (bytes < 1024 * 1024) "${(bytes / 1024).coerceAtLeast(0)} KB" else String.format(Locale.ROOT, "%.1f MB", bytes / 1048576f)

// ───────────────────────── Aparência ─────────────────────────

@Composable
private fun AppearancePage() {
    val nav = LocalNav.current
    val cfg by OndaSettings.appearance.collectAsState()
    val tabs by OndaSettings.tabs.collectAsState()
    SettingsPageFrame("Aparência") {
        GroupLabel("Tema")
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // No máximo três cartões por linha.
            ThemeChoice.available.chunked(3).forEach { linha ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    linha.forEach { t ->
                        val on = cfg.theme == t
                        val (bg, card) = themeSwatch(t)
                        val shape = newCorner(OndaShapes.card, 18.dp)
                        Column(
                            Modifier.weight(1f).clip(shape).background(OndaColors.Surface)
                                // Interface nova: só o tema escolhido tem contorno.
                                .border(2.dp, if (on) OndaColors.Accent else if (OndaShapes.flat) Color.Transparent else OndaColors.Line, shape)
                                .clickable(role = Role.RadioButton) { OndaSettings.updateAppearance { it.copy(theme = t) } }
                                .padding(10.dp),
                        ) {
                            Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).background(bg).padding(8.dp)) {
                                Box(Modifier.fillMaxWidth(0.7f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(card))
                                Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(RoundedCornerShape(5.dp)).background(themeAccent(t)))
                            }
                            Text(t.label, style = OndaType.Small.copy(color = OndaColors.Text), modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                    // Completa a última linha para os cartões manterem a mesma largura.
                    repeat(minOf(3, ThemeChoice.available.size) - linha.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        Note("Muda o fundo, os cartões e o texto. O player, as letras e a fila ficam sempre escuros, por cima da capa.")

        GroupLabel("Cor de destaque")
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            com.interbus.ondaplayer.data.ACCENT_CHOICES.forEach { c ->
                val on = cfg.accent == c
                Box(
                    Modifier.size(40.dp).clip(OndaShapes.control).background(Color(c))
                        .border(if (on) 3.dp else 0.dp, if (on) OndaColors.Text else Color.Transparent, OndaShapes.control)
                        .clickable(onClickLabel = "Cor de destaque", role = Role.RadioButton) { OndaSettings.updateAppearance { it.copy(accent = c) } },
                )
            }
        }
        Note(
            if (cfg.theme == ThemeChoice.Retro) "O Retrô tem as próprias cores (ferrugem e papel café): a cor escolhida vale no Preto e no Claro."
            else "Botões, chaves, barra de progresso e abas ativas usam essa cor. O lilás é o padrão.",
        )

        GroupLabel("Capa no player")
        ChoiceChips(com.interbus.ondaplayer.data.PlayerCoverStyle.entries, cfg.playerCover, { it.label }) { c ->
            OndaSettings.updateAppearance { it.copy(playerCover = c) }
        }
        Note(
            if (cfg.playerCover == com.interbus.ondaplayer.data.PlayerCoverStyle.Mini) "Mini imersiva: a capa vai de ponta a ponta, só até um pouco mais da metade da tela, e se dissolve no fundo."
            else "Clássica: a capa inteira, quadrada e sem cortes, com o fundo borrado atrás.",
        )

        GroupLabel("Barra de tempo")
        ChoiceChips(com.interbus.ondaplayer.data.SeekStyle.entries, cfg.seekStyle, { it.label }) { st ->
            OndaSettings.updateAppearance { it.copy(seekStyle = st) }
        }
        Note(
            if (cfg.seekStyle == com.interbus.ondaplayer.data.SeekStyle.Simples) "Simples: um fio fino com uma bolinha no ponto atual, como a barra antiga."
            else "Ondinha: barrinhas com a forma da própria música, pintadas com a cor de destaque conforme ela toca. Na primeira vez a música é lida em segundo plano; depois a forma fica guardada.",
        )

        GroupLabel("Fone no player")
        SettingsGroup {
            SwitchRow("Mostrar a marca do fone", "Ex.: HUAWEI FreeBuds em vez de FreeBuds. Com nome comprido, o arquivo aparece resumido: FLAC 16/44,1", cfg.headphoneBrand) { v ->
                OndaSettings.updateAppearance { it.copy(headphoneBrand = v) }
            }
        }

        GroupLabel("Blur da capa")
        ChoiceChips(BlurLevel.entries, cfg.blur, { it.label }) { b -> OndaSettings.updateAppearance { it.copy(blur = b) } }
        Note("Fundo desfocado do player, da fila e dos álbuns. No modo leve o desfoque fica mais simples.")

        if (cfg.theme == com.interbus.ondaplayer.data.ThemeChoice.Retro) {
            GroupLabel("Capa no Retrô")
            SettingsGroup {
                SwitchRow("Capa em encarte", "Com borda e sombra. Desligado: a capa fica do jeito padrão, de ponta a ponta", cfg.retroSleeve) { v ->
                    OndaSettings.updateAppearance { it.copy(retroSleeve = v) }
                }
            }
        }

        GroupLabel("Lista de faixas")
        ChoiceChips(listOf(1, 2, 3, 4), cfg.trackCols, { if (it == 1) "Lista" else "$it×$it" }) { n ->
            OndaSettings.updateAppearance { it.copy(trackCols = n) }
        }

        GroupLabel("Movimento e boas-vindas")
        SettingsGroup {
            SwitchRow("Animação de entrada", "Ícone saindo em onda ao abrir o app e itens entrando em cascata", cfg.animations) { v ->
                OndaSettings.updateAppearance { it.copy(animations = v) }
            }
            RowDivider()
            SwitchRow("Boas-vindas com nome", "Saudação no topo de Faixas", cfg.welcome) { v ->
                OndaSettings.updateAppearance { it.copy(welcome = v) }
            }
            if (cfg.welcome) {
                RowDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Seu nome", style = OndaType.Tiny)
                    Box(
                        Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp).clip(newCorner(OndaShapes.control, 14.dp))
                            .background(OndaColors.Surface3).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (cfg.name.isEmpty()) Text("Como o Lume chama você", style = OndaType.Body.copy(color = OndaColors.Faint, fontWeight = FontWeight.Normal))
                        BasicTextField(
                            value = cfg.name,
                            onValueChange = { v -> OndaSettings.updateAppearance { it.copy(name = v.take(24)) } },
                            singleLine = true,
                            textStyle = OndaType.Body.copy(fontWeight = FontWeight.Normal),
                            cursorBrush = SolidColor(OndaColors.Accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        GroupLabel("Barra de navegação")
        SettingsGroup {
            LinkRow(OndaIcons.Sliders, "Abas da hotbar", plural(tabs.visible.size, "aba visível", "abas visíveis") + " · arraste para reordenar") {
                nav.open(Route.NavSettings)
            }
        }
    }
}

// ───────────────────────── Reprodução ─────────────────────────

@Composable
private fun PlaybackPage() {
    val cfg by OndaSettings.playback.collectAsState()
    val labs by OndaSettings.labs.collectAsState()
    SettingsPageFrame("Reprodução") {
        GroupLabel("Entre músicas")
        SettingsGroup {
            InfoRow("Sem pausa entre músicas", "Sempre ligado")
            RowDivider()
            SwitchRow("Fade de saída", "A música termina baixando o volume", labs.fadeOut) { v -> OndaSettings.updateLabs { it.copy(fadeOut = v) } }
            RowDivider()
            SwitchRow("Fade de entrada", "A próxima começa baixinho e sobe", cfg.fadeIn) { v -> OndaSettings.updatePlayback { it.copy(fadeIn = v) } }
        }
        if (labs.fadeOut || cfg.fadeIn) {
            GroupLabel("Duração do fade")
            ChoiceChips(listOf(3, 6, 10, 12), labs.fadeSeconds, { "$it s" }) { s -> OndaSettings.updateLabs { it.copy(fadeSeconds = s) } }
        }

        GroupLabel("Normalização de volume")
        ChoiceChips(NormalizeMode.entries, cfg.normalize, { it.label }) { m -> OndaSettings.updatePlayback { it.copy(normalize = m) } }
        Note(
            "Usa as tags ReplayGain que já estão nos arquivos (FLAC, MP3, M4A, Opus) para as músicas tocarem no mesmo volume. " +
                "Só abaixa, nunca estoura. Música sem tag toca como está. \"Por álbum\" mantém a diferença entre faixas do mesmo disco.",
        )

        GroupLabel("Ao abrir e ao desconectar")
        SettingsGroup {
            SwitchRow("Retomar ao abrir", "Volta a última fila, parada na mesma música", cfg.resume) { v -> OndaSettings.updatePlayback { it.copy(resume = v) } }
            RowDivider()
            SwitchRow("Pausar ao tirar o fone", "Fone com fio ou Bluetooth desconectado", cfg.pauseOnDisconnect) { v ->
                OndaSettings.updatePlayback { it.copy(pauseOnDisconnect = v) }
            }
            RowDivider()
            SwitchRow("Pular silêncios", "Corta trechos mudos no começo e no fim", labs.skipSilence) { v -> OndaSettings.updateLabs { it.copy(skipSilence = v) } }
        }

        GroupLabel("Timer para dormir · padrão")
        ChoiceChips(listOf(15, 30, 45, 60, 90), cfg.defaultTimer, { "$it min" }) { m -> OndaSettings.updatePlayback { it.copy(defaultTimer = m) } }
        Note("Aparece primeiro no menu do timer, no player.")
    }
}

// ───────────────────────── Qualidade de áudio ─────────────────────────

@Composable
private fun QualityPage() {
    val context = LocalContext.current
    val labs by OndaSettings.labs.collectAsState()
    val engine by OndaEngine.status.collectAsState()
    val output = remember { outputRate(context) }
    SettingsPageFrame("Qualidade de áudio") {
        GroupLabel("Motor Lume")
        Note("O Lume decodifica todos os formatos sozinho. Se ele não conseguir abrir uma faixa, o Lume avisa e não tenta outro decodificador.")

        GroupLabel("Agora")
        SettingsGroup {
            InfoRow(
                "Tocando",
                if (engine.active) "Lume · ${engine.codec}${if (engine.bitsPerSample > 0) " · ${engine.bitsPerSample} bits" else ""} · ${khz(engine.sampleRate)}" else "Lume",
            )
            RowDivider()
            InfoRow("Saída do aparelho", output)
        }
            }
}

// ───────────────────────── Audio Lab ─────────────────────────

@Composable
private fun AudioLabPage() {
    val nav = LocalNav.current
    val cfg by OndaSettings.playback.collectAsState()
    val labs by OndaSettings.labs.collectAsState()
    SettingsPageFrame(labsText("Audio Lab"), intro = labsText("Equalizador, graves, fades e o motor de áudio ficam no Audio Lab. Dica: segure o logo do Início para abrir direto.")) {
        PillButton(
            labsText("Abrir o Audio Lab"), OndaIcons.Flask, { nav.open(Route.Labs) },
            modifier = Modifier.padding(start = 20.dp, top = 20.dp),
            background = OndaColors.Accent, content = OndaColors.AccentInk,
        )
        GroupLabel("Agora")
        SettingsGroup {
            InfoRow("Equalizador", if (labs.proEq) "Modo Pro (32 bandas)" else if (labs.eqEnabled) labs.preset else "Desligado")
            RowDivider()
            InfoRow("Graves", if (labs.bass > 0) "${labs.bass / 10}%" else "Sem reforço")
        }
        GroupLabel("Bit perfect")
        SettingsGroup {
            SwitchRow("Modo bit perfect", "Com DAC ou fone USB, o som sai sem EQ, efeitos nem normalização", cfg.bitPerfect) { v ->
                OndaSettings.updatePlayback { it.copy(bitPerfect = v) }
            }
        }
        Note(
            "Precisa de Android 14 ou mais e de um DAC/fone USB. Pelo Bluetooth o som é sempre recodificado, então não há bit perfect. " +
                "Para valer, a faixa precisa ser FLAC pelo Motor Lume e o DAC precisa aceitar a mesma taxa; o selo no player mostra BIT PERFECT quando o Android confirma.",
        )
        GroupLabel("Ao abrir o app")
        ChoiceChips(listOf(false, true), cfg.labsStartFlat, { if (it) "Sempre Plano" else "Último preset" }) { flat ->
            OndaSettings.updatePlayback { it.copy(labsStartFlat = flat) }
        }
        Note("\"Sempre Plano\" começa cada sessão sem equalização. O preset que você montou continua salvo até ser trocado.")
    }
}

// ───────────────────────── Pastas e biblioteca ─────────────────────────

@Composable
private fun LibraryPage() {
    val context = LocalContext.current
    val cfg by OndaSettings.library.collectAsState()
    val libState by LibraryRepository.state.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val counts = remember(libState, cfg) { LibraryRepository.counts() }

    SettingsPageFrame("Pastas e biblioteca", intro = "Esconder não apaga nada: os arquivos continuam no aparelho.") {
        GroupLabel("No Lume")
        SettingsGroup {
            InfoRow("Músicas no aparelho", counts.first.toString())
            RowDivider()
            InfoRow("Aparecendo no Lume", counts.second.toString())
        }

        GroupLabel("Filtros")
        SettingsGroup {
            SwitchRow("Ignorar áudios curtos", "Esconde áudios com menos de 30 segundos (toques e vinhetas)", cfg.skipShort) { v ->
                OndaSettings.updateLibrary { it.copy(skipShort = v) }
            }
            RowDivider()
            SwitchRow("Incluir áudios do WhatsApp", "Mensagens de voz e áudios recebidos", cfg.whatsapp) { v ->
                OndaSettings.updateLibrary { it.copy(whatsapp = v) }
            }
            RowDivider()
            SwitchRow(
                "Ocultar faixas repetidas",
                "Mesma música baixada mais de uma vez: mostra só a de melhor qualidade. Nada é apagado.",
                cfg.hideDuplicates,
            ) { v -> OndaSettings.updateLibrary { it.copy(hideDuplicates = v) } }
        }

        GroupLabel("Pastas ignoradas")
        SettingsGroup {
            cfg.ignored.sorted().forEach { path ->
                FolderListRow(folderName(path), path) { OndaSettings.updateLibrary { it.copy(ignored = it.ignored - path) } }
                RowDivider()
            }
            ActionRow("Ignorar uma pasta", "Ela e as subpastas somem da biblioteca", accent = true) { picking = true }
        }

        // Ocultas pelo menu ⋮ de cada música: somem das listas, mas o arquivo fica no aparelho.
        val hidden = remember(cfg.hiddenTracks, libState) { LibraryRepository.hiddenTracks() }
        GroupLabel("Faixas ocultas")
        SettingsGroup {
            if (hidden.isEmpty()) {
                Text(
                    "Nenhuma. Use \"Ocultar\" no menu ⋮ de uma música para tirá-la das listas sem apagar o arquivo.",
                    style = OndaType.Small,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                hidden.forEach { t ->
                    HiddenTrackRow(t) { TrackActions.unhide(t.id) }
                    RowDivider()
                }
                ActionRow("Mostrar todas", if (hidden.size == 1) "A faixa volta para a biblioteca" else "As ${hidden.size} faixas voltam para a biblioteca", accent = true) {
                    OndaSettings.updateLibrary { it.copy(hiddenTracks = emptySet()) }
                }
            }
        }

        GroupLabel("Atualizar")
        SettingsGroup {
            ActionRow("Procurar músicas de novo", "Relê a lista de músicas do Android") {
                LibraryRepository.reload(context)
                feedback = "Procurando músicas. A biblioteca atualiza em instantes."
            }
        }
        Feedback(feedback)
    }

    if (picking) {
        val options = remember(cfg) { LibraryRepository.allFolders().filter { f -> cfg.ignored.none { f.path == it } } }
        FolderPickerDialog("Ignorar pasta", options, { f ->
            OndaSettings.updateLibrary { it.copy(ignored = it.ignored + f.path) }
            picking = false
        }) { picking = false }
    }
}

// ───────────────────────── Rede e privacidade ─────────────────────────

@Composable
private fun PrivacyPage() {
    val nav = LocalNav.current
    val network by OndaSettings.network.collectAsState()
    val lib by OndaSettings.library.collectAsState()
    val locked by OndaSettings.vaultLocked.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    SettingsPageFrame("Rede e privacidade") {
        GroupLabel("Rede")
        SettingsGroup {
            SwitchRow("Permitir acesso à rede", "Só para buscar letras (Better Lyrics e LRCLIB). Desligado, nada sai do aparelho.", network) {
                OndaSettings.setNetworkAllowed(it)
            }
        }

        GroupLabel("Lume Vault")
        SettingsGroup {
            val state = when {
                lib.vault.isEmpty() -> "Nenhuma pasta protegida"
                locked -> plural(lib.vault.size, "pasta", "pastas") + " · trancado"
                else -> plural(lib.vault.size, "pasta", "pastas") + " · aberto"
            }
            LinkRow(OndaIcons.Lock, "Lume Vault", state) { nav.open(Route.SettingsPage(SettingsPageId.Vault)) }
        }

        GroupLabel("Histórico")
        SettingsGroup {
            ActionRow("Limpar histórico de escuta", "Apaga o \"Tocadas recentemente\" e a contagem das mais tocadas. Favoritas e playlists ficam.") {
                confirm = true
            }
        }
        Feedback(feedback)
    }

    if (confirm) {
        ConfirmDialog(
            "Limpar histórico?", "O Lume esquece o que você ouviu. Favoritas e playlists não mudam.", "Limpar",
            onConfirm = {
                UserStore.clearHistory()
                com.interbus.ondaplayer.data.ListeningStats.clear()
                feedback = "Histórico apagado."
            },
            onDismiss = { confirm = false },
        )
    }
}

// ───────────────────────── Lume Vault ─────────────────────────

@Composable
private fun VaultPage() {
    val context = LocalContext.current
    val lib by OndaSettings.library.collectAsState()
    val locked by OndaSettings.vaultLocked.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val secure = remember { VaultAuth.isDeviceSecure(context) }
    val unlock = rememberVaultUnlock { ok ->
        if (ok) {
            OndaSettings.setVaultLocked(false)
            feedback = null
        } else {
            feedback = "Não foi desbloqueado."
        }
    }

    SettingsPageFrame(
        // Na interface nova o Vault também abre pela tela principal: o voltar vai sem nome.
        "Lume Vault", back = if (OndaShapes.flat) null else "Rede e privacidade",
        intro = "Pastas no Vault somem de todo o app (Faixas, Pastas, Álbuns, busca) até você abrir com a digital, o rosto ou o PIN do aparelho. Tranca de novo quando o app sai da tela.",
    ) {
        if (!secure) {
            Feedback("Para usar o Vault, configure um bloqueio de tela no Android (PIN, padrão, senha ou digital).")
            return@SettingsPageFrame
        }
        if (locked) {
            val shape = newCorner(OndaShapes.card, 24.dp)
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp).clip(shape)
                    .background(OndaColors.Surface).oldOutline(shape, keepOnLight = true).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(OndaIcons.Lock, null, Modifier.size(36.dp), tint = OndaColors.AccentOnBg)
                Text("Trancado", style = OndaType.CardTitle, modifier = Modifier.padding(top = 10.dp))
                Text(
                    if (lib.vault.isEmpty()) "Abra para escolher as pastas protegidas." else plural(lib.vault.size, "pasta protegida", "pastas protegidas"),
                    style = OndaType.Small, modifier = Modifier.padding(top = 4.dp),
                )
                PillButton(
                    "Abrir o Vault", OndaIcons.Lock, unlock,
                    modifier = Modifier.padding(top = 16.dp), background = OndaColors.Accent, content = OndaColors.AccentInk,
                )
            }
            Feedback(feedback)
            return@SettingsPageFrame
        }

        GroupLabel("Pastas protegidas")
        SettingsGroup {
            lib.vault.sorted().forEach { path ->
                FolderListRow(folderName(path), path) { OndaSettings.updateLibrary { it.copy(vault = it.vault - path) } }
                RowDivider()
            }
            ActionRow("Proteger uma pasta", "Ela e as subpastas entram no Vault", accent = true) { picking = true }
        }
        GroupLabel("Agora")
        SettingsGroup {
            ActionRow("Trancar agora", "As pastas protegidas somem de novo") { OndaSettings.setVaultLocked(true) }
        }
    }

    if (picking) {
        val options = remember(lib) { LibraryRepository.allFolders().filter { f -> lib.vault.none { f.path == it } } }
        FolderPickerDialog("Proteger pasta", options, { f ->
            OndaSettings.updateLibrary { it.copy(vault = it.vault + f.path) }
            picking = false
        }) { picking = false }
    }
}

// ───────────────────────── Bateria e desempenho ─────────────────────────

@Composable
private fun PerformancePage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by OndaSettings.lightMode.collectAsState()
    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var feedback by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { dirSize(context.cacheDir) } + ArtCache.sizeBytes()
    }

    SettingsPageFrame("Bateria e desempenho") {
        GroupLabel("Modo leve")
        ChoiceChips(LightMode.entries, mode, { it.label }) { OndaSettings.setLightMode(it) }
        Note(
            "Tira as animações de entrada e usa um desfoque mais simples nas capas. " +
                "\"Automático\" liga junto com a Economia de bateria do Android. " +
                if (OndaLook.light) "Agora: ligado." else "Agora: desligado.",
        )

        GroupLabel("Cache")
        SettingsGroup {
            InfoRow("Capas e arquivos temporários", if (cacheBytes < 0) "…" else megabytes(cacheBytes))
            RowDivider()
            ActionRow("Limpar cache", "As capas carregam de novo quando aparecerem. Letras salvas ficam em Ajustes › Letras.") {
                scope.launch {
                    ArtCache.clear()
                    withContext(Dispatchers.IO) { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
                    cacheBytes = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }
                    feedback = "Cache limpo."
                }
            }
        }
        Feedback(feedback)
    }
}

private fun dirSize(dir: File?): Long =
    dir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

// ───────────────────────── Backup ─────────────────────────

@Composable
private fun BackupPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            feedback = when (val r = withContext(Dispatchers.IO) { Backup.export(context, uri) }) {
                is Backup.Result.Ok -> "Backup salvo (${plural(r.entries, "item", "itens")})."
                is Backup.Result.Failed -> r.reason
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }
    var plFolder by remember { mutableStateOf(PlaylistBackup.folderLabel()) }
    var plFeedback by remember { mutableStateOf<String?>(null) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) { PlaylistBackup.setFolder(context, uri) }
            if (!ok) {
                plFeedback = "Não consegui guardar a permissão dessa pasta. Escolha outra."
                return@launch
            }
            plFolder = PlaylistBackup.folderLabel()
            val n = withContext(Dispatchers.IO) { runCatching { PlaylistBackup.exportNow() }.getOrDefault(-1) }
            plFeedback = if (n >= 0) "Pasta definida. ${plural(n, "playlist gravada", "playlists gravadas")}." else "Pasta definida. As playlists serão gravadas quando a biblioteca carregar."
        }
    }

    SettingsPageFrame(
        "Backup",
        intro = "Um arquivo .json com os ajustes, as favoritas, as pastas favoritas, o histórico e as playlists. As letras salvas não entram.",
    ) {
        GroupLabel("Arquivo")
        SettingsGroup {
            ActionRow("Exportar backup", "Escolha onde salvar o arquivo", accent = true) {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                exporter.launch("onda-player-backup-$day.json")
            }
            RowDivider()
            ActionRow("Importar backup", "Substitui os ajustes e as playlists atuais") {
                importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
        Feedback(feedback)
        GroupLabel("Playlists em arquivo")
        SettingsGroup {
            ActionRow(
                if (plFolder == null) "Escolher pasta das playlists" else "Pasta das playlists",
                plFolder ?: "Cada playlist vira um arquivo .m3u8 e é regravada sozinha a cada mudança",
                accent = plFolder == null,
            ) { folderPicker.launch(null) }
            if (plFolder != null) {
                RowDivider()
                ActionRow("Gravar agora", "Atualiza os arquivos das playlists") {
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { runCatching { PlaylistBackup.exportNow() }.getOrDefault(-1) }
                        plFeedback = if (n >= 0) "${plural(n, "playlist gravada", "playlists gravadas")}." else "Não deu para gravar agora."
                    }
                }
                RowDivider()
                ActionRow("Parar o backup automático", "Os arquivos já gravados continuam na pasta") {
                    PlaylistBackup.clearFolder()
                    plFolder = null
                    plFeedback = "Backup automático desligado."
                }
            }
        }
        Feedback(plFeedback)
        Note("Em outro celular, copie a pasta junto com as músicas e use Carregar, na aba Playlists. O Lume acha cada música pelo caminho ou pelo título, artista e duração.")
        Note("As playlists do arquivo .json guardam as músicas pelo número que o Android dá a cada arquivo. Em outro aparelho, ou depois de reinstalar o Android, algumas podem não aparecer.")
    }

    pendingImport?.let { uri ->
        ConfirmDialog(
            "Importar backup?", "Os ajustes, favoritas, histórico e playlists atuais serão trocados pelos do arquivo.", "Importar",
            onConfirm = {
                scope.launch {
                    feedback = when (val r = withContext(Dispatchers.IO) { Backup.import(context, uri) }) {
                        is Backup.Result.Ok -> "Backup importado (${plural(r.entries, "item", "itens")})."
                        is Backup.Result.Failed -> r.reason
                    }
                }
            },
            onDismiss = { pendingImport = null },
        )
    }
}

// ───────────────────────── Sobre ─────────────────────────

private val news = listOf(
    "Letras palavra por palavra, com busca online opcional",
    "Ajustes novos: tema, normalização, Vault, backup e modo leve",
    "Fade de entrada além do fade de saída",
    "Toque longo no logo do Início abre o Audio Lab",
)

private val faq = listOf(
    "O Lume usa internet?" to "Só se você ligar \"Permitir acesso à rede\" em Rede e privacidade, e só para buscar letras. Sem rede, tudo funciona, menos as letras online.",
    "Por que uma música não aparece?" to "Veja Pastas e biblioteca: áudios com menos de 30 segundos, áudios do WhatsApp, pastas ignoradas, faixas ocultas e pastas do Vault trancado ficam escondidos.",
    "Como salvo a minha equalização?" to "No Labs, parte Equalizador: ajuste as bandas e toque em \"Salvar esta EQ\". Vale para o equalizador de 10 bandas e para o Modo Pro. As salvas aparecem em \"Salvas por você\", onde dá para renomear e apagar, e entram no backup.",
    "Editar a música mexe no som?" to "Não. Título, artista, álbum e capa são gravados nas etiquetas do arquivo, e o Lume confere que o áudio ficou idêntico antes de salvar. Dá para editar MP3, FLAC, M4A e OGG; nos outros formatos só o nome do arquivo muda.",
    "O FLAC toca em alta resolução?" to "Com \"Usar o Motor Lume\" ligado em Qualidade de áudio, o FLAC de 24 bits chega ao Android em float de 32 bits, sem perder resolução. O Android ainda pode converter a taxa para a do aparelho.",
    "Por que a letra não vai palavra por palavra?" to "O Lume procura primeiro a letra cantada, com o tempo de cada palavra (Better Lyrics). Quando a música não tem essa versão, a letra vai linha por linha. Também vale palavra por palavra quando o arquivo .lrc ou .ttml tem o tempo de cada palavra.",
)

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    val engine by OndaEngine.status.collectAsState()
    var open by remember { mutableIntStateOf(0) }
    val version = remember { appVersion(context) }
    val output = remember { outputRate(context) }

    SettingsPageFrame("Sobre") {
        val shape = newCorner(OndaShapes.card, 24.dp)
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp).clip(shape)
                .background(OndaColors.Surface).oldOutline(shape, keepOnLight = true).padding(20.dp),
        ) {
            LogoMark()
            Text("Lume", style = OndaType.CardTitle, modifier = Modifier.padding(top = 14.dp))
            Text("Versão $version", style = OndaType.Small)
        }

        GroupLabel("Novidades")
        SettingsGroup {
            news.forEachIndexed { i, n ->
                if (i > 0) RowDivider()
                Text(labsText(n), style = OndaType.Small.copy(color = OndaColors.Text), modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
            }
        }

        GroupLabel("Projeto")
        SettingsGroup {
            LinkRow(OndaIcons.Share, "Código no GitHub", "ionatasr0/onda-player") {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ionatasr0/onda-player")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Accent), contentAlignment = Alignment.Center) {
                    Text("JD", style = OndaType.Button.copy(color = OndaColors.AccentInk))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Desenvolvido por JoojDevs", style = OndaType.Body)
                    Text(labsText("Design, motor de áudio e Audio Lab"), style = OndaType.Tiny)
                }
            }
        }

        GroupLabel("Seu dispositivo")
        SettingsGroup {
            InfoRow("Modelo", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
            RowDivider()
            InfoRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            RowDivider()
            InfoRow("Saída de áudio", output)
            RowDivider()
            InfoRow("Motor", if (engine.active) "Lume · ${engine.codec}" else "Lume")
        }

        GroupLabel("Perguntas frequentes")
        SettingsGroup {
            faq.forEachIndexed { i, (q, a) ->
                if (i > 0) RowDivider()
                Column(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { open = if (open == i) -1 else i }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(q, style = OndaType.Body, modifier = Modifier.weight(1f))
                        Icon(
                            if (open == i) OndaIcons.ChevronDown else OndaIcons.ChevronRight, null,
                            Modifier.size(18.dp), tint = OndaColors.Faint,
                        )
                    }
                    if (open == i) Text(labsText(a), style = OndaType.Small, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }

        GroupLabel("Licenças")
        SettingsGroup {
            InfoRow("Bricolage Grotesque, Sora, Inter, Shrikhand e Space Mono", "SIL Open Font License 1.1")
            RowDivider()
            InfoRow("FFmpeg (WMA e APE)", "LGPL 2.1 ou mais nova")
            RowDivider()
            InfoRow("Medições de fones (AutoEq)", "MIT")
            RowDivider()
            InfoRow("AndroidX e Media3", "Apache 2.0")
            RowDivider()
            InfoRow("JAudioTagger (editar etiquetas)", "LGPL 2.1")
            RowDivider()
            InfoRow("Letras online", "Better Lyrics e LRCLIB")
        }

        Text(
            "Feito com fone no ouvido por JoojDevs",
            style = OndaType.Tiny,
            modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
