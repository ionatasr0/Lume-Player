package com.interbus.ondaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback

/** Para onde a interface pode ir. */
sealed interface Route {
    data class AlbumR(val id: Long) : Route
    data class ArtistR(val name: String) : Route
    data class FolderR(val path: String) : Route
    data class PlaylistR(val key: String) : Route
    data class PlaylistOrder(val id: Long) : Route
    data class Mix(val trackId: Long) : Route
    data object Labs : Route
    data object NavSettings : Route
    data object Settings : Route
    data object LyricsSettings : Route
    data class SettingsPage(val page: SettingsPageId) : Route
    data object Search : Route
    data object NewPlaylist : Route

    /** Onda Online: busca no catálogo (com um termo inicial opcional). */
    data class OnlineSearch(val query: String = "") : Route
    /** Álbum, artista ou playlist do catálogo online. */
    data class OnlineBrowse(val id: String, val kind: String, val title: String, val subtitle: String = "", val artUrl: String? = null) : Route
    /** Favoritas e histórico online. */
    data object OnlineLibrary : Route
    /** A mesma biblioteca, aberta no histórico. */
    data object OnlineHistory : Route
    /** Login com a conta Google (YouTube Music). */
    data object Login : Route
    /** Playlist do Onda, guardada no aparelho. */
    data class OndaPlaylist(val id: String) : Route
    /** Álbuns ou artistas salvos na conta. */
    data class AccountCollection(val id: String, val title: String) : Route
}

/** As categorias de Ajustes (além de Letras, que tem rota própria). */
enum class SettingsPageId(val title: String) {
    Appearance("Aparência"),
    Playback("Reprodução"),
    Streaming("Streaming"),
    Quality("Qualidade de áudio"),
    AudioLab("Audio Lab"),
    History("Início e histórico"),
    Library("Aparelho"),
    Privacy("Privacidade"),
    Vault("Onda Vault"),
    Performance("Bateria e desempenho"),
    Backup("Backup"),
    About("Sobre"),
}

class OndaNav(
    val open: (Route) -> Unit,
    val back: () -> Unit,
    val openPlayer: () -> Unit,
    val openTab: (com.interbus.ondaplayer.data.OndaTab) -> Unit,
    val openQueue: () -> Unit,
    val showInfo: (Track) -> Unit,
    val manageTrack: (Track, List<Pair<String, ()->Unit>>) -> Unit,
    val manageFolder: (com.interbus.ondaplayer.data.Folder) -> Unit,
    val manageOnline: (com.interbus.ondaplayer.online.OnlineTrack) -> Unit = {},
)

/** Compartilha o link de uma música online pelo seletor do sistema. */
fun shareOnline(context: android.content.Context, track: com.interbus.ondaplayer.online.OnlineTrack) {
    val text = "${track.title} — ${track.artist}\n${com.interbus.ondaplayer.online.OnlineIds.shareUrl(track.videoId)}"
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
        putExtra(android.content.Intent.EXTRA_SUBJECT, track.title)
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(send, "Compartilhar música").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

val LocalNav = staticCompositionLocalOf<OndaNav> { error("sem navegação") }

/**
 * Celular deitado: largura maior que a altura e pouca altura. Aqui as telas trocam a pilha vertical
 * por colunas lado a lado, em vez de espremer o layout de pé.
 */
val LocalLandscape = staticCompositionLocalOf { false }

/** Espaço livre embaixo para o miniplayer e a barra. */
val LocalBottomSpace = staticCompositionLocalOf { 180.dp }

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatLong(ms: Long): String {
    val min = ms / 60000
    return if (min >= 60) "${min / 60} h ${"%02d".format(min % 60)} min" else "$min min"
}

fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

@Composable
fun CircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    background: Color = OndaColors.Surface,
    tint: Color = OndaColors.Text,
    border: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressScale(source, 0.88f)
            .size(size)
            .clip(CircleShape)
            .background(background)
            .then(if (border) Modifier.border(1.dp, OndaColors.Line, CircleShape) else Modifier)
            .clickable(interactionSource = source, indication = ripple(), onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // Troca de ícone (play ↔ pausa, coração) com crossfade em vez de pular.
        val animTint by animateColorAsState(tint, label = "tint")
        androidx.compose.animation.Crossfade(icon, animationSpec = androidx.compose.animation.core.tween(180), label = "icon") { ic ->
            Icon(ic, label, Modifier.size(iconSize), tint = animTint)
        }
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, background: Color = OndaColors.Text, content: Color = OndaColors.Bg, height: Dp = 52.dp, enabled: Boolean = true) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressScale(source)
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(background)
            .clickable(enabled=enabled, interactionSource = source, indication = ripple(), role = Role.Button, onClick = onClick)
            .padding(start = if (icon != null) 22.dp else 26.dp, end = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = content)
        Text(text, style = OndaType.Body.copy(fontSize = OndaType.Body.fontSize, color = content))
    }
}

@Composable
fun Chip(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) OndaColors.Text else Color.Transparent, label = "chip")
    Box(
        Modifier
            .height(36.dp)
            .alpha(if(enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, if (selected) Color.Transparent else Color(0x1AFFFFFF), RoundedCornerShape(50))
            .clickable(enabled=enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (selected) OndaColors.Bg else Color(0xFFD6D5CD)))
    }
}

@Composable
fun OndaSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val currentChecked by rememberUpdatedState(checked)
    val currentChange by rememberUpdatedState(onChange)
    val density=LocalDensity.current
    val direction=if(LocalLayoutDirection.current==LayoutDirection.Rtl) -1f else 1f
    val threshold=with(density){8.dp.toPx()}
    var drag by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val target=if(dragging) ((if(checked) 24.dp else 4.dp)+with(density){(drag*direction).toDp()}).coerceIn(4.dp,24.dp)
        else if(checked) 24.dp else 4.dp
    val knob by animateDpAsState(target,animationSpec=if(dragging) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(120),label="knob")
    val track by animateColorAsState(if(checked) OndaColors.Accent else Color(0xFF2E2E2B),label="track")
    Box(Modifier.size(52.dp,48.dp)
        .toggleable(value=checked,enabled=enabled,role=Role.Switch,onValueChange=onChange)
        .draggable(state=rememberDraggableState{drag+=it},orientation=Orientation.Horizontal,enabled=enabled,
            onDragStarted={drag=0f;dragging=true},
            onDragStopped={
                val movement=drag*direction
                if(kotlin.math.abs(movement)>threshold && (movement>0f)!=currentChecked) currentChange(movement>0f)
                dragging=false;drag=0f
            }),contentAlignment=Alignment.Center) {
        Box(Modifier.size(52.dp,32.dp).clip(RoundedCornerShape(50)).background(track.copy(alpha=if(enabled) 1f else 0.5f))) {
            Box(Modifier.padding(start=knob,top=4.dp).size(24.dp).clip(CircleShape)
                .background(if(checked) OndaColors.AccentInk else OndaColors.Soft))
        }
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String?, modifier: Modifier = Modifier, inset: Dp = 20.dp, actions: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = inset, end = inset, top = 20.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OndaType.Display)
            if (subtitle != null) Text(subtitle, style = OndaType.Small, modifier = Modifier.padding(top = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = OndaType.Label, modifier = modifier)
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressScale(source, 0.97f) else Modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(OndaColors.Surface)
            .border(BorderStroke(1.dp, OndaColors.Line), RoundedCornerShape(22.dp))
            .then(if (onClick != null) Modifier.clickable(interactionSource = source, indication = ripple(), onClick = onClick) else Modifier)
            .padding(padding),
    ) { content() }
}

/** Linha de música com menu. */
@Composable
fun TrackRow(
    track: Track,
    queue: List<Track>,
    index: Int,
    leading: TrackLeading = TrackLeading.Cover,
    extraMenu: List<Pair<String, () -> Unit>> = emptyList(),
    origin: String = "",
) {
    val now = Playback.now
    val playing = now?.id == track.id
    val titleColor by animateColorAsState(if (playing) OndaColors.Accent else OndaColors.Text, label = "rowTitle")
    val rowBg by animateColorAsState(if (playing) Color(0x14FFFFFF) else Color.Transparent, label = "rowBg")
    Row(
        Modifier
            .then(if (index < 14) Modifier.enter(index) else Modifier)
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .clickable { Playback.play(queue, index, from = origin) }
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (leading) {
            TrackLeading.Cover -> Cover(track.albumId, Modifier.size(46.dp), RoundedCornerShape(12.dp), track.id)
            TrackLeading.Number -> Text(
                if (track.trackNumber > 0) track.trackNumber.toString() else "${index + 1}",
                style = OndaType.Small.copy(color = if (playing) OndaColors.Accent else OndaColors.Muted),
                modifier = Modifier.width(28.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = OndaType.Body.copy(color = titleColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (leading == TrackLeading.Number) formatDuration(track.durationMs) else "${track.artist} · ${formatDuration(track.durationMs)}",
                style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        TrackMenu(track, extraMenu)
    }
}

enum class TrackLeading { Cover, Number }

@Composable
fun TrackMenu(track: Track, extra: List<Pair<String, () -> Unit>> = emptyList(), icon: ImageVector = OndaIcons.MoreVert, tint: Color = OndaColors.Muted) {
    val nav=LocalNav.current
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel="Opções da faixa",role=Role.Button) { nav.manageTrack(track,extra) },contentAlignment=Alignment.Center) {
        Icon(icon,"Opções da faixa",Modifier.size(18.dp),tint=tint)
    }
}

@Composable
fun PlaylistPicker(track: Track, onDone: () -> Unit) {
    val user by UserStore.data.collectAsState()
    var creating by remember { mutableStateOf(user.playlists.isEmpty()) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = OndaColors.Surface2,
        title = { Text(if (creating) "Nova playlist" else "Adicionar à playlist", style = OndaType.CardTitle) },
        text = {
            if (creating) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nome") })
            } else {
                Column {
                    user.playlists.forEach { p ->
                        Text(
                            p.name, style = OndaType.Body,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                UserStore.addToPlaylist(p.id, track.id)
                                onDone()
                            }.padding(vertical = 14.dp, horizontal = 8.dp),
                        )
                    }
                    Text(
                        "+ Nova playlist", style = OndaType.Body.copy(color = OndaColors.Accent),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { creating = true }.padding(vertical = 14.dp, horizontal = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (creating) TextButton(onClick = {
                UserStore.createPlaylist(name, track.id)
                onDone()
            }) { Text("Criar", color = OndaColors.Accent) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar", color = OndaColors.Soft) } },
    )
}

