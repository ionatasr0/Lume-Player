package com.interbus.ondaplayer.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.PlaylistBackup
import com.interbus.ondaplayer.data.UserStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Controle do fluxo "Carregar playlist": abrir arquivo, mostrar o que foi achado e restaurar. */
class PlaylistLoader internal constructor(val launch: () -> Unit)

/**
 * Devolve um [PlaylistLoader] e já desenha as janelas dele. Chame `loader.launch()` num botão:
 * abre o seletor de arquivos do celular, lê o .m3u8 e pergunta antes de criar a playlist.
 */
@Composable
fun rememberPlaylistLoader(lib: Library): PlaylistLoader {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<PlaylistBackup.Preview?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val p = withContext(Dispatchers.IO) { PlaylistBackup.read(context, uri, lib) }
            if (p == null) Notice.show("Esse arquivo não parece uma playlist (.m3u8).") else preview = p
        }
    }

    preview?.let { p ->
        AlertDialog(
            onDismissRequest = { preview = null },
            containerColor = OndaColors.Surface2,
            title = { Text(p.name, style = OndaType.CardTitle, maxLines = 2) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "${p.found.size} de ${p.total} músicas estão neste celular." +
                            if (p.missing.isEmpty()) "" else " As ${p.missing.size} que faltam ficam marcadas e entram sozinhas quando você copiar os arquivos.",
                        style = OndaType.Small,
                    )
                    p.missing.take(40).forEach { m ->
                        Text(
                            (if (m.artist.isNotEmpty()) m.artist + " · " else "") + m.title,
                            style = OndaType.Tiny, maxLines = 1, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    if (p.missing.size > 40) Text("e mais ${p.missing.size - 40}…", style = OndaType.Tiny, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    UserStore.importPlaylist(p.name, p.found, p.missing)
                    Notice.show("Playlist “${p.name}” restaurada.")
                    preview = null
                }) { Text("Restaurar playlist", style = OndaType.Button.copy(color = OndaColors.AccentOnBg)) }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("Cancelar", style = OndaType.Button) } },
        )
    }

    return remember { PlaylistLoader { picker.launch(arrayOf("*/*")) } }
}
