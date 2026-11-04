package com.interbus.ondaplayer.data
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class EqSettingsTest {
    @Before fun setup() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("onda_settings",0).edit().clear().commit()
        // Robolectric recreates Application between methods; release the prior
        // method's cached preferences before testing persistence in this one.
        OndaSettings::class.java.getDeclaredField("ready").apply { isAccessible=true }.setBoolean(OndaSettings,false)
        OndaSettings.init(context); OndaSettings.updateLabs { LabsConfig() }
    }
    @Test fun modeConversionPreservesAFlatCurveAtEveryBandCount() {
        for(n in listOf(10,15,31)) {
            val gains=EqPresets.convert(List(10){3f},n)
            assertEquals(n,gains.size); gains.forEach { assertEquals(3f,it,0.0001f) }
        }
    }
    @Test fun aWholeGestureUndoesAndRedoesInOneStepIncludingBass() {
        OndaSettings.beginEqEdit()
        repeat(20) { step->OndaSettings.editEq(EqPresets.CUSTOM,List(31){step/2f},500) }
        OndaSettings.endEqEdit()
        OndaSettings.undoEq(); assertEquals(EqPresets.flat,OndaSettings.labs.value.gains); assertEquals(0,OndaSettings.labs.value.bass)
        OndaSettings.redoEq(); assertEquals(List(31){9.5f},OndaSettings.labs.value.gains); assertEquals(500,OndaSettings.labs.value.bass)
    }
    @Test fun canceledGestureRestoresCurve() {
        OndaSettings.beginEqEdit(); OndaSettings.editEq("x",List(15){6f}); OndaSettings.endEqEdit(cancel=true)
        assertEquals(EqPresets.flat,OndaSettings.labs.value.gains)
    }
    @Test fun presetsPersistRenameAndDeleteAcrossInitialization() {
        OndaSettings.editEq("x",List(31){-3f}); OndaSettings.savePreset("Teste")
        val field=OndaSettings::class.java.getDeclaredField("ready").apply { isAccessible=true }
        field.setBoolean(OndaSettings,false); OndaSettings.init(RuntimeEnvironment.getApplication())
        assertEquals(List(31){-3f},OndaSettings.presets.value["Teste"])
        OndaSettings.savePreset("Renomeado","Teste"); assertFalse("Teste" in OndaSettings.presets.value)
        OndaSettings.deletePreset("Renomeado"); assertFalse("Renomeado" in OndaSettings.presets.value)
    }
}
