package com.interbus.ondaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Values from the official design-tokens.css; never reads application preferences. */
internal data class DeviceInfoPalette(val background: Int, val surface: Int, val text: Int, val secondary: Int, val border: Int) {
    companion object {
        fun forTheme(theme: String?): DeviceInfoPalette = when (OndaTheme.clean(theme)) {
            "light" -> DeviceInfoPalette(-1, 0xFFF7F7F7.toInt(), 0xFF111111.toInt(), 0xFF525252.toInt(), 0xFFCECECE.toInt())
            "classic" -> DeviceInfoPalette(0xFF101B16.toInt(), 0xFF16291E.toInt(), 0xFFF3F7EF.toInt(), 0xFFB7C7B5.toInt(), 0xFF365340.toInt())
            else -> DeviceInfoPalette(0xFF000000.toInt(), 0xFF141414.toInt(), -1, 0xFFA3A3A3.toInt(), 0xFF262626.toInt())
        }
    }
}

@Composable
internal fun DeviceInfoScreen(state: DeviceInfoState, theme: String?, onBack: () -> Unit, onCopy: () -> Unit) {
    val colors = DeviceInfoPalette.forTheme(theme)
    val text = TextStyle(color = Color(colors.text), fontSize = 14.sp)
    Column(Modifier.fillMaxSize().background(Color(colors.background)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        InfoButton(stringResource(R.string.device_info_back), text, onClick = onBack)
        BasicText(stringResource(R.string.device_info_title), Modifier.semantics { heading() },
            style = text.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
        Column(Modifier.fillMaxWidth().background(Color(colors.surface), RoundedCornerShape(22.dp))
            .border(1.dp, Color(colors.border), RoundedCornerShape(22.dp)).padding(horizontal = 16.dp)) {
            state.rows.forEachIndexed { index, row ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(colors.border)))
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(row.label, Modifier.weight(1f), style = text.copy(color = Color(colors.secondary), fontSize = 13.sp))
                    BasicText(row.value, Modifier.weight(1f), style = text.copy(fontSize = 13.5.sp, textAlign = TextAlign.End))
                }
            }
        }
        BasicText(stringResource(R.string.device_info_note), style = text.copy(color = Color(colors.secondary), fontSize = 13.sp))
        InfoButton(stringResource(R.string.device_info_copy), text,
            description = stringResource(R.string.device_info_copy_action), onClick = onCopy)
    }
}

@Composable
private fun InfoButton(label: String, style: TextStyle, description: String? = null, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics { if (description != null) contentDescription = description }
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart) { BasicText(label, style = style.copy(fontWeight = FontWeight.Medium)) }
}
