package com.interbus.ondaplayer.ui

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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.EqPresets
import com.interbus.ondaplayer.data.OndaSettings
import kotlin.math.roundToInt

@Composable
fun LabsScreen() {
    val nav = LocalNav.current
    val cfg by OndaSettings.labs.collectAsState()

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        BackHeader("Seu jeito de ouvir", nav.back)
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
                EqBands(cfg.gains, enabled = cfg.eqEnabled) { index, db ->
                    OndaSettings.updateLabs { c ->
                        c.copy(preset = EqPresets.CUSTOM, eqEnabled = true, gains = c.gains.toMutableList().also { it[index] = db })
                    }
                }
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
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.Accent, inactiveTrackColor = OndaColors.Surface3),
                )
            }
        }

        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Column {
                Text("Onda Space", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                Text(
                    if (com.interbus.ondaplayer.engine.OndaSpaceNative.available) {
                        "Som fora da cabeça: caixas virtuais na frente, atrás e no alto. Use fone de ouvido."
                    } else {
                        "Não disponível neste aparelho."
                    },
                    style = OndaType.Tiny,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (com.interbus.ondaplayer.engine.OndaSpaceNative.available) {
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.interbus.ondaplayer.data.SpaceMode.entries.forEach { m ->
                            Chip(m.label, cfg.space == m) { OndaSettings.updateLabs { it.copy(space = m) } }
                        }
                    }
                    if (cfg.space != com.interbus.ondaplayer.data.SpaceMode.Off) {
                        Text(
                            "Intensidade ${cfg.spaceIntensity}%",
                            style = OndaType.Tiny,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                        Slider(
                            value = cfg.spaceIntensity / 100f,
                            onValueChange = { v -> OndaSettings.updateLabs { it.copy(spaceIntensity = (v * 100).roundToInt()) } },
                            colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.Accent, inactiveTrackColor = OndaColors.Surface3),
                        )
                        Text(
                            if (cfg.space == com.interbus.ondaplayer.data.SpaceMode.Full) {
                                "Completo: frente, trás e alto numa sala de estúdio."
                            } else {
                                "Leve: frente e um pouco de ambiente atrás, numa sala pequena e seca."
                            },
                            style = OndaType.Tiny,
                        )
                    }
                }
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

        val engine by com.interbus.ondaplayer.engine.OndaEngine.status.collectAsState()
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow(
                    "Motor Onda (AudioTrack)",
                    "FLAC decodificado pelo próprio Onda e entregue direto ao AudioTrack — 24 bits viram float 32, sem reduzir para 16. Vale a partir da próxima música.",
                    cfg.engine,
                ) { on -> OndaSettings.updateLabs { it.copy(engine = on) } }
                if (engine.active) {
                    Text(
                        "Agora: FLAC ${engine.bitsPerSample}-bit · ${engine.sampleRate} Hz · ${engine.channels} canais · ${if (engine.floatOutput) "float 32" else "PCM 16"}",
                        style = OndaType.Tiny.copy(color = OndaColors.Accent),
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
        Spacer(Modifier.height(110.dp))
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
private fun EqBands(gains: List<Float>, enabled: Boolean, onChange: (Int, Float) -> Unit) {
    val trackHeight: Dp = 150.dp
    val max = EqPresets.MAX_DB
    Column(Modifier.padding(top = 18.dp)) {
        Box(Modifier.fillMaxWidth().height(trackHeight)) {
            Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.Center).background(OndaColors.Line))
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
                        Box(Modifier.width(4.dp).fillMaxSize().clip(RoundedCornerShape(2.dp)).background(OndaColors.Surface3))
                        val center = trackHeight / 2
                        val knobY = trackHeight * frac
                        val top = if (knobY < center) knobY else center
                        val h = if (knobY < center) center - knobY else knobY - center
                        Box(
                            Modifier.offset(y = top).width(4.dp).height(h).clip(RoundedCornerShape(2.dp))
                                .background(if (enabled) OndaColors.Accent else OndaColors.Faint),
                        )
                        Box(
                            Modifier.offset(y = knobY - 9.dp).size(18.dp).shadow(4.dp, CircleShape).clip(CircleShape)
                                .background(if (enabled) OndaColors.Text else OndaColors.Soft),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            EqPresets.labels.forEach { l ->
                Text(l, style = OndaType.Tiny.copy(fontSize = OndaType.Tiny.fontSize * 0.85f), textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
            }
        }
    }
}
