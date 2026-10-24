package com.interbus.ondaplayer

import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class OndaDeviceInfoScreenTest {
    @get:Rule val ui = createAndroidComposeRule<OndaDeviceInfoActivity>()
    private val sample = """{"manufacturer":"samsung","model":"SM-M346B","release":"16","sdk":36,"versionName":"1.0.2","versionCode":37,"output":"Bluetooth"}"""

    @Before fun loadRealisticSnapshot() {
        ui.activityRule.scenario.onActivity {
            it.intent.putExtra("device_info", sample).putExtra("track_count", 55).putExtra("theme", "dark")
        }
        ui.activityRule.scenario.recreate()
    }

    @Test fun rendersTheInformationWithOfficialColorsInAllThreeThemes() {
        for (theme in listOf("dark", "classic", "light")) {
            ui.activityRule.scenario.onActivity { it.intent.putExtra("theme", theme) }
            ui.activityRule.scenario.recreate()
            ui.onNodeWithText("Seu dispositivo").assertIsDisplayed()
            ui.onNodeWithText("Samsung SM-M346B").assertExists()
            ui.onNodeWithText("1.0.2 (37)").assertExists()
            ui.onNodeWithText("Bluetooth").assertExists()
            ui.runOnIdle {
                val view = ui.activity.findViewById<ComposeView>(R.id.onda_device_info)
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                assertEquals(DeviceInfoPalette.forTheme(theme).background, bitmap.getPixel(bitmap.width - 2, 2))
                val output = File(System.getProperty("onda.projectDir"), "app/build/reports/device-info/$theme.png")
                requireNotNull(output.parentFile).mkdirs()
                output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                bitmap.recycle()
            }
        }
    }
    @Test fun copyWritesTheSameReportAsTheWebFallbackToClipboard() {
        ui.onNodeWithContentDescription("Copiar informações do dispositivo").performScrollTo().assertHasClickAction().performClick()
        ui.runOnIdle {
            val clipboard = ui.activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals(DeviceInfoState.fromJson(sample, 55).report(), clipboard.primaryClip!!.getItemAt(0).text.toString())
        }
    }
    @Test fun snapshotSurvivesRecreationAndLandscapeResources() {
        ui.activityRule.scenario.onActivity { it.intent.putExtra("theme", "classic") }
        RuntimeEnvironment.setQualifiers("w844dp-h390dp-land")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Samsung SM-M346B").assertExists()
        ui.onNodeWithText("55").assertExists()
        ui.runOnIdle { assertEquals(Configuration.ORIENTATION_LANDSCAPE, ui.activity.resources.configuration.orientation) }
    }
    @Test @Config(qualifiers = "w320dp-h740dp") fun largeTextKeepsTheCopyActionReachable() {
        ui.runOnIdle {
            ui.activity.findViewById<ComposeView>(R.id.onda_device_info).setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    DeviceInfoScreen(DeviceInfoState.fromJson(sample, 55), "light", {}, {})
                }
            }
        }
        ui.onNodeWithContentDescription("Copiar informações do dispositivo").performScrollTo().assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithText("Músicas na biblioteca").assertExists()
    }
    @Test fun backClosesOnlyTheNativeInformationActivity() {
        val activity = ui.activity
        ui.onNodeWithText("Voltar").assertHasClickAction().performClick()
        assertTrue(activity.isFinishing || activity.isDestroyed)
    }
}
