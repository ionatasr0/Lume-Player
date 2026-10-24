package com.interbus.ondaplayer

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Objetivo 2: AudioPreferences lê e grava as mesmas chaves, padrões e limites de quando moravam no PlaybackService. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AudioPreferencesTest {
    private lateinit var context: Context
    @Before fun clear() { context = RuntimeEnvironment.getApplication(); context.getSharedPreferences("onda_audio", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun freshInstallDefaults() {
        assertEquals(AudioSettings.DEFAULT, AudioPreferences.read(context))
        assertEquals(true, PlaybackService.normalizationEnabled(context)); assertEquals(1f, PlaybackService.speed(context)); assertEquals(false, AudioPreferences.hiRes(context))
    }

    @Test fun valuesSavedByOlderVersionsAreReadTheSameWay() {
        // Gravados direto, como as versões anteriores faziam.
        context.getSharedPreferences("onda_audio", Context.MODE_PRIVATE).edit().putBoolean("normalize", false).putFloat("speed", 2.7f)
            .putFloat("boost", 9f).putBoolean("fade", true).putInt("fadeMs", 100).putBoolean("hiRes", true).commit()
        assertEquals(AudioSettings(normalize = false, speed = 2f, boost = OndaLoudness.MAX_BOOST, fade = true, fadeMs = FadePolicy.MIN_MS, hiRes = true), AudioPreferences.read(context))
    }

    @Test fun settersClampAndRoundTrip() {
        AudioPreferences.setSpeed(context, 1.234f); assertEquals(1.23f, AudioPreferences.speed(context))
        AudioPreferences.setSpeed(context, Float.NaN); assertEquals(1f, AudioPreferences.speed(context))
        AudioPreferences.setBoost(context, 0.5f); assertEquals(1f, AudioPreferences.boost(context))
        AudioPreferences.setFade(context, true, 99_999); assertEquals(true, AudioPreferences.fadeEnabled(context)); assertEquals(FadePolicy.MAX_MS, AudioPreferences.fadeMs(context))
        PlaybackService.setNormalization(context, false); assertEquals(false, AudioPreferences.normalization(context))
        AudioPreferences.setHiRes(context, true); assertEquals(true, AudioPreferences.hiRes(context))
        for (v in floatArrayOf(-1f, .499f, .5f, .555f, 1f, 1.995f, 2f, 3f)) assertEquals(Math.max(.5f, Math.min(2f, Math.round(v * 100) / 100f)), AudioPreferences.clampSpeed(v))
    }
}
