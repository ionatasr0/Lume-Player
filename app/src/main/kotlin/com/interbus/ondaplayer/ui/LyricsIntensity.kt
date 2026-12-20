package com.interbus.ondaplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import com.interbus.ondaplayer.playback.Playback

/**
 * Intensidade da música agora, de 0 a 1, para as letras animadas brilharem mais nos trechos fortes
 * (refrão, nota segurada, grito). É o volume do que está saindo, comparado com o jeito da própria
 * música: 0 no trecho comum, 1 perto do mais forte que ela já teve. Assim funciona igual numa faixa
 * baixinha e numa masterizada alta. Mede a mixagem toda, não só a voz.
 */
internal class IntensityTracker {
    private var avg = Float.NaN
    private var peak = Float.NaN
    private var value = 0f
    private var lastNs = 0L

    fun step(ns: Long, db: Float): Float {
        val dt = if (lastNs == 0L) 0.033f else ((ns - lastNs) / 1e9f).coerceIn(0.001f, 0.25f)
        lastNs = ns
        if (db.isNaN() || db < -50f) {
            // Sem dado ou silêncio: o brilho assenta aos poucos.
            value += (0f - value) * (dt / 0.5f).coerceAtMost(1f)
            return value
        }
        // Média lenta (~8 s) do volume e o pico recente, que desce devagar (0,3 dB por segundo).
        avg = if (avg.isNaN()) db else avg + (db - avg) * (dt / 8f).coerceAtMost(1f)
        peak = if (peak.isNaN() || db > peak) db else peak - 0.3f * dt
        peak = maxOf(peak, avg)
        val range = maxOf(3f, peak - avg)
        val raw = ((db - avg) / range).coerceIn(0f, 1f)
        val target = Math.pow(raw.toDouble(), 1.3).toFloat()
        // Sobe rápido (~120 ms) e desce devagar (~550 ms): sem piscar a cada batida.
        val k = (if (target > value) dt / 0.12f else dt / 0.55f).coerceAtMost(1f)
        value += (target - value) * k
        return value
    }
}

/**
 * Valor 0..1 da intensidade, atualizado ~30 vezes por segundo enquanto [enabled]. Quem usa lê o
 * valor dentro do desenho, então nada recompõe. Desligado (ou sem dado), fica em 0.
 */
@Composable
fun rememberLyricsIntensity(trackId: Long?, enabled: Boolean): State<Float> {
    val out = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(trackId, enabled) {
        out.floatValue = 0f
        if (!enabled) return@LaunchedEffect
        val tracker = IntensityTracker()
        var last = 0L
        while (true) {
            withFrameNanos { ns ->
                if (ns - last >= 30_000_000L) {
                    last = ns
                    val v = tracker.step(ns, Playback.levelDb())
                    if (kotlin.math.abs(v - out.floatValue) > 0.008f) out.floatValue = v
                }
            }
        }
    }
    return out
}
