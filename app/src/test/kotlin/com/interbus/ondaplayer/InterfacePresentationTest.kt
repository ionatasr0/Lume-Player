package com.interbus.ondaplayer

import android.app.Activity
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.webkit.WebView
import android.widget.FrameLayout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 35])
@LooperMode(LooperMode.Mode.PAUSED)
@Suppress("DEPRECATION")
class InterfacePresentationTest {
    @Test fun themeAndScrollbarChangesKeepTheSameDocumentAndExistingWindowFlags() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = host.get()
        val root = FrameLayout(activity)
        val web = WebView(activity)
        root.addView(web); activity.setContentView(root)
        WebViewPresentation.configure(web, OndaTheme.background("dark"))
        assertFalse(web.isVerticalScrollBarEnabled); assertFalse(web.isHorizontalScrollBarEnabled)
        assertFalse(web.settings.javaScriptEnabled) // configuration does not broaden bridge permissions
        web.loadUrl("https://appassets.androidplatform.net/assets/www/index.html")
        val url = Shadows.shadowOf(web).lastLoadedUrl
        activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN
        for (theme in listOf("light", "classic", "dark")) {
            WebViewPresentation.applyTheme(activity.window, root, web, theme)
            assertEquals(url, Shadows.shadowOf(web).lastLoadedUrl)
            val flags = activity.window.decorView.systemUiVisibility
            assertTrue(flags and View.SYSTEM_UI_FLAG_FULLSCREEN != 0)
            assertEquals(theme == "light", flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR != 0)
        }
        web.destroy(); host.pause().stop().destroy()
    }

    @Test fun insetsAreAppliedOnceAndKeyboardChangesReachTheSameRoot() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        val root = FrameLayout(host.get())
        WebViewPresentation.installInsets(root)
        if (Build.VERSION.SDK_INT >= 30) {
            val types = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            for (bottom in listOf(16, 280, 16)) {
                val input = WindowInsets.Builder().setInsets(types, android.graphics.Insets.of(4, 8, 12, bottom)).build()
                val remaining = root.dispatchApplyWindowInsets(input)
                assertEquals(bottom, root.paddingBottom); assertEquals(8, root.paddingTop)
                assertEquals(android.graphics.Insets.NONE, remaining.getInsets(types))
            }
        } else {
            val input = WindowInsets::class.java.getDeclaredConstructor(Rect::class.java)
                .apply { isAccessible = true }.newInstance(Rect(4, 8, 12, 16))
            val remaining = root.dispatchApplyWindowInsets(input)
            assertEquals(4, root.paddingLeft); assertEquals(8, root.paddingTop)
            assertEquals(12, root.paddingRight); assertEquals(16, root.paddingBottom)
            assertEquals(0, remaining.systemWindowInsetBottom)
        }
        host.pause().stop().destroy()
    }

    @Test fun customViewClosesOnceAndRestoresTheOriginalWebView() {
        val host = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = host.get(); val root = FrameLayout(activity); val web = WebView(activity)
        root.addView(web); activity.setContentView(root)
        val controller = WebFullscreenController(root, web)
        val overlay = View(activity); var closed = 0; var rejected = 0
        controller.show(overlay) { closed++ }
        assertTrue(controller.isShowing()); assertEquals(View.GONE, web.visibility)
        controller.show(View(activity)) { rejected++ }
        assertEquals(1, rejected); assertEquals(2, root.childCount)
        controller.hide(); controller.hide()
        assertEquals(1, closed); assertFalse(controller.isShowing())
        assertEquals(1, root.childCount); assertSame(web, root.getChildAt(0)); assertEquals(View.VISIBLE, web.visibility)
        web.destroy(); host.pause().stop().destroy()
    }

    @Test fun deviceSnapshotKeepsTheSettingsFieldsAcrossSupportedApis() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val info = JSONObject(DeviceInfoSnapshot.read(context))
        assertEquals(Build.VERSION.SDK_INT, info.getInt("sdk"))
        assertEquals(Build.MANUFACTURER, info.getString("manufacturer"))
        assertEquals(Build.MODEL, info.getString("model"))
        assertEquals(Build.VERSION.RELEASE, info.getString("release"))
        assertTrue(info.has("versionName")); assertTrue(info.has("versionCode")); assertTrue(info.has("output"))
    }
}
