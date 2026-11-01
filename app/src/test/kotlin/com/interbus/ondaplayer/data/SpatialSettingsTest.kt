package com.interbus.ondaplayer.data

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class SpatialSettingsTest {
    private val context get()=RuntimeEnvironment.getApplication() as Context
    private fun reload() {
        OndaSettings::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(OndaSettings,false)
        OndaSettings.init(context)
    }
    @Before fun setup() { context.getSharedPreferences("onda_settings",0).edit().clear().commit();reload() }
    @Test fun allEffectControlsAndBitPerfectPreferencesSurviveInitialization() {
        val reverb=ReverbSettings(true,"Meu reverb",0.42f,4.2f,0.7f,22f)
        val crossfeed=CrossfeedSettings(true,"Meu crossfeed",0.35f,900f,0.35f)
        OndaSettings.updateLabs{it.copy(reverb=reverb,crossfeed=crossfeed,bitPerfect=true)}
        reload()
        assertEquals(reverb,OndaSettings.labs.value.reverb);assertEquals(crossfeed,OndaSettings.labs.value.crossfeed)
        assertTrue(OndaSettings.labs.value.bitPerfect)
        OndaSettings.updateLabs{it.copy(bitPerfect=false)}
        assertTrue(OndaSettings.labs.value.reverb.enabled);assertTrue(OndaSettings.labs.value.crossfeed.enabled)
    }
    @Test fun savedEffectPresetsCanBeRecalledRenamedAndDeletedPersistently() {
        OndaSettings.updateLabs{it.copy(reverb=SpatialPresets.reverbs.getValue("Hall").copy(enabled=true),crossfeed=SpatialPresets.crossfeeds.getValue("Intenso").copy(enabled=true))}
        val snapshot=SpatialPreset(OndaSettings.labs.value.reverb,OndaSettings.labs.value.crossfeed)
        OndaSettings.saveSpatialPreset("Cinema")
        OndaSettings.updateLabs{it.copy(reverb=ReverbSettings(),crossfeed=CrossfeedSettings())}
        OndaSettings.saveSpatialPreset("Cinema 2","Cinema");reload()
        assertFalse("Cinema" in OndaSettings.spatialPresets.value);assertEquals(snapshot,OndaSettings.spatialPresets.value["Cinema 2"])
        OndaSettings.deleteSpatialPreset("Cinema 2");reload();assertTrue(OndaSettings.spatialPresets.value.isEmpty())
    }
    @Test fun corruptedEffectPreferencesAreNormalizedBeforeAudioUse() {
        context.getSharedPreferences("onda_settings",0).edit().putString("spatial_config","""{"reverb":{"enabled":true,"mix":"NaN","decay":-100},"crossfeed":{"enabled":true,"amount":100,"cutoff":"Infinity"}}""").commit()
        reload()
        assertEquals(0.18f,OndaSettings.labs.value.reverb.mix,0f);assertEquals(0.2f,OndaSettings.labs.value.reverb.decaySeconds,0f)
        assertEquals(0.6f,OndaSettings.labs.value.crossfeed.amount,0f);assertEquals(700f,OndaSettings.labs.value.crossfeed.cutoffHz,0f)
    }
}
