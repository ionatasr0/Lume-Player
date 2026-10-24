package com.interbus.ondaplayer

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.TextView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

/** Real Compose composition, layout, semantics and native rasterization under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class OndaComposeLabTest {
    @get:Rule val ui = createAndroidComposeRule<OndaComposeLabActivity>()

    @Test fun rendersAllThemesWithAndroidOwnersAccessibleChoicesAndCorrectPixels() {
        ui.runOnIdle {
            val view = ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
            assertSame(ui.activity, view.findViewTreeLifecycleOwner())
            assertSame(ui.activity, view.findViewTreeSavedStateRegistryOwner())
            assertTrue(view.hasComposition)
        }
        for ((theme, label) in listOf("dark" to "Escuro OLED", "classic" to "Clássico", "light" to "Claro")) {
            ui.onNodeWithText(label).performScrollTo().performClick().assertIsSelected()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            ui.onNodeWithText("Kotlin + Compose").assertExists()
            ui.runOnIdle {
                assertTrue(ui.activity.findViewById<TextView>(R.id.onda_compose_lab_header).text.endsWith(theme))
            }
            // PixelCopy window-frame callbacks are not driven by Robolectric's paused looper.
            // Draw the attached, measured ComposeView using the native Android Canvas instead.
            ui.runOnIdle {
                val view = ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
                assertTrue(view.width > 0 && view.height > 0)
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                assertEquals(OndaTheme.background(theme), bitmap.getPixel(bitmap.width - 2, 2))
                val output = File(System.getProperty("onda.projectDir"), "app/build/reports/compose-lab/$theme.png")
                requireNotNull(output.parentFile).mkdirs()
                output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                bitmap.recycle()
            }
        }
    }

    @Test fun recreationWithLandscapeResourcesRestoresThemeAndCounter() {
        ui.onNodeWithText("Clássico").performScrollTo().performClick()
        repeat(2) { ui.onNodeWithText("Testar estado").performScrollTo().performClick() }
        ui.onNodeWithText("Interações: 2").assertExists()
        RuntimeEnvironment.setQualifiers("w844dp-h390dp-land")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Clássico").assertIsSelected()
        ui.onNodeWithText("Interações: 2").assertExists()
        ui.runOnIdle { assertEquals(Configuration.ORIENTATION_LANDSCAPE, ui.activity.resources.configuration.orientation) }
    }

    @Test fun largeTextStillOffersScrollableButtonsAndCloseAction() {
        ui.runOnIdle {
            ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                    ComposeLabScreen("light", {}, { ui.activity.finish() })
                }
            }
        }
        ui.onNodeWithText("Testar estado").performScrollTo().assertHasClickAction().performClick()
        ui.onNodeWithText("Interações: 1").assertExists()
        ui.onNodeWithText("Fechar experimento").performScrollTo().assertIsDisplayed().assertHasClickAction()
    }

    @Test fun destroyingTheHostDisposesComposition() {
        lateinit var view: ComposeView
        ui.runOnIdle { view = ui.activity.findViewById(R.id.onda_compose_lab); assertTrue(view.hasComposition) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
        assertFalse(view.hasComposition)
    }
}
