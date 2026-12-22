package com.interbus.ondaplayer.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    /** Criar (id 0) ou editar uma playlist, em tela cheia. */
    data class PlaylistEdit(val id: Long) : Route
    data object Labs : Route
    data object NavSettings : Route
    data object Settings : Route
    data object LyricsSettings : Route
    data class SettingsPage(val page: SettingsPageId) : Route
    data object Search : Route
}

/** As categorias de Ajustes (além de Letras, que tem rota própria). */
enum class SettingsPageId(val title: String) {
    Appearance("Aparência"),
    Playback("Reprodução"),
    Quality("Qualidade de áudio"),
    AudioLab("Audio Lab"),
    Library("Pastas e biblioteca"),
    Privacy("Rede e privacidade"),
    Vault("Lume Vault"),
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
)

val LocalNav = staticCompositionLocalOf<OndaNav> { error("sem navegação") }

/**
 * Segura os toques desta área. Uma tela por cima de outra (player expandido, fila) sem isso deixa o
 * toque em parte vazia "vazar" para a página, as abas ou o miniplayer que estão atrás. Quem tem
 * botão ou rolagem por dentro continua funcionando: os filhos tratam o toque antes.
 */
fun Modifier.consumeTouches(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/** Espaço livre embaixo para o miniplayer e a barra (altura medida do dock + uma folga). */
val LocalBottomSpace = staticCompositionLocalOf { 180.dp }

/** Altura real do dock (miniplayer, abas e barra do Android), sem folga: para botões fixos ficarem acima dele. */
val LocalDockSpace = staticCompositionLocalOf { 0.dp }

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
    // Na interface nova o botão com fundo é um quadrado de canto discreto, sem contorno; sem [border], segue redondo.
    val flat = OndaShapes.flat && border
    val shape: androidx.compose.ui.graphics.Shape = if (flat) OndaShapes.control else CircleShape
    Box(
        modifier
            .pressScale(source, 0.88f)
            .size(size)
            .clip(shape)
            .background(background)
            .then(if (border && !flat) Modifier.border(1.dp, OndaColors.Line, CircleShape).glassRim(CircleShape) else Modifier)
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

/** Ação só com ícone, sem fundo nem contorno (topo das telas). No Retrô, o botão redondo de sempre. */
@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = OndaColors.Text) {
    if (OndaShapes.flat) CircleButton(icon, label, onClick, modifier, iconSize = 22.dp, background = Color.Transparent, tint = tint, border = false)
    else CircleButton(icon, label, onClick, modifier, tint = tint)
}

/** Ação só com texto (Organizar, Voltar ao original, Salvar…), com 44dp de toque. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = OndaColors.Muted) {
    Row(
        modifier.height(44.dp).clip(OndaShapes.control)
            .clickable(role = Role.Button, onClickLabel = text, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = color)
        Text(text, style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PillButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, background: Color = OndaColors.Text, content: Color = OndaColors.Bg, height: Dp = 52.dp) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .pressScale(source)
            .height(height)
            .clip(OndaShapes.control)
            .background(background)
            .glassRim(OndaShapes.control)
            .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClick = onClick)
            .padding(start = if (icon != null) 22.dp else 26.dp, end = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = content)
        Text(text, style = OndaType.Body.copy(fontSize = OndaType.Body.fontSize, color = content), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) OndaColors.Text else if (OndaColors.isGlass) OndaColors.Surface2 else Color.Transparent, label = "chip")
    Box(
        Modifier
            .height(36.dp)
            .clip(OndaShapes.control)
            .background(if (OndaShapes.flat && !selected) OndaColors.Surface3 else bg)
            .then(if (OndaShapes.flat) Modifier else Modifier.border(1.dp, if (selected) Color.Transparent else OndaColors.Line, OndaShapes.control))
            .glassRim(OndaShapes.control, on = OndaColors.isGlass && !selected)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Uma linha só: nomes compridos (ex.: uma equalização salva) ganham reticências em vez de cortar.
        Text(
            text, style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (selected) OndaColors.Bg else if (OndaColors.isLight) OndaColors.Soft else Color(0xFFD6D5CD)),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp),
        )
    }
}

@Composable
fun OndaSwitch(checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val knob by animateDpAsState(if (checked) 24.dp else 4.dp, label = "knob")
    val track by animateColorAsState(if (checked) OndaColors.Accent else OndaColors.Surface3, label = "track")
    Box(
        Modifier
            .size(52.dp, 32.dp)
            .clip(RoundedCornerShape(50))
            .background(track.copy(alpha = if (enabled) 1f else 0.5f))
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) },
    ) {
        Box(
            Modifier
                .padding(start = knob, top = 4.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) OndaColors.AccentInk else OndaColors.Soft),
        )
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String?, modifier: Modifier = Modifier, inset: Dp = 20.dp, actions: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = inset, end = inset, top = 20.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OndaType.PageTitle)
            if (subtitle != null) Text(subtitle, style = OndaType.Small, modifier = Modifier.padding(top = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    // Interface nova: título de seção em frase normal. No Retrô, segue em maiúsculas espaçadas.
    if (OndaShapes.flat) Text(text, style = OndaType.Button, modifier = modifier)
    else Text(text.uppercase(), style = OndaType.Label, modifier = modifier)
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier
            .then(if (onClick != null) Modifier.pressScale(source, 0.97f) else Modifier)
            .clip(OndaShapes.card)
            .background(OndaColors.Surface)
            .then(if (OndaShapes.flat && !OndaColors.isLight) Modifier else Modifier.border(BorderStroke(1.dp, OndaColors.Line), OndaShapes.card))
            .glassRim(OndaShapes.card)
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
    vertical: Dp = 8.dp,
) {
    val playing by remember(track.id) { androidx.compose.runtime.derivedStateOf { Playback.now?.id == track.id } }
    val titleColor by animateColorAsState(if (playing) OndaColors.AccentOnBg else OndaColors.Text, label = "rowTitle")
    val rowBg by animateColorAsState(if (playing) OndaColors.Line else Color.Transparent, label = "rowBg")
    // Segurar a linha abre o mesmo menu do ⋮ (informações, editar, playlist...), como nas grades.
    val menuOpen = remember(track.id) { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Row(
        Modifier
            .then(if (index < 14) Modifier.enter(index) else Modifier)
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .combinedClickable { Playback.play(queue, index, from = origin) }
            // Segurar e soltar abre o menu; segurar e arrastar leva a faixa até a aba Playlists.
            .playlistDragSource(remember(track.id) { DragItem(track) }, square = false, onHold = { menuOpen.value = true })
            .padding(start = 8.dp, top = vertical, bottom = vertical),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (leading) {
            TrackLeading.Cover -> Cover(track.albumId, Modifier.size(46.dp), OndaShapes.coverSmall, track.id)
            TrackLeading.Number -> Text(
                if (track.trackNumber > 0) track.trackNumber.toString() else "${index + 1}",
                style = OndaType.Small.copy(color = if (playing) OndaColors.AccentOnBg else OndaColors.Muted),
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
        // Formato do arquivo, discreto: quem liga para isso acha, quem não liga nem repara.
        if (OndaShapes.flat && track.format.isNotBlank()) {
            // Um .m4a pode ser AAC ou ALAC, e a biblioteca não sabe qual: aqui vale o nome do arquivo.
            val shown = if (track.format == "AAC" && ("mp4" in track.mimeType || "m4a" in track.mimeType)) "M4A" else track.format
            Text(shown, style = OndaType.Tiny, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 8.dp))
        }
        TrackMenu(track, extraMenu, external = menuOpen, showButton = true)
    }
}

enum class TrackLeading { Cover, Number }

@Composable
fun TrackMenu(track: Track, extra: List<Pair<String, () -> Unit>> = emptyList(), icon: ImageVector = OndaIcons.MoreVert, tint: Color = OndaColors.Muted,
    /** Preenchido nas grades: o menu abre por toque longo, sem o botão ⋮. */
    external: androidx.compose.runtime.MutableState<Boolean>? = null,
    /** Com [external], mostra mesmo assim o botão ⋮ (as linhas têm o botão e o toque longo). */
    showButton: Boolean = false,
) {
    val nav = LocalNav.current
    val own = remember { mutableStateOf(false) }
    var open by external ?: own
    var pickPlaylist by remember { mutableStateOf(false) }
    Box {
        if (external == null || showButton) Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Opções da faixa", role = Role.Button) { open = true },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, "Opções da faixa", Modifier.size(18.dp), tint = tint) }
        OndaMenu(open, { open = false }) {
            // Só o menu aberto acompanha as favoritas: as linhas da lista não recompõem a cada play.
            val user by UserStore.data.collectAsState()
            val fav = track.id in user.favorites
            OndaMenuTiles(
                listOf(
                    MenuTile("A seguir", OndaIcons.PlayNext, { open = false; Playback.playNext(track) }),
                    MenuTile("Fila", OndaIcons.AddQueue, { open = false; Playback.addToQueue(track) }),
                    MenuTile(if (fav) "Favorita" else "Favoritar", if (fav) OndaIcons.HeartFilled else OndaIcons.Heart, { open = false; UserStore.toggleFavorite(track.id) }, on = fav),
                ),
            )
            val items = buildList<Pair<String, () -> Unit>> {
                add("Adicionar à playlist" to { pickPlaylist = true })
                add("Ir para o álbum" to { nav.open(Route.AlbumR(track.albumId)) })
                add("Ir para o artista" to { nav.open(Route.ArtistR(track.artist)) })
                add("Informações" to { nav.showInfo(track) })
                add("Editar informações" to { TrackActions.edit(track) })
                addAll(extra)
                add("Ocultar" to { TrackActions.hide(track) })
                add("Excluir do aparelho" to { TrackActions.delete(track) })
            }
            items.forEach { (label, action) ->
                OndaMenuItem(label, menuIconFor(label), {
                    open = false
                    action()
                }, danger = label.startsWith("Remover da") || label.startsWith("Excluir"))
            }
        }
    }
    if (pickPlaylist) PlaylistPicker(track) { pickPlaylist = false }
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
                Column(Modifier.verticalScroll(rememberScrollState())) {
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
                        "+ Nova playlist", style = OndaType.Body.copy(color = OndaColors.AccentOnBg),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { creating = true }.padding(vertical = 14.dp, horizontal = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (creating) TextButton(onClick = {
                UserStore.createPlaylist(name, track.id)
                onDone()
            }) { Text("Criar", color = OndaColors.AccentOnBg) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar", color = OndaColors.Soft) } },
    )
}
