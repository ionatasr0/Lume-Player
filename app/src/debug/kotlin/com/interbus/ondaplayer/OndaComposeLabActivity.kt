package com.interbus.ondaplayer

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Debug source set only. Does not open the library, audio engine or permission flows. */
class OndaComposeLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialTheme = OndaTheme.clean(intent.getStringExtra("theme"))
        val nativeHeader = TextView(this).apply {
            id = R.id.onda_compose_lab_header
            textSize = 16f
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            ViewCompat.setAccessibilityHeading(this, true)
        }
        val compose = OndaComposeExperiment.createHostView(this, R.id.onda_compose_lab)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Inset handling belongs to this isolated window, not the existing WebView.
            addView(nativeHeader)
            addView(compose, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root) // ComponentActivity installs lifecycle and saved-state owners.
        compose.setContent {
            ComposeLabScreen(initialTheme, onThemeChanged = { theme ->
                val color = OndaTheme.background(theme)
                root.setBackgroundColor(color)
                WindowCompat.getInsetsController(window, root).apply {
                    isAppearanceLightStatusBars = theme == "light"
                    isAppearanceLightNavigationBars = theme == "light"
                }
                nativeHeader.setTextColor(if (theme == "light") 0xFF111111.toInt() else 0xFFF3F7EF.toInt())
                nativeHeader.text = getString(R.string.compose_lab_header, theme)
            }, onClose = { finish() })
        }
    }
}

@Composable
internal fun ComposeLabScreen(initialTheme: String?, onThemeChanged: (String) -> Unit, onClose: () -> Unit) {
    var theme by rememberSaveable { mutableStateOf(OndaTheme.clean(initialTheme)) }
    var count by rememberSaveable { mutableIntStateOf(0) }
    val foreground = if (theme == "light") Color(0xFF111111) else Color(0xFFF3F7EF)
    val accent = if (theme == "light") Color(0xFF47651B) else Color(0xFFC8E77A)
    SideEffect { onThemeChanged(theme) }
    Column(Modifier.fillMaxSize().background(Color(OndaTheme.background(theme)))
        .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OndaComposeExperiment.StatusCard(theme)
        Column(Modifier.selectableGroup()) {
        for ((name, label) in listOf("dark" to R.string.compose_lab_dark,
            "classic" to R.string.compose_lab_classic, "light" to R.string.compose_lab_light)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(selected = theme == name, role = Role.RadioButton, onClick = { theme = name })
                .padding(12.dp), contentAlignment = Alignment.CenterStart) {
                BasicText(stringResource(label), style = TextStyle(color = if (theme == name) accent else foreground, fontSize = 16.sp))
            }
        }
        }
        BasicText(stringResource(R.string.compose_lab_interactions, count), style = TextStyle(color = foreground, fontSize = 16.sp))
        LabButton(stringResource(R.string.compose_lab_increment), foreground) { count++ }
        LabButton(stringResource(R.string.compose_lab_close), foreground, onClose)
    }
}

@Composable
private fun LabButton(label: String, foreground: Color, action: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = action)
        .padding(12.dp), contentAlignment = Alignment.CenterStart) {
        BasicText(label, style = TextStyle(color = foreground, fontSize = 16.sp))
    }
}
