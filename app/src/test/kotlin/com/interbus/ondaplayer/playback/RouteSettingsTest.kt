package com.interbus.ondaplayer.playback

import com.interbus.ondaplayer.data.OndaSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class RouteSettingsTest {
    @Test fun resumePreferencePersistsWithoutEnablingDsp() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("onda_settings",0).edit().clear().commit()
        fun reload(){OndaSettings::class.java.getDeclaredField("ready").apply{isAccessible=true}.setBoolean(OndaSettings,false);OndaSettings.init(context)}
        reload();assertTrue(OndaSettings.labs.value.resumeOnWired)
        OndaSettings.updateLabs{it.copy(resumeOnWired=false)};reload();assertFalse(OndaSettings.labs.value.resumeOnWired)
        OndaSettings.updateLabs{it.copy(resumeOnWired=true)};reload();assertTrue(OndaSettings.labs.value.resumeOnWired)
    }
}
