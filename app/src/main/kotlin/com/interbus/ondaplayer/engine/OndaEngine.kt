package com.interbus.ondaplayer.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow


/** O que o motor está fazendo agora — mostrado no player. */
data class EngineStatus(
    val active: Boolean = false,
    val bitsPerSample: Int = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val floatOutput: Boolean = false,
    val codec: String = "FLAC",
)

/** Estado do Lume. Não existe mais interruptor: o Lume é o único decodificador. */
object OndaEngine {
    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status

    internal fun report(codec: String, bits: Int, rate: Int, channels: Int, float: Boolean) {
        _status.value = EngineStatus(true, bits, rate, channels, float, codec)
    }

    fun clear() {
        _status.value = EngineStatus()
    }
}
