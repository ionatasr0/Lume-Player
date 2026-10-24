package com.interbus.ondaplayer

import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout

/** Owns the custom-view overlay only; the same WebView/document stays alive behind it. */
internal class WebFullscreenController(private val root: FrameLayout, private val web: WebView) {
    private var fullscreen: View? = null
    private var callback: WebChromeClient.CustomViewCallback? = null
    fun isShowing(): Boolean = fullscreen != null
    fun show(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (fullscreen != null) { callback.onCustomViewHidden(); return }
        fullscreen = view; this.callback = callback
        root.addView(view, FrameLayout.LayoutParams(-1, -1)); web.visibility = View.GONE
    }
    fun hide() {
        val view = fullscreen ?: return
        root.removeView(view); fullscreen = null; web.visibility = View.VISIBLE
        val notify = callback; callback = null
        notify?.onCustomViewHidden()
    }
}
