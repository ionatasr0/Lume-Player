package com.interbus.ondaplayer.engine

object PlaybackSpeed {
    fun sanitize(speed: Float): Float = if (speed.isFinite()) speed.coerceIn(0.5f,2f) else 1f
    fun effective(speed: Float, bitPerfect: Boolean): Float = if(bitPerfect) 1f else sanitize(speed)
}
