package com.interbus.ondaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.draw.blur
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.OndaSettings

/**
 * Boas-vindas: cinco telas na primeira abertura (e em Ajustes › Ver o tutorial).
 * A permissão de música é pedida na tela 2. O nome e a saudação ficam só em Ajustes › Aparência.
 */
@Composable
fun OnboardingScreen(onRequestPermission: () -> Unit, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val libState by LibraryRepository.state.collectAsState()
    val look by OndaSettings.appearance.collectAsState()
    val granted = libState !is LibraryState.NoPermission
    val last = 4

    BackHandler(enabled = step > 0) { step-- }
    fun next() { if (step >= last) onDone() else step++ }

    Column(Modifier.fillMaxSize().ondaBackground().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 28.dp)) {
        // Topo: pular (só nas telas 1, 3 e 4; a de permissão não tem).
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            if (step == 0 || step in 2..3) {
                Text(
                    "Pular", style = OndaType.Body.copy(color = OndaColors.Muted),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { onDone() }.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it / 6 * dir }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(160)) { -it / 6 * dir })
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "onboarding",
        ) { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                when (s) {
                    0 -> Page(OndaIcons.Logo, "Seu som, do seu jeito", "O Onda Player toca as músicas que já estão no seu celular, com letras, fila e um player feito para ficar bonito.")
                    1 -> Page(
                        OndaIcons.Folder, "Suas músicas ficam com você",
                        "Para tocar, o Onda Player precisa ler os arquivos de áudio do aparelho. Nada sai do seu celular: a rede vem desligada por padrão.",
                    ) {
                        if (granted) Text("Acesso liberado ✓", style = OndaType.Body.copy(color = OndaColors.AccentOnBg), modifier = Modifier.padding(top = 20.dp))
                    }
                    2 -> {
                        // Sem o ícone grande: o espaço vai para as prévias, que mudam na hora a cada escolha.
                        Text("Deixe com a sua cara", style = OndaType.Display.copy(fontSize = OndaType.Display.fontSize * 0.8f), textAlign = TextAlign.Center)
                        Text("Veja como fica antes de escolher. Dá pra mudar depois em Ajustes.", style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                            PreviewFrame("Início") { HomePreview() }
                            PreviewFrame("Player") { PlayerPreview(look.playerCover, look.seekStyle) }
                        }
                        Label("Tema")
                        Chips(com.interbus.ondaplayer.data.ThemeChoice.entries, look.theme, { it.label }) { t -> OndaSettings.updateAppearance { it.copy(theme = t) } }
                        Label("Capa no player")
                        Chips(com.interbus.ondaplayer.data.PlayerCoverStyle.entries, look.playerCover, { it.label }) { c -> OndaSettings.updateAppearance { it.copy(playerCover = c) } }
                        Label("Barra de tempo")
                        Chips(com.interbus.ondaplayer.data.SeekStyle.entries, look.seekStyle, { it.label }) { st -> OndaSettings.updateAppearance { it.copy(seekStyle = st) } }
                    }
                    3 -> {
                        val play by OndaSettings.playback.collectAsState()
                        Page(OndaIcons.Note, "Blur e volume", "O fundo desfocado da capa e o volume parelho entre as músicas. Os dois podem ser desligados.") {
                            BlurExample(look.blur)
                            Chips(com.interbus.ondaplayer.data.BlurLevel.entries, look.blur, { it.label }) { b -> OndaSettings.updateAppearance { it.copy(blur = b) } }
                            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text("Normalizar o volume", style = OndaType.Body)
                                    Text("Usa as tags ReplayGain, quando existirem", style = OndaType.Tiny)
                                }
                                OndaSwitch(
                                    play.normalize != com.interbus.ondaplayer.data.NormalizeMode.Off,
                                    { on -> OndaSettings.updatePlayback { it.copy(normalize = if (on) com.interbus.ondaplayer.data.NormalizeMode.Track else com.interbus.ondaplayer.data.NormalizeMode.Off) } },
                                )
                            }
                        }
                    }
                    else -> OrganizePage()
                }
            }
        }
        // Rodapé: pontos + botão principal.
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center) {
            repeat(last + 1) { i ->
                val c by animateColorAsState(if (i == step) OndaColors.Accent else OndaColors.Faint, label = "dot")
                Box(Modifier.padding(horizontal = 4.dp).size(if (i == step) 20.dp else 8.dp, 8.dp).clip(CircleShape).background(c))
            }
        }
        val label = when {
            step == 0 -> "Começar"
            step == 1 && !granted -> "Permitir acesso às músicas"
            step == last -> "Bora ouvir"
            else -> "Continuar"
        }
        PillButton(
            label, null,
            { if (step == 1 && !granted) { onRequestPermission(); step++ } else next() },
            Modifier.fillMaxWidth().padding(bottom = 20.dp),
            background = OndaColors.Accent, content = OndaColors.AccentInk,
        )
    }
}

@Composable
private fun Page(icon: ImageVector, title: String, text: String, extra: @Composable () -> Unit = {}) {
    Box(Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)).background(OndaColors.Surface3), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(icon, null, Modifier.size(44.dp), tint = OndaColors.AccentOnBg)
    }
    Text(title, style = OndaType.Display.copy(fontSize = OndaType.Display.fontSize * 0.8f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 28.dp))
    Text(text, style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
    extra()
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = 22.dp).height(52.dp).clip(RoundedCornerShape(16.dp)).background(OndaColors.Surface3).padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text("Como o Onda Player chama você", style = OndaType.Body.copy(color = OndaColors.Faint, fontWeight = FontWeight.Normal))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = OndaType.Body.copy(fontWeight = FontWeight.Normal),
            cursorBrush = SolidColor(OndaColors.Accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = OndaType.Label, modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp))
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Text(
                label(o),
                style = OndaType.Small.copy(color = if (on) OndaColors.AccentInk else OndaColors.Text, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (on) OndaColors.Accent else OndaColors.Surface3)
                    .clickable(role = Role.RadioButton) { onPick(o) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** Exemplo do fundo desfocado: uma "capa" de mentira, ao fundo (com o blur escolhido) e inteira na frente. */
@Composable
private fun BlurExample(level: com.interbus.ondaplayer.data.BlurLevel) {
    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp).height(150.dp).clip(RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
        val blurMod = if (level.factor > 0f && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
            Modifier.blur((28 * level.factor).dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle) else Modifier
        Box(Modifier.fillMaxSize().then(blurMod)) { SampleArt(Modifier.fillMaxSize()) }
        SampleArt(Modifier.size(104.dp).clip(RoundedCornerShape(14.dp)))
    }
}

@Composable
private fun SampleArt(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        drawRect(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF2F5D50), androidx.compose.ui.graphics.Color(0xFFCDEB7A))))
        drawCircle(androidx.compose.ui.graphics.Color(0xFFF4F3EE), radius = size.minDimension * 0.22f, center = androidx.compose.ui.geometry.Offset(size.width * 0.35f, size.height * 0.4f))
        drawCircle(androidx.compose.ui.graphics.Color(0xFF1B1D1C), radius = size.minDimension * 0.14f, center = androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.62f))
        drawRect(androidx.compose.ui.graphics.Color(0xFFE8744A), topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.1f, size.height * 0.78f), size = androidx.compose.ui.geometry.Size(size.width * 0.8f, size.height * 0.08f))
    }
}


// ───────────────────────── Prévias do "Deixe com a sua cara" ─────────────────────────

/** Um celularzinho de exemplo, com o nome embaixo. */
@Composable
private fun PreviewFrame(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.width(140.dp).height(250.dp).clip(RoundedCornerShape(22.dp))
                .border(1.5.dp, OndaColors.Line, RoundedCornerShape(22.dp)),
        ) { content() }
        Text(label, style = OndaType.Tiny, modifier = Modifier.padding(top = 6.dp))
    }
}

private val sampleTints = listOf(
    androidx.compose.ui.graphics.Color(0xFF2F5D50) to androidx.compose.ui.graphics.Color(0xFFCDEB7A),
    androidx.compose.ui.graphics.Color(0xFF6B2D5C) to androidx.compose.ui.graphics.Color(0xFFF2A65A),
    androidx.compose.ui.graphics.Color(0xFF1F3F6E) to androidx.compose.ui.graphics.Color(0xFF7FD1E8),
    androidx.compose.ui.graphics.Color(0xFF5C3A1E) to androidx.compose.ui.graphics.Color(0xFFE8C872),
)

@Composable
private fun TinyArt(i: Int, modifier: Modifier) {
    val (a, b) = sampleTints[i % sampleTints.size]
    androidx.compose.foundation.Canvas(modifier) {
        drawRect(androidx.compose.ui.graphics.Brush.linearGradient(listOf(a, b)))
        drawCircle(androidx.compose.ui.graphics.Color(0x66FFFFFF), radius = size.minDimension * 0.22f, center = androidx.compose.ui.geometry.Offset(size.width * 0.35f, size.height * 0.4f))
    }
}

/** O Início no tema escolhido: fundo, cartões, miniplayer e a barra de abas (com o vidro, no Glass). */
@Composable
private fun HomePreview() {
    Box(Modifier.fillMaxSize().ondaBackground()) {
        Column(Modifier.padding(10.dp)) {
            Text("onda.", style = OndaType.Body.copy(fontWeight = FontWeight.ExtraBold, color = OndaColors.Text))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.height(12.dp).width(36.dp).clip(RoundedCornerShape(50)).background(OndaColors.Accent))
                Box(Modifier.height(12.dp).width(30.dp).clip(RoundedCornerShape(50)).background(OndaColors.Surface2).glassRim(RoundedCornerShape(50)))
            }
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(2) { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(2) { c -> TinyArt(r * 2 + c, Modifier.size(54.dp).clip(RoundedCornerShape(10.dp))) }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val mini = RoundedCornerShape(12.dp)
            Row(
                Modifier.fillMaxWidth().height(30.dp).clip(mini).background(OndaColors.Float)
                    .border(1.dp, OndaColors.Line, mini).lagrima(mini).padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TinyArt(0, Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)))
                Box(Modifier.padding(start = 6.dp).weight(1f).height(6.dp).clip(RoundedCornerShape(50)).background(OndaColors.Text.copy(alpha = 0.7f)))
                Box(Modifier.padding(start = 6.dp).size(18.dp).clip(CircleShape).background(OndaColors.Text))
            }
            val cap = RoundedCornerShape(50)
            Row(
                Modifier.fillMaxWidth().height(30.dp).clip(cap).background(OndaColors.Float)
                    .border(1.dp, OndaColors.Line, cap).glassRim(cap).padding(3.dp),
            ) {
                repeat(4) { i ->
                    Box(
                        Modifier.weight(1f).fillMaxSize().clip(cap)
                            .then(if (i == 0) Modifier.background(OndaColors.On).lagrima(cap) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(7.dp).clip(CircleShape).background(if (i == 0) OndaColors.AccentOnBg else OndaColors.Muted)) }
                }
            }
        }
    }
}

/** O player com a capa e a barra de tempo escolhidas. */
@Composable
private fun PlayerPreview(cover: com.interbus.ondaplayer.data.PlayerCoverStyle, seek: com.interbus.ondaplayer.data.SeekStyle) {
    val base = PlayerTint.base
    val ink = androidx.compose.ui.graphics.Color(0xFFF4F3EE)
    Column(Modifier.fillMaxSize().background(base)) {
        if (cover == com.interbus.ondaplayer.data.PlayerCoverStyle.Classica) {
            // Clássica: capa quadrada inteira, com o fundo borrado (aqui, a capa bem apagada) atrás.
            Box(Modifier.fillMaxWidth().height(132.dp)) {
                TinyArt(0, Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f })
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to androidx.compose.ui.graphics.Color.Transparent, 1f to base)))
                TinyArt(0, Modifier.align(Alignment.Center).padding(top = 14.dp).size(96.dp).clip(RoundedCornerShape(12.dp)))
            }
        } else {
            // Mini imersiva: de ponta a ponta, só até um pouco mais da metade, dissolvendo no fundo.
            Box(Modifier.fillMaxWidth().height(132.dp)) {
                TinyArt(0, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.55f to androidx.compose.ui.graphics.Color.Transparent, 1f to base)))
            }
        }
        Column(Modifier.padding(horizontal = 10.dp)) {
            Box(Modifier.padding(top = 8.dp).height(9.dp).width(84.dp).clip(RoundedCornerShape(50)).background(ink))
            Box(Modifier.padding(top = 5.dp).height(7.dp).width(52.dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.5f)))
            val accent = DarkColors.Accent
            androidx.compose.foundation.Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(22.dp)) {
                val p = 0.45f
                if (seek == com.interbus.ondaplayer.data.SeekStyle.Ondinha) {
                    val n = 26
                    val gap = 1.5.dp.toPx()
                    val w = (size.width - gap * (n - 1)) / n
                    for (i in 0 until n) {
                        val h = size.height * (0.25f + 0.75f * kotlin.math.abs(kotlin.math.sin(i * 0.55f) * kotlin.math.cos(i * 0.17f)))
                        val x = i * (w + gap)
                        drawRoundRect(
                            if ((i + 0.5f) / n <= p) accent else ink.copy(alpha = 0.25f),
                            androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2f), androidx.compose.ui.geometry.Size(w, h),
                            androidx.compose.ui.geometry.CornerRadius(w / 2f),
                        )
                    }
                    drawRect(ink, androidx.compose.ui.geometry.Offset(size.width * p - 1f, 0f), androidx.compose.ui.geometry.Size(2f, size.height))
                } else {
                    val y = size.height / 2f
                    val h = 3.dp.toPx()
                    drawRoundRect(ink.copy(alpha = 0.25f), androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
                    drawRoundRect(accent, androidx.compose.ui.geometry.Offset(0f, y - h / 2), androidx.compose.ui.geometry.Size(size.width * p, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
                    drawCircle(ink, 5.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width * p, y))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(ink.copy(alpha = 0.6f)))
                Box(Modifier.size(34.dp).clip(CircleShape).background(ink).lagrima(CircleShape, light = false))
                Box(Modifier.size(10.dp).clip(CircleShape).background(ink.copy(alpha = 0.6f)))
            }
        }
    }
}


// ───────────────────────── Organize do seu jeito ─────────────────────────

/** Início (álbuns e artistas na barra ou dentro do Início, modo, ordem e grade) e de onde vêm as letras. */
@Composable
private fun OrganizePage() {
    val look by OndaSettings.appearance.collectAsState()
    val lyr by OndaSettings.lyrics.collectAsState()
    Text("Organize do seu jeito", style = OndaType.Display.copy(fontSize = OndaType.Display.fontSize * 0.8f), textAlign = TextAlign.Center)
    Text("Como o Início mostra suas músicas e de onde vêm as letras. Tudo fica em Ajustes depois.", style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    // Prévia ao vivo do Início: muda a cada escolha logo abaixo.
    Box(Modifier.padding(top = 16.dp)) {
        PreviewFrame("Início") { OrganizePreview(look) }
    }

    Label("Álbuns e artistas")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OptionCard("No Início", "Troca no botão Organizar", !look.simpleHome, Modifier.weight(1f)) {
            OndaSettings.updateAppearance { it.copy(simpleHome = false) }
        }
        OptionCard("Na barra", "Abas próprias; Início com favoritos", look.simpleHome, Modifier.weight(1f)) {
            OndaSettings.updateAppearance { it.copy(simpleHome = true) }
        }
    }
    if (!look.simpleHome) {
        Label("O Início mostra")
        Chips(com.interbus.ondaplayer.data.HomeView.entries, look.homeView, { it.label }) { v -> OndaSettings.updateAppearance { it.copy(homeView = v) } }
    }
    Label("Ordenar por")
    Chips(com.interbus.ondaplayer.data.HomeSort.entries, look.homeSort, { it.label }) { o -> OndaSettings.updateAppearance { it.copy(homeSort = o) } }
    if (!look.simpleHome) {
        val v = look.homeView
        val opts = if (v == com.interbus.ondaplayer.data.HomeView.Faixas) listOf(1, 2, 3, 4) else listOf(2, 3, 4)
        fun name(n: Int) = if (n == 1) "Lista" else "$n×$n"
        Label("Visual")
        Chips(opts, look.colsFor(v), { name(it) }) { n ->
            OndaSettings.updateAppearance {
                when (v) {
                    com.interbus.ondaplayer.data.HomeView.Faixas -> it.copy(trackCols = n)
                    com.interbus.ondaplayer.data.HomeView.Albuns -> it.copy(albumCols = n)
                    com.interbus.ondaplayer.data.HomeView.Artistas -> it.copy(artistCols = n)
                }
            }
        }
    }

    Label("Letras")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OptionCard("Só do aparelho", "Arquivos .lrc e letras nas tags", !lyr.useOnline, Modifier.weight(1f)) {
            OndaSettings.updateLyrics { it.copy(useOnline = false) }
        }
        OptionCard("Buscar online", "Quando não tiver no aparelho", lyr.useOnline, Modifier.weight(1f)) {
            OndaSettings.updateLyrics { it.copy(useOnline = true) }
            // Escolher a busca online é a permissão: só as letras usam a internet.
            OndaSettings.setNetworkAllowed(true)
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Palavra por palavra", style = OndaType.Body)
            Text("Quando a letra tiver o tempo de cada palavra", style = OndaType.Tiny)
        }
        OndaSwitch(lyr.wordByWord, { on -> OndaSettings.updateLyrics { it.copy(wordByWord = on) } })
    }
}

@Composable
private fun OptionCard(title: String, desc: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(if (selected) OndaColors.Accent.copy(alpha = 0.16f) else OndaColors.Surface3)
            .border(2.dp, if (selected) OndaColors.Accent else androidx.compose.ui.graphics.Color.Transparent, shape)
            .glassRim(shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
    ) {
        Text(title, style = OndaType.Body)
        Text(desc, style = OndaType.Tiny, modifier = Modifier.padding(top = 3.dp))
    }
}


/** Início de exemplo com o modo, a grade e a barra escolhidos (álbuns e artistas no Início ou na barra). */
@Composable
private fun OrganizePreview(look: com.interbus.ondaplayer.data.AppearanceConfig) {
    val view = if (look.simpleHome) com.interbus.ondaplayer.data.HomeView.Faixas else look.homeView
    val cols = if (look.simpleHome) 1 else look.colsFor(view)
    val artist = view == com.interbus.ondaplayer.data.HomeView.Artistas
    val line = OndaColors.Text.copy(alpha = 0.75f)
    val dim = OndaColors.Text.copy(alpha = 0.35f)
    Box(Modifier.fillMaxSize().ondaBackground()) {
        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp)) {
            Text("onda.", style = OndaType.Body.copy(fontWeight = FontWeight.ExtraBold, color = OndaColors.Text))
            if (look.simpleHome) {
                // Início simples: favoritos no topo.
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TinyArt(1, Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(8.dp)))
                    TinyArt(2, Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(8.dp)))
                }
            }
            Text(view.label, style = OndaType.Tiny.copy(color = OndaColors.Text, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
            if (cols == 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(if (look.simpleHome) 4 else 6) { i ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TinyArt(i, Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)))
                            Column(Modifier.padding(start = 6.dp)) {
                                Box(Modifier.height(5.dp).width(56.dp).clip(RoundedCornerShape(50)).background(line))
                                Box(Modifier.padding(top = 3.dp).height(4.dp).width(36.dp).clip(RoundedCornerShape(50)).background(dim))
                            }
                        }
                    }
                }
            } else {
                val gap = if (cols == 4) 4.dp else 6.dp
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(if (cols == 2) 2 else cols) { r ->
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            repeat(cols) { c ->
                                Column(Modifier.weight(1f)) {
                                    TinyArt(
                                        r * cols + c,
                                        Modifier.fillMaxWidth().aspectRatio(1f).clip(if (artist) CircleShape else RoundedCornerShape(if (cols == 4) 4.dp else 7.dp)),
                                    )
                                    if (cols < 4) Box(Modifier.padding(top = 3.dp).height(4.dp).fillMaxWidth(0.8f).clip(RoundedCornerShape(50)).background(line))
                                }
                            }
                        }
                    }
                }
            }
        }
        // Barra de abas: 4 no padrão; no Início simples, Álbuns e Artistas ganham abas (6).
        val cap = RoundedCornerShape(50)
        Row(
            Modifier.align(Alignment.BottomCenter).padding(6.dp).fillMaxWidth().height(26.dp).clip(cap).background(OndaColors.Float)
                .border(1.dp, OndaColors.Line, cap).glassRim(cap).padding(3.dp),
        ) {
            repeat(if (look.simpleHome) 6 else 4) { i ->
                Box(
                    Modifier.weight(1f).fillMaxSize().clip(cap).then(if (i == 0) Modifier.background(OndaColors.On).lagrima(cap) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(6.dp).clip(CircleShape).background(if (i == 0) OndaColors.AccentOnBg else OndaColors.Muted)) }
            }
        }
    }
}
