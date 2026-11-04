package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.interbus.ondaplayer.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],qualifiers="w390dp-h960dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HistoricalEffectsControlsTest {
    @get:Rule val compose=createComposeRule()
    @Test fun roomAndNaturalControlsActivateTheHistoricalParametersWithoutResettingEq() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("onda_settings",0).edit().clear().commit()
        OndaSettings::class.java.getDeclaredField("ready").apply { isAccessible=true }.setBoolean(OndaSettings,false)
        OndaSettings.init(context)
        OndaSettings.updateLabs { LabsConfig(gains=List(10){3f}) }
        compose.setContent { OndaTheme { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { SpatialEffectsPanel() } } }
        compose.onNodeWithText("Natural").performScrollTo().performClick()
        compose.runOnIdle {
            val cfg=OndaSettings.labs.value
            assertTrue(cfg.crossfeed.enabled);assertEquals(700f,cfg.crossfeed.cutoffHz,0f);assertEquals(0f,cfg.crossfeed.delayMs,0f)
            assertTrue(cfg.crossfeed.amount>0f);assertEquals(List(10){3f},cfg.gains)
        }
        compose.onNodeWithText("Sala").performScrollTo().performClick()
        compose.runOnIdle {
            val cfg=OndaSettings.labs.value
            assertTrue(cfg.reverb.enabled);assertEquals(.8f,cfg.reverb.decaySeconds,0f);assertEquals(.35f,cfg.reverb.damping,0f)
            assertEquals(0f,cfg.reverb.preDelayMs,0f);assertTrue(cfg.crossfeed.enabled);assertTrue(cfg.eqEnabled)
            OndaSettings.updateLabs { it.copy(bitPerfect=true) }
        }
        compose.onNodeWithText("Natural").performScrollTo().assertIsNotEnabled()
    }
}
