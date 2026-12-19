package com.interbus.ondaplayer.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.R

/** Ícones do app. Cada um é um activity-alias no manifesto; só um fica ligado por vez. */
enum class AppIcon(val alias: String, val label: String, val bg: Color, val fg: Int) {
    Classico("IconClassic", "Clássico", Color(0xFF060606), R.drawable.ic_launcher_fg),
    Retro("IconRetro", "Retrô", Color(0xFFEFE4D0), R.drawable.ic_icon_retro_fg),
    Lima("IconLime", "Lima", Color(0xFFC8F37A), R.drawable.ic_icon_lime_fg),
    Espresso("IconEspresso", "Espresso", Color(0xFF3A2A1F), R.drawable.ic_icon_espresso_fg),
    Lume("IconLume", "Lume", Color(0xFF1B1240), R.drawable.ic_icon_lume_fg);

    fun component(context: Context) = ComponentName(context.packageName, "com.interbus.ondaplayer.$alias")
}

object AppIcons {
    fun current(context: Context): AppIcon {
        val pm = context.packageManager
        return AppIcon.entries.firstOrNull { icon ->
            when (pm.getComponentEnabledSetting(icon.component(context))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.Classico
                else -> false
            }
        } ?: AppIcon.Classico
    }

    /** Liga o ícone escolhido e desliga os outros. O launcher pode levar alguns segundos para trocar. */
    fun set(context: Context, chosen: AppIcon) {
        val pm = context.packageManager
        // Primeiro liga o novo (o app nunca fica sem ícone), depois desliga os outros.
        pm.setComponentEnabledSetting(chosen.component(context), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        AppIcon.entries.filter { it != chosen }.forEach {
            pm.setComponentEnabledSetting(it.component(context), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}

/** Escolha do ícone em Ajustes › Aparência: cinco prévias lado a lado. */
@Composable
fun AppIconPicker() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(AppIcons.current(context)) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppIcon.entries.forEach { icon ->
            val on = icon == current
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(OndaColors.Surface)
                    .border(2.dp, if (on) OndaColors.Accent else OndaColors.Line, RoundedCornerShape(18.dp))
                    .clickable(role = Role.RadioButton) {
                        if (icon != current) { AppIcons.set(context, icon); current = icon }
                    }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(50)).background(icon.bg)) {
                    Image(painterResource(icon.fg), icon.label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Text(icon.label, style = OndaType.Tiny.copy(color = OndaColors.Text), modifier = Modifier.padding(top = 6.dp), maxLines = 1)
            }
        }
    }
}
