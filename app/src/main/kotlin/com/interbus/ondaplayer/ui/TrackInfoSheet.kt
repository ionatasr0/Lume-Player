package com.interbus.ondaplayer.ui

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.provider.OpenableColumns
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.lossless
import com.interbus.ondaplayer.engine.WmaNative
import com.interbus.ondaplayer.engine.FlacStreamInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private data class FileDetails(
    val sizeBytes: Long,
    val fileName: String,
    val sampleRate: Int,
    val bits: Int,
    val channels: Int,
    val bitrateKbps: Int,
)

private suspend fun readDetails(context: Context, track: Track): FileDetails = withContext(Dispatchers.IO) {
    var size = 0L
    var name = track.dataPath.substringAfterLast('/')
    runCatching {
        context.contentResolver.query(track.uri, arrayOf(OpenableColumns.SIZE, OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                size = c.getLong(0)
                c.getString(1)?.let { name = it }
            }
        }
    }
    var rate = 0
    var bits = 0
    var channels = 0
    if (track.format == "FLAC") {
        runCatching {
            context.contentResolver.openInputStream(track.uri)?.use { input ->
                val head = ByteArray(64 * 1024)
                var n = 0
                while (n < head.size) { val r = input.read(head, n, head.size - n); if (r < 0) break; n += r }
                val at = indexOfFlac(head, n)
                if (at >= 0 && at + 42 <= n) {
                    val info = FlacStreamInfo.parse(head.copyOfRange(at, at + 42))
                    rate = info.sampleRate; bits = info.bitsPerSample; channels = info.channels
                }
            }
        }
    }
    // APE: o Android não abre, quem sabe a taxa é o FFmpeg.
    if (track.format == "APE" && WmaNative.available) {
        runCatching {
            context.contentResolver.openFileDescriptor(track.uri, "r")?.use { file ->
                val handle = WmaNative.open(file.fd)
                if (handle != 0L) {
                    try {
                        val info = WmaNative.info(handle)
                        rate = info[0].toInt(); channels = info[1].toInt()
                    } finally {
                        WmaNative.close(handle)
                    }
                }
            }
        }
    }
    if (rate == 0) {
        runCatching {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(context, track.uri, null)
                for (i in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(i)
                    if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        break
                    }
                }
            } finally {
                ex.release()
            }
        }
    }
    val kbps = if (track.durationMs > 0 && size > 0) (size * 8 / track.durationMs).toInt() else 0
    FileDetails(size, name, rate, bits, channels, kbps)
}

/** "fLaC" no começo (ou depois de uma tag ID3). */
private fun indexOfFlac(b: ByteArray, n: Int): Int {
    var start = 0
    if (n > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) {
        val size = ((b[6].toInt() and 0x7F) shl 21) or ((b[7].toInt() and 0x7F) shl 14) or ((b[8].toInt() and 0x7F) shl 7) or (b[9].toInt() and 0x7F)
        start = 10 + size
    }
    return if (start + 4 <= n && b[start] == 'f'.code.toByte() && b[start + 1] == 'L'.code.toByte() &&
        b[start + 2] == 'a'.code.toByte() && b[start + 3] == 'C'.code.toByte()
    ) start else -1
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024)).replace('.', ',')
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024)).replace('.', ',')
    else -> "${bytes / 1024} KB"
}

private fun khz(rate: Int): String =
    if (rate % 1000 == 0) "${rate / 1000} kHz" else "%.1f kHz".format(rate / 1000f).replace('.', ',')

private fun channelName(n: Int) = when (n) {
    1 -> "Mono"
    2 -> "Estéreo"
    0 -> ""
    else -> "$n canais"
}

/** O menu de informações da música, de volta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackInfoSheet(track: Track, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val nav = LocalNav.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val details by produceState<FileDetails?>(null, track.id) { value = readDetails(context, track) }
    var more by remember { mutableStateOf(false) }
    val lossless = track.lossless
    // A folha usa a cor do tema (no Retrô, papel café). Antes ela era sempre preta e o texto do
    // Retrô (marrom-escuro) sumia nela. O cartão do formato continua escuro, com texto claro.
    val retro = OndaColors.isRetro
    val cardBg = if (retro) Color(0xFF2C1F17) else Color(0xFF0E0E0D)
    val cardText = if (retro) Color(0xFFF5EBD8) else Color(0xFFF4F2EC)
    val cardSoft = if (retro) Color(0xFFD9C3A0) else Color(0xFFA3A39C)
    val cardTile = cardText.copy(alpha = 0.09f)
    val badgeBg = if (lossless) (if (retro) Color(0xFFF2B84B) else OndaColors.Accent) else cardText.copy(alpha = 0.14f)
    val badgeFg = if (lossless) (if (retro) Color(0xFF2C1F17) else OndaColors.AccentInk) else cardText

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = OndaColors.Bg) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(track.albumId, Modifier.size(76.dp), RoundedCornerShape(18.dp), track.id)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(track.title, style = OndaType.Title.copy(fontSize = 24.sp, color = OndaColors.Text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${track.artist} · ${track.album}", style = OndaType.Small.copy(color = OndaColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CircleButton(OndaIcons.Close, "Fechar", onDismiss, size = 52.dp, background = OndaColors.Surface2, border = false)
            }

            // Cartão do formato
            Column(
                Modifier.padding(top = 20.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cardBg).padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(track.format, style = OndaType.Hero.copy(fontSize = 44.sp, lineHeight = 46.sp, color = cardText), modifier = Modifier.weight(1f))
                    Text(
                        if (lossless) "Sem perdas" else "Com perdas",
                        style = OndaType.Button.copy(color = badgeFg),
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(badgeBg)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
                val d = details
                val line = listOfNotNull(
                    d?.sampleRate?.takeIf { it > 0 }?.let { khz(it) },
                    d?.bits?.takeIf { it > 0 }?.let { "$it bits" },
                    d?.channels?.let { channelName(it) }?.takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
                Text(line.ifEmpty { "…" }, style = OndaType.Body.copy(fontWeight = FontWeight.Normal, color = cardSoft), modifier = Modifier.padding(top = 6.dp))
                // Os três números com a mesma altura, mesmo quando um quebra de linha.
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InfoTile("Duração", formatDuration(track.durationMs), Modifier.weight(1f), cardTile, cardSoft, cardText)
                    InfoTile("Tamanho", d?.let { formatSize(it.sizeBytes) } ?: "…", Modifier.weight(1f), cardTile, cardSoft, cardText)
                    InfoTile("Taxa média", d?.bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" } ?: "…", Modifier.weight(1f), cardTile, cardSoft, cardText)
                }
            }

            // Pasta e arquivo
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pasta", style = OndaType.Small.copy(color = OndaColors.Soft))
                    Text(
                        track.folderPath.trim('/').split('/').takeLast(2).joinToString(" › ").ifEmpty { track.folderName },
                        style = OndaType.Body.copy(color = OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                PillButton("Abrir", null, {
                    onDismiss()
                    nav.open(Route.FolderR(track.folderPath))
                }, background = OndaColors.Surface2, content = OndaColors.Text, height = 44.dp)
            }
            Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().height(1.dp).background(OndaColors.Line))
            Text("Arquivo", style = OndaType.Small.copy(color = OndaColors.Soft))
            Text(details?.fileName ?: track.dataPath.substringAfterLast('/'), style = OndaType.Body.copy(color = OndaColors.Text))
            Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().height(1.dp).background(OndaColors.Line))

            Text(
                if (more) "Menos detalhes" else "Mais detalhes",
                style = OndaType.Body.copy(color = OndaColors.AccentOnBg),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { more = !more }.padding(vertical = 6.dp),
            )
            AnimatedVisibility(more) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailRow("Álbum", track.album)
                    if (track.trackNumber > 0) DetailRow("Faixa", track.trackNumber.toString())
                    if (track.year > 0) DetailRow("Ano", track.year.toString())
                    DetailRow("Tipo", track.mimeType)
                    DetailRow("Caminho", track.dataPath)
                    if (track.dateAdded > 0) DetailRow("Adicionada em", DateFormat.getDateInstance().format(Date(track.dateAdded * 1000)))
                    DetailRow("Tocou", plural(com.interbus.ondaplayer.data.UserStore.data.value.playCounts[track.id] ?: 0, "vez", "vezes"))
                }
            }

            Row(Modifier.padding(top = 20.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton("Tocar a seguir", OndaIcons.Play, {
                    com.interbus.ondaplayer.playback.Playback.playNext(track)
                    onDismiss()
                }, Modifier.weight(1f), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 56.dp)
                Spacer(Modifier.size(12.dp))
                CircleButton(OndaIcons.Share, "Compartilhar", {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType(track.mimeType.ifEmpty { "audio/*" })
                        .putExtra(Intent.EXTRA_STREAM, track.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, "Compartilhar música"))
                }, size = 56.dp, background = OndaColors.Surface2, border = false)
            }
        }
    }
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier, bg: Color, soft: Color, text: Color) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(bg).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = OndaType.Small.copy(color = soft))
        Text(value, style = OndaType.CardTitle.copy(fontSize = 17.sp, color = text), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(label, style = OndaType.Tiny.copy(color = OndaColors.Soft))
        Text(value, style = OndaType.Body.copy(fontWeight = FontWeight.Normal, color = OndaColors.Text))
    }
}
