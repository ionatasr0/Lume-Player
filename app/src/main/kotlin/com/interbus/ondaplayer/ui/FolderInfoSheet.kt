package com.interbus.ondaplayer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.StatFs
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.lossless
import com.interbus.ondaplayer.data.Folder
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.UserStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Números do disco: quanto a pasta ocupa e quanto o armazenamento onde ela mora tem. */
private data class FolderDisk(val folderBytes: Long, val totalBytes: Long, val freeBytes: Long)

private suspend fun readDisk(context: Context, folder: Folder): FolderDisk = withContext(Dispatchers.IO) {
    // Tamanho de cada música pelo MediaStore, em lotes (o IN do SQLite tem limite de parâmetros).
    var sum = 0L
    folder.tracks.map { it.id }.chunked(400).forEach { ids ->
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media.SIZE),
                "${MediaStore.Audio.Media._ID} IN (${ids.joinToString(",")})",
                null, null,
            )?.use { c -> while (c.moveToNext()) sum += c.getLong(0) }
        }
    }
    // O armazenamento é o da raiz onde a pasta mora (memória interna ou cartão SD).
    val parts = folder.path.trim('/').split('/')
    val root = when {
        parts.size >= 3 && parts[0] == "storage" && parts[1] == "emulated" -> "/storage/emulated/${parts[2]}"
        parts.size >= 2 && parts[0] == "storage" -> "/storage/${parts[1]}"
        else -> folder.path
    }
    val stat = runCatching { StatFs(root) }.getOrNull() ?: runCatching { StatFs(folder.path) }.getOrNull()
    FolderDisk(sum, stat?.totalBytes ?: 0L, stat?.availableBytes ?: 0L)
}

private fun bytes(b: Long): String = when {
    b <= 0 -> "—"
    b >= 1024L * 1024 * 1024 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024)).replace('.', ',')
    b >= 1024L * 1024 -> "%.0f MB".format(b / (1024.0 * 1024))
    else -> "${b / 1024} KB"
}

/**
 * Detalhes da pasta: onde ela está, quanto ocupa do armazenamento e o que tem dentro.
 * No Retrô a folha é papel café com o cartão escuro do visor; nos outros temas, a cor do app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderInfoSheet(folder: Folder, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val disk by produceState<FolderDisk?>(null, folder.path, folder.tracks.size) { value = readDisk(context, folder) }
    val user by UserStore.data.collectAsState()
    val retro = OndaColors.isRetro
    // Cartão de destaque: escuro em todos os temas, com texto claro (resolve texto escuro em fundo escuro).
    val cardBg = if (retro) Color(0xFF2C1F17) else Color(0xFF0E0E0D)
    val cardText = if (retro) Color(0xFFF5EBD8) else Color(0xFFF4F2EC)
    val cardSoft = if (retro) Color(0xFFD9C3A0) else Color(0xFFA3A39C)
    val cardAccent = if (retro) Color(0xFFF2B84B) else OndaColors.Accent

    val tracks = folder.tracks
    val duration = tracks.sumOf { it.durationMs }
    val formats = tracks.groupingBy { it.format }.eachCount().entries.sortedByDescending { it.value }
    val lossless = tracks.count { it.lossless }
    val artists = tracks.map { it.artist }.distinct().size
    val albums = tracks.map { it.albumId }.distinct().size
    val plays = tracks.sumOf { user.playCounts[it.id] ?: 0 }
    val newest = tracks.maxOfOrNull { it.dateAdded } ?: 0L
    val starred = folder.path in user.favoriteFolders

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, shape = if (OndaShapes.flat) RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp) else androidx.compose.material3.BottomSheetDefaults.ExpandedShape, containerColor = OndaColors.Bg) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(newCorner(OndaShapes.card, 18.dp)).background(if (retro) OndaColors.Accent else OndaColors.Surface2),
                    contentAlignment = Alignment.Center,
                ) { Icon(OndaIcons.Folder, null, Modifier.size(30.dp), tint = if (retro) OndaColors.AccentInk else OndaColors.Soft) }
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(if (retro) "DETALHES DA PASTA" else "Detalhes da pasta", style = OndaType.Tiny.copy(color = OndaColors.Soft, fontWeight = if (retro) FontWeight.Bold else FontWeight.Normal))
                    Text(folder.name, style = OndaType.Title.copy(fontSize = 24.sp, color = OndaColors.Text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(humanPlace(folder.path), style = OndaType.Small.copy(color = OndaColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                CircleButton(OndaIcons.Close, "Fechar", onDismiss, size = 48.dp, background = OndaColors.Surface2, border = false)
            }

            // Caminho completo, com botão de copiar.
            Row(
                Modifier.padding(top = 18.dp).fillMaxWidth().clip(newCorner(OndaShapes.control, 16.dp)).background(OndaColors.Surface2)
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Caminho", style = OndaType.Tiny.copy(color = OndaColors.Soft))
                    Text(folder.path, style = OndaType.Small.copy(color = OndaColors.Text, fontSize = 13.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                PillButton("Copiar", null, {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Caminho da pasta", folder.path))
                    Toast.makeText(context, "Caminho copiado", Toast.LENGTH_SHORT).show()
                }, background = OndaColors.Surface3, content = OndaColors.Text, height = 40.dp)
            }

            // Cartão do armazenamento: quanto a pasta ocupa e a barra do disco.
            Column(
                Modifier.padding(top = 14.dp).fillMaxWidth().clip(newCorner(OndaShapes.card, 24.dp)).background(cardBg).padding(20.dp),
            ) {
                Text(if (retro) "OCUPANDO" else "Ocupando", style = OndaType.Tiny.copy(color = if (retro) cardAccent else cardSoft, fontWeight = if (retro) FontWeight.Bold else FontWeight.Normal))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(disk?.let { bytes(it.folderBytes) } ?: "…", style = OndaType.Hero.copy(fontSize = 40.sp, lineHeight = 44.sp, color = cardText))
                    val d = disk
                    if (d != null && d.totalBytes > 0) {
                        Text(
                            "  de ${bytes(d.totalBytes)}",
                            style = OndaType.Body.copy(color = cardSoft, fontWeight = FontWeight.Normal),
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                }
                val d = disk
                if (d != null && d.totalBytes > 0) {
                    val used = (d.totalBytes - d.freeBytes).coerceAtLeast(0L)
                    val folderFrac = (d.folderBytes.toFloat() / d.totalBytes).coerceIn(0f, 1f)
                    // Um fiapo mínimo para a pasta sempre aparecer na barra.
                    val folderShown = if (d.folderBytes > 0) folderFrac.coerceAtLeast(0.015f) else 0f
                    val otherFrac = ((used - d.folderBytes).toFloat() / d.totalBytes).coerceIn(0f, 1f - folderShown)
                    Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(cardText.copy(alpha = 0.12f))) {
                        if (folderShown > 0f) Box(Modifier.fillMaxHeight().weight(folderShown).background(cardAccent))
                        if (otherFrac > 0f) Box(Modifier.fillMaxHeight().weight(otherFrac).background(cardText.copy(alpha = 0.35f)))
                        val rest = 1f - folderShown - otherFrac
                        if (rest > 0f) Spacer(Modifier.weight(rest))
                    }
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Legend(cardAccent, "Esta pasta", cardSoft)
                        Spacer(Modifier.width(14.dp))
                        Legend(cardText.copy(alpha = 0.35f), "Outros", cardSoft)
                        Spacer(Modifier.weight(1f))
                        Text("${bytes(d.freeBytes)} livres", style = OndaType.Small.copy(color = cardText, fontWeight = FontWeight.SemiBold))
                    }
                }
            }

            // Números da pasta, todos da mesma altura.
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Músicas", tracks.size.toString(), Modifier.weight(1f))
                StatTile("Duração", formatLong(duration), Modifier.weight(1f))
                StatTile("Plays", plays.toString(), Modifier.weight(1f))
            }
            Row(Modifier.padding(top = 10.dp).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Artistas", artists.toString(), Modifier.weight(1f))
                StatTile("Álbuns", albums.toString(), Modifier.weight(1f))
                StatTile("Média/música", disk?.takeIf { tracks.isNotEmpty() }?.let { bytes(it.folderBytes / tracks.size) } ?: "…", Modifier.weight(1f))
            }

            // Qualidade: formatos e quanto é sem perdas.
            Text("Qualidade", style = OndaType.Small.copy(color = OndaColors.Soft), modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                formats.take(4).forEach { (f, n) ->
                    val hot = retro && f == "FLAC"
                    Text(
                        "$f · $n",
                        style = OndaType.Button.copy(fontSize = 13.sp, color = if (hot) OndaColors.AccentInk else OndaColors.Text),
                        modifier = Modifier.clip(OndaShapes.control).background(if (hot) OndaColors.Accent else OndaColors.Surface2)
                            .oldOutline(OndaShapes.control).padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            if (tracks.isNotEmpty()) {
                Text(
                    "${lossless * 100 / tracks.size}% sem perdas" +
                        (if (newest > 0) " · última adicionada em ${DateFormat.getDateInstance().format(Date(newest * 1000))}" else ""),
                    style = OndaType.Small.copy(color = OndaColors.Soft),
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Row(Modifier.padding(top = 22.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton("Tocar pasta", OndaIcons.Play, {
                    onDismiss()
                    com.interbus.ondaplayer.playback.Playback.play(tracks, 0, from = folder.name)
                }, Modifier.weight(1f), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 54.dp)
                Spacer(Modifier.width(10.dp))
                CircleButton(
                    if (starred) OndaIcons.StarFilled else OndaIcons.Star,
                    if (starred) "Tirar dos favoritos" else "Favoritar pasta",
                    { UserStore.toggleFolder(folder.path) },
                    size = 54.dp, background = OndaColors.Surface2, border = false,
                    tint = if (starred) OndaColors.AccentOnBg else OndaColors.Text,
                )
                Spacer(Modifier.width(10.dp))
                CircleButton(OndaIcons.Refresh, "Atualizar pasta", {
                    LibraryRepository.reload(context)
                    Toast.makeText(context, "Procurando músicas novas…", Toast.LENGTH_SHORT).show()
                }, size = 54.dp, background = OndaColors.Surface2, border = false)
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, text: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Text(label, style = OndaType.Tiny.copy(color = text), modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    val shape = newCorner(OndaShapes.control, 18.dp)
    Column(
        modifier.fillMaxHeight().clip(shape).background(OndaColors.Surface2)
            .oldOutline(shape).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = OndaType.Tiny.copy(color = OndaColors.Soft))
        Text(value, style = OndaType.CardTitle.copy(fontSize = 18.sp, color = OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
