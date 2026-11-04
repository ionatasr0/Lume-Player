package com.interbus.ondaplayer.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.*
import kotlin.math.roundToInt

@Composable
private fun SpatialSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,enabled:Boolean,display:String,onChange:(Float)->Unit) {
    Column {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(label,style=OndaType.Small,modifier=Modifier.weight(1f));Text(display,style=OndaType.Small)
        }
        Slider(value=value,valueRange=range,enabled=enabled,onValueChange=onChange)
    }
}
@Composable
private fun SpatialChip(name:String,selected:Boolean,enabled:Boolean,onClick:()->Unit) {
    FilterChip(selected=selected,onClick=onClick,enabled=enabled,label={Text(name)},
        colors=FilterChipDefaults.filterChipColors(selectedContainerColor=OndaColors.Text,selectedLabelColor=OndaColors.Bg))
}

@Composable
internal fun SpatialEffectsPanel() {
    val cfg by OndaSettings.labs.collectAsState()
    val saved by OndaSettings.spatialPresets.collectAsState()
    val enabled=!cfg.bitPerfect
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    if(naming) AlertDialog(onDismissRequest={naming=false},title={Text(if(renaming!=null) "Renomear preset de efeitos" else "Salvar preset de efeitos")},
        text={OutlinedTextField(name,{name=it.take(60)},label={Text("Nome")},singleLine=true)},
        confirmButton={TextButton(enabled=name.isNotBlank(),onClick={OndaSettings.saveSpatialPreset(name,renaming);selected=name.trim();naming=false}){Text("Salvar")}},
        dismissButton={TextButton(onClick={naming=false}){Text("Cancelar")}})
    Card(Modifier.fillMaxWidth().padding(start=20.dp,end=20.dp,top=14.dp)) {
        Column {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reverb",style=OndaType.CardTitle)
                    Text(if(enabled) "Sala histórica · preset Sala: 0,8 s" else "Suspenso no modo bit-perfect",style=OndaType.Tiny)
                }
                OndaSwitch(cfg.reverb.enabled,{on->OndaSettings.updateLabs{it.copy(reverb=it.reverb.copy(enabled=on))}},enabled)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SpatialPresets.reverbs.forEach{(name,preset)->SpatialChip(name,cfg.reverb.preset==name,enabled){OndaSettings.updateLabs{it.copy(reverb=preset.copy(enabled=true))}}}
            }
            if(cfg.reverb.enabled) {
                SpatialSlider("Mistura",cfg.reverb.mix,0f..0.6f,enabled,"${(cfg.reverb.mix*100).roundToInt()}%") {v->OndaSettings.updateLabs{it.copy(reverb=it.reverb.copy(preset="Personalizado",mix=v))}}
                SpatialSlider("Decaimento",cfg.reverb.decaySeconds,0.2f..8f,enabled,"%.1f s".format(cfg.reverb.decaySeconds)) {v->OndaSettings.updateLabs{it.copy(reverb=it.reverb.copy(preset="Personalizado",decaySeconds=v))}}
                SpatialSlider("Amortecimento",cfg.reverb.damping,0f..0.95f,enabled,"${(cfg.reverb.damping*100).roundToInt()}%") {v->OndaSettings.updateLabs{it.copy(reverb=it.reverb.copy(preset="Personalizado",damping=v))}}
                SpatialSlider("Pré-delay",cfg.reverb.preDelayMs,0f..80f,enabled,"${cfg.reverb.preDelayMs.roundToInt()} ms") {v->OndaSettings.updateLabs{it.copy(reverb=it.reverb.copy(preset="Personalizado",preDelayMs=v))}}
            }
        }
    }
    Card(Modifier.fillMaxWidth().padding(start=20.dp,end=20.dp,top=14.dp)) {
        Column {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Crossfeed",style=OndaType.CardTitle)
                    Text(if(enabled) "Crossfeed histórico · preset Natural: 700 Hz" else "Suspenso no modo bit-perfect",style=OndaType.Tiny)
                }
                OndaSwitch(cfg.crossfeed.enabled,{on->OndaSettings.updateLabs{it.copy(crossfeed=it.crossfeed.copy(enabled=on))}},enabled)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SpatialPresets.crossfeeds.forEach{(name,preset)->SpatialChip(name,cfg.crossfeed.preset==name,enabled){OndaSettings.updateLabs{it.copy(crossfeed=preset.copy(enabled=true))}}}
            }
            if(cfg.crossfeed.enabled) {
                SpatialSlider("Intensidade",cfg.crossfeed.amount,0f..0.6f,enabled,"${(cfg.crossfeed.amount*100).roundToInt()}%") {v->OndaSettings.updateLabs{it.copy(crossfeed=it.crossfeed.copy(preset="Personalizado",amount=v))}}
                SpatialSlider("Corte do filtro",cfg.crossfeed.cutoffHz,300f..1500f,enabled,"${cfg.crossfeed.cutoffHz.roundToInt()} Hz") {v->OndaSettings.updateLabs{it.copy(crossfeed=it.crossfeed.copy(preset="Personalizado",cutoffHz=v))}}
                SpatialSlider("Atraso entre canais",cfg.crossfeed.delayMs,0f..0.8f,enabled,"%.2f ms".format(cfg.crossfeed.delayMs)) {v->OndaSettings.updateLabs{it.copy(crossfeed=it.crossfeed.copy(preset="Personalizado",delayMs=v))}}
            }
            Text("Atua apenas em áudio estéreo. Mono e multicanal não são misturados.",style=OndaType.Tiny)
        }
    }
    Card(Modifier.fillMaxWidth().padding(start=20.dp,end=20.dp,top=14.dp)) {
        Column {
            Text("Seus presets de efeitos",style=OndaType.Body)
            if(saved.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                saved.forEach{(name,preset)->SpatialChip(name,selected==name && cfg.reverb==preset.reverb && cfg.crossfeed==preset.crossfeed,enabled){
                    OndaSettings.updateLabs{it.copy(reverb=preset.reverb,crossfeed=preset.crossfeed)};selected=name
                }}
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(enabled=enabled,onClick={renaming=null;name="";naming=true}){Text("Salvar efeitos")}
                if(selected in saved) {
                    TextButton(enabled=enabled,onClick={renaming=selected;name=selected.orEmpty();naming=true}){Text("Renomear")}
                    TextButton(enabled=enabled,onClick={selected?.let(OndaSettings::deleteSpatialPreset);selected=null}){Text("Excluir preset")}
                }
            }
        }
    }
}
