package com.interbus.ondaplayer

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay

/**
 * Objetivo 2 — "Diagnóstico da reprodução" nativo (Compose), no mesmo padrão do painel "Seu dispositivo":
 * Activity própria, sem tocar na WebView. Lê o diagnóstico do serviço a cada 2 s enquanto está aberta.
 */
class OndaPlaybackDiagnosticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val theme = OndaTheme.clean(intent.getStringExtra("theme"))
        val palette = OndaPalette.forTheme(theme)
        val root = FrameLayout(this).apply { setBackgroundColor(palette.background) }
        val view = OndaComposeExperiment.createHostView(this, R.id.onda_playback_diagnostics)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            target.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = palette.lightSystemBars
            isAppearanceLightNavigationBars = palette.lightSystemBars
        }
        val read = { PlaybackDiagnosticsState.fromJson(PlaybackService.playbackDiagnostics(applicationContext)) }
        view.setContent {
            var state by remember { mutableStateOf(read()) }
            LaunchedEffect(Unit) { while (true) { delay(2000); state = read() } }
            PlaybackDiagnosticsScreen(state, theme, onBack = { finish() }, onRefresh = { state = read() }, onCopy = {
                val copied = try {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Onda", state.report()))
                    clipboard != null
                } catch (_: RuntimeException) { false }
                Toast.makeText(this, if (copied) R.string.playback_diagnostics_copied else R.string.playback_diagnostics_copy_failed, Toast.LENGTH_SHORT).show()
            })
        }
    }

    companion object {
        /** Ponte Java/WebView. true = abertura agendada (não é a conclusão do ciclo de vida). */
        @JvmStatic fun open(activity: Activity, theme: String?): Boolean {
            if (activity.isFinishing || activity.isDestroyed) return false
            val intent = Intent(activity, OndaPlaybackDiagnosticsActivity::class.java).putExtra("theme", OndaTheme.clean(theme))
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    try { activity.startActivity(intent) }
                    catch (_: ActivityNotFoundException) { Toast.makeText(activity, R.string.playback_diagnostics_open_failed, Toast.LENGTH_SHORT).show() }
                    catch (_: SecurityException) { Toast.makeText(activity, R.string.playback_diagnostics_open_failed, Toast.LENGTH_SHORT).show() }
                }
            }
            return true
        }
    }
}
