package com.interbus.ondaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** Campos editáveis da tela "Arquivo da música". */
internal data class MusicFileFields(
    val title: String = "", val artist: String = "", val album: String = "", val albumArtist: String = "",
    val track: String = "", val year: String = "", val genre: String = "", val baseName: String = ""
) {
    fun tags(): TagValues = TagValues(title, artist, album, albumArtist, track, year, genre)
}

/** Estado da tela; sem lógica de arquivo (essa fica no MusicFileAccess). */
internal data class MusicFileUiState(
    val loading: Boolean = true,
    val unavailable: String = "",
    val fileName: String = "",
    val extension: String = "",
    val details: String = "",
    val inFile: Boolean = false,
    val owned: Boolean = false,
    val trash: Boolean = false,
    val busy: Boolean = false,
    val message: String = "",
    val error: Boolean = false,
    val confirmDelete: Boolean = false
) {
    /** Texto do aviso de exclusão, honesto sobre lixeira ou exclusão definitiva. */
    fun deleteWarning(): String = when {
        owned -> "Esta música é uma cópia guardada pelo Onda. Excluir apaga a cópia e tira a música da biblioteca."
        trash -> "O arquivo vai para a lixeira do Android e some da biblioteca. Dá para recuperar pela lixeira do app Arquivos por cerca de 30 dias."
        else -> "O arquivo será apagado do aparelho para sempre e sairá da biblioteca. Neste Android não há lixeira."
    }

    fun tagsNote(): String = if (inFile) "Grava dentro do arquivo: outros apps também vão mostrar estas informações. O áudio não é alterado."
    else "Este formato não aceita edição dentro do arquivo pelo Onda (só FLAC e MP3). As mudanças ficam na biblioteca do Onda."

    companion object {
        /** "FLAC · 12,3 MB · Music/Álbum" */
        @JvmStatic fun details(format: TagFormat, extension: String, size: Long, location: String): String {
            val kind = when (format) { TagFormat.FLAC -> "FLAC"; TagFormat.MP3 -> "MP3"; TagFormat.OTHER -> extension.uppercase() }
            val mb = if (size > 0) String.format(java.util.Locale.ROOT, "%.1f MB", size / 1048576.0).replace('.', ',') else ""
            return listOf(kind, mb, location.substringBeforeLast('/', "")).filter { it.isNotBlank() }.joinToString(" · ")
        }
    }
}

@Composable
internal fun MusicFileScreen(
    state: MusicFileUiState,
    fields: MusicFileFields,
    theme: String?,
    onFields: (MusicFileFields) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onRename: () -> Unit,
    onAskDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit
) {
    val colors = OndaPalette.forTheme(theme)
    val text = TextStyle(color = Color(colors.text), fontSize = 15.sp)
    val small = text.copy(color = Color(colors.text2), fontSize = 13.sp)
    Column(
        Modifier.fillMaxSize().background(Color(colors.background)).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextAction("Voltar", text, Color(colors.text), onBack)
        BasicText("Arquivo da música", Modifier.semantics { heading() }, style = text.copy(fontSize = 22.sp, fontWeight = FontWeight.SemiBold))
        if (state.loading) { BasicText("Abrindo o arquivo…", style = small); return@Column }
        if (state.unavailable.isNotEmpty()) { BasicText(state.unavailable, style = text); return@Column }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(state.fileName, style = text.copy(fontWeight = FontWeight.Medium))
            if (state.details.isNotEmpty()) BasicText(state.details, style = small)
        }
        if (state.message.isNotEmpty()) {
            BasicText(state.message, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                .background(Color(if (state.error) colors.danger else colors.surface2).copy(alpha = if (state.error) 0.16f else 1f), RoundedCornerShape(14.dp))
                .padding(12.dp), style = text.copy(fontSize = 14.sp, color = Color(if (state.error) colors.danger else colors.text)))
        }

        Section(colors, "Informações") {
            Field("Título", fields.title, colors, text) { onFields(fields.copy(title = it)) }
            Field("Artista", fields.artist, colors, text) { onFields(fields.copy(artist = it)) }
            Field("Álbum", fields.album, colors, text) { onFields(fields.copy(album = it)) }
            Field("Artista do álbum", fields.albumArtist, colors, text) { onFields(fields.copy(albumArtist = it)) }
            if (state.inFile) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) { Field("Faixa", fields.track, colors, text, KeyboardType.Text) { onFields(fields.copy(track = it)) } }
                    Box(Modifier.weight(1f)) { Field("Ano", fields.year, colors, text, KeyboardType.Number) { onFields(fields.copy(year = it)) } }
                }
                Field("Gênero", fields.genre, colors, text, imeAction = ImeAction.Done) { onFields(fields.copy(genre = it)) }
            }
            BasicText(state.tagsNote(), style = small)
            Button(if (state.inFile) "Salvar no arquivo" else "Salvar na biblioteca", colors, !state.busy, onSave)
        }

        Section(colors, "Nome do arquivo") {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { Field("Nome", fields.baseName, colors, text, imeAction = ImeAction.Done) { onFields(fields.copy(baseName = it)) } }
                if (state.extension.isNotEmpty()) BasicText(".${state.extension}", Modifier.padding(bottom = 14.dp), style = small)
            }
            BasicText(if (state.owned) "O nome muda só na biblioteca: a cópia guardada pelo Onda não tem nome visível no aparelho." else "A extensão não muda. Outros apps passam a ver o nome novo.", style = small)
            Button("Renomear", colors, !state.busy, onRename)
        }

        Section(colors, "Excluir") {
            BasicText(state.deleteWarning(), style = small)
            Button(if (state.owned) "Excluir a cópia" else "Excluir do aparelho", colors, !state.busy, onAskDelete, danger = true)
        }
        Spacer(Modifier.heightIn(min = 24.dp))
    }
    if (state.confirmDelete) {
        Dialog(onDismissRequest = onCancelDelete) {
            Column(Modifier.background(Color(colors.surface), RoundedCornerShape(22.dp)).border(1.dp, Color(colors.border), RoundedCornerShape(22.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BasicText("Excluir “${state.fileName}”?", Modifier.semantics { heading() }, style = text.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold))
                BasicText(state.deleteWarning(), style = small.copy(fontSize = 14.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) { Button("Cancelar", colors, true, onCancelDelete, quiet = true) }
                    Box(Modifier.weight(1f)) { Button("Excluir", colors, true, onConfirmDelete, danger = true) }
                }
            }
        }
    }
}

@Composable
private fun Section(colors: OndaPalette, title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color(colors.surface), RoundedCornerShape(22.dp)).border(1.dp, Color(colors.border), RoundedCornerShape(22.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicText(title, Modifier.semantics { heading() }, style = TextStyle(color = Color(colors.text), fontSize = 16.sp, fontWeight = FontWeight.SemiBold))
        content()
    }
}

@Composable
private fun Field(
    label: String, value: String, colors: OndaPalette, style: TextStyle,
    keyboard: KeyboardType = KeyboardType.Text, imeAction: ImeAction = ImeAction.Next, onChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(label, style = style.copy(color = Color(colors.text2), fontSize = 13.sp))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = style, cursorBrush = SolidColor(Color(colors.brand)),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(Color(colors.surface2), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(colors.border), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart) { inner() }
            }
        )
    }
}

@Composable
private fun Button(label: String, colors: OndaPalette, enabled: Boolean, onClick: () -> Unit, danger: Boolean = false, quiet: Boolean = false) {
    val background = when { quiet -> Color(colors.surface2); danger -> Color(colors.danger).copy(alpha = 0.14f); else -> Color(colors.action) }
    val foreground = when { quiet -> Color(colors.text); danger -> Color(colors.danger); else -> Color(colors.onAction) }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).background(background.copy(alpha = if (enabled) background.alpha else background.alpha * 0.5f), RoundedCornerShape(24.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { BasicText(label, style = TextStyle(color = foreground, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)) }
}

@Composable
private fun TextAction(label: String, style: TextStyle, color: Color, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).width(120.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
        contentAlignment = Alignment.CenterStart) { BasicText(label, style = style.copy(color = color, fontWeight = FontWeight.Medium)) }
}
