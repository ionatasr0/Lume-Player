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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
 * A permissão de música é pedida na tela 2; o nome e a saudação, na 3 (desligada por padrão).
 */
@Composable
fun OnboardingScreen(onRequestPermission: () -> Unit, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val libState by LibraryRepository.state.collectAsState()
    val look by OndaSettings.appearance.collectAsState()
    val granted = libState !is LibraryState.NoPermission
    val last = 6

    BackHandler(enabled = step > 0) { step-- }
    fun next() { if (step >= last) onDone() else step++ }

    Column(Modifier.fillMaxSize().background(OndaColors.Bg).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 28.dp)) {
        // Topo: pular (só nas telas 1, 3 e 4; a de permissão não tem).
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            if (step == 0 || step in 2..5) {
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
                    2 -> Page(OndaIcons.Heart, "Como posso te chamar?", "Opcional. Se quiser, o Onda Player te cumprimenta no topo do Início.") {
                        NameField(look.name) { v -> OndaSettings.updateAppearance { it.copy(name = v.take(24)) } }
                        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Mostrar saudação no Início", style = OndaType.Body, modifier = Modifier.weight(1f).padding(end = 12.dp))
                            OndaSwitch(look.welcome, { v -> OndaSettings.updateAppearance { it.copy(welcome = v) } })
                        }
                    }
                    3 -> Page(OndaIcons.Wave, "Deixe com a sua cara", "Escolha o tema e como a capa aparece no player. Dá pra mudar depois em Ajustes.") {
                        Label("Tema")
                        Chips(com.interbus.ondaplayer.data.ThemeChoice.entries, look.theme, { it.label }) { t -> OndaSettings.updateAppearance { it.copy(theme = t) } }
                        Label("Capa no player")
                        Chips(com.interbus.ondaplayer.data.PlayerCoverStyle.entries, look.playerCover, { it.label }) { c -> OndaSettings.updateAppearance { it.copy(playerCover = c) } }
                    }
                    4 -> {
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
                    5 -> Page(
                        OndaIcons.Grid, "Organize do seu jeito",
                        "No botão Organizar, da tela Início, você escolhe mostrar álbuns, faixas ou artistas e quantos por linha: de 2×2 até 4×4.",
                    )
                    else -> Page(
                        OndaIcons.Lyrics, "Player, Letras e Labs",
                        "No player, deslize entre capa, letras sem desfoque e o Labs, com os recursos extras do Onda Player.",
                    )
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
