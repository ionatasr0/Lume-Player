package com.interbus.ondaplayer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/** Read-only native information surface. Returning keeps the WebView's existing screen. */
class OndaDeviceInfoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = OndaTheme.clean(intent.getStringExtra("theme"))
        val state = DeviceInfoState.fromJson(intent.getStringExtra("device_info"), intent.getIntExtra("track_count", 0))
        val root = FrameLayout(this).apply { setBackgroundColor(OndaTheme.background(theme)) }
        val view = OndaComposeExperiment.createHostView(this, R.id.onda_device_info)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            target.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root) // Create the decor and install Android owners before querying its controller.
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = theme == "light"
            isAppearanceLightNavigationBars = theme == "light"
        }
        view.setContent { DeviceInfoScreen(state, theme, onBack = { finish() }, onCopy = {
            val copied = try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Onda", state.report()))
                clipboard != null
            } catch (_: RuntimeException) { false }
            Toast.makeText(this, if (copied) R.string.device_info_copied else R.string.device_info_copy_failed, Toast.LENGTH_SHORT).show()
        }) }
    }
}
