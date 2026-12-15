package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.interbus.ondaplayer.data.EqPresets
import com.interbus.ondaplayer.data.HeadphoneFit
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.engine.OndaFx
import kotlin.math.ln
import kotlin.math.roundToInt

/** Os estilos do equalizador de 10 bandas (V, U, M, W, JM-1…) levados para as 32 bandas do Pro. */
internal fun proGainsFor(name: String): List<Float>? {
    val ten = EqPresets.all[name] ?: return null
    return OndaFx.proFreqs.map { hz ->
        val v = if (name == "JM-1") {
            // A JM-1 vem da curva inteira: nas 32 bandas fica mais fiel que a interpolada das 10.
            HeadphoneFit.at(HeadphoneFit.JM1_FROM_HARMAN, hz)
        } else {
            val refs = EqPresets.frequencies
            val f = hz.toFloat()
            when {
                f <= refs.first() -> ten.first()
                f >= refs.last() -> ten.last()
                else -> {
                    val i = refs.indexOfLast { it <= f }
                    val t = ((ln(f) - ln(refs[i])) / (ln(refs[i + 1]) - ln(refs[i])))
                    ten[i] + (ten[i + 1] - ten[i]) * t
                }
            }
        }
        ((v * 10f).roundToInt() / 10f).coerceIn(-EqPresets.MAX_DB, EqPresets.MAX_DB)
    }
}

private fun hzText(hz: Double): String = when {
    hz >= 1000 -> {
        val k = hz / 1000
        (if (k >= 10) "${k.roundToInt()}" else "%.1f".format(k).replace('.', ',').removeSuffix(",0")) + "k"
    }
    else -> "${hz.roundToInt()}"
}

private fun dbText(v: Float): String = (if (v > 0f) "+" else if (v < 0f) "−" else "") + "%.1f".format(kotlin.math.abs(v)).replace('.', ',')

/**
 * Equalizador em tela cheia: as 32 bandas em controles altos, com cabo grande para o dedo,
 * rolando de lado. Os estilos (JM-1, V, U…) e as EQs salvas valem aqui e ligam o Modo Pro.
 */
@Composable
internal fun ProEqFullScreen(onClose: () -> Unit) {
    val cfg by OndaSettings.labs.collectAsState()
    val library by OndaSettings.eqLibrary.collectAsState()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(Modifier.fillMaxSize().background(OndaColors.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(OndaColors.Surface2).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Text("‹", style = OndaType.Title) }
                Text("Equalizador", style = OndaType.Title, modifier = Modifier.weight(1f).padding(start = 12.dp))
                Text(if (cfg.proEq) "Pro ligado" else "Pro desligado", style = OndaType.Tiny, modifier = Modifier.padding(end = 10.dp))
                OndaSwitch(cfg.proEq, { on -> OndaSettings.updateLabs { it.copy(proEq = on) } })
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EqPresets.all.keys.forEach { name ->
                    Chip(name, cfg.proEq && cfg.proPreset == name) {
                        proGainsFor(name)?.let { g -> OndaSettings.updateLabs { it.copy(proEq = true, proGains = g, proPreset = name) } }
                    }
                }
                library.pro.forEach { e ->
                    Chip(e.name, cfg.proEq && cfg.proPreset == e.name) {
                        OndaSettings.updateLabs { it.copy(proEq = true, proGains = e.gains, proPreset = e.name) }
                    }
                }
            }

            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(24.dp)).background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)),
            ) {
                Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 12.dp)) {
                    cfg.proGains.forEachIndexed { i, g ->
                        ProBandColumn(i, g, cfg.proEq) { db ->
                            OndaSettings.updateLabs { c ->
                                c.copy(proEq = true, proPreset = "", proGains = c.proGains.toMutableList().also { it[i] = db })
                            }
                        }
                    }
                }
            }
            Text("← deslize para ver todas as bandas →", style = OndaType.Tiny, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))

            SavedEqActions(
                pro = true,
                library = library,
                current = cfg.proPreset.takeIf { it.isNotEmpty() && library.find(true, it) != null },
                gains = cfg.proGains,
                onSelected = { name -> OndaSettings.updateLabs { it.copy(proPreset = name) } },
                onCurrentGone = { OndaSettings.updateLabs { it.copy(proPreset = "") } },
            )
            Row(Modifier.padding(start = 20.dp, bottom = 12.dp)) {
                Chip("Zerar", false) { OndaSettings.updateLabs { it.copy(proGains = List(OndaFx.PRO_BANDS) { 0f }, proPreset = "") } }
            }
        }
    }
}

@Composable
private fun ProBandColumn(index: Int, gain: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val max = EqPresets.MAX_DB
    val accent = if (enabled) OndaColors.AccentOnBg else OndaColors.Faint
    Column(Modifier.width(56.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(hzText(OndaFx.proFreqs[index]), style = OndaType.Tiny)
        Text(dbText(gain), style = OndaType.Body.copy(fontSize = 13.sp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            val h = maxHeight
            val knobH = 50.dp
            val frac = ((max - gain) / (2 * max)).coerceIn(0f, 1f)
            val knobY = h * frac
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(index) {
                        fun toDb(y: Float): Float {
                            val f = (y / size.height).coerceIn(0f, 1f)
                            return ((max - f * 2 * max) * 2).roundToInt() / 2f
                        }
                        detectVerticalDragGestures { change, _ -> onChange(toDb(change.position.y)) }
                    }
                    .pointerInput(index) {
                        detectTapGestures(onDoubleTap = { onChange(0f) }) { off ->
                            val f = (off.y / size.height).coerceIn(0f, 1f)
                            onChange(((max - f * 2 * max) * 2).roundToInt() / 2f)
                        }
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(OndaColors.Surface3))
                Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height(1.dp).offset(y = h / 2).background(OndaColors.Line))
                val center = h / 2
                val top = if (knobY < center) knobY else center
                val fillH = if (knobY < center) center - knobY else knobY - center
                Box(Modifier.offset(y = top).width(4.dp).height(fillH).clip(RoundedCornerShape(2.dp)).background(accent))
                Box(
                    Modifier.offset(y = knobY - knobH / 2).width(34.dp).height(knobH)
                        .shadow(4.dp, RoundedCornerShape(17.dp)).clip(RoundedCornerShape(17.dp))
                        .background(OndaColors.Surface2).border(2.dp, accent, RoundedCornerShape(17.dp)),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.width(12.dp).height(2.dp).background(accent)) }
            }
        }
    }
}
