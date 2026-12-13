@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.width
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
import com.interbus.ondaplayer.engine.EngineStatus
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.playback.NowPlaying
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay

private val Warm: Color get() = if (PlayerInk.retro) Color(0xFF6B5645) else Color(0xD1FFF0E1)
private val WarmSoft: Color get() = if (PlayerInk.retro) Color(0xFF8A7560) else Color(0xB8FFF0E1)

/**
 * Player: a capa ocupa o topo de ponta a ponta e se dissolve num fundo feito dela mesma,
 * desfocado — o mesmo detalhe da tela de álbum. Com Letras, a capa vira um cabeçalho compacto.
 */
@Composable
fun PlayerScreen(lib: Library?, open: Boolean = true, onClose: () -> Unit, onOpenQueue: () -> Unit) {
    val now = Playback.now
    if (now == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val track = now.id?.let { lib?.byId?.get(it) }
    val look by OndaSettings.appearance.collectAsState()
    val classicCover = look.playerCover == com.interbus.ondaplayer.data.PlayerCoverStyle.Classica
    val miniCover = look.playerCover == com.interbus.ondaplayer.data.PlayerCoverStyle.Mini
    // 0 = Player, 1 = Letras, 2 = Labs (chaves do Onda Labs dentro do próprio player).
    var pane by rememberSaveable { mutableStateOf(0) }
    val nav = LocalNav.current
    // Fechar arrastando: a tela cola no dedo (sem animação enquanto arrasta). Ao soltar, ou ela
    // termina de descer (passou de ~22% da tela ou foi um arremesso) ou volta com uma mola. Nunca
    // "volta e desce de novo": a posição em que o dedo soltou é de onde a saída continua.
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var closingNow by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var screenH by remember { mutableFloatStateOf(0f) }
    // Reaberto no meio da saída: cancela o fechamento e traz a tela de volta para o lugar.
    LaunchedEffect(open) {
        if (open) {
            settleJob?.cancel()
            closingNow = false
            dragOffset = 0f
        }
    }
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // Retrô: capa em encarte (padrão do tema) ou do jeito padrão, de ponta a ponta (Ajustes › Aparência).
    val sleeve = OndaSettings.appearance.collectAsState().value.retroSleeve
    val retroSleeve = PlayerInk.retro && sleeve
    val dragScope = androidx.compose.runtime.rememberCoroutineScope()

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { screenH = it.height.toFloat() }
            .graphicsLayer {
                translationY = dragOffset.coerceAtLeast(0f)
                // Um fiapo de fade e de encolhida ao descer, para parecer que a tela se afasta.
                val p = if (screenH > 0f) (dragOffset / screenH).coerceIn(0f, 1f) else 0f
                alpha = 1f - 0.35f * p
            }
            .clipToBounds()
            .background(PlayerInk.bg),
    ) {
        // No Retrô o fundo é papel café liso; nos outros temas, a capa desfocada.
        if (!PlayerInk.retro) {
            // Troca de música suave: fundo, capa e título fazem crossfade.
            ArtworkCrossfade(now.albumId, now.id ?: 0L, 600, "backdrop") { (album, id) ->
                BlurredBackdrop(album, id, Modifier.fillMaxSize(), radius = 100.dp, alpha = 0.95f)
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to Color(0x260A0705), 0.5f to Color(0x6B0A0705), 1f to Color(0xE60A0705)),
                ),
            )
        }

        val closeDrag = Modifier.draggable(
            orientation = Orientation.Vertical,
            state = rememberDraggableState { delta ->
                // Síncrono: o valor acompanha o dedo no mesmo quadro, sem fila de corrotinas.
                dragOffset = (dragOffset + delta).coerceAtLeast(0f)
            },
            onDragStarted = { if (!closingNow) settleJob?.cancel() },
            onDragStopped = { velocity ->
                val far = screenH > 0f && dragOffset > screenH * 0.22f
                val closing = far || velocity > 1400f
                if (closing) closingNow = true
                settleJob = dragScope.launch {
                    if (closing) {
                        // Continua descendo de onde o dedo soltou, e só então fecha.
                        androidx.compose.animation.core.animate(
                            dragOffset, maxOf(screenH, dragOffset), animationSpec = tween(180),
                        ) { v, _ -> dragOffset = v }
                        onClose()
                    } else {
                        androidx.compose.animation.core.animate(
                            dragOffset, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                        ) { v, _ -> dragOffset = v }
                        dragOffset = 0f
                    }
                }
            },
        )

        AnimatedContent(
            targetState = pane,
            // Desliza para o lado de onde o painel vem (Player › Letras › Labs) e some com fade:
            // a troca parece um deslizar contínuo, não um corte.
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (fadeIn(tween(280, delayMillis = 60)) + slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { dir * it / 9 }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -dir * it / 9 })
            },
            label = "lyrics",
            modifier = Modifier.fillMaxSize(),
        ) { p ->
            val showLyrics = p != 0
            val showLabs = p == 2
            // Labs na barra: abre a mesma aba (um laboratório só). Se a aba estiver escondida, abre por cima.
            val openFullLabs: () -> Unit = {
                onClose()
                if (com.interbus.ondaplayer.data.OndaTab.Labs in OndaSettings.tabs.value.visible) nav.openTab(com.interbus.ondaplayer.data.OndaTab.Labs)
                else nav.open(Route.Labs)
            }
            if (landscape) {
                // Deitado: o lado esquerdo só mostra (capa, letra ou Labs) e TUDO o que se toca fica
                // na coluna da direita, de cima a baixo: seletor, título, visor, controles, fila/menu.
                Row(Modifier.fillMaxSize().then(SideInsets).navigationBarsPadding().padding(horizontal = 20.dp)) {
                    val left = Modifier.fillMaxHeight().statusBarsPadding().padding(vertical = 12.dp)
                    when {
                        showLabs -> PlayerLabsPanel(openFullLabs, left.weight(0.52f))
                        showLyrics -> LyricsPanel(track, now.isPlaying, left.weight(0.52f))
                        // A capa fica na mesma área da letra: assim a coluna da direita (e o seletor
                        // Player/Letras/Labs) tem SEMPRE a mesma largura, em qualquer painel.
                        else -> Box(left.weight(0.52f).then(closeDrag), contentAlignment = Alignment.CenterStart) {
                            Box(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)) {
                                ArtworkCrossfade(now.albumId, now.id ?: 0L, 420, "coverL") { (album, id) ->
                                    if (retroSleeve) RetroCover(album, id, Modifier.fillMaxSize())
                                    else Cover(album, Modifier.fillMaxSize(), RoundedCornerShape(20.dp), id)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(24.dp))
                    LandscapeControls(
                        now, track, p, { pane = it }, onClose, onOpenQueue,
                        Modifier.weight(0.48f).fillMaxHeight(),
                    )
                }
            } else if (retroSleeve && !showLyrics) {
                // Retrô: encarte com sombra, título em Shrikhand e o visor LCD no lugar da barra.
                Column(Modifier.fillMaxSize().navigationBarsPadding().then(closeDrag).padding(horizontal = 24.dp)) {
                    Spacer(Modifier.statusBarsPadding().height(64.dp))
                    Box(Modifier.fillMaxWidth().weight(1f).enter(0, distance = 30), contentAlignment = Alignment.Center) {
                        ArtworkCrossfade(now.albumId, now.id ?: 0L, 420, "coverRetro", large = true) { (album, id) ->
                            RetroCover(album, id)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.enter(1, distance = 30)) { TitleBlock(now, track, onClose) }
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.enter(2, distance = 30)) { RetroLcd(now, track) }
                    Box(Modifier.enter(3, distance = 30)) { Transport(now, showSeek = false) }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.enter(4, distance = 30)) { BottomActions(pane = p, onPane = { pane = it }) }
                }
            } else if (!showLyrics && classicCover) {
                // Clássica: a capa inteira, quadrada e sem cortes, por cima do fundo borrado.
                Column(Modifier.fillMaxSize().navigationBarsPadding().then(closeDrag).padding(horizontal = 24.dp)) {
                    Spacer(Modifier.statusBarsPadding().height(64.dp))
                    Box(Modifier.fillMaxWidth().weight(1f).enter(0, distance = 30), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false)
                                .shadow(24.dp, RoundedCornerShape(22.dp), clip = false),
                        ) {
                            ArtworkCrossfade(now.albumId, now.id ?: 0L, 420, "coverClassic", large = true) { (album, id) ->
                                Cover(album, Modifier.fillMaxSize(), RoundedCornerShape(22.dp), id, large = true, fit = true)
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Column(Modifier.enter(1, distance = 30)) { TitleBlock(now, track, onClose) }
                    Box(Modifier.enter(2, distance = 30)) { Transport(now, format = track) }
                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.enter(3, distance = 30)) { BottomActions(pane = p, onPane = { pane = it }) }
                }
            } else if (!showLyrics && miniCover) {
                // Mini imersiva: a capa vai de ponta a ponta mas só até metade da tela; o título fica
                // logo abaixo, no espaço que sobra, sobre o fundo borrado.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val coverH = (maxHeight * 0.58f).coerceAtMost(maxHeight - 400.dp).coerceAtLeast(220.dp)
                    Column(Modifier.fillMaxSize().navigationBarsPadding().then(closeDrag)) {
                        Box(Modifier.fillMaxWidth().height(coverH)) {
                            ArtworkCrossfade(now.albumId, now.id ?: 0L, 420, "coverMini", large = true) { (album, id) ->
                                FadingCover(album, id, Modifier.fillMaxSize(), fadeFrom = 0.6f)
                            }
                            Box(
                                Modifier.fillMaxWidth().height(200.dp)
                                    .background(Brush.verticalGradient(0f to Color(0xB3000000), 1f to Color.Transparent)),
                            )
                        }
                        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp).enter(0, distance = 30), verticalArrangement = Arrangement.Center) {
                            TitleBlock(now, track, onClose)
                        }
                        Column(Modifier.padding(horizontal = 24.dp)) {
                            if (PlayerInk.retro) {
                                Box(Modifier.enter(1, distance = 30)) { RetroLcd(now, track) }
                                Box(Modifier.enter(2, distance = 30)) { Transport(now, showSeek = false) }
                            } else Box(Modifier.enter(1, distance = 30)) { Transport(now, format = track) }
                            Spacer(Modifier.height(18.dp))
                            Box(Modifier.enter(3, distance = 30)) { BottomActions(pane = p, onPane = { pane = it }) }
                        }
                    }
                }
            } else if (!showLyrics) {
                // A capa fica com todo o espaço que sobra: nada de buraco entre os controles e a fila.
                Column(Modifier.fillMaxSize().navigationBarsPadding().then(closeDrag)) {
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        ArtworkCrossfade(now.albumId, now.id ?: 0L, 420, "cover", large = true) { (album, id) ->
                            FadingCover(album, id, Modifier.fillMaxSize())
                        }
                        // Véu no topo para os botões e o "Tocando de" ficarem legíveis em capas claras.
                        Box(
                            Modifier.fillMaxWidth().height(150.dp)
                                .background(Brush.verticalGradient(0f to Color(0x8C000000), 1f to Color.Transparent)),
                        )
                        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp).enter(0, distance = 30)) {
                            TitleBlock(now, track, onClose)
                        }
                    }
                    // Ao abrir, os controles entram em cascata.
                    Column(Modifier.padding(horizontal = 24.dp)) {
                        if (PlayerInk.retro) {
                            // Retrô com capa padrão: o visor LCD continua no lugar da barra.
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.enter(1, distance = 30)) { RetroLcd(now, track) }
                            Box(Modifier.enter(2, distance = 30)) { Transport(now, showSeek = false) }
                        } else Box(Modifier.enter(1, distance = 30)) { Transport(now, format = track) }
                        Spacer(Modifier.height(18.dp))
                        Box(Modifier.enter(3, distance = 30)) { BottomActions(pane = p, onPane = { pane = it }) }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
                    Spacer(Modifier.height(60.dp))
                    CompactHeader(now, track, onClose, Modifier.then(closeDrag))
                    if (showLabs) PlayerLabsPanel(openFullLabs, Modifier.weight(1f).fillMaxWidth())
                    else LyricsPanel(track, now.isPlaying, Modifier.weight(1f).fillMaxWidth())
                    Transport(now, format = track)
                    Spacer(Modifier.height(14.dp))
                    BottomActions(pane = p, onPane = { pane = it })
                }
            }
        }

        // Na horizontal, a barra de cima fica dentro da coluna da direita.
        if (!landscape) TopBar(now, track, onClose, onOpenQueue)
    }
}

/**
 * Coluna da direita do player deitado (igual ao desenho do artefato): seletor Player/Letras/Labs
 * com o fechar ao lado, título, visor (LCD no Retrô, onda nos outros), controles e Fila/Mais opções.
 */
@Composable
private fun LandscapeControls(
    now: NowPlaying,
    track: Track?,
    pane: Int,
    onPane: (Int) -> Unit,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier,
) {
    val user by UserStore.data.collectAsState()
    val liked = now.id != null && now.id in user.favorites
    val nav = LocalNav.current
    Column(modifier.statusBarsPadding().padding(vertical = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { BottomActions(pane = pane, onPane = onPane, bottomPad = 0.dp) }
            Spacer(Modifier.width(10.dp))
            GlassCircle(OndaIcons.ChevronDown, "Fechar player", onClose, background = PlayerInk.veil(0.25f), line = PlayerInk.on(0.12f), tint = DarkColors.Text)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    now.title, style = PlayerType.Title, maxLines = 1, overflow = TextOverflow.Clip,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 1500, velocity = 40.dp),
                )
                val origin = Playback.origin.ifBlank { track?.album ?: "" }
                Text(
                    listOfNotNull(now.artist, origin.takeIf { it.isNotBlank() }?.let { "tocando de $it" }).joinToString(" · "),
                    style = PlayerType.Small.copy(color = Warm),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp).clickable { onClose(); nav.open(Route.ArtistR(now.artist)) },
                )
            }
            LikeButton(now, liked)
        }
        if (PlayerInk.retro) {
            RetroLcd(now, track, compact = true)
            Transport(now, compact = true, showSeek = false)
        } else {
            Transport(now, compact = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Fila", OndaIcons.Queue, onOpenQueue, Modifier.weight(1f), background = PlayerInk.on(0.08f), content = DarkColors.Text, height = 44.dp)
            PlayerMoreMenu(track, now.artist, onClose, Modifier.weight(1f), pill = true)
        }
    }
}

@Composable
private fun TopBar(now: NowPlaying, track: Track?, onClose: () -> Unit, onOpenQueue: () -> Unit) {
    // A próxima faixa: respeita o aleatório; no "repetir uma", a própria faixa; sem próxima, só o ícone.
    val next = if (now.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) now.queue.getOrNull(now.index)
    else now.upcoming.firstOrNull()?.let { now.queue.getOrNull(it) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassCircle(OndaIcons.ChevronDown, "Fechar player", onClose, background = PlayerInk.veil(0.25f), line = PlayerInk.on(0.12f), tint = DarkColors.Text)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("TOCANDO DE", style = PlayerType.Label.copy(color = PlayerInk.on(0.8f), fontSize = PlayerType.Tiny.fontSize * 0.92f))
            Text(
                Playback.origin.ifBlank { track?.album ?: "" },
                style = PlayerType.Button, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (next == null) {
            GlassCircle(OndaIcons.Queue, "Abrir a fila", onOpenQueue, background = PlayerInk.veil(0.25f), line = PlayerInk.on(0.12f), tint = DarkColors.Text)
        } else {
            Row(
                Modifier.height(44.dp).clip(RoundedCornerShape(50))
                    .background(PlayerInk.veil(0.25f))
                    .border(1.dp, PlayerInk.on(0.12f), RoundedCornerShape(50))
                    .clickable(onClickLabel = "Abrir a fila", role = Role.Button, onClick = onOpenQueue)
                    .padding(start = 6.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Cover(next.albumId, Modifier.size(32.dp), RoundedCornerShape(50), next.id ?: 0L)
                Text("Fila", style = PlayerType.Button.copy(color = DarkColors.Text), maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun ColumnScope.TitleBlock(now: NowPlaying, track: Track?, onClose: () -> Unit) {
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
            Text(title, style = PlayerType.Title.copy(fontSize = PlayerType.Title.fontSize * 1.3f), maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 1500, velocity = 40.dp))
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    artist,
                    style = PlayerType.Body.copy(color = Warm, fontWeight = FontWeight.Normal),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable { nav.open(Route.ArtistR(artist)) },
                )
                // No Retrô o formato já aparece no visor LCD: aqui só o artista.
                if (!PlayerInk.retro) FormatText(track)
            }
        }
        }
        // Coração e "mais opções" lado a lado, no canto do título.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LikeButton(now, liked)
            PlayerMoreMenu(track, now.artist, onClose, inline = true)
        }
    }
}

@Composable
private fun LikeButton(now: NowPlaying, liked: Boolean, size: androidx.compose.ui.unit.Dp = 48.dp) {
    CircleButton(
        if (liked) OndaIcons.HeartFilled else OndaIcons.Heart,
        if (liked) "Remover das favoritas" else "Favoritar",
        { now.id?.let { UserStore.toggleFavorite(it) } },
        size = size, iconSize = if (size < 48.dp) 20.dp else 22.dp,
        background = PlayerInk.on(0.08f),
        tint = if (liked) DarkColors.Accent else DarkColors.Text,
    )
}

private fun EngineStatus.hasFlacDetails(track: Track): Boolean =
    active && sampleRate > 0 && track.format == "FLAC"

private fun EngineStatus.formatLabel(track: Track, compact: Boolean): String {
    if (!hasFlacDetails(track)) return track.format
    val khz = if (sampleRate % 1000 == 0) (sampleRate / 1000).toString()
        else "%.1f".format(sampleRate / 1000f).replace('.', ',')
    return if (compact) "FLAC ${bitsPerSample}/$khz" else "FLAC · ${bitsPerSample}-bit · $khz kHz"
}

/** Formato em texto miúdo ao lado do artista: "FLAC 16/44,1". Os detalhes do sinal ficam no Labs. */
@Composable
private fun FormatText(track: Track?) {
    track ?: return
    val engine by OndaEngine.status.collectAsState()
    val label = engine.formatLabel(track, compact = true)
    Text(
        "·  $label",
        style = PlayerType.Numbers.copy(fontSize = 12.sp, color = WarmSoft),
        maxLines = 1, softWrap = false,
        modifier = Modifier.padding(start = 6.dp),
    )
}

@Composable
private fun FormatChip(track: Track?, modifier: Modifier = Modifier.padding(start = 8.dp)) {
    track ?: return
    val engine by OndaEngine.status.collectAsState()
    val label = engine.formatLabel(track, compact = false)
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(PlayerInk.on(0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (engine.hasFlacDetails(track)) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(DarkColors.Accent))
            Spacer(Modifier.size(6.dp))
        }
        Text(label, style = PlayerType.Tiny.copy(color = DarkColors.Text, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

@Composable
private fun CompactHeader(now: NowPlaying, track: Track?, onClose: () -> Unit, modifier: Modifier) {
    val user by UserStore.data.collectAsState()
    val liked = now.id != null && now.id in user.favorites
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(now.albumId, Modifier.size(48.dp), RoundedCornerShape(12.dp), now.id ?: 0L)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(now.title, style = PlayerType.CardTitle, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 1500, velocity = 40.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(now.artist, style = PlayerType.Small.copy(color = Warm), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LikeButton(now, liked, 40.dp)
            PlayerMoreMenu(track, now.artist, onClose, inline = true, inlineSize = 40.dp)
        }
    }
}

@Composable
/** [format]: mostra o selo do formato (FLAC · bits · kHz) no meio da linha do tempo. */
private fun Transport(now: NowPlaying, compact: Boolean = false, showSeek: Boolean = true, format: Track? = null) {
    var position by remember { mutableLongStateOf(Playback.position()) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    LaunchedWhileStarted(now.id, now.isPlaying, Playback.positionRevision) {
        while (true) {
            if (seeking == null) position = Playback.position()
            if (!now.isPlaying) break
            delay(250)
        }
    }
    val duration = now.durationMs.coerceAtLeast(1L)
    val shown = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    Column {
        if (showSeek) {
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
            inactive = PlayerInk.on(0.22f),
            modifier = Modifier.padding(top = if (compact) 6.dp else 12.dp),
        )
        Row(Modifier.padding(top = 4.dp)) {
            Text(formatDuration((shown * duration).toLong()), style = PlayerType.Numbers.copy(color = WarmSoft))
            Spacer(Modifier.weight(1f))
            if (format != null) {
                FormatChip(format, Modifier)
                Spacer(Modifier.weight(1f))
            }
            Text("−" + formatDuration(duration - (shown * duration).toLong()), style = PlayerType.Numbers.copy(color = WarmSoft))
        }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(
                OndaIcons.Shuffle, "Aleatório", { Playback.toggleShuffle() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false, tint = if (now.shuffle) DarkColors.Accent else Warm,
            )
            CircleButton(OndaIcons.Previous, "Anterior", { Playback.previous() }, size = 56.dp, iconSize = 30.dp, background = Color.Transparent, border = false, tint = DarkColors.Text)
            if (PlayerInk.retro) {
                RetroPlayButton(now.isPlaying, if (compact) 64.dp else 76.dp) { Playback.toggle() }
            } else {
                CircleButton(
                    if (now.isPlaying) OndaIcons.Pause else OndaIcons.Play,
                    if (now.isPlaying) "Pausar" else "Tocar",
                    { Playback.toggle() },
                    size = if (compact) 64.dp else 80.dp, iconSize = if (compact) 26.dp else 30.dp, background = DarkColors.Text, tint = Color(0xFF140D0A), border = false,
                )
            }
            CircleButton(OndaIcons.Next, "Próxima", { Playback.next() }, size = 56.dp, iconSize = 30.dp, background = Color.Transparent, border = false, tint = DarkColors.Text)
            CircleButton(
                if (now.repeatMode == Player.REPEAT_MODE_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                "Repetir", { Playback.cycleRepeat() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false,
                tint = if (now.repeatMode != Player.REPEAT_MODE_OFF) DarkColors.Accent else Warm,
            )
        }
    }
}

/** Seletor do player: Player, Letras e Labs trocam o painel no mesmo lugar, sem abrir outra tela. */
@Composable
private fun BottomActions(pane: Int, onPane: (Int) -> Unit, bottomPad: Dp = 14.dp) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = bottomPad).clip(RoundedCornerShape(26.dp)).background(PlayerInk.veil(0.28f))
            .border(if (PlayerInk.retro) 2.dp else 1.dp, PlayerInk.on(if (PlayerInk.retro) 0.85f else 0.14f), RoundedCornerShape(26.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BottomAction("Player", OndaIcons.Disc, Modifier.weight(1f), selected = pane == 0) { onPane(0) }
        BottomAction("Letras", OndaIcons.Lyrics, Modifier.weight(1f), selected = pane == 1) { onPane(1) }
        BottomAction("Labs", OndaIcons.Flask, Modifier.weight(1f), selected = pane == 2) { onPane(2) }
    }
}

@Composable
private fun BottomAction(label: String, icon: ImageVector, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (selected) DarkColors.Accent else Color.Transparent, tween(180), label = "segBg")
    val fg by androidx.compose.animation.animateColorAsState(if (selected) DarkColors.AccentInk else PlayerInk.on(0.9f), tween(180), label = "segFg")
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (selected) DarkColors.AccentInk else if (label == "Labs") DarkColors.Accent else fg)
        Text(label, style = PlayerType.Button.copy(fontSize = 13.5.sp, color = fg), modifier = Modifier.padding(start = 7.dp))
    }
}

@Composable
private fun PlayerMoreMenu(track: Track?, artist: String, onClose: () -> Unit, modifier: Modifier = Modifier, pill: Boolean = false, inline: Boolean = false, inlineSize: androidx.compose.ui.unit.Dp = 48.dp) {
    val nav = LocalNav.current
    val sleepAt by OndaSettings.sleepAt.collectAsState()
    var open by remember { mutableStateOf(false) }
    var timerMenu by remember { mutableStateOf(false) }
    var left by remember { mutableLongStateOf(0L) }
    LaunchedWhileStarted(open, sleepAt) {
        val deadline = sleepAt ?: return@LaunchedWhileStarted
        while (open) {
            left = (deadline - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1000)
        }
    }
    Box(modifier) {
        if (pill) PillButton("Mais opções", OndaIcons.More, { open = true }, Modifier.fillMaxWidth(), background = PlayerInk.on(0.08f), content = DarkColors.Text, height = 44.dp)
        else if (inline) GlassCircle(OndaIcons.More, "Mais opções", { open = true }, size = inlineSize, background = PlayerInk.on(0.08f), line = Color.Transparent)
        else GlassCircle(OndaIcons.More, "Mais opções", { open = true })
        DropdownMenu(open, { open = false; timerMenu = false }, containerColor = DarkColors.Surface2) {
            if (!timerMenu) {
                DropdownMenuItem(
                    text = { Text(if (sleepAt != null) "Timer · faltam ${(left / 60000) + 1} min" else "Timer para dormir", style = PlayerType.Body) },
                    leadingIcon = { Icon(OndaIcons.Timer, null, Modifier.size(18.dp), tint = if (sleepAt != null) DarkColors.Accent else DarkColors.Soft) },
                    onClick = { timerMenu = true },
                )
                if (track != null) {
                    DropdownMenuItem(
                        text = { Text("Informações da música", style = PlayerType.Body) },
                        leadingIcon = { Icon(OndaIcons.Info, null, Modifier.size(18.dp), tint = DarkColors.Soft) },
                        onClick = {
                            open = false
                            nav.showInfo(track)
                        },
                    )
                }
                HorizontalDivider(color = DarkColors.Line)
                if (track != null) {
                    DropdownMenuItem(text = { Text("Ir para o álbum", style = PlayerType.Body) }, onClick = {
                        open = false
                        onClose()
                        nav.open(Route.AlbumR(track.albumId))
                    })
                }
                DropdownMenuItem(text = { Text("Ir para o artista", style = PlayerType.Body) }, onClick = {
                    open = false
                    onClose()
                    nav.open(Route.ArtistR(artist))
                })
            } else {
                val standard = OndaSettings.playback.collectAsState().value.defaultTimer
                (listOf(standard) + listOf(15, 30, 45, 60, 90).filter { it != standard }).forEach { m ->
                    val label = if (m == standard) "Parar em $m min · padrão" else "Parar em $m min"
                    DropdownMenuItem(text = { Text(label, style = PlayerType.Body) }, onClick = {
                        OndaSettings.setSleepTimer(m)
                        open = false
                        timerMenu = false
                    })
                }
                if (sleepAt != null) {
                    DropdownMenuItem(text = { Text("Cancelar timer", style = PlayerType.Body.copy(color = DarkColors.Accent)) }, onClick = {
                        OndaSettings.setSleepTimer(null)
                        open = false
                        timerMenu = false
                    })
                }
            }
        }
    }
}
