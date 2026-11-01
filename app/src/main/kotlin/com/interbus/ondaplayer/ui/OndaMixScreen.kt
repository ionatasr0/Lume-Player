package com.interbus.ondaplayer.ui

import android.media.MediaPlayer
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.mix.OndaMixExporter
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.roundToInt

@Composable
fun OndaMixScreen(track: Track) {
    val nav=LocalNav.current
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val live by OndaSettings.labs.collectAsState()
    var cfg by remember(track.id) { mutableStateOf(OndaSettings.labs.value) }
    var name by remember(track.id) { mutableStateOf("${track.title} — OndaMix") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var task by remember { mutableStateOf<Job?>(null) }
    var preview by remember { mutableStateOf<File?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    fun stopPreview() { player?.release(); player=null; playing=false }
    DisposableEffect(track.id) { onDispose { player?.release(); preview?.delete() } }
    LaunchedEffect(cfg,live.bitPerfect) {
        stopPreview(); preview?.delete(); preview=null
        if(live.bitPerfect) task?.cancel()
    }
    val blocked=live.bitPerfect
    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        if(uri != null && !busy && !blocked) {
            val settings=cfg.copy(bitPerfect=false)
            busy=true; progress=0f; status="Criando versão…"; stopPreview(); Playback.controller?.pause()
            task=scope.launch {
                var file: File?=null
                var success=false
                try {
                    check(uri != track.uri) { "Escolha um novo arquivo" }
                    val rendered=OndaMixExporter.render(context,track.uri,settings,false) { v -> scope.launch { progress=v } }
                    file=rendered
                    withContext(Dispatchers.IO) {
                        val job=currentCoroutineContext()
                        context.contentResolver.openOutputStream(uri,"w")?.use { out ->
                            rendered.inputStream().use { input ->
                                val bytes=ByteArray(65536)
                                while(true) { job.ensureActive(); val n=input.read(bytes); if(n<0) break; out.write(bytes,0,n) }
                            }
                        } ?: error("Não foi possível abrir o destino")
                    }
                    success=true; status="Versão WAV salva. O original foi preservado."
                } catch(e: CancellationException) { status="Criação cancelada"; throw e }
                catch(e: Exception) { status=e.message ?: "Falha ao salvar a versão" }
                finally {
                    file?.delete()
                    if(!success && uri != track.uri) withContext(NonCancellable+Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver,uri) } }
                    busy=false
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom=130.dp)) {
        BackHeader("OndaMix", nav.back)
        Card(Modifier.fillMaxWidth().padding(20.dp)) {
            Column {
                Text(track.title,style=OndaType.CardTitle)
                Text("Crie uma versão em WAV 16-bit. O arquivo original permanece intacto.",style=OndaType.Small)
                OutlinedTextField(name,{name=it.take(100)},label={Text("Nome da versão")},enabled=!busy,modifier=Modifier.fillMaxWidth().padding(top=12.dp))
                Text("%.2f× · velocidade e tom".format(cfg.speed),style=OndaType.Body,modifier=Modifier.padding(top=16.dp))
                Slider(value=cfg.speed,valueRange=0.5f..2f,enabled=!busy && !blocked,
                    onValueChange={v->cfg=cfg.copy(speed=(v*100).roundToInt()/100f)})
                TextButton(enabled=!busy && !blocked,onClick={cfg=cfg.copy(speed=1f)}) { Text("Voltar a 1,00×") }
                Row {
                    Text("Equalizador",style=OndaType.Body,modifier=Modifier.weight(1f))
                    OndaSwitch(cfg.eqEnabled,{if(!busy && !blocked) cfg=cfg.copy(eqEnabled=it)})
                }
                Row {
                    listOf(10,15,31).forEach { bands -> TextButton(enabled=!busy && !blocked,onClick={cfg=cfg.copy(gains=EqPresets.convert(cfg.gains,bands))}) { Text("$bands bandas") } }
                }
                Row {
                    Text("Bloquear ajustes",style=OndaType.Small,modifier=Modifier.weight(1f))
                    OndaSwitch(cfg.eqLocked,{if(!busy && !blocked) cfg=cfg.copy(eqLocked=it)})
                }
                EqBands(cfg.gains,cfg.frequencies,cfg.eqEnabled && !cfg.eqLocked && !busy && !blocked,
                    onChange={i,v->cfg=cfg.copy(gains=cfg.gains.toMutableList().also{it[i]=v})})
                Row {
                    Text("Reverb · ${cfg.reverb.preset}",style=OndaType.Small,modifier=Modifier.weight(1f))
                    OndaSwitch(cfg.reverb.enabled,{cfg=cfg.copy(reverb=cfg.reverb.copy(enabled=it))},enabled=!busy && !blocked)
                }
                Row {
                    Text("Crossfeed · ${cfg.crossfeed.preset}",style=OndaType.Small,modifier=Modifier.weight(1f))
                    OndaSwitch(cfg.crossfeed.enabled,{cfg=cfg.copy(crossfeed=cfg.crossfeed.copy(enabled=it))},enabled=!busy && !blocked)
                }
                Text("Parâmetros de Reverb e Crossfeed seguem os ajustes dos Labs ao abrir esta tela.",style=OndaType.Tiny)
                Text("Segure uma banda para arrastar. Graves: ${cfg.bass/10}% (ajuste nos Labs).",style=OndaType.Tiny)
                if(blocked) Text("Desative a reprodução bit-perfect nos Labs para usar OndaMix.",style=OndaType.Small)
                if(busy) {
                    LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth().padding(top=16.dp))
                    TextButton(onClick={task?.cancel()}) { Text("Cancelar") }
                }
                Row(Modifier.padding(top=16.dp)) {
                    TextButton(enabled=!busy && !blocked,onClick={
                        if(playing) stopPreview()
                        else {
                            busy=true; progress=0f; status="Preparando prévia de até 20 segundos…"; Playback.controller?.pause()
                            task=scope.launch {
                                try {
                                    val file=preview ?: OndaMixExporter.render(context,track.uri,cfg.copy(bitPerfect=false),true) {v->scope.launch{progress=v}}
                                    preview=file
                                    val audio=MediaPlayer(); player=audio
                                    audio.setOnPreparedListener { if(player===it) { it.start(); playing=true; status="Prévia da versão" } }
                                    audio.setOnCompletionListener { stopPreview() }
                                    audio.setOnErrorListener { _,_,_->stopPreview(); status="Não foi possível tocar a prévia"; true }
                                    audio.setDataSource(file.absolutePath); audio.prepareAsync()
                                } catch(e: CancellationException) { status="Prévia cancelada"; throw e }
                                catch(e: Exception) { stopPreview(); status=e.message ?: "Falha na prévia" }
                                finally { busy=false }
                            }
                        }
                    }) { Text(if(playing) "Parar prévia" else "Pré-visualizar") }
                    TextButton(enabled=!busy && !blocked && name.isNotBlank(),onClick={create.launch(name.replace(Regex("[/\\\\]"),"_")+".wav")}) { Text("Salvar versão") }
                }
                if(status.isNotEmpty()) Text(status,style=OndaType.Small)
            }
        }
    }
}
