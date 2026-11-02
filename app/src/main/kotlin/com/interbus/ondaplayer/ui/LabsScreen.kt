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
                        Text("DSP suspenso nesta versão experimental 6CC", style = OndaType.Tiny)
                    }
                    OndaSwitch(false, {}, enabled=false)
                }
                Row(
                    Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EqPresets.all.forEach { (name, gains) ->
                        Chip(name, cfg.preset == name,enabled=false) { OndaSettings.updateLabs { it.copy(preset = name, gains = gains, eqEnabled = true) } }
                    }
                    if (cfg.preset == EqPresets.CUSTOM) Chip(EqPresets.CUSTOM, true,enabled=false) {}
                }
                EqBands(cfg.gains, enabled = false) { index, db ->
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
                        Text("Suspenso no motor 6CC", style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Slider(
                    value = 0f,
                    enabled = false,
                    onValueChange = { v -> OndaSettings.updateLabs { it.copy(bass = (v * 1000).roundToInt()) } },
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.Accent, inactiveTrackColor = OndaColors.Surface3),
                )
            }
        }

        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow("Fade de saída", "Termina cada faixa suavemente · ${cfg.fadeSeconds} s", false, enabled=false) { on ->
                    OndaSettings.updateLabs { it.copy(fadeOut = on) }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                ToggleRow("Pular silêncios", "Corta trechos mudos no começo e no fim", false, enabled=false) { on ->
                    OndaSettings.updateLabs { it.copy(skipSilence = on) }
                }
            }
        }

        val diagnostics by com.interbus.ondaplayer.engine.sixcc.SixCcStatus.description.collectAsState()
        Text(diagnostics,style=OndaType.Tiny,modifier=Modifier.padding(horizontal=24.dp,vertical=12.dp))
        val engine by com.interbus.ondaplayer.engine.OndaEngine.status.collectAsState()
        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow(
                    "Onda Native Engine 6CC",
                    "Saída AAudio obrigatória · libFLAC · sem fallback e sem DSP nesta operação.",
                    true, enabled=false,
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

        Card(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=14.dp)) {
            ToggleRow("Continuar ao conectar fone", "Se já estava tocando, retoma no fone após a troca de rota. Retirar o P2 sempre pausa.", cfg.resumeOnWired) {
                on -> OndaSettings.updateLabs { it.copy(resumeOnWired=on) }
            }
        }
        Text(
            "Equalizador, graves, velocidade e efeitos permanecem desativados durante a avaliação do 6CC.",
            style = OndaType.Tiny,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
        )
        Spacer(Modifier.height(110.dp))
    }
}

@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OndaType.Body)
            Text(desc, style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
        }
        OndaSwitch(checked, onChange,enabled=enabled)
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
                            .pointerInput(i,enabled) {
                                if(!enabled)return@pointerInput
                                fun toDb(y: Float): Float {
                                    val f = (y / size.height).coerceIn(0f, 1f)
                                    return ((max - f * 2 * max) * 2).roundToInt() / 2f
                                }
                                detectVerticalDragGestures { change, _ -> onChange(i, toDb(change.position.y)) }
                            }
                            .pointerInput(i,enabled) {
                                if(!enabled)return@pointerInput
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
