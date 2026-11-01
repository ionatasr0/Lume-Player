package com.interbus.ondaplayer.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.interbus.ondaplayer.data.*
import org.junit.Assert.*
import org.junit.Before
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
class EqualizerControlsTest {
    @get:Rule val compose=createComposeRule()
    @Before fun setup() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("onda_settings",0).edit().clear().commit()
        OndaSettings::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(OndaSettings,false)
        OndaSettings.init(context)
    }
    private fun show() {
        val nav=OndaNav({}, {}, {}, {}, {}, {}, {_,_->}, {})
        compose.setContent { OndaTheme { CompositionLocalProvider(LocalNav provides nav) { LabsScreen() } } }
    }
    private fun eqSwitch()=compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.Switch))[0]
    @Test fun switchExposesAndChangesItsActualOnOffState() {
        show()
        eqSwitch().assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { assertFalse(OndaSettings.labs.value.eqEnabled) }
        eqSwitch().performClick().assertIsOn()
        compose.runOnIdle { assertTrue(OndaSettings.labs.value.eqEnabled) }
    }
    @Test fun freshSettingsAllowChoosingBandsAndPresets() {
        show()
        compose.onNodeWithText("15 bandas").performClick()
        compose.runOnIdle { assertEquals(15,OndaSettings.labs.value.gains.size) }
        compose.onNodeWithText("Vocal").performClick()
        compose.runOnIdle { assertEquals("Vocal",OndaSettings.labs.value.preset);assertTrue(OndaSettings.labs.value.gains.any{it!=0f}) }
    }
    @Test fun aSavedLockHasAnExplicitUnlockAction() {
        OndaSettings.updateLabs { it.copy(eqLocked=true) }
        show()
        dragFirstBand(-40f)
        compose.runOnIdle {assertEquals(0f,OndaSettings.labs.value.gains[0])}
        compose.onNodeWithText("Desbloquear ajustes").performClick()
        dragFirstBand(-40f)
        compose.runOnIdle {assertTrue(OndaSettings.labs.value.gains[0]>0f)}
        compose.runOnIdle { assertFalse(OndaSettings.labs.value.eqLocked) }
        compose.onNodeWithText("15 bandas").performClick()
        compose.runOnIdle { assertEquals(15,OndaSettings.labs.value.gains.size) }
    }
    @Test fun bitPerfectExplainsWhyEqIsSuspendedAndOffersAnExplicitWayBack() {
        OndaSettings.updateLabs { it.copy(bitPerfect=true,eqEnabled=true) }
        show()
        eqSwitch().assertIsOff().assertIsNotEnabled()
        compose.onAllNodesWithText("Suspenso no modo bit-perfect")[0].assertExists()
        compose.onNodeWithText("Desativar bit-perfect").performClick()
        eqSwitch().assertIsOn().assertIsEnabled()
        compose.runOnIdle { assertFalse(OndaSettings.labs.value.bitPerfect) }
    }
    @Test fun switchRespondsToDraggingTheThumbInBothDirections() {
        show()
        eqSwitch().performTouchInput {swipeLeft()}
        eqSwitch().assertIsOff()
        eqSwitch().performTouchInput {swipeRight()}
        eqSwitch().assertIsOn()
    }
    @Test fun unlockedBandCanBeAdjustedByDeliberateLongPressDrag() {
        show()
        dragFirstBand(-40f)
        compose.runOnIdle {assertTrue("A banda precisa mudar após segurar e arrastar",OndaSettings.labs.value.gains[0]>0f)}
        dragFirstBand(40f)
        compose.runOnIdle {assertTrue("A banda precisa responder também para baixo",OndaSettings.labs.value.gains[0]<0f)}
    }
    private fun dragFirstBand(dy:Float) {
        val band=compose.onNodeWithTag("eq_band_0")
        band.performScrollTo().performTouchInput {down(center)}
        compose.mainClock.advanceTimeBy(700)
        band.performTouchInput {moveBy(androidx.compose.ui.geometry.Offset(0f,dy));up()}
    }

}
