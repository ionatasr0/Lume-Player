package com.interbus.ondaplayer.data

private fun bounded(value: Float, fallback: Float, min: Float, max: Float)=if(value.isFinite()) value.coerceIn(min,max) else fallback

data class ReverbSettings(
    val enabled: Boolean=false,
    val preset: String="Sala",
    val mix: Float=0.18f,
    val decaySeconds: Float=1.2f,
    val damping: Float=0.45f,
    val preDelayMs: Float=12f,
) {
    fun normalized()=copy(mix=bounded(mix,0.18f,0f,0.6f),decaySeconds=bounded(decaySeconds,1.2f,0.2f,8f),
        damping=bounded(damping,0.45f,0f,0.95f),preDelayMs=bounded(preDelayMs,12f,0f,80f))
}
data class CrossfeedSettings(
    val enabled: Boolean=false,
    val preset: String="Natural",
    val amount: Float=0.25f,
    val cutoffHz: Float=700f,
    val delayMs: Float=0.25f,
) {
    fun normalized()=copy(amount=bounded(amount,0.25f,0f,0.6f),cutoffHz=bounded(cutoffHz,700f,300f,1500f),delayMs=bounded(delayMs,0.25f,0.05f,0.8f))
}
data class SpatialPreset(val reverb:ReverbSettings,val crossfeed:CrossfeedSettings)
object SpatialPresets {
    val reverbs=linkedMapOf(
        "Sala" to ReverbSettings(),
        "Estúdio" to ReverbSettings(preset="Estúdio",mix=0.22f,decaySeconds=1.5f,damping=0.65f,preDelayMs=15f),
        "Hall" to ReverbSettings(preset="Hall",mix=0.30f,decaySeconds=3.8f,damping=0.4f,preDelayMs=28f),
    )
    val crossfeeds=linkedMapOf(
        "Suave" to CrossfeedSettings(preset="Suave",amount=0.15f,cutoffHz=550f,delayMs=0.18f),
        "Natural" to CrossfeedSettings(),
        "Intenso" to CrossfeedSettings(preset="Intenso",amount=0.45f,cutoffHz=950f,delayMs=0.35f),
    )
}
