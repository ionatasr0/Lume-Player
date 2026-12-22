package com.interbus.ondaplayer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.interbus.ondaplayer.playback.OutputRoute
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.interbus.ondaplayer.data.EqLibrary
import com.interbus.ondaplayer.data.LabsConfig
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.EqPresets
import com.interbus.ondaplayer.data.OndaSettings
import kotlin.math.roundToInt

/** As partes do Labs. No Retrô, uma de cada vez; na interface nova, tudo numa tela só. */
private enum class LabsSection(val label: String) {
    Equalizador("Equalizador"),
    Efeitos("Efeitos"),
    Fone("Fone e palco"),
    Reproducao("Reprodução"),
}

@Composable
fun LabsScreen(asTab: Boolean = false) {
    if (OndaShapes.flat) LabsOnePage(asTab) else LabsByParts(asTab)
}

/** Interface nova: o equalizador aberto e, embaixo, as outras partes, que abrem no lugar (uma por vez). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabsOnePage(asTab: Boolean) {
    val nav = LocalNav.current
    val cfg by OndaSettings.labs.collectAsState()
    val bitPerfect by OutputRoute.bitPerfectActive.collectAsState()
    var open by rememberSaveable { mutableIntStateOf(-1) }
    val scroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Medidas para a rolagem: não são estado, mudar não redesenha nada.
    val tapped = remember { booleanArrayOf(false) }
    val openHeight = remember { intArrayOf(0) }
    val rowY = remember { FloatArray(LabsSection.entries.size) }

    fun toggle(i: Int) {
        val closing = open == i
        // Fechou uma parte acima: a rolagem desconta a altura dela e a linha tocada não pula.
        if (open in 0 until i) scroll.dispatchRawDelta(-openHeight[0].toFloat())
        openHeight[0] = 0
        tapped[0] = true
        open = if (closing) -1 else i
        if (!closing) scope.launch {
            // Dois quadros: a parte nova já foi montada e medida.
            withFrameNanos { }
            withFrameNanos { }
            val target = rowY[i].roundToInt()
            if (target > scroll.value) {
                if (OndaLook.animations) scroll.animateScrollTo(target, tween(320)) else scroll.scrollTo(target)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(scroll),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Deitado ou em tela larga, o conteúdo não estica de ponta a ponta.
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            if (!asTab) BackHeader(null, nav.back)
            // Com letra grande no Android, a ação desce para a linha de baixo em vez de cortar o título.
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp).heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Lume Labs", style = OndaType.PageTitle, maxLines = 1, modifier = Modifier.align(Alignment.CenterVertically))
                Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                    if (cfg.changesSound()) TextAction("Voltar ao original", { backToOriginal(cfg) })
                    if (asTab) SearchAction()
                }
            }

            EqualizerCard(cfg)

            // Embaixo do equalizador: se o texto quebrar em duas linhas, as bandas não saem do lugar.
            val on = remember(cfg) { activeEffects(cfg) }
            Text(
                when {
                    bitPerfect -> "Bit perfect ativo: nenhum ajuste muda o som agora."
                    on.isEmpty() -> "Som natural: nenhum ajuste ligado."
                    else -> "Ligado agora: ${on.joinToString(", ")}"
                },
                style = OndaType.Tiny,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
            )

            LabsSection.entries.forEachIndexed { i, sec ->
                if (sec != LabsSection.Equalizador) key(sec) {
                    Column(Modifier.fillMaxWidth().onPlaced { rowY[i] = it.positionInParent().y }) {
                        LabsRow(
                            icon = when (sec) {
                                LabsSection.Efeitos -> OndaIcons.Flask
                                LabsSection.Fone -> HeadphoneIcon
                                else -> OndaIcons.Disc
                            },
                            title = sec.label,
                            summary = when (sec) {
                                LabsSection.Efeitos -> effectsSummary(cfg)
                                LabsSection.Fone -> headphoneSummary(cfg)
                                else -> playbackSummary(cfg)
                            },
                            open = open == i,
                            onClick = { toggle(i) },
                        )
                        if (open == i) {
                            Column(Modifier.fillMaxWidth().onSizeChanged { openHeight[0] = it.height }) {
                                Reveal(animate = tapped[0] && OndaLook.animations) {
                                    when (sec) {
                                        LabsSection.Efeitos -> EffectsSection(cfg)
                                        LabsSection.Fone -> HeadphoneSection(cfg)
                                        else -> PlaybackSection(cfg)
                                    }
                                    Spacer(Modifier.height(14.dp))
                                }
                            }
                        }
                    }
                }
            }

            Text(
                "Os efeitos valem para tudo o que tocar no Lume.",
                style = OndaType.Tiny,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
        Spacer(Modifier.height(LocalBottomSpace.current))
    }
}

/** Linha de uma parte do Labs: ícone, nome, como ela está agora e a seta (virada para baixo quando aberta). */
@Composable
private fun LabsRow(icon: ImageVector, title: String, summary: String, open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "labsRow")
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = if (open) "Fechar $title" else "Abrir $title", onClick = onClick)
            .semantics { stateDescription = if (open) "Aberto" else "Fechado" }
            .padding(horizontal = 20.dp).heightIn(min = 62.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = OndaColors.Muted)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, style = OndaType.Body, maxLines = 1)
            Text(summary, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp).graphicsLayer { rotationZ = turn }, tint = OndaColors.Muted)
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(OndaColors.Line))
}

/** Abre para baixo só quando a pessoa tocou; ao voltar para a tela, já aparece aberta. */
@Composable
private fun Reveal(animate: Boolean, content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(!animate).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = state,
        enter = expandVertically(tween(220), expandFrom = Alignment.Top) + fadeIn(tween(220)),
        exit = ExitTransition.None,
    ) { Column(Modifier.fillMaxWidth()) { content() } }
}

/** O equalizador inteiro num cartão: estilos, 10 bandas, salvar, 32 bandas, graves e Modo Pro. */
@Composable
private fun EqualizerCard(cfg: LabsConfig) {
    val library by OndaSettings.eqLibrary.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (expanded) ProEqFullScreen { expanded = false }
    LabCard("Equalizador", eqPhrase(cfg), trailing = {
        OndaSwitch(cfg.eqEnabled, { on -> OndaSettings.updateLabs { it.copy(eqEnabled = on) } })
    }) {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            eqPresetsOrdered.forEach { (name, gains) ->
                LabChip(name, cfg.preset == name) { OndaSettings.updateLabs { it.copy(preset = name, gains = gains, eqEnabled = true) } }
            }
            // As salvas pela pessoa, na mesma fileira.
            library.simple.forEach { e ->
                LabChip(e.name, cfg.preset == e.name) { OndaSettings.updateLabs { it.copy(preset = e.name, gains = e.gains, eqEnabled = true) } }
            }
            if (cfg.preset == EqPresets.CUSTOM) LabChip(EqPresets.CUSTOM, true) {}
        }
        EqBands(cfg.gains, enabled = cfg.eqEnabled && !cfg.proEq, onChange = { index, db ->
            OndaSettings.updateLabs { c ->
                c.copy(preset = EqPresets.CUSTOM, eqEnabled = true, gains = c.gains.toMutableList().also { it[index] = db })
            }
        }, showValues = true)
        EqRegions()
        Hint("Arraste as bandas. Toque duplo zera a banda.")
        SavedEqActions(
            pro = false,
            library = library,
            current = cfg.preset.takeIf { library.find(false, it) != null },
            gains = cfg.gains,
            onSelected = { name -> OndaSettings.updateLabs { it.copy(preset = name, eqEnabled = true) } },
            onCurrentGone = { OndaSettings.updateLabs { it.copy(preset = EqPresets.CUSTOM) } },
            trailing = { TextAction("Abrir 32 bandas", { expanded = true }, color = OndaColors.AccentOnBg) },
        )
        LabDivider()
        BassSlider(cfg, "Graves reforçados", "Mais peso embaixo, sem mexer no resto")
        LabDivider(top = 0.dp)
        ToggleRow("Modo Pro", "32 bandas, de 20 Hz a 20 kHz, no lugar das 10 de cima", cfg.proEq) { on ->
            OndaSettings.updateLabs { it.copy(proEq = on) }
        }
        ProModeContent(cfg, library)
    }
}

/** Sob as bandas, em que parte do som elas mexem: nome, primeira e última banda. */
private val eqRegions = listOf(Triple("Graves", 0, 3), Triple("Voz", 4, 6), Triple("Agudos", 7, 9))

/** Graves, Voz e Agudos com uma linha fina, nas mesmas colunas de [EqBands] (28dp, espalhadas por igual). */
@Composable
private fun EqRegions() {
    val line = OndaColors.Faint.copy(alpha = 0.6f)
    Layout(
        content = { eqRegions.forEach { (name, _, _) -> Text(name, style = OndaType.Tiny.copy(color = OndaColors.Text), maxLines = 1) } },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).drawBehind {
            val band = 28.dp.toPx()
            val step = (size.width - band) / 9f
            val inset = 4.dp.toPx()
            eqRegions.forEach { (_, first, last) ->
                drawLine(line, Offset(step * first + inset, 0f), Offset(step * last + band - inset, 0f), strokeWidth = 1.dp.toPx())
            }
        },
    ) { texts, constraints ->
        val placeables = texts.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val band = 28.dp.toPx()
        val step = (constraints.maxWidth - band) / 9f
        val top = 6.dp.roundToPx()
        layout(constraints.maxWidth, top + placeables.maxOf { it.height }) {
            placeables.forEachIndexed { i, p ->
                val (_, first, last) = eqRegions[i]
                val center = band / 2f + step * (first + last) / 2f
                p.place((center - p.width / 2f).roundToInt(), top)
            }
        }
    }
}

/** Os estilos na ordem da interface nova: a JM-1 (o neutro do Lume) logo depois do Plano. */
internal val eqPresetsOrdered: List<Pair<String, List<Float>>> by lazy {
    val first = listOf("Plano", "JM-1")
    EqPresets.all.toList().sortedBy { (name, _) -> first.indexOf(name).let { if (it < 0) first.size else it } }
}

/** O que o equalizador está fazendo, em português simples. */
private fun eqPhrase(c: LabsConfig): String = when {
    c.proEq -> "O Modo Pro está no lugar deste"
    !c.eqEnabled -> "Desligado"
    c.gains.all { it == 0f } -> "Não muda o som"
    else -> when (c.preset) {
        "JM-1" -> "O som neutro do Lume"
        "Quente" -> "Graves cheios e voz mais macia"
        "Mais graves" -> "Mais graves, sem mexer na voz"
        "Mais médios" -> "Voz e instrumentos na frente"
        "Mais agudos" -> "Mais brilho nos agudos"
        "Vocal" -> "A voz na frente"
        "V" -> "Graves e agudos fortes, voz atrás"
        "U" -> "Graves e agudos um pouco acima"
        "M" -> "Mais corpo e mais presença"
        "W" -> "Graves, voz e agudos em destaque"
        EqPresets.CUSTOM -> "Ajustado por você"
        else -> "Salva por você: ${c.preset}"
    }
}

/** Efeitos ligados, só os nomes, na ordem em que aparecem na parte Efeitos. */
private fun effectsSummary(c: LabsConfig): String = buildList {
    when (c.funMode) { 1 -> add("Nightcore"); 2 -> add("Festa ao lado"); 3 -> add("Imersivo") }
    if (c.slowed) add("Slowed")
    if (c.reverb > 0) add("Reverb")
    if (c.surround) add("8D")
    if (c.echo > 0) add("Eco")
    if (c.chorus > 0) add("Chorus")
    if (c.exciter > 0) add("Brilho")
    if (c.deEsser > 0) add("Menos \"S\"")
    if (c.toneBass != 0) add("Grave")
    if (c.toneTreble != 0) add("Agudo")
    when (c.vintage) { 1 -> add("Vinil"); 2 -> add("Fita cassete"); 3 -> add("Rádio AM") }
    if (c.night > 0) add("Volume noturno")
}.joinToString(", ").ifEmpty { "Nenhum ligado" }

private fun headphoneSummary(c: LabsConfig): String = buildList {
    if (c.hpMine.isNotBlank()) {
        // A chave do fone é "nome|tipo"; a curva dele só vale com o Modo Pro ligado.
        val name = c.hpMine.substringBeforeLast('|').let { if (it == com.interbus.ondaplayer.data.HeadphoneDb.TYPICAL) "Fone típico" else it }
        add(if (c.proEq) name else "$name (Modo Pro desligado)")
    }
    if (c.crossfeed > 0) add("Crossfeed")
    if (c.width != 100) add(if (c.width == 0) "Mono" else "Largura ${c.width}%")
    if (c.karaoke) add("Karaokê")
}.joinToString(", ").ifEmpty { "Sem perfil, palco normal" }

/** Velocidade de agora, como o player calcula: o Nightcore manda; senão, vale o Slowed. */
private fun speedPercent(c: LabsConfig): Int = if (c.funMode == 1) 125 else if (c.slowed) c.slowSpeed.coerceIn(50, 100) else 100

private fun speedText(percent: Int): String = "${"%.2f".format(percent / 100f).replace('.', ',')}×"

private fun playbackSummary(c: LabsConfig): String = buildList {
    val speed = speedPercent(c)
    add(if (speed == 100) "Velocidade normal" else "Velocidade ${speedText(speed)}")
    if (c.fadeOut) add("Fade ${c.fadeSeconds} s")
    if (c.skipSilence) add("Pular silêncios")
}.joinToString(", ")

/** Fone de ouvido, no mesmo traço dos outros ícones. */
private val HeadphoneIcon: ImageVector by lazy {
    ImageVector.Builder("headphone", 24.dp, 24.dp, 24f, 24f).apply {
        listOf("M4,15 v-3 a8,8 0 0 1 16,0 v3", "M4,14 h3 v6 h-3 Z", "M17,14 h3 v6 h-3 Z").forEach { d ->
            addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}

/** Tema Retrô: uma parte de cada vez, com o seletor em cima. */
@Composable
private fun LabsByParts(asTab: Boolean) {
    val nav = LocalNav.current
    val cfg by OndaSettings.labs.collectAsState()
    var section by rememberSaveable { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    val current = LabsSection.entries[section.coerceIn(0, LabsSection.entries.lastIndex)]
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(scroll),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Deitado ou em tela larga, o conteúdo não estica de ponta a ponta.
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            // Como aba da barra não há para onde voltar: fica só o rótulo.
            if (asTab) Text("Seu jeito de ouvir", style = OndaType.Small, modifier = Modifier.padding(start = 20.dp, top = 22.dp))
            else BackHeader("Seu jeito de ouvir", nav.back)
            Text("Lume Labs", style = OndaType.PageTitle, maxLines = 1, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp))

            ActiveSummary(cfg)

            // Seletor das partes: rola de lado se não couber, nunca corta o nome.
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LabsSection.entries.forEachIndexed { i, sec ->
                    AccentChip(sec.label, i == section) {
                        if (section != i) {
                            section = i
                            // Outra parte: a tela volta para o topo.
                            scope.launch { scroll.scrollTo(0) }
                        }
                    }
                }
            }

            when (current) {
                LabsSection.Equalizador -> EqualizerSection(cfg)
                LabsSection.Efeitos -> EffectsSection(cfg)
                LabsSection.Fone -> HeadphoneSection(cfg)
                LabsSection.Reproducao -> PlaybackSection(cfg)
            }

            Text(
                "Os efeitos valem para tudo o que tocar no Lume.",
                style = OndaType.Tiny,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        }
        Spacer(Modifier.height(LocalBottomSpace.current))
    }
}

/** O que está mudando o som agora, em pílulas, com o botão de desligar os efeitos (com Desfazer). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveSummary(cfg: LabsConfig) {
    val on = remember(cfg) { activeEffects(cfg) }
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp).clip(RoundedCornerShape(20.dp))
            .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(20.dp)).padding(14.dp),
    ) {
        Text(if (on.isEmpty()) "Som natural" else "Ligado agora", style = OndaType.Label)
        if (on.isEmpty()) {
            Text("Nenhum ajuste mudando o som. Escolha uma parte abaixo.", style = OndaType.Small, modifier = Modifier.padding(top = 6.dp))
        } else {
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                on.forEach { name ->
                    Text(
                        name, maxLines = 1,
                        style = OndaType.Tiny.copy(color = OndaColors.Text),
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(OndaColors.Surface2).padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            if (cfg.hasSoundEffects()) {
                Row(
                    Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).border(1.dp, OndaColors.Line, RoundedCornerShape(50))
                        .clickable(role = Role.Button) { turnOffEffects(cfg) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(OndaIcons.Close, null, Modifier.size(14.dp), tint = OndaColors.Text)
                    Text("Desligar efeitos", style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize), maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

/** Desliga os efeitos de uma vez, com Desfazer. O equalizador, os graves e o perfil do fone ficam. */
private fun turnOffEffects(before: LabsConfig) {
    OndaSettings.updateLabs { it.withoutSoundEffects() }
    Notice.show("Efeitos desligados. O equalizador continua.", "Desfazer") { OndaSettings.updateLabs { before } }
}

/** Nomes curtos do que está ligado, na ordem das partes do Labs. */
private fun activeEffects(c: LabsConfig): List<String> = buildList {
    if (c.eqEnabled && !c.proEq && c.gains.any { it != 0f }) add("EQ ${c.preset}")
    // Os graves passam pelo equalizador e o perfil do fone, pelo Modo Pro: sem eles, não mudam o som.
    val flat = OndaShapes.flat
    if (c.bass > 0 && (!flat || c.eqEnabled)) add("Graves ${c.bass / 10}%")
    if (c.proEq) add("Modo Pro")
    when (c.funMode) { 1 -> add("Nightcore"); 2 -> add("Festa ao lado"); 3 -> add("Imersivo") }
    if (c.slowed) add("Slowed ${"%.2f".format(c.slowSpeed / 100f).replace('.', ',')}×")
    if (c.reverb > 0) add("Reverb ${c.reverb}%")
    if (c.surround) add("8D")
    if (c.echo > 0) add("Eco")
    if (c.chorus > 0) add("Chorus")
    if (c.exciter > 0) add("Brilho")
    if (c.deEsser > 0) add("Menos \"S\"")
    if (c.toneBass != 0 || c.toneTreble != 0) add("Tom")
    when (c.vintage) { 1 -> add("Vinil"); 2 -> add("Fita cassete"); 3 -> add("Rádio AM") }
    if (c.night > 0) add("Volume noturno")
    if (c.hpMine.isNotBlank() && (!flat || c.proEq)) add("Perfil do fone")
    if (c.crossfeed > 0) add("Crossfeed")
    if (c.width != 100) add(if (c.width == 0) "Mono" else "Largura ${c.width}%")
    if (c.karaoke) add("Karaokê")
}

/** Efeitos que mudam a cara do som (o equalizador, os graves e o perfil do fone ficam de fora). */
private fun LabsConfig.hasSoundEffects(): Boolean =
    funMode != 0 || slowed || reverb > 0 || surround || echo > 0 || chorus > 0 || exciter > 0 || deEsser > 0 ||
        toneBass != 0 || toneTreble != 0 || vintage != 0 || night != 0 || crossfeed != 0 || width != 100 || karaoke

/** Alguma coisa no Labs está mudando o som agora (equalizador, graves, Modo Pro ou efeito)? */
private fun LabsConfig.changesSound(): Boolean =
    hasSoundEffects() || bass > 0 || proEq || (eqEnabled && gains.any { it != 0f })

/** Desliga tudo o que muda o som. As curvas ficam guardadas: é só ligar o equalizador de novo. */
private fun backToOriginal(before: LabsConfig) {
    OndaSettings.updateLabs { it.withoutSoundEffects().copy(eqEnabled = false, proEq = false, bass = 0) }
    Notice.show("Som original. Suas equalizações continuam guardadas.", "Desfazer") { OndaSettings.updateLabs { before } }
}

private fun LabsConfig.withoutSoundEffects(): LabsConfig = copy(
    funMode = 0, slowed = false, reverb = 0, surround = false, echo = 0, chorus = 0, exciter = 0, deEsser = 0,
    toneBass = 0, toneTreble = 0, vintage = 0, night = 0, crossfeed = 0, width = 100, karaoke = false,
)

// ───────────────────────── Partes ─────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqualizerSection(cfg: LabsConfig) {
    val library by OndaSettings.eqLibrary.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (expanded) ProEqFullScreen { expanded = false }
    LabCard("Equalizador", "Arraste as bandas ou escolha um estilo. Toque duplo zera a banda.", trailing = {
        OndaSwitch(cfg.eqEnabled, { on -> OndaSettings.updateLabs { it.copy(eqEnabled = on) } })
    }) {
        ChipFlow {
            EqPresets.all.forEach { (name, gains) ->
                Chip(name, cfg.preset == name) { OndaSettings.updateLabs { it.copy(preset = name, gains = gains, eqEnabled = true) } }
            }
            if (cfg.preset == EqPresets.CUSTOM) Chip(EqPresets.CUSTOM, true) {}
        }
        if (library.simple.isNotEmpty()) {
            Hint("Salvas por você")
            ChipFlow(Modifier.padding(top = 0.dp)) {
                library.simple.forEach { e ->
                    Chip(e.name, cfg.preset == e.name) { OndaSettings.updateLabs { it.copy(preset = e.name, gains = e.gains, eqEnabled = true) } }
                }
            }
        }
        if (cfg.proEq) Hint("O Modo Pro está ligado e substitui este equalizador.")
        EqBands(cfg.gains, enabled = cfg.eqEnabled && !cfg.proEq, onChange = { index, db ->
            OndaSettings.updateLabs { c ->
                c.copy(preset = EqPresets.CUSTOM, eqEnabled = true, gains = c.gains.toMutableList().also { it[index] = db })
            }
        })
        SavedEqActions(
            pro = false,
            library = library,
            current = cfg.preset.takeIf { library.find(false, it) != null },
            gains = cfg.gains,
            onSelected = { name -> OndaSettings.updateLabs { it.copy(preset = name, eqEnabled = true) } },
            onCurrentGone = { OndaSettings.updateLabs { it.copy(preset = EqPresets.CUSTOM) } },
        )
        ChipFlow(Modifier.padding(top = 0.dp)) { Chip("Expandir · Pro (32 bandas)", false) { expanded = true } }
    }

    LabCard("Graves reforçados", "Mais peso embaixo, sem mexer no resto.") {
        BassSlider(cfg, "Intensidade")
    }

    LabCard("Modo Pro", "Equalizador de 32 bandas, de 20 Hz a 20 kHz. Substitui o de cima.", trailing = {
        OndaSwitch(cfg.proEq, { on -> OndaSettings.updateLabs { it.copy(proEq = on) } })
    }) {
        ProModeContent(cfg, library, onExpand = { expanded = true })
    }
}

@Composable
private fun BassSlider(cfg: LabsConfig, title: String, hint: String? = null) {
    LabSlider(title, if (cfg.bass == 0) "Desligado" else "${cfg.bass / 10}%", cfg.bass / 1000f, hint) { v ->
        OndaSettings.updateLabs { it.copy(bass = (v * 1000).roundToInt()) }
    }
}

/** Miolo do Modo Pro: curvas salvas, o desenho das 32 bandas e as ações. Usado dentro de um cartão. */
@Composable
private fun ProModeContent(cfg: LabsConfig, library: EqLibrary, onExpand: (() -> Unit)? = null) {
    if (library.pro.isNotEmpty()) {
        Hint(if (cfg.proEq) "Salvas por você" else "Salvas por você · tocar numa liga o Modo Pro")
        ChipFlow(Modifier.padding(top = 0.dp)) {
            library.pro.forEach { e ->
                LabChip(e.name, cfg.proEq && cfg.proPreset == e.name) {
                    OndaSettings.updateLabs { it.copy(proEq = true, proGains = e.gains, proPreset = e.name) }
                }
            }
        }
    }
    if (onExpand != null) ChipFlow(Modifier.padding(top = 0.dp)) { LabChip("Expandir em tela cheia", false, onExpand) }
    if (cfg.proEq) {
        ProEqGraph(cfg.proGains) { g -> OndaSettings.updateLabs { it.copy(proGains = g, proPreset = "") } }
        ChipFlow(Modifier.padding(top = 12.dp)) {
            LabChip("Zerar", false) { OndaSettings.updateLabs { it.copy(proGains = List(32) { 0f }, proPreset = "") } }
            LabChip("Copiar do equalizador", false) {
                OndaSettings.updateLabs { c ->
                    c.copy(
                        proGains = com.interbus.ondaplayer.engine.OndaFx.proFreqs.map { hz -> c.gainAt(hz.toFloat()).coerceIn(-12f, 12f) },
                        proPreset = "",
                    )
                }
            }
        }
        SavedEqActions(
            pro = true,
            library = library,
            current = cfg.proPreset.takeIf { it.isNotEmpty() && library.find(true, it) != null },
            gains = cfg.proGains,
            onSelected = { name -> OndaSettings.updateLabs { it.copy(proPreset = name) } },
            onCurrentGone = { OndaSettings.updateLabs { it.copy(proPreset = "") } },
        )
    } else {
        Hint("O perfil do fone (em Fone e palco) também usa o Modo Pro.")
    }
}

@Composable
private fun EffectsSection(cfg: LabsConfig) {
    // Só os efeitos, sem mexer no equalizador ("Voltar ao original" desliga tudo).
    if (OndaShapes.flat && cfg.hasSoundEffects()) {
        TextAction("Desligar efeitos", { turnOffEffects(cfg) }, Modifier.padding(start = 12.dp), color = OndaColors.AccentOnBg)
    }
    // Modo diversão: um toque e a música muda de cara. Tocar de novo desliga.
    LabCard("Modo diversão", "Um efeito por vez. Toque de novo para desligar.") {
        LabOptions(
            listOf(
                Triple(1, "Nightcore", "Mais rápido e mais agudo"),
                Triple(2, "Festa ao lado", "Abafado e ondulando, como em outro cômodo ou embaixo d'água"),
                Triple(3, "Imersivo", "Palco aberto e grave envolvente, no espírito do Atmos. Melhor com fone"),
            ),
            cfg.funMode,
        ) { mode ->
            OndaSettings.updateLabs {
                if (it.funMode == mode) it.copy(funMode = 0)
                else it.copy(funMode = mode, slowed = if (mode == 1) false else it.slowed)
            }
        }
    }

    // Slowed + reverb + surround: o "som de edit".
    val fxOn = cfg.slowed || cfg.reverb > 0 || cfg.surround
    LabCard("Slowed + reverb", "Mais lento, mais grave, numa sala grande.") {
        ChipFlow { LabChip(if (fxOn) "Desligar os três" else "Ligar o clássico", fxOn) {
            OndaSettings.updateLabs {
                if (fxOn) it.copy(slowed = false, reverb = 0, surround = false)
                else it.copy(slowed = true, slowSpeed = 85, reverb = 45, funMode = if (it.funMode == 1) 0 else it.funMode)
            }
        } }
        ToggleRow(
            "Slowed",
            if (cfg.funMode == 1) "O Nightcore está ligado: ligar o Slowed desliga ele."
            else "Velocidade e tom descem juntos · ${"%.2f".format(cfg.slowSpeed / 100f).replace('.', ',')}×",
            cfg.slowed,
        ) { on -> OndaSettings.updateLabs { it.copy(slowed = on, funMode = if (on && it.funMode == 1) 0 else it.funMode) } }
        if (cfg.slowed) {
            ChipFlow(Modifier.padding(bottom = 10.dp)) {
                listOf(80, 85, 90, 95).forEach { v ->
                    LabChip("${"%.2f".format(v / 100f).replace('.', ',')}×", cfg.slowSpeed == v) { OndaSettings.updateLabs { it.copy(slowSpeed = v) } }
                }
            }
        }
        LabDivider()
        LabSlider("Reverb", if (cfg.reverb == 0) "Desligado" else "${cfg.reverb}%", cfg.reverb / 100f) { v ->
            OndaSettings.updateLabs { it.copy(reverb = (v * 100).roundToInt()) }
        }
        if (cfg.reverb > 0) {
            ChipFlow(Modifier.padding(bottom = 6.dp)) {
                listOf(0 to "Placa · estúdio", 1 to "Salão de concerto").forEach { (v, name) ->
                    LabChip(name, cfg.reverbType == v) { OndaSettings.updateLabs { it.copy(reverbType = v) } }
                }
            }
            LabSlider("Sala", if (cfg.reverbSize < 34) "Quarto" else if (cfg.reverbSize < 67) "Salão" else "Catedral", cfg.reverbSize / 100f) { v ->
                OndaSettings.updateLabs { it.copy(reverbSize = (v * 100).roundToInt()) }
            }
            LabSlider("Abafamento", if (cfg.reverbDamp < 34) "Brilhante" else if (cfg.reverbDamp < 67) "Macio" else "Abafado", cfg.reverbDamp / 100f) { v ->
                OndaSettings.updateLabs { it.copy(reverbDamp = (v * 100).roundToInt()) }
            }
            LabSlider("Pré-delay", "${cfg.reverbPreDelay} ms", cfg.reverbPreDelay / 100f) { v ->
                OndaSettings.updateLabs { it.copy(reverbPreDelay = (v * 100).roundToInt()) }
            }
        }
        LabDivider()
        ToggleRow("Surround 8D", "O som gira em volta da cabeça. Use fone.", cfg.surround) { on ->
            OndaSettings.updateLabs { it.copy(surround = on) }
        }
        if (cfg.surround) {
            LabSlider("Velocidade do giro", if (cfg.surroundSpeed < 25) "Bem lento" else if (cfg.surroundSpeed < 60) "Clássico" else "Rápido", cfg.surroundSpeed / 100f) { v ->
                OndaSettings.updateLabs { it.copy(surroundSpeed = (v * 100).roundToInt()) }
            }
            LabSlider("Intensidade", "${cfg.surroundDepth}%", cfg.surroundDepth / 100f) { v ->
                OndaSettings.updateLabs { it.copy(surroundDepth = (v * 100).roundToInt().coerceAtLeast(10)) }
            }
        }
    }

    // Mais efeitos: eco, chorus, brilho, menos "S" e tom.
    val party = cfg.echo == 18 && cfg.echoTime == 110 && cfg.reverb == 25 && cfg.toneBass == 3
    LabCard("Mais efeitos", "Eco, chorus, brilho e tom.") {
        ChipFlow {
            // Sala de festa: ambiência curta, um eco discreto e um pouco mais de grave.
            LabChip(if (party) "Festa ligada" else "Festa", party) {
                OndaSettings.updateLabs {
                    if (party) it.copy(echo = 0, reverb = 0, toneBass = 0)
                    else it.copy(
                        reverb = 25, reverbType = 0, reverbSize = 45, reverbDamp = 50, reverbPreDelay = 15,
                        echo = 18, echoTime = 110, echoFeedback = 20, toneBass = 3,
                    )
                }
            }
        }
        LabSlider("Eco", if (cfg.echo == 0) "Desligado" else "${cfg.echo}%", cfg.echo / 100f) { v ->
            OndaSettings.updateLabs { it.copy(echo = (v * 100).roundToInt()) }
        }
        if (cfg.echo > 0) {
            LabSlider("Tempo do eco", "${cfg.echoTime} ms", (cfg.echoTime - 60) / 740f) { v ->
                OndaSettings.updateLabs { it.copy(echoTime = 60 + (v * 740).roundToInt()) }
            }
            LabSlider("Repetições", if (cfg.echoFeedback < 25) "Poucas" else if (cfg.echoFeedback < 60) "Algumas" else "Muitas", cfg.echoFeedback / 85f) { v ->
                OndaSettings.updateLabs { it.copy(echoFeedback = (v * 85).roundToInt()) }
            }
        }
        LabDivider()
        LabSlider("Chorus", if (cfg.chorus == 0) "Desligado" else "${cfg.chorus}%", cfg.chorus / 100f, "Engorda o som, como mais gente tocando") { v ->
            OndaSettings.updateLabs { it.copy(chorus = (v * 100).roundToInt()) }
        }
        LabSlider("Brilho", if (cfg.exciter == 0) "Desligado" else "${cfg.exciter}%", cfg.exciter / 100f, "Mais ar e detalhe no agudo") { v ->
            OndaSettings.updateLabs { it.copy(exciter = (v * 100).roundToInt()) }
        }
        LabSlider("Menos \"S\"", if (cfg.deEsser == 0) "Desligado" else "${cfg.deEsser}%", cfg.deEsser / 100f, "Suaviza gravações estridentes") { v ->
            OndaSettings.updateLabs { it.copy(deEsser = (v * 100).roundToInt()) }
        }
        LabDivider()
        fun db(v: Int) = if (v == 0) "Normal" else (if (v > 0) "+$v dB" else "$v dB")
        LabSlider("Grave", db(cfg.toneBass), (cfg.toneBass + 12) / 24f) { v ->
            OndaSettings.updateLabs { it.copy(toneBass = (v * 24).roundToInt() - 12) }
        }
        LabSlider("Agudo", db(cfg.toneTreble), (cfg.toneTreble + 12) / 24f) { v ->
            OndaSettings.updateLabs { it.copy(toneTreble = (v * 24).roundToInt() - 12) }
        }
    }

    // Retrô: um modo por vez. Tocar de novo desliga.
    LabCard("Retrô", "Um som de outra época. Toque de novo para desligar.") {
        LabOptions(
            listOf(
                Triple(1, "Vinil", "Chiado de superfície, estalos e o balanço do toca-discos"),
                Triple(2, "Fita cassete", "Grave encorpado, saturação quente e oscilação de fita"),
                Triple(3, "Rádio AM", "Mono, faixa estreita e um pouco sujo, como rádio de pilha"),
            ),
            cfg.vintage,
        ) { mode -> OndaSettings.updateLabs { it.copy(vintage = if (it.vintage == mode) 0 else mode) } }
    }

    // Volume noturno: compressor que aproxima o baixinho do alto.
    LabCard("Volume noturno", "O baixinho sobe e o alto desce. Bom à noite, no ônibus ou com volume baixo.") {
        ChipFlow {
            listOf(0 to "Desligado", 1 to "Leve", 2 to "Forte").forEach { (v, name) ->
                LabChip(name, cfg.night == v) { OndaSettings.updateLabs { it.copy(night = v) } }
            }
        }
    }
}

@Composable
private fun HeadphoneSection(cfg: LabsConfig) {
    // Perfil do fone (AutoEq): o resultado vai para o Modo Pro.
    HeadphoneCard(cfg)

    LabCard("Fone e palco", "Ajuste onde o som fica em volta de você.") {
        Text("Crossfeed", style = OndaType.Body, modifier = Modifier.padding(top = 4.dp))
        Hint("Mistura um pouco de cada lado no outro, como caixas de som. Tira o cansaço de discos antigos no fone.")
        ChipFlow(Modifier.padding(top = 10.dp)) {
            listOf(0 to "Desligado", 1 to "Suave", 2 to "Médio", 3 to "Forte").forEach { (v, name) ->
                LabChip(name, cfg.crossfeed == v) { OndaSettings.updateLabs { it.copy(crossfeed = v) } }
            }
        }
        LabDivider(top = 14.dp)
        LabSlider(
            "Largura estéreo",
            when {
                cfg.width == 0 -> "Mono"
                cfg.width in 95..105 -> "Normal"
                cfg.width < 100 -> "Fechado · ${cfg.width}%"
                else -> "Aberto · ${cfg.width}%"
            },
            cfg.width / 200f,
        ) { v ->
            // Gruda no "Normal" perto do meio.
            val w = (v * 200).roundToInt().let { if (it in 95..105) 100 else it }
            OndaSettings.updateLabs { it.copy(width = w) }
        }
        LabDivider()
        ToggleRow("Karaokê", "Tira a voz do centro e mantém o grave. Funciona melhor em gravações de estúdio.", cfg.karaoke) { on ->
            OndaSettings.updateLabs { it.copy(karaoke = on) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSection(cfg: LabsConfig) {
    LabCard("Entre as músicas", null) {
        val speed = speedPercent(cfg)
        if (OndaShapes.flat && speed != 100) {
            Hint("Velocidade ${speedText(speed)} por causa do ${if (cfg.funMode == 1) "Nightcore" else "Slowed"}, na parte Efeitos.")
        }
        ToggleRow("Fade de saída", "Termina cada faixa suavemente · ${cfg.fadeSeconds} s", cfg.fadeOut) { on ->
            OndaSettings.updateLabs { it.copy(fadeOut = on) }
        }
        if (cfg.fadeOut) {
            ChipFlow(Modifier.padding(bottom = 12.dp)) {
                // As mesmas durações de Ajustes › Reprodução.
                listOf(3, 6, 10, 12).forEach { s ->
                    LabChip("$s s", cfg.fadeSeconds == s) { OndaSettings.updateLabs { it.copy(fadeSeconds = s) } }
                }
            }
        }
        LabDivider(top = 0.dp)
        ToggleRow("Pular silêncios", "Corta trechos mudos no começo e no fim", cfg.skipSilence) { on ->
            OndaSettings.updateLabs { it.copy(skipSilence = on) }
        }
    }

    val engine by com.interbus.ondaplayer.engine.OndaEngine.status.collectAsState()
    LabCard("Motor Lume", "O Lume decodifica tudo sozinho. Não há outro decodificador de reserva.") {
        if (engine.active) {
            Text(
                "Lume · ${engine.codec}${if (engine.bitsPerSample > 0) " · ${engine.bitsPerSample} bits" else ""} · ${engine.sampleRate} Hz · ${engine.channels} canais · ${if (engine.floatOutput) "float 32" else "PCM 16"}",
                style = OndaType.Tiny.copy(color = OndaColors.AccentOnBg),
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            Text("Lume pronto. Toque uma faixa para ver o formato.", style = OndaType.Tiny)
        }
    }
}

// ───────────────────────── Equalizações salvas ─────────────────────────

/**
 * Salvar a curva de agora com um nome (ou atualizar uma salva) e, quando a curva de agora é uma
 * salva, renomear e apagar. Vale para o EQ de 10 bandas ([pro] falso) e para o Modo Pro.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedEqActions(
    pro: Boolean,
    library: EqLibrary,
    current: String?,
    gains: List<Float>,
    onSelected: (String) -> Unit,
    onCurrentGone: () -> Unit,
    /** Interface nova: outra ação na mesma linha. */
    trailing: (@Composable () -> Unit)? = null,
) {
    // Última salva escolhida: mexer numa banda vira "Personalizado", mas o nome dela continua
    // sendo a sugestão para salvar por cima.
    var lastPicked by rememberSaveable(pro) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(current) { if (current != null) lastPicked = current }
    var dialog by remember { mutableStateOf<String?>(null) } // "salvar" ou "renomear"

    fun delete(name: String) {
        val before = library
        OndaSettings.updateEqLibrary { it.removed(pro, name) }
        onCurrentGone()
        Notice.show("“$name” foi apagada. O som continua igual.", "Desfazer") {
            OndaSettings.updateEqLibrary { before }
            onSelected(name)
        }
    }

    if (OndaShapes.flat) FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextAction("Salvar como meu", { dialog = "salvar" }, color = OndaColors.Text)
        if (current != null) {
            TextAction("Renomear", { dialog = "renomear" })
            TextAction("Apagar", { delete(current) })
        }
        trailing?.invoke()
    } else ChipFlow(Modifier.padding(top = 12.dp)) {
        Chip("Salvar esta EQ", false) { dialog = "salvar" }
        if (current != null) {
            Chip("Renomear", false) { dialog = "renomear" }
            Chip("Apagar", false) { delete(current) }
        }
    }

    when (dialog) {
        "salvar" -> EqNameDialog(
            title = if (pro) "Salvar a EQ Pro" else "Salvar a equalização",
            // Mexeu numa salva: sugere o nome dela (salvar por cima). Senão, um nome novo.
            initial = (if (current == null) lastPicked?.takeIf { library.find(pro, it) != null } else null)
                ?: EqLibrary.suggestName(library, pro),
            confirm = "Salvar",
            problem = { EqLibrary.nameProblem(library, pro, it) },
            note = { name -> if (library.find(pro, name) != null) "Já existe com esse nome: a curva salva será trocada pela de agora." else null },
            onDismiss = { dialog = null },
        ) { name ->
            dialog = null
            val clean = EqLibrary.cleanName(name)
            val existed = library.find(pro, clean)
            OndaSettings.updateEqLibrary { it.saved(pro, clean, gains) }
            onSelected(existed?.name ?: clean)
            Notice.show(if (existed != null) "“${existed.name}” atualizada." else "“$clean” salva.")
        }
        "renomear" -> if (current != null) EqNameDialog(
            title = "Renomear",
            initial = current,
            confirm = "Renomear",
            problem = { EqLibrary.nameProblem(library, pro, it, renaming = current) },
            note = { null },
            onDismiss = { dialog = null },
        ) { name ->
            dialog = null
            val clean = EqLibrary.cleanName(name)
            OndaSettings.updateEqLibrary { it.renamed(pro, current, clean) }
            onSelected(clean)
        }
    }
}

@Composable
private fun EqNameDialog(
    title: String,
    initial: String,
    confirm: String,
    problem: (String) -> String?,
    note: (String) -> String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    val error = problem(name)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OndaColors.Surface2,
        title = { Text(title, style = OndaType.CardTitle) },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= EqLibrary.MAX_NAME + 5) name = it },
                    singleLine = true,
                    label = { Text("Nome") },
                    isError = error != null && name.isNotBlank(),
                )
                val msg = if (name.isBlank()) null else error ?: note(name)
                if (msg != null) {
                    Text(
                        msg,
                        style = OndaType.Tiny.copy(color = if (error != null) DangerRed else OndaColors.Muted),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { if (error == null) onConfirm(name) }, enabled = error == null) {
                Text(confirm, color = if (error == null) OndaColors.AccentOnBg else OndaColors.Muted)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancelar", color = OndaColors.Soft) }
        },
    )
}

// ───────────────────────── Peças ─────────────────────────

/**
 * Cartão do Labs: título e explicação à esquerda, a chave (se houver) à direita. O texto quebra
 * em quantas linhas precisar e a chave nunca o empurra para fora.
 */
@Composable
private fun LabCard(
    title: String,
    subtitle: String?,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = if (trailing != null) 12.dp else 0.dp)) {
                    Text(title, style = OndaType.CardTitle)
                    if (subtitle != null) Text(subtitle, style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
                }
                trailing?.invoke()
            }
            Column(Modifier.padding(top = 6.dp)) { content() }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = OndaType.Tiny, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun LabDivider(top: androidx.compose.ui.unit.Dp = 6.dp) {
    Box(Modifier.fillMaxWidth().padding(top = top).height(1.dp).background(OndaColors.Line))
}

/** Opção do Labs: na interface nova, 44dp de toque e a cor de destaque quando ligada. No Retrô, o [Chip] de sempre. */
@Composable
internal fun LabChip(text: String, selected: Boolean, onClick: () -> Unit) {
    if (!OndaShapes.flat) {
        Chip(text, selected, onClick)
        return
    }
    val bg by animateColorAsState(if (selected) OndaColors.Accent else OndaColors.Surface3, label = "labChip")
    Box(
        Modifier.height(44.dp).clip(OndaShapes.control).background(bg)
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (selected) OndaColors.AccentInk else OndaColors.Text),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp),
        )
    }
}

/** Pílulas que descem para a linha de baixo quando não cabem (nada sai cortado da tela). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** Opções de um por vez (Modo diversão, Retrô): a escolhida fica no destaque; tocar de novo desliga. */
@Composable
private fun LabOptions(options: List<Triple<Int, String, String>>, selected: Int, onPick: (Int) -> Unit) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (mode, name, desc) ->
            val on = selected == mode
            Row(
                Modifier.fillMaxWidth().clip(if (OndaShapes.flat) OndaShapes.control else RoundedCornerShape(16.dp))
                    .background(if (on) OndaColors.Accent else OndaColors.Surface2)
                    .clickable(role = Role.Switch, onClickLabel = if (on) "Desligar $name" else "Ligar $name") { onPick(mode) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = OndaType.Body.copy(color = if (on) OndaColors.AccentInk else OndaColors.Text))
                    Text(desc, style = OndaType.Tiny.copy(color = if (on) OndaColors.AccentInk.copy(alpha = 0.75f) else OndaColors.Muted), modifier = Modifier.padding(top = 2.dp))
                }
                if (on) Icon(OndaIcons.Check, "Ligado", Modifier.padding(start = 10.dp).size(18.dp), tint = OndaColors.AccentInk)
            }
        }
    }
}

/**
 * Controle deslizante com título e valor na mesma linha (o valor nunca empurra o título) e, se
 * houver, uma explicação curta embaixo.
 */
@Composable
private fun LabSlider(title: String, value: String, fraction: Float, hint: String? = null, onChange: (Float) -> Unit) {
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(value, style = OndaType.Tiny.copy(color = OndaColors.AccentOnBg), maxLines = 1, modifier = Modifier.padding(start = 12.dp))
        }
        if (hint != null) Text(hint, style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
        Slider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = onChange,
            colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.AccentOnBg, inactiveTrackColor = OndaColors.Surface3),
        )
    }
}

@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = OndaType.Body)
            Text(desc, style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
        }
        OndaSwitch(checked, onChange)
    }
}

/** Valor curto de uma banda: 0, +5, −2,5. */
private fun bandText(v: Float): String =
    if (v == 0f) "0" else (if (v > 0f) "+" else "−") + "%.1f".format(kotlin.math.abs(v)).replace('.', ',').removeSuffix(",0")

/** As 10 bandas, cada uma um controle vertical arrastável (−12 a +12 dB). */
@Composable
internal fun EqBands(
    gains: List<Float>,
    enabled: Boolean,
    onChange: (Int, Float) -> Unit,
    trackHeight: Dp = 150.dp,
    line: Color = OndaColors.Line,
    rail: Color = OndaColors.Surface3,
    accent: Color = OndaColors.AccentOnBg,
    off: Color = OndaColors.Faint,
    knob: Color = OndaColors.Text,
    knobOff: Color = OndaColors.Soft,
    label: androidx.compose.ui.text.TextStyle = OndaType.Tiny,
    /** Mostra o valor de cada banda em cima dela. */
    showValues: Boolean = false,
) {
    val max = EqPresets.MAX_DB
    Column(Modifier.padding(top = 18.dp)) {
        if (showValues) Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            gains.forEach { g ->
                Text(
                    bandText(g),
                    style = label.copy(fontSize = label.fontSize * 0.85f, color = if (g != 0f && enabled) accent else label.color),
                    textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                    modifier = Modifier.width(28.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(trackHeight)) {
            Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.Center).background(line))
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceBetween) {
                gains.forEachIndexed { i, g ->
                    val frac = ((max - g) / (2 * max)).coerceIn(0f, 1f) // 0 = topo
                    Box(
                        Modifier
                            .width(28.dp)
                            .fillMaxSize()
                            .pointerInput(i) {
                                fun toDb(y: Float): Float {
                                    val f = (y / size.height).coerceIn(0f, 1f)
                                    return ((max - f * 2 * max) * 2).roundToInt() / 2f
                                }
                                detectVerticalDragGestures { change, _ -> onChange(i, toDb(change.position.y)) }
                            }
                            .pointerInput(i) {
                                detectTapGestures(onDoubleTap = { onChange(i, 0f) }) { off ->
                                    val f = (off.y / size.height).coerceIn(0f, 1f)
                                    onChange(i, ((max - f * 2 * max) * 2).roundToInt() / 2f)
                                }
                            },
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(Modifier.width(4.dp).fillMaxSize().clip(RoundedCornerShape(2.dp)).background(rail))
                        val center = trackHeight / 2
                        val knobY = trackHeight * frac
                        val top = if (knobY < center) knobY else center
                        val h = if (knobY < center) center - knobY else knobY - center
                        Box(
                            Modifier.offset(y = top).width(4.dp).height(h).clip(RoundedCornerShape(2.dp))
                                .background(if (enabled) accent else off),
                        )
                        Box(
                            Modifier.offset(y = knobY - 9.dp).size(18.dp).shadow(4.dp, CircleShape).clip(CircleShape)
                                .background(if (enabled) knob else knobOff),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            EqPresets.labels.forEach { l ->
                Text(l, style = label.copy(fontSize = label.fontSize * 0.85f), textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
            }
        }
    }
}

/**
 * As 32 bandas lado a lado. Arraste o dedo para "pintar" a curva: cada banda que o dedo cruza
 * vai para a altura dele. Linha do meio = 0 dB; topo +12, base -12.
 */
@Composable
private fun ProEqGraph(gains: List<Float>, onChange: (List<Float>) -> Unit) {
    val n = com.interbus.ondaplayer.engine.OndaFx.PRO_BANDS
    val local = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf<Float>().apply { addAll(gains) } }
    androidx.compose.runtime.LaunchedEffect(gains) {
        if (local.toList() != gains && gains.size == n) { local.clear(); local.addAll(gains) }
    }
    // Banda escolhida: é a que os botões − e + ajustam de 0,5 em 0,5 dB.
    var sel by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(n / 2) }
    var painting by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val push by androidx.compose.runtime.rememberUpdatedState(onChange)
    val accent = OndaColors.AccentOnBg
    val accentText = OndaColors.AccentOnBg
    val line = OndaColors.Line
    val faint = OndaColors.Faint
    val scroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val colW = 36.dp

    fun hzLabel(i: Int, short: Boolean = false): String {
        val hz = com.interbus.ondaplayer.engine.OndaFx.proFreqs[i]
        return when {
            hz >= 10000 -> "${(hz / 1000).roundToInt()}k" + if (short) "" else "Hz"
            hz >= 1000 -> "${"%.1f".format(hz / 1000).replace('.', ',')}k" + if (short) "" else "Hz"
            else -> "${hz.roundToInt()}" + if (short) "" else " Hz"
        }
    }
    fun dbText(v: Float) = "${if (v > 0f) "+" else ""}${"%.1f".format(v).replace('.', ',')} dB"
    fun set(i: Int, db: Float) {
        local[i] = (kotlin.math.round(db.coerceIn(-12f, 12f) * 2f) / 2f)
        push(local.toList())
    }
    fun focus(i: Int) {
        sel = i
        // Leva a barra escolhida para o meio da faixa rolável.
        scope.launch {
            val px = with(density) { (colW * i).toPx() }.toInt() - scroll.viewportSize / 2
            scroll.animateScrollTo(px.coerceIn(0, scroll.maxValue))
        }
    }

    Column(Modifier.padding(top = 14.dp)) {
        // Visão geral da curva. Toque numa região para ir até a banda; no "Desenhar", arraste para pintar.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (painting) "Arraste para desenhar a curva" else "Toque na curva para escolher a banda", style = OndaType.Tiny, modifier = Modifier.weight(1f))
            LabChip("Desenhar", painting) { painting = !painting }
        }
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(96.dp).padding(top = 10.dp)
                .clip(if (OndaShapes.flat) OndaShapes.control else RoundedCornerShape(14.dp)).background(OndaColors.Surface2)
                .pointerInput(painting) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun idx(x: Float) = (x / size.width * n).toInt().coerceIn(0, n - 1)
                        if (!painting) {
                            focus(idx(down.position.x))
                            return@awaitEachGesture
                        }
                        var last = -1
                        fun paint(x: Float, y: Float) {
                            val i = idx(x)
                            val db = ((0.5f - y / size.height) * 24f).coerceIn(-12f, 12f).let { if (kotlin.math.abs(it) < 0.6f) 0f else kotlin.math.round(it * 2f) / 2f }
                            if (last >= 0 && kotlin.math.abs(i - last) > 1) {
                                val from = local[last]
                                val step = if (i > last) 1 else -1
                                var k = last + step
                                while (k != i) {
                                    local[k] = from + (db - from) * ((k - last).toFloat() / (i - last))
                                    k += step
                                }
                            }
                            local[i] = db
                            last = i
                            sel = i
                        }
                        paint(down.position.x, down.position.y)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull() ?: break
                            if (!c.pressed) break
                            c.consume()
                            paint(c.position.x, c.position.y)
                        }
                        push(local.toList())
                        focus(sel)
                    }
                },
        ) {
            val cw = size.width / n
            val mid = size.height / 2f
            drawLine(faint, androidx.compose.ui.geometry.Offset(0f, mid), androidx.compose.ui.geometry.Offset(size.width, mid), strokeWidth = 1.dp.toPx())
            // Faixa que a barra rolável está mostrando agora.
            val view = scroll.viewportSize.toFloat()
            val total = (scroll.maxValue + view).coerceAtLeast(1f)
            drawRect(
                accent.copy(alpha = 0.12f),
                topLeft = androidx.compose.ui.geometry.Offset(scroll.value / total * size.width, 0f),
                size = androidx.compose.ui.geometry.Size(view / total * size.width, size.height),
            )
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0 until n) {
                val cx = cw * (i + 0.5f)
                val y = mid - local.getOrElse(i) { 0f } / 26f * size.height
                if (i == 0) path.moveTo(cx, y) else path.lineTo(cx, y)
            }
            drawPath(path, accentText, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
            val sx = cw * (sel + 0.5f)
            drawCircle(accentText, 4.dp.toPx(), androidx.compose.ui.geometry.Offset(sx, mid - local.getOrElse(sel) { 0f } / 26f * size.height))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("20 Hz", "200", "2k", "20 kHz").forEach { t -> Text(t, style = OndaType.Tiny.copy(fontSize = OndaType.Tiny.fontSize * 0.85f)) }
        }

        // Ajuste fino da banda escolhida.
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp).clip(if (OndaShapes.flat) OndaShapes.control else RoundedCornerShape(16.dp)).background(OndaColors.Surface2).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(OndaIcons.ChevronRight, "Banda anterior", { focus((sel - 1).coerceAtLeast(0)) }, Modifier.graphicsLayer { rotationZ = 180f }, size = if (OndaShapes.flat) 44.dp else 36.dp, iconSize = 16.dp, background = Color.Transparent, border = false)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(hzLabel(sel), style = OndaType.Body)
                Text(dbText(local.getOrElse(sel) { 0f }), style = OndaType.Tiny.copy(color = accentText))
            }
            CircleButton(OndaIcons.ChevronRight, "Próxima banda", { focus((sel + 1).coerceAtMost(n - 1)) }, size = if (OndaShapes.flat) 44.dp else 36.dp, iconSize = 16.dp, background = Color.Transparent, border = false)
            Spacer(Modifier.width(6.dp))
            StepButton("−") { set(sel, local[sel] - 0.5f) }
            Spacer(Modifier.width(6.dp))
            StepButton("+") { set(sel, local[sel] + 0.5f) }
        }

        // As 32 barrinhas, rolando de lado: arraste cada uma; toque duplo zera.
        Row(Modifier.padding(top = 14.dp).fillMaxWidth().horizontalScroll(scroll)) {
            for (i in 0 until n) {
                val g = local.getOrElse(i) { 0f }
                val chosen = i == sel
                Column(Modifier.width(colW), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (g == 0f) "0" else "${if (g > 0) "+" else ""}${"%.1f".format(g).replace('.', ',').removeSuffix(",0")}",
                        style = OndaType.Tiny.copy(fontSize = OndaType.Tiny.fontSize * 0.8f, color = if (chosen) accentText else OndaColors.Muted),
                        maxLines = 1,
                    )
                    androidx.compose.foundation.Canvas(
                        Modifier.padding(top = 4.dp).width(colW).height(170.dp)
                            .pointerInput(i) {
                                detectTapGestures(onDoubleTap = { sel = i; set(i, 0f) }) { sel = i }
                            }
                            .pointerInput(i) {
                                fun db(y: Float) = (0.5f - y / size.height) * 24f
                                detectVerticalDragGestures(onDragStart = { sel = i }) { change, _ ->
                                    change.consume()
                                    set(i, db(change.position.y))
                                }
                            },
                    ) {
                        val cx = size.width / 2
                        val mid = size.height / 2
                        val railW = 4.dp.toPx()
                        val knobR = 8.dp.toPx()
                        val usable = size.height - knobR * 2
                        val y = mid - g / 24f * usable
                        drawRoundRect(line, androidx.compose.ui.geometry.Offset(cx - railW / 2, knobR), androidx.compose.ui.geometry.Size(railW, usable), androidx.compose.ui.geometry.CornerRadius(railW))
                        drawLine(faint, androidx.compose.ui.geometry.Offset(cx - 8.dp.toPx(), mid), androidx.compose.ui.geometry.Offset(cx + 8.dp.toPx(), mid), strokeWidth = 1.dp.toPx())
                        drawRoundRect(
                            if (chosen) accent else accent.copy(alpha = 0.6f),
                            androidx.compose.ui.geometry.Offset(cx - railW / 2, minOf(y, mid)),
                            androidx.compose.ui.geometry.Size(railW, kotlin.math.abs(y - mid)),
                            androidx.compose.ui.geometry.CornerRadius(railW),
                        )
                        if (chosen) drawCircle(accent.copy(alpha = 0.25f), knobR * 1.7f, androidx.compose.ui.geometry.Offset(cx, y))
                        drawCircle(OndaColors.Text, knobR, androidx.compose.ui.geometry.Offset(cx, y))
                    }
                    Text(
                        hzLabel(i, short = true),
                        style = OndaType.Tiny.copy(fontSize = OndaType.Tiny.fontSize * 0.8f, color = if (chosen) accentText else OndaColors.Muted),
                        maxLines = 1, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(if (OndaShapes.flat) 44.dp else 40.dp).clip(if (OndaShapes.flat) OndaShapes.control else CircleShape).background(OndaColors.Text).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = OndaType.CardTitle.copy(color = OndaColors.Bg)) }
}
