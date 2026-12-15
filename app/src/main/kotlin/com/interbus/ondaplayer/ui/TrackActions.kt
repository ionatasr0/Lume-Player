package com.interbus.ondaplayer.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.TagEditor
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.TrackFiles
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ───────────────────────── Aviso rápido ─────────────────────────

/** Aviso curto na base da tela, com uma ação opcional (ex.: "Desfazer"). */
object Notice {
    class Message(val text: String, val action: String?, val onAction: (() -> Unit)?)

    var current by mutableStateOf<Message?>(null)
        private set

    fun show(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
        current = Message(text, action, onAction)
    }

    fun dismiss(m: Message) {
        if (current === m) current = null
    }
}

@Composable
fun NoticeHost(modifier: Modifier = Modifier) {
    val msg = Notice.current
    LaunchedEffect(msg) {
        if (msg != null) {
            delay(if (msg.action != null) 5_000 else 3_500)
            Notice.dismiss(msg)
        }
    }
    AnimatedVisibility(
        visible = msg != null,
        modifier = modifier,
        enter = slideInVertically(OndaMotion.snappy()) { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
    ) {
        // Guarda a última mensagem para a saída animada não ficar vazia.
        val shown = remember { mutableStateOf<Notice.Message?>(null) }
        if (msg != null) shown.value = msg
        val m = shown.value ?: return@AnimatedVisibility
        Row(
            Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp).fillMaxWidth()
                .clip(RoundedCornerShape(18.dp)).background(OndaColors.Text)
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(m.text, style = OndaType.Small.copy(color = OndaColors.Bg), modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            if (m.action != null) {
                TextButton(onClick = { Notice.dismiss(m); m.onAction?.invoke() }) {
                    Text(m.action, style = OndaType.Button.copy(color = OndaColors.Bg), maxLines = 1)
                }
            }
        }
    }
}

// ───────────────────────── Ações de arquivo ─────────────────────────

/** Pedidos do menu ⋮ de uma faixa que precisam de diálogo ou de permissão do sistema. */
object TrackActions {
    sealed interface Request {
        val track: Track
        data class Delete(override val track: Track) : Request
        data class Edit(override val track: Track) : Request
    }

    var request by mutableStateOf<Request?>(null)
        internal set

    fun delete(track: Track) { request = Request.Delete(track) }
    fun edit(track: Track) { request = Request.Edit(track) }

    /** Oculta na hora; o aviso traz "Desfazer". A lista fica em Ajustes › Pastas e biblioteca. */
    fun hide(track: Track) {
        OndaSettings.updateLibrary { it.copy(hiddenTracks = it.hiddenTracks + track.id) }
        Notice.show("“${track.title}” foi ocultada.", "Desfazer") { unhide(track.id) }
    }

    fun unhide(id: Long) {
        OndaSettings.updateLibrary { it.copy(hiddenTracks = it.hiddenTracks - id) }
    }
}

/** Mora no OndaApp: mostra a confirmação de excluir, o editor e cuida das permissões do Android. */
@Composable
fun TrackActionsHost() {
    val context = LocalContext.current
    val req = TrackActions.request
    var deleting by remember { mutableStateOf<Track?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val t = deleting ?: return@rememberLauncherForActivityResult
        deleting = null
        if (result.resultCode == Activity.RESULT_OK) {
            Playback.removeEverywhere(t.id)
            ArtCache.forget(t.id)
            LibraryRepository.reload(context)
            Notice.show("“${t.title}” foi excluída do aparelho.")
        }
    }

    when (req) {
        is TrackActions.Request.Delete -> {
            val t = req.track
            AlertDialog(
                onDismissRequest = { TrackActions.request = null },
                containerColor = OndaColors.Surface2,
                title = { Text("Excluir do aparelho?", style = OndaType.CardTitle) },
                text = {
                    Column {
                        Text(t.title, style = OndaType.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(TrackFiles.fileName(t), style = OndaType.Tiny, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (TrackFiles.supported) "O arquivo é apagado do celular, não só do Onda Player. Não dá para desfazer. " +
                                "Para só tirar da lista, use \"Ocultar\"."
                            else TrackFiles.NEEDS_ANDROID_11,
                            style = OndaType.Small, modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                },
                confirmButton = {
                    if (TrackFiles.supported) TextButton(onClick = {
                        TrackActions.request = null
                        val sender = runCatching { TrackFiles.deleteRequest(context, t) }.getOrNull()
                        if (sender == null) {
                            Notice.show("Não deu para pedir a exclusão ao Android.")
                        } else {
                            deleting = t
                            deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        }
                    }) { Text("Excluir", style = OndaType.Button.copy(color = DangerRed)) }
                },
                dismissButton = {
                    TextButton(onClick = { TrackActions.request = null }) {
                        Text(if (TrackFiles.supported) "Cancelar" else "Fechar", style = OndaType.Button)
                    }
                },
            )
        }
        is TrackActions.Request.Edit -> EditTrackDialog(req.track) { TrackActions.request = null }
        null -> Unit
    }
}

/** Vermelho dos itens perigosos (o mesmo dos mini menus). */
internal val DangerRed = Color(0xFFE5675A)

// ───────────────────────── Editor ─────────────────────────

@Composable
private fun EditTrackDialog(track: Track, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fileName = remember(track) { TrackFiles.fileName(track) }
    val ext = remember(fileName) { fileName.substringAfterLast('.', "") }
    val tagsReason = remember(fileName) { TagEditor.unsupportedReason(fileName) }
    val canTags = tagsReason == null

    // O que está gravado no arquivo agora (se não der para ler, o que o Android sabe).
    var loaded by remember { mutableStateOf(false) }
    var before by remember {
        mutableStateOf(TagEditor.Fields(track.title, track.artist.takeUnless { it == Library.UNKNOWN_ARTIST }.orEmpty(), track.album))
    }
    var title by remember { mutableStateOf(before.title) }
    var artist by remember { mutableStateOf(before.artist) }
    var album by remember { mutableStateOf(before.album) }
    var baseName by remember { mutableStateOf(fileName.substringBeforeLast('.')) }
    var cover by remember { mutableStateOf<TagEditor.Cover>(TagEditor.Cover.Keep) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(track.id) {
        if (canTags) TrackFiles.readTags(context, track)?.let { f ->
            before = f
            title = f.title; artist = f.artist; album = f.album
        }
        loaded = true
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val c = TrackFiles.coverFrom(context, uri)
            if (c == null) {
                error = "Não deu para abrir essa imagem."
            } else {
                cover = c
                error = null
            }
        }
    }

    fun current() = TrackFiles.Edit(baseName, TagEditor.Fields(title, artist, album), cover)

    fun runSave() {
        saving = true
        error = null
        scope.launch {
            val hold = Playback.holdForFileEdit(track.id)
            val edit = current()
            val outcome = runCatching { TrackFiles.save(context, track, before, edit) }
                .getOrElse { TrackFiles.Outcome.Failed("Algo deu errado ao salvar. Nada foi mudado.") }
            val updated = (outcome as? TrackFiles.Outcome.Saved)?.let {
                track.copy(
                    title = edit.fields.title.trim().ifEmpty { edit.baseName.trim() },
                    artist = edit.fields.artist.trim().ifEmpty { Library.UNKNOWN_ARTIST },
                    album = edit.fields.album.trim().ifEmpty { track.album },
                )
            }
            Playback.releaseFileEdit(hold, updated)
            saving = false
            when (outcome) {
                is TrackFiles.Outcome.Saved -> {
                    if (edit.cover !is TagEditor.Cover.Keep) ArtCache.forget(track.id)
                    LibraryRepository.reload(context)
                    Notice.show(if (outcome.renamedTo != null) "Salvo. O arquivo agora se chama “${outcome.renamedTo}”." else "Informações salvas no arquivo.")
                    onClose()
                }
                is TrackFiles.Outcome.Failed -> error = outcome.reason
            }
        }
    }

    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            runSave()
        } else {
            error = "Sem a permissão do Android o arquivo não pode ser mudado."
        }
    }

    val changed = loaded && (
        TagEditor.Fields(title.trim(), artist.trim(), album.trim()) != before ||
            cover !is TagEditor.Cover.Keep || baseName.trim() != fileName.substringBeforeLast('.')
        )

    Dialog(onDismissRequest = { if (!saving) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(OndaColors.Bg)) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircleButton(OndaIcons.Close, "Fechar", { if (!saving) onClose() })
                        Text("Editar música", style = OndaType.Title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 14.dp))
                    }

                    // Capa: a atual, a escolhida agora ou nenhuma.
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(112.dp).clip(RoundedCornerShape(18.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
                            when (val c = cover) {
                                is TagEditor.Cover.Set -> {
                                    val bmp = remember(c) {
                                        android.graphics.BitmapFactory.decodeByteArray(c.bytes, 0, c.bytes.size)?.asImageBitmap()
                                    }
                                    if (bmp != null) Image(bmp, "Capa nova", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                                TagEditor.Cover.Remove -> Icon(OndaIcons.Note, "Sem capa", Modifier.size(32.dp), tint = OndaColors.Muted)
                                TagEditor.Cover.Keep -> Cover(track.albumId, Modifier.fillMaxSize(), RoundedCornerShape(18.dp), track.id, large = false)
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(
                                "Trocar capa", OndaIcons.Pencil,
                                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                Modifier.fillMaxWidth(), background = OndaColors.Surface2, content = OndaColors.Text, height = 44.dp,
                            )
                            if (cover !is TagEditor.Cover.Remove) {
                                PillButton(
                                    "Tirar capa", OndaIcons.Trash, { cover = TagEditor.Cover.Remove },
                                    Modifier.fillMaxWidth(), background = OndaColors.Surface2, content = OndaColors.Text, height = 44.dp,
                                )
                            } else {
                                PillButton(
                                    "Manter a capa", OndaIcons.Refresh, { cover = TagEditor.Cover.Keep },
                                    Modifier.fillMaxWidth(), background = OndaColors.Surface2, content = OndaColors.Text, height = 44.dp,
                                )
                            }
                        }
                    }
                    if (!canTags) {
                        // Capa e etiquetas ficam travadas: só o nome do arquivo pode mudar.
                        Text(
                            "$tagsReason Dá para mudar só o nome do arquivo.",
                            style = OndaType.Small.copy(color = OndaColors.Text),
                            modifier = Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(OndaColors.Surface2).padding(14.dp),
                        )
                    }

                    EditField("Título", title, enabled = canTags && !saving) { title = it }
                    EditField("Artista", artist, enabled = canTags && !saving) { artist = it }
                    EditField("Álbum", album, enabled = canTags && !saving) { album = it }
                    EditField("Nome do arquivo", baseName, enabled = !saving, suffix = if (ext.isNotEmpty()) ".$ext" else null) { baseName = it }

                    Text(
                        "As informações são gravadas dentro do arquivo, sem mexer no som. O Android pede uma confirmação antes.",
                        style = OndaType.Tiny, modifier = Modifier.padding(top = 14.dp),
                    )
                    if (!TrackFiles.supported) {
                        Text(TrackFiles.NEEDS_ANDROID_11, style = OndaType.Small.copy(color = DangerRed), modifier = Modifier.padding(top = 10.dp))
                    }
                    error?.let {
                        Text(it, style = OndaType.Small.copy(color = DangerRed), modifier = Modifier.padding(top = 12.dp))
                    }

                    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Cancelar", null, { if (!saving) onClose() }, Modifier.weight(1f), background = OndaColors.Surface2, content = OndaColors.Text)
                        val ready = changed && !saving && TrackFiles.supported
                        Box(Modifier.weight(1f)) {
                            PillButton(
                                if (saving) "Salvando…" else "Salvar", null,
                                {
                                    if (!ready) return@PillButton
                                    val sender = runCatching { TrackFiles.writeRequest(context, track) }.getOrNull()
                                    if (sender == null) {
                                        error = "Não deu para pedir a permissão ao Android."
                                    } else {
                                        writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                    }
                                },
                                Modifier.fillMaxWidth(),
                                background = if (ready) OndaColors.Accent else OndaColors.Surface3,
                                content = if (ready) OndaColors.AccentInk else OndaColors.Muted,
                            )
                            if (saving) CircularProgressIndicator(
                                Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).size(20.dp),
                                color = OndaColors.Muted, strokeWidth = 2.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditField(label: String, value: String, enabled: Boolean, suffix: String? = null, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        suffix = suffix?.let { s -> { Text(s, style = OndaType.Small) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        textStyle = OndaType.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
}

/** Uma faixa oculta na lista de Ajustes, com o botão de mostrar de novo. */
@Composable
fun HiddenTrackRow(track: Track, onShow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.albumId, Modifier.size(42.dp), RoundedCornerShape(12.dp), track.id)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${track.artist} · ${track.folderName}", style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.height(36.dp).clip(RoundedCornerShape(50)).border(1.dp, OndaColors.Line, RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Mostrar ${track.title}", onClick = onShow).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Mostrar", style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = OndaColors.AccentOnBg), maxLines = 1) }
    }
}
