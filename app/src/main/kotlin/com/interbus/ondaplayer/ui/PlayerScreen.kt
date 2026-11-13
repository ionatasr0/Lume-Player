package com.interbus.ondaplayer.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.online.OnlineDataSources
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.playback.NowPlaying
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay

private val Warm = Color(0xD1FFF0E1)
private val WarmSoft = Color(0xB8FFF0E1)

/**
 * Player: a capa ocupa o topo de ponta a ponta e se dissolve num fundo feito dela mesma,
 * desfocado — o mesmo detalhe da tela de álbum. Com Letras, a capa vira um cabeçalho compacto.
 */
@Composable
fun PlayerScreen(lib: Library?, onClose: () -> Unit, onOpenQueue: () -> Unit) {
    val now = Playback.now
    if (now == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val track = now.id?.let { lib?.byId?.get(it) }
    var lyricsOn by rememberSaveable { mutableStateOf(false) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(dragY, label = "drag")

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragAnim.coerceAtLeast(0f) }
            .clipToBounds()
            .background(Color(0xFF140D0A)),
    ) {
        // Troca de música suave: fundo, capa e título fazem crossfade.
        Crossfade(now.cover, animationSpec = tween(600), label = "backdrop") { ref ->
            BlurredBackdrop(ref, Modifier.fillMaxSize(), radius = 100.dp, alpha = 0.95f)
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x260A0705), 0.5f to Color(0x6B0A0705), 1f to Color(0xE60A0705)),
            ),
        )

        val closeDrag = Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (dragY > 220f) onClose()
                    dragY = 0f
                },
                onDragCancel = { dragY = 0f },
            ) { _, delta -> dragY = (dragY + delta).coerceAtLeast(0f) }
        }

        if (LocalLandscape.current) {
            LandscapePlayer(now, track, lyricsOn, { lyricsOn = it }, closeDrag, onClose, onOpenQueue)
        } else {
        AnimatedContent(
            targetState = lyricsOn,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
            label = "lyrics",
            modifier = Modifier.fillMaxSize(),
        ) { showLyrics ->
            if (!showLyrics) {
                // A capa fica com todo o espaço que sobra: nada de buraco entre os controles e a fila.
                Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                    Box(Modifier.fillMaxWidth().weight(1f).then(closeDrag)) {
                        Crossfade(now.cover, animationSpec = tween(420), label = "cover") { ref ->
                            FadingCover(ref, Modifier.fillMaxSize())
                        }
                        // Véu no topo para os botões e o "Tocando de" ficarem legíveis em capas claras.
                        Box(
                            Modifier.fillMaxWidth().height(150.dp)
                                .background(Brush.verticalGradient(0f to Color(0x8C000000), 1f to Color.Transparent)),
                        )
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp).enter(0, distance = 30)) {
                            TitleBlock(now, track)
                        }
                    }
                    // Ao abrir, os controles entram em cascata.
                    Column(Modifier.padding(horizontal = 24.dp)) {
                        Box(Modifier.enter(1, distance = 30)) { Transport(now) }
                        Spacer(Modifier.height(14.dp))
                        Box(Modifier.enter(2, distance = 30)) { NextUpCard(now, onOpenQueue) }
                        Box(Modifier.enter(3, distance = 30)) { BottomActions(lyricsOn = false, onLyrics = { lyricsOn = true }, onClose = onClose) }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
                    Spacer(Modifier.height(64.dp))
                    CompactHeader(now, track, Modifier.then(closeDrag))
                    LyricsPanel(track, now.isPlaying, Modifier.weight(1f).fillMaxWidth(), online = now.onlineTrack)
                    Transport(now)
                    Spacer(Modifier.height(14.dp))
                    BottomActions(lyricsOn = true, onLyrics = { lyricsOn = false }, onClose = onClose)
                }
            }
        }

        TopBar(now, track, onClose)
        }
    }
}

/**
 * Player deitado (V2 · Player horizontal): capa quadrada à esquerda, com a altura da tela, e título,
 * progresso, controles e "Próxima" à direita. Com Letras, a capa vira um resumo com os controles
 * e a letra ganha a coluna da direita inteira. Nada do layout de pé espremido.
 */
@Composable
private fun LandscapePlayer(
    now: NowPlaying,
    track: Track?,
    lyricsOn: Boolean,
    onLyrics: (Boolean) -> Unit,
    closeDrag: Modifier,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val nav = LocalNav.current
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(0f to Color(0x400A0705), 0.45f to Color(0xA60A0705), 1f to Color(0xD90A0705)),
        ),
    )
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 20.dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
    ) {
        val side = (maxHeight - 56.dp).coerceAtMost(maxWidth * 0.42f).coerceAtLeast(120.dp)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(Modifier.width(side).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassCircle(OndaIcons.ChevronDown, "Fechar player", onClose)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text("TOCANDO DE", style = OndaType.Label.copy(color = Color(0xCCFFFFFF), fontSize = OndaType.Tiny.fontSize * 0.92f))
                        Text(
                            Playback.origin.ifBlank { track?.album ?: "" },
                            style = OndaType.Button, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    LyricsToggle(lyricsOn) { onLyrics(!lyricsOn) }
                }
                if (!lyricsOn) {
                    Box(Modifier.size(side).then(closeDrag)) {
                        Crossfade(now.cover, animationSpec = tween(420), label = "coverL") { ref ->
                            Cover(ref, Modifier.fillMaxSize(), RoundedCornerShape(22.dp), large = true)
                        }
                    }
                } else {
                    CompactHeader(now, track, Modifier.then(closeDrag))
                    Spacer(Modifier.weight(1f))
                    Transport(now, compact = true)
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!lyricsOn) {
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 4.dp)) {
                        Column(Modifier.weight(1f)) { TitleBlock(now, track) }
                        Box(Modifier.padding(start = 6.dp)) { PlayerMoreMenu(track, now.artist, onClose) }
                    }
                    Spacer(Modifier.weight(1f))
                    Transport(now, compact = true)
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) { NextUpCard(now, onOpenQueue, compact = true) }
                        CircleButton(
                            OndaIcons.Flask, "Abrir o Onda Labs", { onClose(); nav.open(Route.Labs) },
                            size = 60.dp, iconSize = 22.dp, background = Color(0x2E000000), tint = OndaColors.Accent,
                        )
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Letra", style = OndaType.CardTitle, modifier = Modifier.weight(1f))
                        PlayerMoreMenu(track, now.artist, onClose)
                    }
                    LyricsPanel(track, now.isPlaying, Modifier.weight(1f).fillMaxWidth(), online = now.onlineTrack)
                }
            }
        }
    }
}

@Composable
private fun LyricsToggle(on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
            .background(if (on) OndaColors.Accent else Color(0x40000000))
            .border(1.dp, if (on) Color.Transparent else Color(0x1FFFFFFF), RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClickLabel = if (on) "Voltar à capa" else "Mostrar a letra", onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (on) OndaIcons.Close else OndaIcons.Lyrics, null, Modifier.size(16.dp), tint = if (on) OndaColors.AccentInk else OndaColors.Text)
        Text(
            "Letras",
            style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (on) OndaColors.AccentInk else OndaColors.Text),
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun TopBar(now: NowPlaying, track: Track?, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassCircle(OndaIcons.ChevronDown, "Fechar player", onClose)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("TOCANDO DE", style = OndaType.Label.copy(color = Color(0xCCFFFFFF), fontSize = OndaType.Tiny.fontSize * 0.92f))
            Text(
                Playback.origin.ifBlank { track?.album ?: "" },
                style = OndaType.Button, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        PlayerMoreMenu(track, now.artist, onClose)
    }
}

@Composable
private fun ColumnScope.TitleBlock(now: NowPlaying, track: Track?) {
    val nav = LocalNav.current
    val liked = isLiked(now)
    Row(verticalAlignment = Alignment.Bottom) {
        AnimatedContent(
            targetState = Triple(now.trackKey, now.title, now.artist),
            contentKey = { it.first },
            transitionSpec = {
                (fadeIn(tween(320)) + slideInHorizontally(tween(320)) { it / 8 }) togetherWith
                    (fadeOut(tween(180)) + slideOutHorizontally(tween(180)) { -it / 8 })
            },
            label = "title",
            modifier = Modifier.weight(1f),
        ) { (_, title, artist) ->
        Column {
            Text(title, style = OndaType.Title.copy(fontSize = OndaType.Title.fontSize * 1.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    artist,
                    style = OndaType.Body.copy(color = Warm, fontWeight = FontWeight.Normal),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable {
                        if (now.isOnline) nav.open(Route.OnlineSearch(artist)) else nav.open(Route.ArtistR(artist))
                    },
                )
                FormatChip(track, now)
            }
        }
        }
        LikeButton(now, liked)
    }
}

/** Favorita local (UserStore) ou online (OnlineStore), conforme a música que está tocando. */
@Composable
private fun isLiked(now: NowPlaying): Boolean {
    val user by UserStore.data.collectAsState()
    val online by OnlineStore.data.collectAsState()
    return when {
        now.onlineId != null -> online.isFavorite(now.onlineId)
        now.id != null -> now.id in user.favorites
        else -> false
    }
}

@Composable
private fun LikeButton(now: NowPlaying, liked: Boolean) {
    CircleButton(
        if (liked) OndaIcons.HeartFilled else OndaIcons.Heart,
        if (liked) "Remover das favoritas" else "Favoritar",
        {
            now.onlineTrack?.let { OnlineStore.toggleFavorite(it) }
                ?: now.id?.let { UserStore.toggleFavorite(it) }
            // Sinal para o Onda Flow: favoritar pesa no perfil local.
            Playback.controller?.currentMediaItem?.let { item ->
                com.interbus.ondaplayer.flow.OndaFlow.onFavoriteToggled(com.interbus.ondaplayer.flow.FlowTrack.of(item), favorite = !liked)
            }
        },
        size = 48.dp, iconSize = 22.dp,
        background = Color(0x14FFFFFF),
        tint = if (liked) OndaColors.Accent else OndaColors.Text,
    )
}

@Composable
private fun FormatChip(track: Track?, now: NowPlaying? = null) {
    if (track == null && now?.onlineId == null) return
    val engine by OndaEngine.status.collectAsState()
    val onlineId = now?.onlineId
    val label = if (onlineId != null) {
        val stream = OnlineDataSources.resolver.cached(onlineId)
        val codec = when {
            stream == null -> null
            stream.mimeType.contains("mp4") -> "AAC"
            stream.mimeType.contains("webm") -> "OPUS"
            else -> stream.mimeType.substringAfter('/').uppercase()
        }
        val kbps = stream?.bitrate?.takeIf { it > 0 }?.let { "${it / 1000} kbps" }
        listOfNotNull("Online", codec, kbps).joinToString(" · ")
    } else if (track != null && engine.active && track.format == "FLAC") {
        val rate = engine.sampleRate
        val khz = if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(rate / 1000f).replace('.', ',')
        "FLAC · ${engine.bitsPerSample}-bit · $khz kHz"
    } else track!!.format
    Row(
        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (now?.onlineId != null || (track != null && engine.active && track.format == "FLAC")) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(OndaColors.Accent))
            Spacer(Modifier.size(6.dp))
        }
        Text(label, style = OndaType.Tiny.copy(color = OndaColors.Text, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

@Composable
private fun CompactHeader(now: NowPlaying, track: Track?, modifier: Modifier) {
    val liked = isLiked(now)
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(now.cover, Modifier.size(56.dp), RoundedCornerShape(14.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(now.title, style = OndaType.CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(now.artist, style = OndaType.Small.copy(color = Warm), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                FormatChip(track, now)
            }
        }
        LikeButton(now, liked)
    }
}

@Composable
internal fun Transport(now: NowPlaying, compact: Boolean = false) {
    var position by remember { mutableLongStateOf(Playback.position()) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(now.trackKey, now.isPlaying) {
        while (true) {
            if (seeking == null) position = Playback.position()
            if (!now.isPlaying) break
            delay(250)
        }
    }
    val duration = now.durationMs.coerceAtLeast(1L)
    val shown = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    Column {
        // Estado real do motor: erro com "tentar de novo", ou um aviso discreto enquanto carrega.
        val error = now.error
        if (error != null) {
            Row(
                Modifier.fillMaxWidth().padding(top = if (compact) 4.dp else 10.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color(0x33FF6B5B)).border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(16.dp))
                    .clickable(onClickLabel = "Tentar de novo") { Playback.retry() }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OndaIcons.Info, null, Modifier.size(16.dp), tint = OndaColors.Text)
                Text(
                    when {
                        now.isOnline && com.interbus.ondaplayer.online.OnlineAvailability.isUnavailable(now.onlineId) ->
                            "Esta música não está disponível para tocar sem conta. Toque para tentar de novo."
                        now.isOnline -> "$error Toque para tentar de novo."
                        else -> error
                    },
                    style = OndaType.Tiny.copy(color = OndaColors.Text), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
            }
        }
        SeekBar(
            value = shown,
            onChange = { seeking = it },
            onCommit = {
                seeking?.let {
                    val ms = (it * duration).toLong()
                    Playback.seekTo(ms)
                    position = ms
                }
                seeking = null
            },
            dragging = seeking != null,
            modifier = Modifier.padding(top = if (compact) 4.dp else 14.dp),
        )
        Row {
            Text(formatDuration((shown * duration).toLong()), style = OndaType.Tiny.copy(color = WarmSoft))
            Spacer(Modifier.weight(1f))
            Text("−" + formatDuration(duration - (shown * duration).toLong()), style = OndaType.Tiny.copy(color = WarmSoft))
        }
        Row(
            Modifier.fillMaxWidth().padding(top = if (compact) 2.dp else 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(
                OndaIcons.Shuffle, "Aleatório", { Playback.toggleShuffle() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false, tint = if (now.shuffle) OndaColors.Accent else Warm,
            )
            CircleButton(OndaIcons.Previous, "Anterior", { Playback.previous() }, size = if (compact) 48.dp else 56.dp, iconSize = if (compact) 26.dp else 30.dp, background = Color.Transparent, border = false)
            Box(contentAlignment = Alignment.Center) {
                CircleButton(
                    if (now.isPlaying) OndaIcons.Pause else OndaIcons.Play,
                    if (now.isPlaying) "Pausar" else "Tocar",
                    { Playback.toggle() },
                    size = if (compact) 64.dp else 80.dp, iconSize = if (compact) 26.dp else 30.dp, background = OndaColors.Text, tint = Color(0xFF140D0A), border = false,
                )
                // Anel discreto enquanto o stream carrega: o botão continua funcionando.
                if (now.buffering && now.error == null) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(if (compact) 64.dp else 80.dp),
                        color = OndaColors.Accent, strokeWidth = 2.dp, trackColor = Color.Transparent,
                    )
                }
            }
            CircleButton(OndaIcons.Next, "Próxima", { Playback.next() }, size = if (compact) 48.dp else 56.dp, iconSize = if (compact) 26.dp else 30.dp, background = Color.Transparent, border = false)
            CircleButton(
                if (now.repeatMode == Player.REPEAT_MODE_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                "Repetir", { Playback.cycleRepeat() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false,
                tint = if (now.repeatMode != Player.REPEAT_MODE_OFF) OndaColors.Accent else Warm,
            )
        }
    }
}

/** O cartão "Próxima faixa" do player antigo, de volta. */
@Composable
private fun NextUpCard(now: NowPlaying, onOpenQueue: () -> Unit, compact: Boolean = false) {
    val next = now.upcoming.firstOrNull()?.let { now.queue.getOrNull(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = if (compact) 0.dp else 10.dp)
            .height(if (compact) 60.dp else 76.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x2E000000))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(22.dp))
            .clickable(onClickLabel = "Abrir a fila", onClick = onOpenQueue)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (next != null) {
            Cover(next.cover, Modifier.size(if (compact) 40.dp else 48.dp), RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (next.auto) "A SEGUIR · ONDA FLOW" else "PRÓXIMA FAIXA", style = OndaType.Label.copy(fontSize = 10.sp, lineHeight = 13.sp, color = if (next.auto) OndaColors.Accent else Color(0xB3FFFFFF)))
                Text(next.title, style = OndaType.Body.copy(lineHeight = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(next.artist, style = OndaType.Tiny.copy(lineHeight = 15.sp, color = Color(0xB3FFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            val flow by com.interbus.ondaplayer.flow.OndaFlow.state.collectAsState()
            Text(
                if (flow.enabled && flow.generating) "PREPARANDO O ONDA FLOW…" else "FIM DA FILA",
                style = OndaType.Label.copy(color = Color(0xB3FFFFFF)), modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
        }
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(OndaIcons.Queue, "Abrir a fila", Modifier.size(22.dp), tint = OndaColors.Text)
        }
    }
}

@Composable
private fun BottomActions(lyricsOn: Boolean, onLyrics: () -> Unit, onClose: () -> Unit) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(24.dp)).background(Color(0x38000000))
            .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BottomAction("Letras", OndaIcons.Lyrics, if (lyricsOn) OndaColors.AccentInk else OndaColors.Text, Modifier.weight(1f), selected = lyricsOn, onClick = onLyrics)
        BottomAction("Labs", OndaIcons.Flask, OndaColors.Accent, Modifier.weight(1f)) {
            onClose()
            nav.open(Route.Labs)
        }
    }
}

@Composable
private fun BottomAction(label: String, icon: ImageVector, iconTint: Color, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) OndaColors.Accent else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = iconTint)
        Text(
            label,
            style = OndaType.Button.copy(fontSize = OndaType.Small.fontSize, color = if (selected) OndaColors.AccentInk else OndaColors.Text),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun PlayerMoreMenu(track: Track?, artist: String, onClose: () -> Unit) {
    val nav = LocalNav.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val online = Playback.now?.onlineTrack
    val sleepAt by OndaSettings.sleepAt.collectAsState()
    var open by remember { mutableStateOf(false) }
    var timerMenu by remember { mutableStateOf(false) }
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sleepAt) {
        while (sleepAt != null) {
            left = (sleepAt!! - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1000)
        }
    }
    Box {
        GlassCircle(OndaIcons.More, "Mais opções", { open = true })
        DropdownMenu(open, { open = false; timerMenu = false }, containerColor = OndaColors.Surface2) {
            if (!timerMenu) {
                DropdownMenuItem(
                    text = { Text(if (sleepAt != null) "Timer · faltam ${(left / 60000) + 1} min" else "Timer para dormir", style = OndaType.Body) },
                    leadingIcon = { Icon(OndaIcons.Timer, null, Modifier.size(18.dp), tint = if (sleepAt != null) OndaColors.Accent else OndaColors.Soft) },
                    onClick = { timerMenu = true },
                )
                if (online != null) {
                    DropdownMenuItem(
                        text = { Text("Opções da música", style = OndaType.Body) },
                        onClick = { open = false; nav.manageOnline(online) },
                    )
                    DropdownMenuItem(
                        text = { Text("Compartilhar link", style = OndaType.Body) },
                        leadingIcon = { Icon(OndaIcons.Share, null, Modifier.size(18.dp), tint = OndaColors.Soft) },
                        onClick = { open = false; shareOnline(context, online) },
                    )
                }
                if (track != null) {
                    DropdownMenuItem(text={Text("Opções da música",style=OndaType.Body)},onClick={open=false;nav.manageTrack(track,emptyList())})
                    DropdownMenuItem(
                        text = { Text("Informações da música", style = OndaType.Body) },
                        leadingIcon = { Icon(OndaIcons.Info, null, Modifier.size(18.dp), tint = OndaColors.Soft) },
                        onClick = {
                            open = false
                            nav.showInfo(track)
                        },
                    )
                }
                HorizontalDivider(color = OndaColors.Line)
                if (track != null) {
                    DropdownMenuItem(text = { Text("Ir para o álbum", style = OndaType.Body) }, onClick = {
                        open = false
                        onClose()
                        nav.open(Route.AlbumR(track.albumId))
                    })
                }
                DropdownMenuItem(text = { Text("Ir para o artista", style = OndaType.Body) }, onClick = {
                    open = false
                    onClose()
                    if (online != null) nav.open(Route.OnlineSearch(artist)) else nav.open(Route.ArtistR(artist))
                })
            } else {
                val standard = OndaSettings.playback.collectAsState().value.defaultTimer
                (listOf(standard) + listOf(15, 30, 45, 60, 90).filter { it != standard }).forEach { m ->
                    val label = if (m == standard) "Parar em $m min · padrão" else "Parar em $m min"
                    DropdownMenuItem(text = { Text(label, style = OndaType.Body) }, onClick = {
                        OndaSettings.setSleepTimer(m)
                        open = false
                        timerMenu = false
                    })
                }
                if (sleepAt != null) {
                    DropdownMenuItem(text = { Text("Cancelar timer", style = OndaType.Body.copy(color = OndaColors.Accent)) }, onClick = {
                        OndaSettings.setSleepTimer(null)
                        open = false
                        timerMenu = false
                    })
                }
            }
        }
    }
}
