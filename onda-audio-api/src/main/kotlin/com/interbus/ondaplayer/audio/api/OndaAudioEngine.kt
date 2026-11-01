package com.interbus.ondaplayer.audio.api

import kotlinx.coroutines.flow.StateFlow

/**
 * Public boundary for the new Onda application.
 * The UI/library must depend on this contract, not on Media3, JNI or legacy services.
 * An implementation adapter will be introduced only after the existing engine is audited.
 */
interface OndaAudioEngine {
    val state: StateFlow<AudioEngineState>
    suspend fun load(items: List<AudioTrackRef>, startIndex: Int = 0, startPositionMs: Long = 0)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun release()
}

data class AudioTrackRef(val id: String, val uri: String)

data class AudioEngineState(
    val currentTrackId: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val error: String? = null
)
