package com.interbus.ondaplayer

import android.content.Context
import android.content.SharedPreferences

/** Objetivo 2 — os ajustes de áudio salvos, num valor só (leitura de uma vez para o serviço e a interface). */
internal data class AudioSettings(
    val normalize: Boolean,
    val speed: Float,
    val boost: Float,
    val fade: Boolean,
    val fadeMs: Int,
    val hiRes: Boolean,
) {
    companion object {
        /** Padrões de uma instalação nova: normalização ligada, 1×, 100%, sem fade, alta resolução desligada. */
        @JvmField val DEFAULT = AudioSettings(normalize = true, speed = 1f, boost = 1f, fade = false, fadeMs = FadePolicy.DEFAULT_MS, hiRes = false)
    }
}

/**
 * Preferências de áudio do Onda (arquivo "onda_audio"). Mesmas chaves, padrões e limites de antes, quando
 * moravam como métodos estáticos no PlaybackService (que agora só delega): quem atualiza o app mantém os ajustes.
 */
internal object AudioPreferences {
    const val FILE = "onda_audio"
    private const val NORMALIZE = "normalize"
    private const val SPEED = "speed"
    private const val BOOST = "boost"
    private const val FADE = "fade"
    private const val FADE_MS = "fadeMs"
    private const val HI_RES = "hiRes"

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @JvmStatic fun read(context: Context): AudioSettings {
        val p = prefs(context)
        return AudioSettings(
            normalize = p.getBoolean(NORMALIZE, AudioSettings.DEFAULT.normalize),
            speed = clampSpeed(p.getFloat(SPEED, 1f)),
            boost = OndaLoudness.clampBoost(p.getFloat(BOOST, 1f)),
            fade = p.getBoolean(FADE, false),
            fadeMs = FadePolicy.clamp(p.getInt(FADE_MS, FadePolicy.DEFAULT_MS).toLong()),
            hiRes = p.getBoolean(HI_RES, false),
        )
    }

    /** 0,5× a 2×, em passos de 0,01; NaN vira 1×. */
    @JvmStatic fun clampSpeed(value: Float): Float = if (value.isNaN()) 1f else Math.max(.5f, Math.min(2f, Math.round(value * 100) / 100f))

    @JvmStatic fun speed(context: Context): Float = read(context).speed
    // Operação Labs 29/10 — Slowed/Speed Up: "preserve" mantém o tom (time-stretch);
    // "vary" deixa o tom acompanhar a velocidade (efeito clássico de disco/fita).
    const val PITCH_PRESERVE = "preserve"
    const val PITCH_VARY = "vary"
    private const val PITCH = "speedPitch"
    @JvmStatic fun cleanPitchMode(value: String?): String = if (value == PITCH_VARY) PITCH_VARY else PITCH_PRESERVE
    @JvmStatic fun pitchMode(context: Context): String = cleanPitchMode(prefs(context).getString(PITCH, PITCH_PRESERVE))
    @JvmStatic fun setPitchMode(context: Context, value: String?) { prefs(context).edit().putString(PITCH, cleanPitchMode(value)).apply() }
    /** Tom final para o PlaybackParameters: 1 (preservado) ou igual à velocidade (varia junto). */
    @JvmStatic fun pitchFor(speed: Float, mode: String?): Float = if (cleanPitchMode(mode) == PITCH_VARY) clampSpeed(speed) else 1f
    @JvmStatic fun setSpeed(context: Context, value: Float) { prefs(context).edit().putFloat(SPEED, clampSpeed(value)).apply() }
    @JvmStatic fun boost(context: Context): Float = read(context).boost
    @JvmStatic fun setBoost(context: Context, value: Float) { prefs(context).edit().putFloat(BOOST, OndaLoudness.clampBoost(value)).apply() }
    @JvmStatic fun fadeEnabled(context: Context): Boolean = read(context).fade
    @JvmStatic fun fadeMs(context: Context): Int = read(context).fadeMs
    @JvmStatic fun setFade(context: Context, enabled: Boolean, ms: Long) { prefs(context).edit().putBoolean(FADE, enabled).putInt(FADE_MS, FadePolicy.clamp(ms)).apply() }
    @JvmStatic fun normalization(context: Context): Boolean = read(context).normalize
    @JvmStatic fun setNormalization(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean(NORMALIZE, enabled).apply() }
    @JvmStatic fun hiRes(context: Context): Boolean = read(context).hiRes
    @JvmStatic fun setHiRes(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean(HI_RES, enabled).apply() }
}
