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
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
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
        Crossfade(now.albumId to (now.id ?: 0L), animationSpec = tween(600), label = "backdrop") { (album, id) ->
            BlurredBackdrop(album, id, Modifier.fillMaxSize(), radius = 100.dp, alpha = 0.95f)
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
                        Crossfade(now.albumId to (now.id ?: 0L), animationSpec = tween(420), label = "cover") { (album, id) ->
                            FadingCover(album, id, Modifier.fillMaxSize())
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
                        Box(Modifier.enter(2, distance = 30)) { SignalPath(track, onClose) }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.enter(2, distance = 30)) { NextUpCard(now, onOpenQueue) }
                        Box(Modifier.enter(3, distance = 30)) { BottomActions(lyricsOn = false, onLyrics = { lyricsOn = it }, onClose = onClose) }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
                    Spacer(Modifier.height(64.dp))
                    CompactHeader(now, track, Modifier.then(closeDrag))
                    LyricsPanel(track, now.isPlaying, Modifier.weight(1f).fillMaxWidth())
                    Transport(now)
                    Spacer(Modifier.height(14.dp))
                    BottomActions(lyricsOn = true, onLyrics = { lyricsOn = it }, onClose = onClose)
                }
            }
        }

        TopBar(now, track, onClose)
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
    val user by UserStore.data.collectAsState()
    val liked = now.id != null && now.id in user.favorites
    Row(verticalAlignment = Alignment.Bottom) {
        AnimatedContent(
            targetState = Triple(now.id, now.title, now.artist),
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
                    modifier = Modifier.weight(1f, fill = false).clickable { nav.open(Route.ArtistR(artist)) },
                )
            }
        }
        }
        LikeButton(now, liked)
    }
}

@Composable
private fun LikeButton(now: NowPlaying, liked: Boolean) {
    CircleButton(
        if (liked) OndaIcons.HeartFilled else OndaIcons.Heart,
        if (liked) "Remover das favoritas" else "Favoritar",
        { now.id?.let { UserStore.toggleFavorite(it) } },
        size = 48.dp, iconSize = 22.dp,
        background = Color(0x14FFFFFF),
        tint = if (liked) OndaColors.Accent else OndaColors.Text,
    )
}

@Composable
private fun FormatChip(track: Track?) {
    track ?: return
    val engine by OndaEngine.status.collectAsState()
    val label = if (engine.active && track.format == "FLAC") {
        val rate = engine.sampleRate
        val khz = if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(rate / 1000f).replace('.', ',')
        "FLAC · ${engine.bitsPerSample}-bit · $khz kHz"
    } else track.format
    Row(
        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (engine.active && track.format == "FLAC") {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(OndaColors.Accent))
            Spacer(Modifier.size(6.dp))
        }
        Text(label, style = OndaType.Tiny.copy(color = OndaColors.Text, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

@Composable
private fun CompactHeader(now: NowPlaying, track: Track?, modifier: Modifier) {
    val user by UserStore.data.collectAsState()
    val liked = now.id != null && now.id in user.favorites
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(now.albumId, Modifier.size(56.dp), RoundedCornerShape(14.dp), now.id ?: 0L)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(now.title, style = OndaType.CardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(now.artist, style = OndaType.Small.copy(color = Warm), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                FormatChip(track)
            }
        }
        LikeButton(now, liked)
    }
}

@Composable
private fun Transport(now: NowPlaying) {
    var position by remember { mutableLongStateOf(Playback.position()) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(now.id, now.isPlaying) {
        while (true) {
            if (seeking == null) position = Playback.position()
            if (!now.isPlaying) break
            delay(250)
        }
    }
    val duration = now.durationMs.coerceAtLeast(1L)
    val shown = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    Column {
        WaveSeekBar(
            value = shown,
            seed = now.id ?: now.title.hashCode().toLong(),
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
            modifier = Modifier.padding(top = 12.dp),
        )
        Row(Modifier.padding(top = 4.dp)) {
            Text(formatDuration((shown * duration).toLong()), style = OndaType.Numbers.copy(color = WarmSoft))
            Spacer(Modifier.weight(1f))
            Text("−" + formatDuration(duration - (shown * duration).toLong()), style = OndaType.Numbers.copy(color = WarmSoft))
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(
                OndaIcons.Shuffle, "Aleatório", { Playback.toggleShuffle() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false, tint = if (now.shuffle) OndaColors.Accent else Warm,
            )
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
                "Repetir", { Playback.cycleRepeat() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false,
                tint = if (now.repeatMode != Player.REPEAT_MODE_OFF) OndaColors.Accent else Warm,
            )
        }
    }
}

/** O cartão "Próxima faixa" do player antigo, de volta. */
@Composable
private fun NextUpCard(now: NowPlaying, onOpenQueue: () -> Unit) {
    val next = now.upcoming.firstOrNull()?.let { now.queue.getOrNull(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .height(76.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x2E000000))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(22.dp))
            .clickable(onClickLabel = "Abrir a fila", onClick = onOpenQueue)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (next != null) {
            Cover(next.albumId, Modifier.size(48.dp), RoundedCornerShape(12.dp), next.id ?: 0L)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("PRÓXIMA FAIXA", style = OndaType.Label.copy(fontSize = 10.sp, lineHeight = 13.sp, color = Color(0xB3FFFFFF)))
                Text(next.title, style = OndaType.Body.copy(lineHeight = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(next.artist, style = OndaType.Tiny.copy(lineHeight = 15.sp, color = Color(0xB3FFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text("FIM DA FILA", style = OndaType.Label.copy(color = Color(0xB3FFFFFF)), modifier = Modifier.weight(1f).padding(start = 4.dp))
        }
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(OndaIcons.Queue, "Abrir a fila", Modifier.size(22.dp), tint = OndaColors.Text)
        }
    }
}

/** Seletor do player: Player, Letras e Labs. O Labs abre a tela completa do Onda Labs. */
@Composable
private fun BottomActions(lyricsOn: Boolean, onLyrics: (Boolean) -> Unit, onClose: () -> Unit) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(26.dp)).background(Color(0x47000000))
            .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(26.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BottomAction("Player", OndaIcons.Disc, Modifier.weight(1f), selected = !lyricsOn) { onLyrics(false) }
        BottomAction("Letras", OndaIcons.Lyrics, Modifier.weight(1f), selected = lyricsOn) { onLyrics(true) }
        BottomAction("Labs", OndaIcons.Flask, Modifier.weight(1f)) {
            onClose()
            nav.open(Route.Labs)
        }
    }
}

@Composable
private fun BottomAction(label: String, icon: ImageVector, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (selected) OndaColors.Accent else Color.Transparent, tween(180), label = "segBg")
    val fg by androidx.compose.animation.animateColorAsState(if (selected) OndaColors.AccentInk else Color(0xE6FFFFFF), tween(180), label = "segFg")
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (selected) OndaColors.AccentInk else if (label == "Labs") OndaColors.Accent else fg)
        Text(label, style = OndaType.Button.copy(fontSize = 13.5.sp, color = fg), modifier = Modifier.padding(start = 7.dp))
    }
}

/**
 * Caminho do som, em chips: de onde vem (formato, bits e taxa), o que passa no meio
 * (equalizador, graves) e por onde sai. Tocar abre o Onda Labs.
 */
@Composable
private fun SignalPath(track: Track?, onClose: () -> Unit) {
    val nav = LocalNav.current
    val engine by OndaEngine.status.collectAsState()
    val labs by OndaSettings.labs.collectAsState()
    fun khz(rate: Int) = if (rate % 1000 == 0) "${rate / 1000}" else "%.1f".format(rate / 1000f).replace('.', ',')
    val source = when {
        track == null -> null
        engine.active && engine.sampleRate > 0 -> "${track.format} ${engine.bitsPerSample}/${khz(engine.sampleRate)}"
        else -> track.format
    }
    val eq = if (labs.eqEnabled) (if (labs.preset == "Plano") "EQ plano" else "EQ ${labs.preset}") else "EQ desligado"
    val chips = buildList {
        source?.let { add(it to false) }
        add(eq to (labs.eqEnabled && labs.preset != "Plano"))
        if (labs.bass > 0) add("Graves +${labs.bass / 100}" to true)
        add((if (engine.active && engine.sampleRate > 0) "Saída ${khz(engine.sampleRate)} kHz" else "Saída do sistema") to false)
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = "Abrir o Onda Labs") { onClose(); nav.open(Route.Labs) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEachIndexed { i, (text, on) ->
            if (i > 0) Icon(OndaIcons.ChevronRight, null, Modifier.size(12.dp), tint = Color(0x66FFFFFF))
            Text(
                text,
                style = OndaType.Numbers.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (on) OndaColors.Accent else Color(0xD9FFFFFF)),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x33000000))
                    .border(1.dp, if (on) OndaColors.Accent else Color(0x29FFFFFF), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun PlayerMoreMenu(track: Track?, artist: String, onClose: () -> Unit) {
    val nav = LocalNav.current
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
                if (track != null) {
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
                    nav.open(Route.ArtistR(artist))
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
