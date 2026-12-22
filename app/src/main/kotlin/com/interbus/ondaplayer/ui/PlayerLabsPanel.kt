package com.interbus.ondaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.EqPresets
import com.interbus.ondaplayer.data.OndaSettings
import kotlin.math.roundToInt

/**
 * Lume Labs dentro do player: as chaves mais usadas ficam aqui, sem abrir outra página.
 * O equalizador de 32 bandas e o resto continuam na tela completa ("Abrir completo").
 */
@Composable
fun PlayerLabsPanel(onOpenFull: () -> Unit, modifier: Modifier = Modifier) {
    val cfg by OndaSettings.labs.collectAsState()
    val play by OndaSettings.playback.collectAsState()
    val saved by OndaSettings.eqLibrary.collectAsState()
    val inactive = PlayerInk.on(0.2f)
    val sliderColors = SliderDefaults.colors(
        thumbColor = DarkColors.Text,
        activeTrackColor = DarkColors.Accent,
        inactiveTrackColor = inactive,
    )

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Interface nova: título em frase normal. No Retrô, o rótulo de sempre.
            if (PlayerInk.retro) Text("ONDA LABS", style = PlayerType.Label.copy(color = PlayerInk.on(0.8f)), modifier = Modifier.weight(1f))
            else Text("Lume Labs", style = PlayerType.CardTitle, modifier = Modifier.weight(1f))
            Text(
                "Abrir completo ›",
                style = PlayerType.Button.copy(color = DarkColors.Accent, fontSize = PlayerType.Small.fontSize),
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenFull).padding(horizontal = 8.dp, vertical = if (PlayerInk.retro) 6.dp else 14.dp),
            )
        }

        LabBlock(1) {
            SwitchRow("Equalizador", if (cfg.proEq) "O Modo Pro está no lugar deste" else cfg.preset, cfg.eqEnabled) { on ->
                OndaSettings.updateLabs { it.copy(eqEnabled = on) }
            }
            if (cfg.eqEnabled) {
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EqPresets.all.forEach { (name, gains) ->
                        PillChip(name, cfg.preset == name) { OndaSettings.updateLabs { it.copy(preset = name, gains = gains, eqEnabled = true) } }
                    }
                    // Equalizações salvas pela pessoa (Labs › Equalizador › Salvar esta EQ).
                    saved.simple.forEach { e ->
                        PillChip(e.name, cfg.preset == e.name) { OndaSettings.updateLabs { it.copy(preset = e.name, gains = e.gains, eqEnabled = true) } }
                    }
                    if (cfg.preset == EqPresets.CUSTOM) PillChip(EqPresets.CUSTOM, true) {}
                }
                // As 10 barrinhas: arraste para cima ou para baixo; toque duplo zera a banda.
                EqBands(
                    cfg.gains, enabled = !cfg.proEq,
                    onChange = { index, db ->
                        OndaSettings.updateLabs { c ->
                            c.copy(preset = EqPresets.CUSTOM, eqEnabled = true, gains = c.gains.toMutableList().also { it[index] = db })
                        }
                    },
                    trackHeight = 130.dp,
                    line = PlayerInk.on(0.14f),
                    rail = PlayerInk.on(0.16f),
                    accent = DarkColors.Accent,
                    off = PlayerInk.on(0.3f),
                    knob = if (PlayerInk.retro) DarkColors.Text else Color.White,
                    knobOff = PlayerInk.on(0.5f),
                    label = PlayerType.Tiny,
                )
            }
        }

        LabBlock(2) {
            Text("Graves reforçados", style = PlayerType.Body)
            Text(if (cfg.bass == 0) "Desligado" else "Intensidade ${cfg.bass / 10}%", style = PlayerType.Tiny)
            Slider(
                value = cfg.bass / 1000f,
                onValueChange = { v -> OndaSettings.updateLabs { it.copy(bass = (v * 1000).roundToInt()) } },
                colors = sliderColors,
            )
        }

        LabBlock(3) {
            SwitchRow("Slowed", "Velocidade e tom descem juntos · ${"%.2f".format(cfg.slowSpeed / 100f).replace('.', ',')}×", cfg.slowed) { on ->
                OndaSettings.updateLabs { it.copy(slowed = on, funMode = if (on && it.funMode == 1) 0 else it.funMode) }
            }
            Text("Reverb · ${if (cfg.reverb == 0) "desligado" else "${cfg.reverb}%"}", style = PlayerType.Body, modifier = Modifier.padding(top = 8.dp))
            Slider(
                value = cfg.reverb / 100f,
                onValueChange = { v -> OndaSettings.updateLabs { it.copy(reverb = (v * 100).roundToInt()) } },
                colors = sliderColors,
            )
            Text("Eco · ${if (cfg.echo == 0) "desligado" else "${cfg.echo}%"}", style = PlayerType.Body, modifier = Modifier.padding(top = 8.dp))
            Slider(
                value = cfg.echo / 100f,
                onValueChange = { v -> OndaSettings.updateLabs { it.copy(echo = (v * 100).roundToInt()) } },
                colors = sliderColors,
            )
            if (cfg.echo > 0) {
                Text("Tempo do eco · ${cfg.echoTime} ms", style = PlayerType.Tiny)
                Slider(
                    value = (cfg.echoTime - 60) / 740f,
                    onValueChange = { v -> OndaSettings.updateLabs { it.copy(echoTime = 60 + (v * 740).roundToInt()) } },
                    colors = sliderColors,
                )
            }
            SwitchRow("Surround 8D", "Use fone", cfg.surround) { on -> OndaSettings.updateLabs { it.copy(surround = on) } }
        }

        LabBlock(4) {
            Text("Modo diversão", style = PlayerType.Body)
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1 to "Nightcore", 2 to "Festa ao lado", 3 to "Imersivo").forEach { (mode, name) ->
                    val on = cfg.funMode == mode
                    PillChip(name, on) {
                        OndaSettings.updateLabs {
                            if (on) it.copy(funMode = 0)
                            else it.copy(funMode = mode, slowed = if (mode == 1) false else it.slowed)
                        }
                    }
                }
            }
            Text("Retrô", style = PlayerType.Body, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1 to "Vinil", 2 to "Fita", 3 to "Rádio AM").forEach { (mode, name) ->
                    val on = cfg.vintage == mode
                    PillChip(name, on) { OndaSettings.updateLabs { it.copy(vintage = if (on) 0 else mode) } }
                }
            }
            Text("Volume noturno", style = PlayerType.Body, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Desligado", 1 to "Leve", 2 to "Forte").forEach { (v, name) ->
                    PillChip(name, cfg.night == v) { OndaSettings.updateLabs { it.copy(night = v) } }
                }
            }
        }

        LabBlock(5) {
            SwitchRow(
                "Bit perfect",
                if (play.bitPerfect) "DAC USB: sem EQ, efeitos nem normalização enquanto estiver ativo" else "Com DAC USB, entrega o som sem mexer nele",
                play.bitPerfect,
            ) { on -> OndaSettings.updatePlayback { it.copy(bitPerfect = on) } }
            Spacer(Modifier.height(8.dp))
            SwitchRow("Fade de saída", "Termina cada faixa suavemente · ${cfg.fadeSeconds} s", cfg.fadeOut) { on ->
                OndaSettings.updateLabs { it.copy(fadeOut = on) }
            }
            Spacer(Modifier.height(8.dp))
            SwitchRow("Pular silêncios", "Corta trechos mudos no começo e no fim", cfg.skipSilence) { on ->
                OndaSettings.updateLabs { it.copy(skipSilence = on) }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun LabBlock(index: Int, content: @Composable () -> Unit) {
    val shape = if (PlayerInk.retro) RoundedCornerShape(20.dp) else OndaShapes.card
    Column(
        Modifier.enter(index, distance = 26).fillMaxWidth().clip(shape).background(PlayerInk.veil(0.28f))
            .then(if (PlayerInk.retro) Modifier.border(1.dp, PlayerInk.on(0.14f), shape) else Modifier).padding(horizontal = 16.dp, vertical = 12.dp),
    ) { content() }
}

/** Linha com título, detalhe e a chave seletora à direita. */
@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = PlayerType.Body)
            Text(desc, style = PlayerType.Tiny, modifier = Modifier.padding(top = 2.dp))
        }
        LabSwitch(checked, onChange)
    }
}

/** Chave seletora escura (o player é sempre escuro, em qualquer tema). */
@Composable
private fun LabSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val knob by animateDpAsState(if (checked) 24.dp else 4.dp, spring(dampingRatio = 0.6f, stiffness = 600f), label = "labKnob")
    val track by animateColorAsState(if (checked) DarkColors.Accent else PlayerInk.on(0.25f), label = "labTrack")
    Box(
        Modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(50)).background(track)
            .clickable(role = Role.Switch) { onChange(!checked) },
    ) {
        Box(
            Modifier.padding(top = 4.dp).offset { androidx.compose.ui.unit.IntOffset(knob.roundToPx(), 0) }.size(24.dp).clip(CircleShape)
                .background(if (checked) DarkColors.AccentInk else if (PlayerInk.retro) RetroInk.Cream else Color.White),
        )
    }
}

@Composable
private fun PillChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val retro = PlayerInk.retro
    val bg by animateColorAsState(if (selected) DarkColors.Accent else if (retro) Color.Transparent else PlayerInk.on(0.12f), label = "labChip")
    Box(
        Modifier.height(if (retro) 34.dp else 44.dp).clip(OndaShapes.control).background(bg)
            .then(if (retro) Modifier.border(1.dp, if (selected) Color.Transparent else PlayerInk.on(0.2f), OndaShapes.control) else Modifier)
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, style = PlayerType.Button.copy(fontSize = PlayerType.Small.fontSize, color = if (selected) DarkColors.AccentInk else PlayerInk.on(0.9f)),
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp),
        )
    }
}
