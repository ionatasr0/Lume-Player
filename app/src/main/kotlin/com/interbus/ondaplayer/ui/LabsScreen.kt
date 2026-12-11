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
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.Accent, inactiveTrackColor = OndaColors.Surface3),
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                ToggleRow("Surround 8D", "O som gira devagar em volta da cabeça. Use fone.", cfg.surround) { on ->
                    OndaSettings.updateLabs { it.copy(surround = on) }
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
internal fun EqBands(
    gains: List<Float>,
    enabled: Boolean,
    onChange: (Int, Float) -> Unit,
    trackHeight: Dp = 150.dp,
    line: Color = OndaColors.Line,
    rail: Color = OndaColors.Surface3,
    accent: Color = OndaColors.Accent,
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
    var touched by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val push by androidx.compose.runtime.rememberUpdatedState(onChange)
    val accent = OndaColors.Accent
    val accentText = OndaColors.AccentOnBg
    val line = OndaColors.Line
    val faint = OndaColors.Faint

    fun label(i: Int): String {
        val hz = com.interbus.ondaplayer.engine.OndaFx.proFreqs[i]
        return if (hz >= 1000) "${"%.1f".format(hz / 1000).replace('.', ',')} kHz" else "${hz.toInt()} Hz"
    }

    Column(Modifier.padding(top = 14.dp)) {
        Text(
            if (touched >= 0) "${label(touched)}  ·  ${if (local[touched] >= 0) "+" else ""}${"%.1f".format(local[touched]).replace('.', ',')} dB"
            else "Arraste sobre as barras para desenhar a curva",
            style = OndaType.Small.copy(color = if (touched >= 0) accentText else OndaColors.Muted),
        )
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(200.dp).padding(top = 10.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var last = -1
                        fun paint(x: Float, y: Float) {
                            val i = (x / size.width * n).toInt().coerceIn(0, n - 1)
                            val db = ((0.5f - y / size.height) * 24f).coerceIn(-12f, 12f).let { if (kotlin.math.abs(it) < 0.6f) 0f else it }
                            // Dedo rápido: preenche as bandas que ficaram entre um ponto e outro.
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
                            touched = i
                        }
                        paint(down.position.x, down.position.y)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull() ?: break
                            if (!c.pressed) break
                            c.consume()
                            paint(c.position.x, c.position.y)
                            push(local.toList())
                        }
                        push(local.toList())
                        touched = -1
                    }
                },
        ) {
            val colW = size.width / n
            val mid = size.height / 2f
            // Grade: 0 dB e ±6 dB.
            for (db in listOf(-6f, 0f, 6f)) {
                val y = mid - db / 24f * size.height
                drawLine(if (db == 0f) faint else line, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            val barW = (colW * 0.62f).coerceAtLeast(2f)
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0 until n) {
                val g = local.getOrElse(i) { 0f }
                val cx = colW * (i + 0.5f)
                val y = mid - g / 24f * size.height
                drawRoundRect(
                    if (i == touched) accent else accent.copy(alpha = 0.55f),
                    topLeft = androidx.compose.ui.geometry.Offset(cx - barW / 2, minOf(y, mid)),
                    size = androidx.compose.ui.geometry.Size(barW, kotlin.math.abs(y - mid).coerceAtLeast(2f)),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2),
                )
                if (i == 0) path.moveTo(cx, y) else path.lineTo(cx, y)
            }
            drawPath(path, accentText, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        }
        // As bandas seguem a escala logarítmica: 200 Hz e 2 kHz caem em 1/3 e 2/3 da largura.
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("20 Hz", "200", "2k", "20 kHz").forEach { t -> Text(t, style = OndaType.Tiny) }
        }
    }
}
