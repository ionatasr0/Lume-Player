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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Objetivo 2 — tela Compose isolada: "Diagnóstico da reprodução" (Operação FLAC nativo) em tela cheia.
 * Sem estado próprio: recebe o estado e as ações. Cores da OndaPalette (design-tokens.css).
 */
@Composable
internal fun PlaybackDiagnosticsScreen(state: PlaybackDiagnosticsState, theme: String?, onBack: () -> Unit, onRefresh: () -> Unit, onCopy: () -> Unit) {
    val colors = OndaPalette.forTheme(theme)
    val text = TextStyle(color = Color(colors.text), fontSize = 14.sp)
    Column(Modifier.fillMaxSize().background(Color(colors.background)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ActionRow(stringResource(R.string.playback_diagnostics_back), text, onBack)
        BasicText(stringResource(R.string.playback_diagnostics_title), Modifier.semantics { heading() },
            style = text.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
        Column(Modifier.fillMaxWidth().background(Color(colors.surface), RoundedCornerShape(22.dp))
            .border(1.dp, Color(colors.border), RoundedCornerShape(22.dp)).padding(horizontal = 16.dp)) {
            state.rows.forEachIndexed { index, row ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(colors.border)))
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(row.label, Modifier.weight(0.42f), style = text.copy(color = Color(colors.text2), fontSize = 13.sp))
                    BasicText(row.value, Modifier.weight(0.58f), style = text.copy(fontSize = 13.5.sp, textAlign = TextAlign.End))
                }
            }
        }
        BasicText(stringResource(R.string.playback_diagnostics_note), style = text.copy(color = Color(colors.text2), fontSize = 13.sp))
        ActionRow(stringResource(R.string.playback_diagnostics_refresh), text, onRefresh)
        ActionRow(stringResource(R.string.playback_diagnostics_copy), text, onCopy)
    }
}

@Composable
private fun ActionRow(label: String, style: TextStyle, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart) { BasicText(label, style = style.copy(fontWeight = FontWeight.Medium)) }
}
