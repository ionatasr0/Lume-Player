package com.interbus.ondaplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay

/**
 * Player: a capa ocupa o topo de ponta a ponta e se dissolve num fundo feito dela mesma,
 * desfocado — o mesmo detalhe da tela de álbum.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(lib: Library?, onClose: () -> Unit) {
    val nav = LocalNav.current
    val now = Playback.now
    if (now == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val user by UserStore.data.collectAsState()
    val sleepAt by OndaSettings.sleepAt.collectAsState()
    val track = now.id?.let { lib?.byId?.get(it) }
    val liked = now.id != null && now.id in user.favorites
    var showQueue by remember { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(dragY, label = "drag")

    var position by remember { mutableLongStateOf(Playback.position()) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(now.id, now.isPlaying) {
        while (true) {
            if (seeking == null) position = Playback.position()
            if (!now.isPlaying) break
            delay(250)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragAnim.coerceAtLeast(0f) }
            .background(Color(0xFF140D0A)),
    ) {
        BlurredBackdrop(now.albumId, now.id ?: 0L, Modifier.fillMaxSize(), radius = 100.dp, alpha = 0.95f)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x260A0705), 0.5f to Color(0x590A0705), 1f to Color(0xD90A0705)),
            ),
        )

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val coverHeight = (maxWidth.value.coerceAtMost(maxHeight.value * 0.56f)).dp
            FadingCover(
                now.albumId, now.id ?: 0L,
                Modifier
                    .fillMaxWidth()
                    .height(coverHeight)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragY > 220f) onClose()
                                dragY = 0f
                            },
                            onDragCancel = { dragY = 0f },
                        ) { _, delta -> dragY = (dragY + delta).coerceAtLeast(0f) }
                    },
            )

            Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 24.dp)) {
                Spacer(Modifier.height(coverHeight - 64.dp))

                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(now.title, style = OndaType.Title.copy(fontSize = OndaType.Title.fontSize * 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                now.artist,
                                style = OndaType.Body.copy(color = Color(0xD1FFF0E1), fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false).clickable {
                                    onClose()
                                    nav.open(Route.ArtistR(now.artist))
                                },
                            )
                            if (track != null) {
                                Text(
                                    track.format,
                                    style = OndaType.Tiny.copy(color = OndaColors.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                                    modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    CircleButton(
                        if (liked) OndaIcons.HeartFilled else OndaIcons.Heart,
                        if (liked) "Remover das favoritas" else "Favoritar",
                        { now.id?.let { UserStore.toggleFavorite(it) } },
                        size = 48.dp, iconSize = 22.dp,
                        background = Color(0x14FFFFFF),
                        tint = if (liked) OndaColors.Accent else OndaColors.Text,
                    )
                }

                val duration = now.durationMs.coerceAtLeast(1L)
                val shown = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f)
                Slider(
                    value = shown,
                    onValueChange = { seeking = it },
                    onValueChangeFinished = {
                        seeking?.let {
                            Playback.seekTo((it * duration).toLong())
                            position = (it * duration).toLong()
                        }
                        seeking = null
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = OndaColors.Text,
                        activeTrackColor = OndaColors.Text,
                        inactiveTrackColor = Color(0x2EFFFFFF),
                    ),
                    modifier = Modifier.padding(top = 14.dp),
                )
                Row {
                    Text(formatDuration((shown * duration).toLong()), style = OndaType.Tiny.copy(color = Color(0xB8FFF0E1)))
                    Spacer(Modifier.weight(1f))
                    Text("−" + formatDuration(duration - (shown * duration).toLong()), style = OndaType.Tiny.copy(color = Color(0xB8FFF0E1)))
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleButton(OndaIcons.Shuffle, "Aleatório", { Playback.toggleShuffle() }, size = 48.dp, iconSize = 22.dp, background = Color.Transparent, border = false,
                        tint = if (now.shuffle) OndaColors.Accent else Color(0xCCFFF0E1))
                    CircleButton(OndaIcons.Previous, "Anterior", { Playback.previous() }, size = 56.dp, iconSize = 30.dp, background = Color.Transparent, border = false)
                    CircleButton(
                        if (now.isPlaying) OndaIcons.Pause else OndaIcons.Play,
                        if (now.isPlaying) "Pausar" else "Tocar",
                        { Playback.toggle() },
                        size = 80.dp, iconSize = 30.dp, background = OndaColors.Text, tint = Color(0xFF140D0A), border = false,
                    )
                    CircleButton(OndaIcons.Next, "Próxima", { Playback.next() }, size = 56.dp, iconSize = 30.dp, background = Color.Transparent, border = false)
                    CircleButton(
                        if (now.repeatMode == Player.REPEAT_MODE_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                        "Repetir", { Playback.cycleRepeat() }, size = 48.dp, iconSize = 22.dp, background = Color.Transparent, border = false,
                        tint = if (now.repeatMode != Player.REPEAT_MODE_OFF) OndaColors.Accent else Color(0xCCFFF0E1),
                    )
                }

                Spacer(Modifier.weight(1f))

                Row(
                    Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(24.dp)).background(Color(0x38000000))
                        .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BottomAction("Labs", OndaIcons.Flask, OndaColors.Accent, Modifier.weight(1f)) {
                        onClose()
                        nav.open(Route.Labs)
                    }
                    BottomAction("Fila", OndaIcons.Queue, OndaColors.Text, Modifier.weight(1f)) { showQueue = true }
                    SleepAction(sleepAt, Modifier.weight(1f))
                }
            }
        }

        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassCircle(OndaIcons.ChevronDown, "Fechar player", onClose)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val source = track?.album ?: ""
                SectionLabel("Tocando de", Modifier)
                Text(source, style = OndaType.Button, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, start = 8.dp, end = 8.dp))
            }
            PlayerMoreMenu(track?.albumId, now.artist, onClose)
        }
    }

    if (showQueue) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(onDismissRequest = { showQueue = false }, sheetState = sheet, containerColor = OndaColors.Surface) {
            QueueSheet()
        }
    }
}

@Composable
private fun BottomAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, iconTint: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = iconTint)
        Text(label, style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize), modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SleepAction(sleepAt: Long?, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sleepAt) {
        while (sleepAt != null) {
            left = (sleepAt - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1000)
        }
    }
    Box(modifier) {
        BottomAction(
            if (sleepAt != null) "${(left / 60000) + 1} min" else "Timer",
            OndaIcons.Timer,
            if (sleepAt != null) OndaColors.Accent else OndaColors.Text,
            Modifier.fillMaxWidth(),
        ) { open = true }
        DropdownMenu(open, { open = false }, containerColor = OndaColors.Surface2) {
            listOf(15, 30, 45, 60, 90).forEach { m ->
                DropdownMenuItem(text = { Text("Parar em $m min", style = OndaType.Body) }, onClick = {
                    OndaSettings.setSleepTimer(m)
                    open = false
                })
            }
            if (sleepAt != null) {
                DropdownMenuItem(text = { Text("Cancelar timer", style = OndaType.Body.copy(color = OndaColors.Accent)) }, onClick = {
                    OndaSettings.setSleepTimer(null)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun PlayerMoreMenu(albumId: Long?, artist: String, onClose: () -> Unit) {
    val nav = LocalNav.current
    var open by remember { mutableStateOf(false) }
    Box {
        GlassCircle(OndaIcons.More, "Mais opções", { open = true })
        DropdownMenu(open, { open = false }, containerColor = OndaColors.Surface2) {
            if (albumId != null) {
                DropdownMenuItem(text = { Text("Ir para o álbum", style = OndaType.Body) }, onClick = {
                    open = false
                    onClose()
                    nav.open(Route.AlbumR(albumId))
                })
            }
            DropdownMenuItem(text = { Text("Ir para o artista", style = OndaType.Body) }, onClick = {
                open = false
                onClose()
                nav.open(Route.ArtistR(artist))
            })
        }
    }
}

@Composable
private fun QueueSheet() {
    val now = Playback.now ?: return
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (now.index - 1).coerceAtLeast(0))
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Fila", style = OndaType.Title, modifier = Modifier.weight(1f))
            Text(plural(now.queue.size, "música", "músicas"), style = OndaType.Small)
        }
        LazyColumn(state = state, modifier = Modifier.fillMaxWidth().height(520.dp)) {
            itemsIndexed(now.queue) { i, e ->
                val current = i == now.index
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (current) Color(0x14FFFFFF) else Color.Transparent)
                        .clickable { Playback.jumpTo(i) }.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(e.albumId, Modifier.size(44.dp), RoundedCornerShape(12.dp), e.id ?: 0L)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(e.title, style = OndaType.Body.copy(color = if (current) OndaColors.Accent else OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(e.artist, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!current) {
                        CircleButton(OndaIcons.Close, "Tirar da fila", { Playback.removeAt(i) }, background = Color.Transparent, border = false, tint = OndaColors.Muted, iconSize = 16.dp)
                    } else {
                        Spacer(Modifier.width(44.dp))
                    }
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}
