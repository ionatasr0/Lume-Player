package com.interbus.ondaplayer.audiosmoke

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.audio.api.AudioTrackRef
import com.interbus.ondaplayer.audio.engine.OndaAudioEngineRuntime
import kotlinx.coroutines.launch

/**
 * Independent playback proving ground. Does not compile or import ANY legacy app source.
 * Temporary diagnostics UI, not the new Onda home/player design.
 */
class AudioSmokeActivity : ComponentActivity() {
    private var engine: OndaAudioEngineRuntime? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val owner = OndaAudioEngineRuntime.create(this)
        engine = owner
        setContent { MotorTestScreen(owner) }
    }

    override fun onDestroy() {
        engine?.release()
        engine = null
        super.onDestroy()
    }
}

@Composable
private fun MotorTestScreen(engine: OndaAudioEngineRuntime) {
    val state by engine.state.collectAsState()
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf("Escolha um arquivo local para testar o motor.") }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    engine.load(listOf(AudioTrackRef(uri.toString(), uri.toString())))
                    engine.play()
                    feedback = "Carregado: ${uri.lastPathSegment ?: uri}"
                } catch (error: Exception) {
                    feedback = "Falha: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        }
    }
    MaterialTheme {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Onda · Isolamento do Motor", style = MaterialTheme.typography.titleLarge)
            Text("Smoke test isolado (sem UI antiga, sem WebView)")
            Button(onClick = { choose.launch(arrayOf("audio/*", "application/ogg", "application/flac")) }) {
                Text("Escolher áudio local")
            }
            Button(onClick = engine::play, enabled = state.currentTrackId != null) { Text("Play") }
            Button(onClick = engine::pause, enabled = state.currentTrackId != null) { Text("Pause") }
            Button(onClick = { engine.seekTo(10_000L) }, enabled = state.currentTrackId != null) {
                Text("Avançar para 10 s")
            }
            Text("Tocando: ${state.playing} | posição: ${state.positionMs} ms")
            Text("Duração: ${state.durationMs} ms | faixa: ${state.currentTrackId ?: "-"}")
            Text(state.error ?: feedback)
        }
    }
}
