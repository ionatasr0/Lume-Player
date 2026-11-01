package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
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
    val savedPresets by OndaSettings.presets.collectAsState()
    val history by OndaSettings.history.collectAsState()
    var presetDialog by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var presetName by remember { mutableStateOf("") }
    val editable = cfg.eqEnabled && !cfg.eqLocked && !cfg.bitPerfect
    if (presetDialog) AlertDialog(
        onDismissRequest = { presetDialog = false },
        title = { Text(if (renaming) "Renomear preset" else "Salvar preset") },
        text = { OutlinedTextField(presetName, { presetName = it.take(60) }, label = { Text("Nome") },
            isError = presetName.trim() in EqPresets.all || presetName.trim() == EqPresets.CUSTOM) },
        confirmButton = { TextButton(enabled = presetName.isNotBlank() && presetName.trim() !in EqPresets.all && presetName.trim() != EqPresets.CUSTOM,
            onClick = { OndaSettings.savePreset(presetName, if(renaming) cfg.preset else null); presetDialog = false }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = { presetDialog = false }) { Text("Cancelar") } },
    )

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        BackHeader("Seu jeito de ouvir", nav.back)
        Text("Onda Labs", style = OndaType.Display, modifier = Modifier.padding(start = 20.dp, top = 18.dp))

        Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Equalizador", style = OndaType.Body.copy(fontSize = OndaType.CardTitle.fontSize))
                        Text(when {
                            cfg.bitPerfect -> "Suspenso no modo bit-perfect"
                            !cfg.eqEnabled -> "Desligado · ligue para ajustar"
                            cfg.eqLocked -> "Ajustes bloqueados"
                            else -> "Segure uma banda e arraste para ajustar"
                        }, style = OndaType.Tiny)
                    }
                    OndaSwitch(cfg.eqEnabled && !cfg.bitPerfect, { on -> OndaSettings.updateLabs { it.copy(eqEnabled = on) } },enabled=!cfg.bitPerfect)
                }
                if(cfg.bitPerfect) TextButton(onClick={OndaSettings.updateLabs{it.copy(bitPerfect=false)}}) { Text("Desativar bit-perfect") }
                else if(cfg.eqLocked) TextButton(onClick={OndaSettings.updateLabs{it.copy(eqLocked=false)}}) { Text("Desbloquear ajustes") }
                Row(
                    Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (EqPresets.all + savedPresets).forEach { (name, gains) ->
                        Chip(name, cfg.preset == name,enabled=editable) { OndaSettings.editEq(name, if (name in savedPresets) gains else EqPresets.convert(gains, cfg.gains.size)) }
                    }
                    if (cfg.preset == EqPresets.CUSTOM) Chip(EqPresets.CUSTOM, true,enabled=false) {}
                }
                Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10,15,31).forEach { bands -> Chip("$bands bandas", cfg.gains.size == bands,enabled=editable) {
                        OndaSettings.editEq(EqPresets.CUSTOM, EqPresets.convert(cfg.gains, bands))
                    } }
                }
                ToggleRow("Bloquear ajustes", "Bloqueia bandas, presets e graves; a chave de ligar/desligar continua funcionando", cfg.eqLocked) { on ->
                    OndaSettings.updateLabs { it.copy(eqLocked = on) }
                }
                EqBands(cfg.gains, cfg.frequencies, enabled = cfg.eqEnabled && editable,
                    onStart = OndaSettings::beginEqEdit, onEnd = { OndaSettings.endEqEdit(it) }) { index, db ->
                    OndaSettings.editEq(EqPresets.CUSTOM, OndaSettings.labs.value.gains.toMutableList().also { it[index] = db })
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = editable && history.first, onClick = OndaSettings::undoEq) { Text("Desfazer") }
                    TextButton(enabled = editable && history.second, onClick = OndaSettings::redoEq) { Text("Refazer") }
                    TextButton(enabled = editable, onClick = { OndaSettings.editEq("Plano", List(cfg.gains.size) { 0f }, bass = 0) }) { Text("Zerar") }
                    TextButton(enabled = editable, onClick = { renaming = false; presetName = ""; presetDialog = true }) { Text("Salvar preset") }
                }
                if (cfg.preset in savedPresets) Row {
                    TextButton(enabled = editable, onClick = { renaming = true; presetName = cfg.preset; presetDialog = true }) { Text("Renomear") }
                    TextButton(enabled = editable, onClick = { OndaSettings.deletePreset(cfg.preset) }) { Text("Excluir preset") }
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
                    enabled = editable,
                    onValueChange = { v -> OndaSettings.beginEqEdit(); OndaSettings.updateLabs { it.copy(bass = (v * 1000).roundToInt()) } },
                    onValueChangeFinished = { OndaSettings.endEqEdit() },
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.Accent, inactiveTrackColor = OndaColors.Surface3),
                )
            }
        }

        SpatialEffectsPanel()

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

        Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            ToggleRow("Reprodução bit-perfect", "Suspende equalização, graves, Reverb, Crossfeed, velocidade, fade e corte de silêncios. A saída Android ainda depende do aparelho.", cfg.bitPerfect) { on ->
                OndaSettings.updateLabs { it.copy(bitPerfect = on) }
            }
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Column {
                Text("Slowed / Speed Up", style = OndaType.CardTitle)
                Text(if (cfg.bitPerfect) "Suspenso no modo bit-perfect" else "%.2f×".format(cfg.speed), style = OndaType.Body)
                Text("Velocidade e tom mudam juntos, em tempo real.", style = OndaType.Tiny)
                Slider(value = cfg.speed, valueRange = 0.5f..2f, enabled = !cfg.bitPerfect,
                    onValueChange = { v -> OndaSettings.updateLabs { it.copy(speed = (v*100).roundToInt()/100f) } })
                TextButton(enabled = !cfg.bitPerfect, onClick = { OndaSettings.updateLabs { it.copy(speed = 1f) } }) { Text("Voltar a 1,00×") }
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
            if (cfg.bitPerfect) "Efeitos suspensos durante a reprodução bit-perfect." else "Os efeitos valem para tudo o que tocar no Onda.",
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

/** Scroll sideways for 15/31 bands; a long press is required before changing gain. */
@Composable
internal fun EqBands(gains: List<Float>, frequencies: List<Float>, enabled: Boolean, onStart: () -> Unit = {}, onEnd: (Boolean) -> Unit = {}, onChange: (Int, Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    Row(Modifier.padding(top = 18.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        gains.forEachIndexed { i, g ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%.1f".format(java.util.Locale.ROOT, g), style = OndaType.Tiny)
                Box(Modifier.testTag("eq_band_$i").width(32.dp).height(170.dp).padding(vertical = 10.dp)
                    .pointerInput(i, gains.size, enabled) {
                        if (!enabled) return@pointerInput
                        fun db(y: Float) = ((12f - (y / size.height).coerceIn(0f,1f) * 24f) * 2).roundToInt() / 2f
                        detectDragGesturesAfterLongPress(
                            onDragStart = { start() },
                            onDragEnd = { end(false) },
                            onDragCancel = { end(true) },
                        ) { event, _ -> event.consume(); change(i, db(event.position.y)) }
                    }, contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.width(4.dp).height(150.dp).clip(RoundedCornerShape(2.dp)).background(OndaColors.Surface3))
                    Box(Modifier.offset(y = 150.dp * ((12f-g)/24f) - 9.dp).size(18.dp).clip(CircleShape)
                        .background(if(enabled) OndaColors.Accent else OndaColors.Faint))
                }
                val hz = frequencies[i]
                Text(if(hz >= 1000f) "${hz/1000f}k" else "%g".format(java.util.Locale.ROOT,hz), style = OndaType.Tiny)
            }
        }
    }
}
