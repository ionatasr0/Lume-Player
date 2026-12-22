package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.HeadphoneDb
import com.interbus.ondaplayer.data.LabsConfig
import com.interbus.ondaplayer.data.OndaSettings
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Perfis de fone (AutoEq): escolha o seu fone para ele soar neutro, ou escolha outro fone para
 * o seu imitar. O resultado vai para o EQ Pro de 32 bandas, onde ainda dá para ajustar à mão.
 */
@Composable
fun HeadphoneCard(cfg: LabsConfig) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf<List<HeadphoneDb.Entry>>(emptyList()) }
    LaunchedEffect(Unit) { all = HeadphoneDb.load(context) }
    val mine = HeadphoneDb.find(all, cfg.hpMine)
    val target = HeadphoneDb.find(all, cfg.hpTarget)
    var picking by remember { mutableStateOf<String?>(null) } // "mine", "target" ou nada
    var amount by remember(cfg.hpAmount) { mutableFloatStateOf(cfg.hpAmount / 100f) }

    fun apply(mineKey: String, targetKey: String, amountPct: Int) {
        val m = HeadphoneDb.find(all, mineKey) ?: return
        val t = HeadphoneDb.find(all, targetKey)
        scope.launch {
            val g = HeadphoneDb.gains(m, t, amountPct)
            OndaSettings.updateLabs {
                it.copy(
                    hpMine = mineKey, hpTarget = targetKey, hpAmount = amountPct, proEq = true, proGains = g,
                    hpNeutral = LabsConfig.HP_NEUTRAL_JM1,
                )
            }
        }
    }

    Card(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
        Column {
            Text("Perfil do fone", style = OndaType.CardTitle)
            Text("Corrige o seu fone para o som neutro ou faz ele soar como outro. Mais de 6 mil modelos.", style = OndaType.Tiny, modifier = Modifier.padding(top = 2.dp))
            PickRow("Meu fone", mine?.let { "${it.label} · ${HeadphoneDb.typeLabel(it.type)}" } ?: "Escolher") { picking = "mine" }
            if (mine?.typical == true) {
                Text("O seu modelo não foi medido: usando a média dos ${HeadphoneDb.typeLabel(mine.type).lowercase()} medidos. O resultado é aproximado.", style = OndaType.Tiny, modifier = Modifier.padding(top = 4.dp))
            }
            if (mine != null && target == null && cfg.hpNeutral != LabsConfig.HP_NEUTRAL_JM1) {
                // Curva calculada com o neutro antigo: não troca sozinha (pode ter retoques à mão no Modo Pro).
                Column(
                    Modifier.fillMaxWidth().padding(top = 10.dp).clip(if (OndaShapes.flat) OndaShapes.control else RoundedCornerShape(14.dp)).background(OndaColors.Surface2).padding(12.dp),
                ) {
                    Text("O neutro do Lume agora é a curva JM-1. A curva do seu fone ainda está na Harman.", style = OndaType.Small.copy(color = OndaColors.Text))
                    Row(Modifier.padding(top = 8.dp)) {
                        LabChip("Atualizar para JM-1", true) { apply(cfg.hpMine, "", cfg.hpAmount) }
                    }
                }
            }
            PickRow("Soar como", target?.let { "${it.label} · ${HeadphoneDb.typeLabel(it.type)}" } ?: "Neutro (curva JM-1)", enabled = mine != null) { picking = "target" }
            if (mine != null) {
                Text("Intensidade · ${(amount * 100).roundToInt()}%", style = OndaType.Body, modifier = Modifier.padding(top = 12.dp))
                Slider(
                    value = amount,
                    onValueChange = { amount = it },
                    onValueChangeFinished = { apply(cfg.hpMine, cfg.hpTarget, (amount * 100).roundToInt()) },
                    colors = SliderDefaults.colors(thumbColor = OndaColors.Text, activeTrackColor = OndaColors.AccentOnBg, inactiveTrackColor = OndaColors.Surface3),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabChip("Desligar perfil", false) {
                        OndaSettings.updateLabs { it.copy(hpMine = "", hpTarget = "", proEq = false, proGains = List(32) { 0f }) }
                    }
                }
                Text("A curva vai para o Modo Pro, na parte Equalizador, onde dá para retocar à mão.", style = OndaType.Tiny, modifier = Modifier.padding(top = 8.dp))
            }
            Text("Medições: projeto AutoEq (licença MIT).", style = OndaType.Tiny, modifier = Modifier.padding(top = 8.dp))
        }
    }

    picking?.let { which ->
        HeadphonePicker(
            all = all,
            forMine = which == "mine",
            onPick = { key ->
                picking = null
                if (which == "mine") apply(key, cfg.hpTarget, cfg.hpAmount) else apply(cfg.hpMine, key, cfg.hpAmount)
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun PickRow(title: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(if (OndaShapes.flat) OndaShapes.control else RoundedCornerShape(14.dp)).background(OndaColors.Surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = OndaType.Tiny)
            Text(
                value, style = OndaType.Body.copy(color = if (enabled) OndaColors.Text else OndaColors.Muted),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Text(
            if (enabled) "Trocar" else "Escolha o seu antes",
            style = OndaType.Tiny.copy(color = if (enabled) OndaColors.AccentOnBg else OndaColors.Muted),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.widthIn(max = 96.dp),
        )
    }
}

@Composable
private fun HeadphonePicker(all: List<HeadphoneDb.Entry>, forMine: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val results = remember(all, query) { HeadphoneDb.search(all, query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OndaColors.Surface2,
        title = { Text(if (forMine) "Qual é o seu fone?" else "Soar como qual fone?", style = OndaType.CardTitle) },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text("Buscar marca ou modelo") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                    if (query.isBlank()) {
                        val extras = if (forMine) all.filter { it.typical } else emptyList()
                        if (!forMine) item { PickerItem("Neutro (curva JM-1)", "O som de referência do Lume, sem a cara de nenhum fone") { onPick("") } }
                        items(extras) { e -> PickerItem("Não achei o meu: ${e.label.lowercase()}", "Média de ${e.source} medidos. Resultado aproximado.") { onPick(e.key) } }
                        item { Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(OndaColors.Line)) }
                    }
                    items(results, key = { it.key }) { e ->
                        PickerItem(e.name, "${HeadphoneDb.typeLabel(e.type)} · medido por ${e.source}") { onPick(e.key) }
                    }
                    if (results.isEmpty()) item { Text("Nenhum fone com esse nome.", style = OndaType.Small, modifier = Modifier.padding(8.dp)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar", style = OndaType.Button) } },
    )
}

@Composable
private fun PickerItem(title: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp)) {
        Text(title, style = OndaType.Body)
        Text(sub, style = OndaType.Tiny)
    }
}
