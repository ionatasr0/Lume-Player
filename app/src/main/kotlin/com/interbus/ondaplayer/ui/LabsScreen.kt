package com.interbus.ondaplayer.ui

import androidx.compose.runtime.setValue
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

@Composable
fun LabsScreen(asTab: Boolean = false) {
    val nav = LocalNav.current
    val cfg by OndaSettings.labs.collectAsState()

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        // Como aba da barra não há para onde voltar: fica só o rótulo.
        if (asTab) Text("Seu jeito de ouvir", style = OndaType.Small, modifier = Modifier.padding(start = 20.dp, top = 22.dp))
        else BackHeader("Seu jeito de ouvir", nav.back)
        Text("Onda Labs", style = OndaType.Display, modifier = Modifier.padding(start = 20.dp, top = 18.dp))

        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Equalizador", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                        Text("Arraste as bandas ou escolha um estilo", style = OndaType.Tiny)
                    }
                    OndaSwitch(cfg.eqEnabled, { on -> OndaSettings.updateLabs { it.copy(eqEnabled = on) } })
                }
                Row(
                    Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EqPresets.all.forEach { (name, gains) ->
                        Chip(name, cfg.preset == name) { OndaSettings.updateLabs { it.copy(preset = name, gains = gains, eqEnabled = true) } }
                    }
                    if (cfg.preset == EqPresets.CUSTOM) Chip(EqPresets.CUSTOM, true) {}
                }
                EqBands(cfg.gains, enabled = cfg.eqEnabled, onChange = { index, db ->
                    OndaSettings.updateLabs { c ->
                        c.copy(preset = EqPresets.CUSTOM, eqEnabled = true, gains = c.gains.toMutableList().also { it[index] = db })
                    }
                })
            }
        }

        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Graves reforçados", style = OndaType.Body)
                        Text(if (cfg.bass == 0) "Desligado" else "Intensidade ${cfg.bass / 10}%", style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Slider(
                    value = cfg.bass / 1000f,
                    onValueChange = { v -> OndaSettings.updateLabs { it.copy(bass = (v * 1000).roundToInt()) } },
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.AccentOnBg, inactiveTrackColor = OndaColors.Surface3),
                )
            }
        }

        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow("Fade de saída", "Termina cada faixa suavemente · ${cfg.fadeSeconds} s", cfg.fadeOut) { on ->
                    OndaSettings.updateLabs { it.copy(fadeOut = on) }
                }
                if (cfg.fadeOut) {
                    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 6, 10).forEach { s ->
                            Chip("$s s", cfg.fadeSeconds == s) { OndaSettings.updateLabs { it.copy(fadeSeconds = s) } }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                ToggleRow("Pular silêncios", "Corta trechos mudos no começo e no fim", cfg.skipSilence) { on ->
                    OndaSettings.updateLabs { it.copy(skipSilence = on) }
                }
            }
        }

        // Perfil do fone (AutoEq): o resultado vai para o Modo Pro logo abaixo.
        HeadphoneCard(cfg)

        // Modo Pro: equalizador de 32 bandas, feito pelo próprio Onda.
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Modo Pro", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                        Text("Equalizador de 32 bandas, de 20 Hz a 20 kHz. Substitui o de cima.", style = OndaType.Tiny)
                    }
                    OndaSwitch(cfg.proEq, { on -> OndaSettings.updateLabs { it.copy(proEq = on) } })
                }
                if (cfg.proEq) {
                    ProEqGraph(cfg.proGains) { g -> OndaSettings.updateLabs { it.copy(proGains = g) } }
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Zerar", false) { OndaSettings.updateLabs { it.copy(proGains = List(32) { 0f }) } }
                        Chip("Copiar do equalizador", false) {
                            OndaSettings.updateLabs { c ->
                                c.copy(proGains = com.interbus.ondaplayer.engine.OndaFx.proFreqs.map { hz -> c.gainAt(hz.toFloat()).coerceIn(-12f, 12f) })
                            }
                        }
                    }
                }
            }
        }

        // Modo diversão: um toque e a música muda de cara. Tocar de novo desliga.
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Text("Modo diversão", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                Text("Um efeito por vez. Toque de novo para desligar.", style = OndaType.Tiny)
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(1, "Nightcore", "Mais rápido e mais agudo"),
                        Triple(2, "Festa ao lado", "Abafado e ondulando, como em outro cômodo ou embaixo d'água"),
                        Triple(3, "Imersivo", "Palco aberto e grave envolvente, no espírito do Atmos. Melhor com fone"),
                    ).forEach { (mode, name, desc) ->
                        val on = cfg.funMode == mode
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(if (on) OndaColors.Accent else OndaColors.Surface2)
                                .clickable {
                                    OndaSettings.updateLabs {
                                        if (on) it.copy(funMode = 0)
                                        else it.copy(funMode = mode, slowed = if (mode == 1) false else it.slowed)
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = OndaType.Body.copy(color = if (on) OndaColors.AccentInk else OndaColors.Text))
                                Text(desc, style = OndaType.Tiny.copy(color = if (on) OndaColors.AccentInk.copy(alpha = 0.75f) else OndaColors.Muted), modifier = Modifier.padding(top = 2.dp))
                            }
                            if (on) Text("Ligado", style = OndaType.Button.copy(color = OndaColors.AccentInk, fontSize = OndaType.Small.fontSize))
                        }
                    }
                }
            }
        }

        // Slowed + reverb + surround: o "som de edit".
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Slowed + reverb", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                        Text("Mais lento, mais grave, numa sala grande", style = OndaType.Tiny)
                    }
                    val fxOn = cfg.slowed || cfg.reverb > 0 || cfg.surround
                    Chip(if (fxOn) "Desligar tudo" else "Ligar o clássico", fxOn) {
                        OndaSettings.updateLabs {
                            if (fxOn) it.copy(slowed = false, reverb = 0, surround = false)
                            else it.copy(slowed = true, slowSpeed = 85, reverb = 45)
                        }
                    }
                }
                ToggleRow(if (cfg.funMode == 1) "Slowed (o Nightcore está ligado)" else "Slowed", "Velocidade e tom descem juntos · ${"%.2f".format(cfg.slowSpeed / 100f).replace('.', ',')}×", cfg.slowed) { on ->
                    OndaSettings.updateLabs { it.copy(slowed = on, funMode = if (on && it.funMode == 1) 0 else it.funMode) }
                }
                if (cfg.slowed) {
                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(80, 85, 90, 95).forEach { v ->
                            Chip("${"%.2f".format(v / 100f).replace('.', ',')}×", cfg.slowSpeed == v) { OndaSettings.updateLabs { it.copy(slowSpeed = v) } }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                Text("Reverb", style = OndaType.Body, modifier = Modifier.padding(top = 12.dp))
                Text(if (cfg.reverb == 0) "Desligado" else "${cfg.reverb}%", style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
                Slider(
                    value = cfg.reverb / 100f,
                    onValueChange = { v -> OndaSettings.updateLabs { it.copy(reverb = (v * 100).roundToInt()) } },
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.AccentOnBg, inactiveTrackColor = OndaColors.Surface3),
                )
                if (cfg.reverb > 0) {
                    Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Placa · estúdio", 1 to "Salão de concerto").forEach { (v, name) ->
                            Chip(name, cfg.reverbType == v) { OndaSettings.updateLabs { it.copy(reverbType = v) } }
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
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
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
        }

        // Mais efeitos: eco, chorus, brilho, menos "S" e tom.
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mais efeitos", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                        Text("Eco, chorus, brilho e tom", style = OndaType.Tiny)
                    }
                    // Sala de festa: ambiência curta, um eco discreto e um pouco mais de grave.
                    val party = cfg.echo == 18 && cfg.echoTime == 110 && cfg.reverb == 25 && cfg.toneBass == 3
                    Chip(if (party) "Festa ligada" else "Festa", party) {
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
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                LabSlider("Chorus", if (cfg.chorus == 0) "Desligado · engorda o som, como mais gente tocando" else "${cfg.chorus}%", cfg.chorus / 100f) { v ->
                    OndaSettings.updateLabs { it.copy(chorus = (v * 100).roundToInt()) }
                }
                LabSlider("Brilho", if (cfg.exciter == 0) "Desligado · mais ar e detalhe no agudo" else "${cfg.exciter}%", cfg.exciter / 100f) { v ->
                    OndaSettings.updateLabs { it.copy(exciter = (v * 100).roundToInt()) }
                }
                LabSlider("Menos \"S\"", if (cfg.deEsser == 0) "Desligado · suaviza gravações estridentes" else "${cfg.deEsser}%", cfg.deEsser / 100f) { v ->
                    OndaSettings.updateLabs { it.copy(deEsser = (v * 100).roundToInt()) }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                fun db(v: Int) = if (v == 0) "Normal" else (if (v > 0) "+$v dB" else "$v dB")
                LabSlider("Grave", db(cfg.toneBass), (cfg.toneBass + 12) / 24f) { v ->
                    OndaSettings.updateLabs { it.copy(toneBass = (v * 24).roundToInt() - 12) }
                }
                LabSlider("Agudo", db(cfg.toneTreble), (cfg.toneTreble + 12) / 24f) { v ->
                    OndaSettings.updateLabs { it.copy(toneTreble = (v * 24).roundToInt() - 12) }
                }
            }
        }

        // Fone e palco: crossfeed, largura estéreo e karaokê.
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Text("Fone e palco", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                Text("Ajuste onde o som fica em volta de você", style = OndaType.Tiny)
                Text("Crossfeed", style = OndaType.Body, modifier = Modifier.padding(top = 14.dp))
                Text("Mistura um pouco de cada lado no outro, como caixas de som. Tira o cansaço de discos antigos no fone.", style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Desligado", 1 to "Suave", 2 to "Médio", 3 to "Forte").forEach { (v, name) ->
                        Chip(name, cfg.crossfeed == v) { OndaSettings.updateLabs { it.copy(crossfeed = v) } }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(top = 14.dp).height(1.dp).background(OndaColors.Line))
                LabSlider(
                    "Largura estéreo",
                    when {
                        cfg.width == 0 -> "Mono"
                        cfg.width in 95..105 -> "Normal"
                        cfg.width < 100 -> "Mais fechado · ${cfg.width}%"
                        else -> "Mais aberto · ${cfg.width}%"
                    },
                    cfg.width / 200f,
                ) { v ->
                    // Gruda no "Normal" perto do meio.
                    val w = (v * 200).roundToInt().let { if (it in 95..105) 100 else it }
                    OndaSettings.updateLabs { it.copy(width = w) }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                ToggleRow("Karaokê", "Tira a voz do centro e mantém o grave. Funciona melhor em gravações de estúdio.", cfg.karaoke) { on ->
                    OndaSettings.updateLabs { it.copy(karaoke = on) }
                }
            }
        }

        // Volume noturno: compressor que aproxima o baixinho do alto.
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Text("Volume noturno", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                Text("O baixinho sobe e o alto desce. Bom à noite, no ônibus ou com volume baixo.", style = OndaType.Tiny)
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Desligado", 1 to "Leve", 2 to "Forte").forEach { (v, name) ->
                        Chip(name, cfg.night == v) { OndaSettings.updateLabs { it.copy(night = v) } }
                    }
                }
            }
        }

        // Retrô: um modo por vez. Tocar de novo desliga.
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Text("Retrô", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                Text("Um som de outra época. Toque de novo para desligar.", style = OndaType.Tiny)
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(1, "Vinil", "Chiado de superfície, estalos e o balanço do toca-discos"),
                        Triple(2, "Fita cassete", "Grave encorpado, saturação quente e oscilação de fita"),
                        Triple(3, "Rádio AM", "Mono, faixa estreita e um pouco sujo, como rádio de pilha"),
                    ).forEach { (mode, name, desc) ->
                        val on = cfg.vintage == mode
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(if (on) OndaColors.Accent else OndaColors.Surface2)
                                .clickable { OndaSettings.updateLabs { it.copy(vintage = if (on) 0 else mode) } }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(name, style = OndaType.Body.copy(color = if (on) OndaColors.AccentInk else OndaColors.Text))
                                Text(desc, style = OndaType.Tiny.copy(color = if (on) OndaColors.AccentInk.copy(alpha = 0.75f) else OndaColors.Muted), modifier = Modifier.padding(top = 2.dp))
                            }
                            if (on) Text("Ligado", style = OndaType.Button.copy(color = OndaColors.AccentInk, fontSize = OndaType.Small.fontSize))
                        }
                    }
                }
            }
        }

        val engine by com.interbus.ondaplayer.engine.OndaEngine.status.collectAsState()
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow(
                    "Motor Onda (AudioTrack)",
                    "MP3, AAC, Opus e FLAC decodificados pelo próprio Onda e entregues ao AudioTrack (no FLAC, 24 bits viram float 32). WAV já vai direto. Vale a partir da próxima música.",
                    cfg.engine,
                ) { on -> OndaSettings.updateLabs { it.copy(engine = on) } }
                if (engine.active) {
                    Text(
                        "Agora: ${engine.codec} ${engine.bitsPerSample}-bit · ${engine.sampleRate} Hz · ${engine.channels} canais · ${if (engine.floatOutput) "float 32" else "PCM 16"}",
                        style = OndaType.Tiny.copy(color = OndaColors.AccentOnBg),
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
            }
        }

        Text(
            "Os efeitos valem para tudo o que tocar no Onda.",
            style = OndaType.Tiny,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        )
        Spacer(Modifier.height(if (asTab) LocalBottomSpace.current else 110.dp))
    }
}

/** Controle deslizante com título e valor, no padrão dos cartões do Labs. */
@Composable
private fun LabSlider(title: String, value: String, fraction: Float, onChange: (Float) -> Unit) {
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = OndaType.Body, modifier = Modifier.weight(1f))
            Text(value, style = OndaType.Tiny.copy(color = OndaColors.AccentOnBg))
        }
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
        Column(Modifier.weight(1f)) {
            Text(title, style = OndaType.Body)
            Text(desc, style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
        }
        OndaSwitch(checked, onChange)
    }
}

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
) {
    val max = EqPresets.MAX_DB
    Column(Modifier.padding(top = 18.dp)) {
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
            Chip("Desenhar", painting) { painting = !painting }
        }
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(96.dp).padding(top = 10.dp)
                .clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface2)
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
            Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(OndaColors.Surface2).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(OndaIcons.ChevronRight, "Banda anterior", { focus((sel - 1).coerceAtLeast(0)) }, Modifier.graphicsLayer { rotationZ = 180f }, size = 36.dp, iconSize = 16.dp, background = Color.Transparent, border = false)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(hzLabel(sel), style = OndaType.Body)
                Text(dbText(local.getOrElse(sel) { 0f }), style = OndaType.Tiny.copy(color = accentText))
            }
            CircleButton(OndaIcons.ChevronRight, "Próxima banda", { focus((sel + 1).coerceAtMost(n - 1)) }, size = 36.dp, iconSize = 16.dp, background = Color.Transparent, border = false)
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
        Modifier.size(40.dp).clip(CircleShape).background(OndaColors.Text).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = OndaType.CardTitle.copy(color = OndaColors.Bg)) }
}
