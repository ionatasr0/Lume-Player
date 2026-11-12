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
import androidx.compose.foundation.shape.CircleShape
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
import com.interbus.ondaplayer.data.AccountState
import com.interbus.ondaplayer.data.AccountStore
import com.interbus.ondaplayer.data.LyricsConfig
import com.interbus.ondaplayer.data.LyricsTextSize
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.flow.FlowSettings
import com.interbus.ondaplayer.flow.FlowStore
import com.interbus.ondaplayer.flow.OndaFlow
import com.interbus.ondaplayer.lyrics.LyricsRepository
import com.interbus.ondaplayer.online.AccountLibrary
import com.interbus.ondaplayer.playback.CoverRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ───────────────────────── Ajustes (central) ─────────────────────────

@Composable
fun SettingsHomeScreen() {
    val nav = LocalNav.current
    val lyrics by OndaSettings.lyrics.collectAsState()
    val tabs by OndaSettings.tabs.collectAsState()
    val account by AccountStore.state.collectAsState()
    val flow by FlowStore.settings.collectAsState()

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        BackHeader(null, nav.back)
        ScreenTitle("Ajustes", null)

        GroupLabel("Conta")
        SettingsGroup { AccountRow(account) }

        GroupLabel("Onda Flow")
        SettingsGroup {
            SwitchRow(
                "Recomendações automáticas",
                "Sua fila toca primeiro; quando acaba, o Flow continua com músicas parecidas",
                flow.enabled,
            ) { OndaFlow.setEnabled(it) }
            RowDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val alpha = if (flow.enabled) 1f else 0.45f
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Quantas sugestões", style = OndaType.Body.copy(color = OndaColors.Text.copy(alpha = alpha)))
                    Text("Prontas depois da sua fila", style = OndaType.Tiny.copy(color = OndaColors.Muted.copy(alpha = alpha)))
                }
                Stepper(
                    value = flow.windowSize,
                    canDecrease = flow.enabled && flow.windowSize > FlowSettings.MIN_WINDOW,
                    canIncrease = flow.enabled && flow.windowSize < FlowSettings.MAX_WINDOW,
                    onDecrease = { FlowStore.setWindowSize(flow.windowSize - 1) },
                    onIncrease = { FlowStore.setWindowSize(flow.windowSize + 1) },
                )
            }
            RowDivider()
            SwitchRow(
                "Misturar músicas do aparelho",
                "O Flow pode continuar com arquivos locais, inclusive sem rede",
                flow.includeLocal,
                enabled = flow.enabled,
            ) { FlowStore.setIncludeLocal(it) }
        }

        GroupLabel("Ouvir")
        SettingsGroup {
            LinkRow(OndaIcons.Lyrics, "Letras", lyrics.summary()) { nav.open(Route.LyricsSettings) }
            RowDivider()
            LinkRow(OndaIcons.Flask, "Onda Labs", "Equalizador e efeitos") { nav.open(Route.Labs) }
        }

        GroupLabel("App")
        SettingsGroup {
            LinkRow(OndaIcons.Sliders, "Barra de navegação", plural(tabs.visible.size, "aba visível", "abas visíveis")) {
                nav.open(Route.NavSettings)
            }
        }
        Text(
            "O Onda Max usa a internet para o streaming e para as letras.",
            style = OndaType.Tiny,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp),
        )
        Spacer(Modifier.height(140.dp))
    }
}

@Composable
private fun AccountRow(account: AccountState) {
    val nav = LocalNav.current
    when (account) {
        is AccountState.SignedIn -> Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(CoverRef(0L, 0L, account.account.avatarUrl), Modifier.size(44.dp), CircleShape)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(account.account.name, style = OndaType.Body)
                Text(account.account.handle ?: "Conta Google · playlists sincronizadas", style = OndaType.Tiny)
            }
            Text(
                "Sair",
                style = OndaType.Button.copy(color = OndaColors.Soft),
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { AccountLibrary.signOut() }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
        AccountState.Checking -> Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { Text("Verificando a conta…", style = OndaType.Small) }
        else -> LinkRow(
            OndaIcons.Globe,
            if (account == AccountState.Expired) "Entrar de novo" else "Entrar com Google",
            if (account == AccountState.Expired) "A sessão expirou" else "Para ver e criar suas playlists",
        ) { nav.open(Route.Login) }
    }
}

@Composable
private fun Stepper(value: Int, canDecrease: Boolean, canIncrease: Boolean, onDecrease: () -> Unit, onIncrease: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(OndaColors.Surface3).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton("−", "Menos sugestões", canDecrease, onDecrease)
        Text("$value", style = OndaType.Body, modifier = Modifier.padding(horizontal = 8.dp))
        StepButton("+", "Mais sugestões", canIncrease, onIncrease)
    }
}

@Composable
private fun StepButton(symbol: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp, 38.dp).clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, style = OndaType.Title.copy(fontSize = 20.sp, color = OndaColors.Text.copy(alpha = if (enabled) 1f else 0.35f)))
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

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        BackHeader("Ajustes", nav.back)
        Text(
            "Letras",
            style = OndaType.Display.copy(fontSize = OndaType.Display.fontSize * 0.94f),
            modifier = Modifier.padding(start = 20.dp, top = 18.dp, end = 20.dp),
        )

        LyricsPreview(cfg, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp))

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

        GroupLabel("Músicas do aparelho · onde buscar")
        SettingsGroup {
            SwitchRow("1. Arquivo .lrc ou .ttml", "Com o mesmo nome, na pasta da música", cfg.useFiles) { v ->
                update { it.copy(useFiles = v) }
            }
            RowDivider()
            SwitchRow("2. Letra dentro do arquivo", "Tags do MP3, FLAC e M4A", cfg.useEmbedded) { v ->
                update { it.copy(useEmbedded = v) }
            }
            RowDivider()
            SwitchRow("3. Buscar online", "No LRCLIB, banco de letras aberto", cfg.useOnline) { v ->
                update { it.copy(useOnline = v) }
            }
        }
        Text(
            "As músicas do streaming sempre buscam a letra no LRCLIB.",
            style = OndaType.Tiny,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp),
        )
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
                    style = OndaType.Button.copy(color = OndaColors.Accent),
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
                background = Color(0x26FFFFFF), content = OndaColors.Text, height = 46.dp,
            )
        }
        Spacer(Modifier.height(140.dp))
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
                    color = OndaColors.Accent,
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
            style = OndaType.Label.copy(color = OndaColors.Accent),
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
                karaoke -> "Quando a letra não tiver tempo por palavra, o Onda usa linha por linha."
                else -> "A linha inteira acende quando começa a ser cantada."
            },
            style = OndaType.Tiny,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

// ───────────────────────── Peças ─────────────────────────

@Composable
private fun GroupLabel(text: String) {
    SectionLabel(text, Modifier.padding(start = 24.dp, end = 20.dp, top = 26.dp, bottom = 10.dp))
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(RoundedCornerShape(24.dp))
            .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)),
        content = content,
    )
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(OndaColors.Line))
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface3), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = OndaColors.Text)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = OndaType.Body)
            Text(subtitle, style = OndaType.Tiny)
        }
        Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
    }
}

@Composable
private fun SwitchRow(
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
