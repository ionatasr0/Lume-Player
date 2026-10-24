package com.interbus.ondaplayer

import android.content.Context
import android.view.View
import androidx.annotation.IdRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Isolated, stateless preview. Nothing in the production navigation instantiates it. */
object OndaComposeExperiment {
    /**
     * Future host must supply ViewTreeLifecycleOwner and ViewTreeSavedStateRegistryOwner
     * (for example, ComponentActivity or a Fragment view). MainActivity is currently a
     * platform Activity and must not attach this view until those owners are provided.
     * Call on the main thread, attach to that host, and keep the selected theme explicit.
     */
    @JvmStatic
    fun createView(context: Context, theme: String?): ComposeView =
        createHostView(context, R.id.onda_compose_experiment).apply { setContent { StatusCard(theme) } }

    /** Supply a different stable resource ID for each host in the same view tree. */
    @JvmStatic
    fun createHostView(context: Context, @IdRes viewId: Int): ComposeView {
        require(viewId != View.NO_ID && viewId != 0) { "Compose hosts require a stable view ID" }
        return ComposeView(context).apply {
            id = viewId
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
    }

    @Composable
    fun StatusCard(theme: String?, modifier: Modifier = Modifier) {
        val name = OndaTheme.clean(theme)
        val text = when (name) {
            "light" -> Color(0xFF111111)
            "classic" -> Color(0xFFF3F7EF)
            else -> Color.White
        }
        val accent = if (name == "light") Color(0xFF47651B) else Color(0xFFC8E77A)
        Column(
            modifier.background(Color(OndaTheme.background(name)), RoundedCornerShape(16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BasicText("Onda Labs", style = TextStyle(color = accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold))
            BasicText("Kotlin + Compose", style = TextStyle(color = text, fontSize = 16.sp))
            BasicText("Componente experimental", style = TextStyle(color = text, fontSize = 14.sp))
        }
    }
}
