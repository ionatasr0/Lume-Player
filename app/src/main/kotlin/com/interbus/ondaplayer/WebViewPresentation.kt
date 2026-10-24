package com.interbus.ondaplayer

import android.content.res.Configuration
import android.graphics.Insets
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebView

/** Presentation of the existing WebView; no document reload or change to playback/bridge permissions. */
internal object WebViewPresentation {
    @JvmStatic fun configure(web: WebView, background: Int) {
        web.setBackgroundColor(background)
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
    }

    @JvmStatic fun installInsets(root: View) {
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val handled = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                val i = insets.getInsets(handled)
                view.setPadding(i.left, i.top, i.right, i.bottom)
                // Dispatch subsequent keyboard updates, with the same insets zeroed for WebView children.
                WindowInsets.Builder(insets).setInsets(handled, Insets.NONE).build()
            } else {
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                if (Build.VERSION.SDK_INT >= 29) WindowInsets.Builder(insets)
                    .setSystemWindowInsets(Insets.NONE).setStableInsets(Insets.NONE).setDisplayCutout(null).build()
                else {
                    val remaining = insets.consumeSystemWindowInsets().consumeStableInsets()
                    if (Build.VERSION.SDK_INT >= 28) remaining.consumeDisplayCutout() else remaining
                }
            }
        }
    }

    @JvmStatic fun systemTheme(config: Configuration): String =
        if (config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) "dark" else "light"

    @JvmStatic fun applyTheme(window: Window, root: View, web: WebView, theme: String?) {
        val light = theme == "light"
        val color = OndaTheme.background(theme)
        root.setBackgroundColor(color); web.setBackgroundColor(color)
        window.statusBarColor = color; window.navigationBarColor = color
        val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val decor = window.decorView
        decor.systemUiVisibility = if (light) decor.systemUiVisibility or flags else decor.systemUiVisibility and flags.inv()
        if (Build.VERSION.SDK_INT >= 30) {
            val appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) appearance else 0, appearance)
        }
    }
}
