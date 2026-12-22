@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.playback.OndaPlayer
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.engine.EngineStatus
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.playback.NowPlaying
import com.interbus.ondaplayer.playback.OutputRoute
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Warm: Color get() = if (PlayerInk.retro) Color(0xFF6B5645) else Color(0xD1FFF0E1)
private val WarmSoft: Color get() = if (PlayerInk.retro) Color(0xFF8A7560) else Color(0xB8FFF0E1)

/**
 * Player: a capa ocupa o topo de ponta a ponta e se dissolve num fundo feito dela mesma,
 * desfocado — o mesmo detalhe da tela de álbum. Com Letras, a capa vira um cabeçalho compacto.
 */
@Composable
fun PlayerScreen(
    lib: Library?,
    open: Boolean = true,
    /** Quanto a tela desceu com o dedo; quem chama usa para saber se o player cobre tudo. */
    drag: androidx.compose.runtime.MutableFloatState = remember { mutableFloatStateOf(0f) },
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val now = Playback.now
    if (now == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val track = now.id?.let { lib?.byId?.get(it) }
    val look by OndaSettings.appearance.collectAsState()
    val classicCover = look.playerCover == com.interbus.ondaplayer.data.PlayerCoverStyle.Classica
    // Só sobraram duas capas: Clássica e Mini imersiva (padrão).
    val miniCover = !classicCover
    // 0 = Player, 1 = Letras, 2 = Labs (chaves do Lume Labs dentro do próprio player).
    var pane by rememberSaveable { mutableStateOf(0) }
    val nav = LocalNav.current
    // Fechar arrastando: a tela cola no dedo (sem animação enquanto arrasta). Ao soltar, ou ela
    // termina de descer (passou de ~22% da tela ou foi um arremesso) ou volta com uma mola. Nunca
    // "volta e desce de novo": a posição em que o dedo soltou é de onde a saída continua.
    var dragOffset by drag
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
    val flat = !PlayerInk.retro
    // Interface nova: véu do topo na cor do próprio fundo. No Retrô não existe.
    val veil = if (flat) rememberTopVeil(now.albumId, now.id ?: 0L) else null
    // Caminho do som: folha aberta pela linha da saída e do arquivo.
    var pathOpen by rememberSaveable { mutableStateOf(false) }
    val openPath: () -> Unit = remember { { pathOpen = true } }
    if (flat) WatchHeardTrack(now.id, now.isPlaying)
    // Labs na barra: abre a mesma aba (um laboratório só). Se a aba estiver escondida, abre por cima.
    val openFullLabs: () -> Unit = {
        onClose()
        if (com.interbus.ondaplayer.data.OndaTab.Labs in OndaSettings.tabs.value.visible) nav.openTab(com.interbus.ondaplayer.data.OndaTab.Labs)
        else nav.open(Route.Labs)
    }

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
            .background(PlayerInk.bg)
            // Toque em parte vazia do player não pode chegar na página (ou nas abas) que está atrás.
            .consumeTouches(),
    ) {
        // No Retrô o fundo é papel café liso; nos outros temas, a capa desfocada.
        if (!PlayerInk.retro) {
            // Troca de música suave: fundo, capa e título fazem crossfade.
            ArtworkCrossfade(now.albumId, now.id ?: 0L, 600, "backdrop") { (album, id) ->
                BlurredBackdrop(album, id, Modifier.fillMaxSize(), radius = 100.dp, alpha = 0.95f)
            }
            // Degradê do tema ativo por cima da capa desfocada (verde no Lodo, grafite, preto…).
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to PlayerTint.top.copy(alpha = 0.38f),
                        0.5f to PlayerTint.base.copy(alpha = 0.6f),
                        1f to PlayerTint.base.copy(alpha = 0.93f),
                    ),
                ),
            )
            // Fechar, "Tocando de" e Fila não têm mais fundo próprio: o véu garante a leitura.
            veil?.let { TopVeil(it) }
        } else {
            // Retrô: papel café com um degradê torrado no topo.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to PlayerTint.top, 0.6f to PlayerTint.base)))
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
                        now, track, p, { pane = it }, onClose, onOpenQueue, openPath,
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
                    Box(Modifier.enter(2, distance = 30)) { Transport(now, format = track, fullLine = true, onSoundPath = openPath) }
                    Spacer(Modifier.height(if (flat) 14.dp else 18.dp))
                    Box(Modifier.enter(3, distance = 30)) { BottomActions(pane = p, onPane = { pane = it }) }
                }
            } else if (!showLyrics && miniCover) {
                // Mini imersiva: a capa vai de ponta a ponta mas só até metade da tela; o título fica
                // logo abaixo, no espaço que sobra, sobre o fundo borrado.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // A linha fixa ocupa 28dp a mais que o selo antigo: saem da capa, não do título.
                    val below = if (flat) 428.dp else 400.dp
                    val coverW = maxWidth
                    val coverH = (maxHeight * 0.58f).coerceAtMost(maxHeight - below).coerceAtLeast(220.dp)
                    Column(Modifier.fillMaxSize().navigationBarsPadding().then(closeDrag)) {
                        if (flat) {
                            // A capa começa logo abaixo da barra de cima, quadrada (sem cortar o rosto de ninguém),
                            // e só uma faixa curta do alto se dissolve no fundo.
                            val bar = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() } + 40.dp
                            Spacer(Modifier.height(bar))
                            Box(Modifier.fillMaxWidth().height((coverH - bar).coerceAtLeast(140.dp).coerceAtMost(coverW))) {
                                ArtworkCrossfade(now.albumId, now.id ?: 0L, 420, "coverMini", large = true) { (album, id) ->
                                    FadingCover(album, id, Modifier.fillMaxSize(), fadeFrom = 0.7f, fadeTop = 28.dp)
                                }
                            }
                        } else Box(Modifier.fillMaxWidth().height(coverH)) {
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
                            } else Box(Modifier.enter(1, distance = 30)) { Transport(now, format = track, fullLine = true, onSoundPath = openPath) }
                            Spacer(Modifier.height(if (flat) 14.dp else 18.dp))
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
                        } else Box(Modifier.enter(1, distance = 30)) { Transport(now, format = track, fullLine = true, onSoundPath = openPath) }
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
                    Transport(now, format = track, onSoundPath = openPath)
                    Spacer(Modifier.height(14.dp))
                    BottomActions(pane = p, onPane = { pane = it })
                }
            }
        }

        // Na horizontal, a barra de cima fica dentro da coluna da direita.
        if (!landscape) TopBar(now, track, onClose, onOpenQueue)
    }

    if (pathOpen && flat && track != null) {
        SoundPathSheet(track, onOpenLabs = { pathOpen = false; openFullLabs() }, onDismiss = { pathOpen = false })
    }
}

/**
 * Cor do fundo do player na altura da barra de cima: a média da capa naquele pedaço, com a tinta do
 * tema por cima. Em capa clara escurece até o texto branco ter leitura folgada.
 */
@Composable
private fun rememberTopVeil(albumId: Long, trackId: Long): State<Color> {
    val context = LocalContext.current
    val tint = PlayerTint.top
    val base = PlayerTint.base
    var tone by remember { mutableStateOf(base) }
    LaunchedEffect(albumId, trackId, ArtCache.version, tint) {
        val art = ArtCache.load(context, albumId, trackId, large = false)
        tone = if (art == null) base else withContext(Dispatchers.Default) { veilTone(art.asAndroidBitmap(), tint) }
    }
    return animateColorAsState(tone, tween(420), label = "topVeil")
}

private fun veilTone(cover: android.graphics.Bitmap, tint: Color): Color {
    // O fundo é a capa ampliada para cobrir a tela em pé: no topo aparece só este pedaço dela.
    val x = cover.width / 3
    val y = cover.height / 8
    val w = (cover.width / 3).coerceAtLeast(1)
    val h = (cover.height / 8).coerceAtLeast(1)
    val px = IntArray(w * h)
    cover.getPixels(px, 0, w, x, y, w, h)
    var r = 0L; var g = 0L; var b = 0L
    for (c in px) { r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF }
    val n = px.size * 255f
    val tone = tint.copy(alpha = 0.4f).compositeOver(Color(r / n, g / n, b / n))
    // No Oklab (o espaço do lerp) a luminância cai com o cubo: dá direto o quanto escurecer.
    val lum = tone.luminance()
    val max = 0.05f
    return if (lum <= max) tone else lerp(tone, Color.Black, 1f - kotlin.math.cbrt(max / lum))
}

/** Cheio atrás da barra de cima e some logo abaixo dela. A cor é lida só no desenho. */
@Composable
private fun TopVeil(color: State<Color>) {
    Box(
        Modifier.fillMaxWidth()
            .drawWithCache {
                val c = color.value
                val brush = Brush.verticalGradient(
                    0f to c, 0.5f to c.copy(alpha = 0.9f), 0.78f to c.copy(alpha = 0.4f), 1f to c.copy(alpha = 0f),
                )
                onDrawBehind { drawRect(brush) }
            }
            .statusBarsPadding().height(130.dp),
    )
}

/**
 * Título do player: se não cabe, diminui a fonte até [min]; só passa a rolar se nem assim couber.
 * A medida é refeita quando muda o título, a largura ou a fonte, nunca a cada quadro.
 */
@Composable
private fun FitTitle(title: String, style: TextStyle, min: Float = 20f) {
    BoxWithConstraints(contentAlignment = Alignment.CenterStart) {
        val measurer = rememberTextMeasurer(cacheSize = 0)
        val density = LocalDensity.current
        val width = constraints.maxWidth
        // Tamanho da fonte, altura da linha no tamanho cheio (o resto não sobe nem desce) e se precisa rolar.
        val fit = remember(title, width, style, density, measurer) {
            fun measure(sp: Float) = measurer.measure(title, style.copy(fontSize = sp.sp), softWrap = false, maxLines = 1, density = density).size
            val full = style.fontSize.value
            val first = measure(full)
            var size = full
            var wide = first.width
            if (wide > width && full > min) {
                size = (kotlin.math.floor(full * width / wide * 2f) / 2f).coerceIn(min, full)
                wide = measure(size).width
                while (wide > width && size > min) {
                    size = (size - 0.5f).coerceAtLeast(min)
                    wide = measure(size).width
                }
            }
            Triple(size, with(density) { first.height.toDp() }, wide > width)
        }
        Box(Modifier.heightIn(min = fit.second), contentAlignment = Alignment.CenterStart) {
            Text(
                title, style = style.copy(fontSize = fit.first.sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                modifier = if (fit.third) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 1500, velocity = 40.dp) else Modifier,
            )
        }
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
    onSoundPath: () -> Unit,
    modifier: Modifier,
) {
    val user by UserStore.data.collectAsState()
    val liked = now.id != null && now.id in user.favorites
    val nav = LocalNav.current
    Column(modifier.statusBarsPadding().padding(vertical = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { BottomActions(pane = pane, onPane = onPane, bottomPad = 0.dp) }
            Spacer(Modifier.width(10.dp))
            CloseButton(onClose)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (!PlayerInk.retro) FitTitle(now.title, PlayerType.Title)
                else Text(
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
            Transport(now, compact = true, format = track, onSoundPath = onSoundPath)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Fila", OndaIcons.Queue, onOpenQueue, Modifier.weight(1f), background = PlayerInk.on(0.08f), content = DarkColors.Text, height = 44.dp)
            PlayerMoreMenu(track, now.artist, onClose, Modifier.weight(1f), pill = true)
        }
    }
}

/** Fechar: só a seta na interface nova; no Retrô, o botão redondo. */
@Composable
private fun CloseButton(onClose: () -> Unit) {
    if (!PlayerInk.retro) IconAction(OndaIcons.ChevronDown, "Fechar player", onClose, tint = DarkColors.Text)
    else GlassCircle(OndaIcons.ChevronDown, "Fechar player", onClose, background = PlayerInk.veil(0.25f), line = PlayerInk.on(0.12f), tint = DarkColors.Text)
}

@Composable
private fun TopBar(now: NowPlaying, track: Track?, onClose: () -> Unit, onOpenQueue: () -> Unit) {
    // A próxima faixa: respeita o aleatório; no "repetir uma", a própria faixa; sem próxima, só o ícone.
    val next = if (now.repeatMode == OndaPlayer.REPEAT_ONE) now.queue.getOrNull(now.index)
    else now.upcoming.firstOrNull()?.let { now.queue.getOrNull(it) }
    if (!PlayerInk.retro) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Os dois lados com a mesma largura: o nome fica no centro da tela.
            Box(Modifier.width(92.dp)) { CloseButton(onClose) }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Tocando de", style = PlayerType.Tiny.copy(color = PlayerInk.on(0.85f)), maxLines = 1)
                Text(Playback.origin.ifBlank { track?.album ?: "" }, style = PlayerType.Button, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.widthIn(min = 92.dp).height(44.dp).clip(OndaShapes.control)
                    .clickable(onClickLabel = "Abrir a fila", role = Role.Button, onClick = onOpenQueue)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (next == null) Icon(OndaIcons.Queue, null, Modifier.size(22.dp), tint = DarkColors.Text)
                else Cover(next.albumId, Modifier.size(32.dp), OndaShapes.coverSmall, next.id ?: 0L)
                Text("Fila", style = PlayerType.Button.copy(color = DarkColors.Text), maxLines = 1, softWrap = false)
            }
        }
        return
    }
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
                    .glassRim(RoundedCornerShape(50), light = false)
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
    // Coração e ⋯ centralizados no bloco título + artista (antes encostavam embaixo e invadiam o título).
    Row(verticalAlignment = Alignment.CenterVertically) {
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
            val big = PlayerType.Title.copy(fontSize = PlayerType.Title.fontSize * 1.3f)
            if (!PlayerInk.retro) FitTitle(title, big)
            else Text(title, style = big, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 1500, velocity = 40.dp))
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    artist,
                    style = PlayerType.Body.copy(color = Warm, fontWeight = FontWeight.Normal),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clickable { nav.open(Route.ArtistR(artist)) },
                )
            }
        }
        }
        // Coração e "mais opções" lado a lado, no canto do título.
        Spacer(Modifier.width(if (PlayerInk.retro) 12.dp else 4.dp))
        TitleButtons {
            LikeButton(now, liked)
            PlayerMoreMenu(track, now.artist, onClose, inline = true)
        }
    }
}

/** Coração e ⋯. Sem círculo, o desenho dos ícones encosta na margem do texto, como o resto da tela. */
@Composable
private fun TitleButtons(content: @Composable () -> Unit) {
    val retro = PlayerInk.retro
    Row(
        if (retro) Modifier else Modifier.offset(x = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(if (retro) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun LikeButton(now: NowPlaying, liked: Boolean, size: androidx.compose.ui.unit.Dp = 48.dp) {
    val retro = PlayerInk.retro
    CircleButton(
        if (liked) OndaIcons.HeartFilled else OndaIcons.Heart,
        if (liked) "Remover das favoritas" else "Favoritar",
        { now.id?.let { UserStore.toggleFavorite(it) } },
        size = if (retro) size else size.coerceAtLeast(44.dp),
        iconSize = if (!retro) 24.dp else if (size < 48.dp) 20.dp else 22.dp,
        background = if (retro) PlayerInk.on(0.08f) else Color.Transparent,
        border = retro,
        tint = if (liked) DarkColors.Accent else DarkColors.Text,
    )
}

private fun EngineStatus.hasFlacDetails(track: Track): Boolean =
    active && sampleRate > 0 && codec == "FLAC" && track.format == "FLAC"

private fun EngineStatus.formatLabel(track: Track, compact: Boolean): String {
    if (!hasFlacDetails(track)) return track.format
    val khz = if (sampleRate % 1000 == 0) (sampleRate / 1000).toString()
        else "%.1f".format(sampleRate / 1000f).replace('.', ',')
    return if (compact) "FLAC ${bitsPerSample}/$khz" else "FLAC · ${bitsPerSample}-bit · $khz kHz"
}

private fun EngineStatus.khzText(): String =
    if (sampleRate % 1000 == 0) (sampleRate / 1000).toString() else "%.1f".format(sampleRate / 1000f).replace('.', ',')

/** O lado do arquivo na linha do som; [hot] é o bit perfect confirmado. */
private data class FileSide(val title: String, val detail: String?, val hot: Boolean)

/**
 * Linha fixa em cima da barra de tempo: por onde o som sai, à esquerda, e o arquivo, à direita.
 * Tocar abre o Caminho do som. Não recebe a posição da música, então não recompõe com o tempo.
 */
@Composable
private fun SoundRow(track: Track, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val route by OutputRoute.route.collectAsState()
    val bitPerfect by OutputRoute.bitPerfectActive.collectAsState()
    val file = rememberSoundFile(track)
    val side = if (bitPerfect) FileSide("Bit perfect", file.line, true) else FileSide(file.label, file.detail, false)
    val name = PlayerType.Body.copy(fontSize = 13.sp)
    val small = PlayerType.Tiny.copy(color = Warm)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(OndaShapes.control).background(PlayerInk.on(0.07f))
            .clickable(onClickLabel = "Abrir o caminho do som", role = Role.Button, onClick = onOpen)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // O arquivo é medido primeiro; o nome do fone fica com o que sobra e ganha reticências.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(route.icon, null, Modifier.size(20.dp), tint = DarkColors.Accent)
            Column(Modifier.padding(start = 9.dp)) {
                Text(route.title, style = name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(route.kindText, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.padding(horizontal = 12.dp).size(1.dp, 28.dp).background(PlayerInk.on(0.16f)))
        Icon(SoundIcons.File, null, Modifier.size(20.dp), tint = DarkColors.Accent)
        Crossfade(side, Modifier.padding(start = 9.dp).widthIn(max = 140.dp), animationSpec = tween(240), label = "fileSide") { s ->
            Column {
                Text(s.title, style = if (s.hot) name.copy(color = DarkColors.Accent) else name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.detail != null) Text(s.detail, style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A mesma informação em uma linha só, para Letras, Labs e o player deitado. Ocupa sempre 44dp. */
@Composable
private fun SoundLine(track: Track, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val route by OutputRoute.route.collectAsState()
    val bitPerfect by OutputRoute.bitPerfectActive.collectAsState()
    val file = rememberSoundFile(track)
    val style = PlayerType.Tiny.copy(color = Warm, fontWeight = FontWeight.Medium)
    Box(modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(44.dp).clip(OndaShapes.control)
                .clickable(onClickLabel = "Abrir o caminho do som", role = Role.Button, onClick = onOpen)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(route.icon, null, Modifier.size(16.dp), tint = Warm)
            Text(route.title, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 7.dp).weight(1f, fill = false))
            Box(Modifier.padding(horizontal = 12.dp).size(1.dp, 12.dp).background(PlayerInk.on(0.3f)))
            Icon(SoundIcons.File, null, Modifier.size(16.dp), tint = if (bitPerfect) DarkColors.Accent else Warm)
            if (bitPerfect) Text("Bit perfect", style = style.copy(color = DarkColors.Accent), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 7.dp))
            Text(file.line, style = style, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 7.dp))
        }
    }
}

/**
 * Selo do Retrô em cima da barra de tempo. Alterna, a cada poucos segundos, entre "Tocando em <fone>" e a
 * qualidade do arquivo. Quando o bit perfect é confirmado, o selo se abre mostrando
 * BIT PERFECT, os bits e os kHz, e depois volta ao ciclo.
 */
@Composable
private fun FormatChip(track: Track?, modifier: Modifier = Modifier.padding(start = 8.dp)) {
    track ?: return
    val engine by OndaEngine.status.collectAsState()
    val route by OutputRoute.route.collectAsState()
    val bitPerfect by OutputRoute.bitPerfectActive.collectAsState()
    val play by OndaSettings.playback.collectAsState()
    val flac = engine.hasFlacDetails(track)
    val quality = engine.formatLabel(track, compact = false)
    val device = if (route.kind == OutputRoute.Kind.Speaker) "Tocando no alto-falante" else "Tocando em ${route.name}"
    val slides = buildList {
        add(device)
        add(if (bitPerfect) "BIT PERFECT · $quality" else quality)
        if (play.bitPerfect && !bitPerfect) {
            add(if (route.kind == OutputRoute.Kind.Usb) "Bit perfect não confirmado" else "Bit perfect: conecte um DAC USB")
        }
    }

    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3200)
            step++
        }
    }

    // Abertura do bit perfect: 0 = fechado, 1 = BIT PERFECT, 2 = bits, 3 = kHz.
    var intro by remember { mutableIntStateOf(0) }
    LaunchedEffect(bitPerfect) {
        if (!bitPerfect) {
            intro = 0
            return@LaunchedEffect
        }
        for (k in 1..3) {
            intro = k
            delay(if (k == 1) 420L else 300L)
        }
        delay(1700)
        intro = 0
        step = 1
    }

    Row(
        // Fundo e borda próprios: dá para ler por cima de qualquer capa, clara ou escura.
        modifier.height(28.dp).widthIn(max = 320.dp).clip(RoundedCornerShape(50)).background(PlayerInk.veil(0.42f))
            .border(1.dp, if (intro > 0) DarkColors.Accent else PlayerInk.on(0.14f), RoundedCornerShape(50))
            .glassRim(RoundedCornerShape(50), light = false)
            .padding(horizontal = 12.dp)
            .animateContentSize(spring(dampingRatio = 0.62f, stiffness = 380f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (intro > 0) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(DarkColors.Accent))
            Spacer(Modifier.size(8.dp))
            val tiny = PlayerType.Tiny.copy(color = DarkColors.Text, fontWeight = FontWeight.SemiBold)
            Text("BIT PERFECT", style = tiny.copy(color = DarkColors.Accent), maxLines = 1, softWrap = false)
            androidx.compose.animation.AnimatedVisibility(visible = intro >= 2, enter = fadeIn(tween(200)) + androidx.compose.animation.expandHorizontally()) {
                Text("  ·  ${engine.bitsPerSample} bits", style = tiny, maxLines = 1, softWrap = false)
            }
            androidx.compose.animation.AnimatedVisibility(visible = intro >= 3, enter = fadeIn(tween(200)) + androidx.compose.animation.expandHorizontally()) {
                Text("  ·  ${engine.khzText()} kHz", style = tiny, maxLines = 1, softWrap = false)
            }
        } else {
            AnimatedContent(
                targetState = step % slides.size.coerceAtLeast(1),
                transitionSpec = { fadeIn(tween(240, delayMillis = 100)) togetherWith fadeOut(tween(140)) },
                label = "chipText",
            ) { idx ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (bitPerfect || (flac && idx == 1)) {
                        Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(DarkColors.Accent))
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(
                        slides.getOrElse(idx) { slides.first() },
                        style = PlayerType.Tiny.copy(color = DarkColors.Text, fontWeight = FontWeight.SemiBold),
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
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
        TitleButtons {
            LikeButton(now, liked, 40.dp)
            PlayerMoreMenu(track, now.artist, onClose, inline = true, inlineSize = 40.dp)
        }
    }
}

/**
 * [format]: a faixa mostrada em cima da barra de tempo. Na interface nova, com [fullLine] é a linha
 * grande do Player; sem ela, a linha discreta. No Retrô continua o selo que alterna.
 */
@Composable
private fun Transport(
    now: NowPlaying,
    compact: Boolean = false,
    showSeek: Boolean = true,
    format: Track? = null,
    fullLine: Boolean = false,
    onSoundPath: () -> Unit = {},
) {
    val flat = !PlayerInk.retro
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
        // A linha discreta soma os mesmos 48dp do selo antigo (12 + 28 + 8): 4 em cima e 44 de toque.
        // Assim a área das letras não muda.
        if (format != null && flat) {
            if (fullLine) SoundRow(format, onSoundPath, Modifier.padding(top = 12.dp))
            else SoundLine(format, onSoundPath, Modifier.padding(top = if (compact) 0.dp else 4.dp))
        } else if (format != null) {
            // Selo do formato (FLAC · bits · kHz) em cima da barra de tempo, no centro.
            Box(Modifier.fillMaxWidth().padding(top = if (compact) 6.dp else 12.dp), contentAlignment = Alignment.Center) {
                FormatChip(format, Modifier)
            }
        }
        val look by com.interbus.ondaplayer.data.OndaSettings.appearance.collectAsState()
        val commitSeek: () -> Unit = {
            seeking?.let {
                val ms = (it * duration).toLong()
                Playback.seekTo(ms)
                position = ms
            }
            seeking = null
        }
        val seekTop = Modifier.padding(top = if (format != null && flat && !fullLine) 0.dp else if (format != null) 8.dp else if (compact) 6.dp else 12.dp)
        if (look.seekStyle == com.interbus.ondaplayer.data.SeekStyle.Ondinha) {
            // Forma real da música: lida uma vez em segundo plano e guardada; até lá, o desenho de reserva.
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val wave by androidx.compose.runtime.produceState(format?.let { com.interbus.ondaplayer.data.Waveforms.cached(it) }, format?.id, format?.sizeBytes) {
                val t = format
                value = if (t == null) null else com.interbus.ondaplayer.data.Waveforms.load(ctx.applicationContext, t)
            }
            WaveSeekBar(
                value = shown,
                seed = now.id ?: now.title.hashCode().toLong(),
                heights = wave,
                onChange = { seeking = it },
                onCommit = commitSeek,
                dragging = seeking != null,
                inactive = PlayerInk.on(0.22f),
                needle = DarkColors.Text,
                modifier = seekTop,
            )
        } else {
            SimpleSeekBar(
                value = shown,
                onChange = { seeking = it },
                onCommit = commitSeek,
                dragging = seeking != null,
                inactive = PlayerInk.on(0.22f),
                thumb = DarkColors.Text,
                modifier = seekTop,
            )
        }
        Row(Modifier.padding(top = 4.dp)) {
            Text(formatDuration((shown * duration).toLong()), style = PlayerType.Numbers.copy(color = WarmSoft))
            Spacer(Modifier.weight(1f))
            Text("−" + formatDuration(duration - (shown * duration).toLong()), style = PlayerType.Numbers.copy(color = WarmSoft))
        }
        }
        Row(
            // Deitado: a linha discreta tem 2dp a mais que o selo, compensados aqui.
            Modifier.fillMaxWidth().padding(top = if (compact && flat && format != null) 6.dp else 8.dp),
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
                    modifier = Modifier.lagrima(androidx.compose.foundation.shape.CircleShape),
                    size = if (compact) 64.dp else 80.dp, iconSize = if (compact) 26.dp else 30.dp, background = DarkColors.Text, tint = Color(0xFF140D0A), border = false,
                )
            }
            CircleButton(OndaIcons.Next, "Próxima", { Playback.next() }, size = 56.dp, iconSize = 30.dp, background = Color.Transparent, border = false, tint = DarkColors.Text)
            CircleButton(
                if (now.repeatMode == OndaPlayer.REPEAT_ONE) OndaIcons.RepeatOne else OndaIcons.Repeat,
                "Repetir", { Playback.cycleRepeat() }, size = 48.dp, iconSize = 22.dp,
                background = Color.Transparent, border = false,
                tint = if (now.repeatMode != OndaPlayer.REPEAT_OFF) DarkColors.Accent else Warm,
            )
        }
    }
}

/** Seletor do player: Player, Letras e Labs trocam o painel no mesmo lugar, sem abrir outra tela. */
@Composable
private fun BottomActions(pane: Int, onPane: (Int) -> Unit, bottomPad: Dp = 14.dp) {
    Row(
        if (!PlayerInk.retro) Modifier.fillMaxWidth().padding(bottom = bottomPad).clip(OndaShapes.segment).background(PlayerInk.on(0.07f)).padding(4.dp)
        else Modifier.fillMaxWidth().padding(bottom = bottomPad).clip(RoundedCornerShape(26.dp)).background(PlayerInk.veil(0.28f))
            .border(if (PlayerInk.retro) 2.dp else 1.dp, PlayerInk.on(if (PlayerInk.retro) 0.85f else 0.14f), RoundedCornerShape(26.dp))
            .glassRim(RoundedCornerShape(26.dp), light = false).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BottomAction("Player", OndaIcons.Disc, Modifier.weight(1f), selected = pane == 0) { onPane(0) }
        BottomAction("Letras", OndaIcons.Lyrics, Modifier.weight(1f), selected = pane == 1) { onPane(1) }
        BottomAction("Labs", OndaIcons.Flask, Modifier.weight(1f), selected = pane == 2) { onPane(2) }
    }
}

@Composable
private fun BottomAction(label: String, icon: ImageVector, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    // No Glass a aba escolhida é uma gota de vidro (com a lágrima) e o texto fica verde, como na barra do app.
    val glass = OndaColors.isGlass
    val retro = PlayerInk.retro
    val shape = if (retro) RoundedCornerShape(22.dp) else OndaShapes.segmentItem
    val bg by androidx.compose.animation.animateColorAsState(if (selected) (if (glass) Color(0x2EFFFFFF) else DarkColors.Accent) else Color.Transparent, tween(180), label = "segBg")
    val fg by androidx.compose.animation.animateColorAsState(if (selected) (if (glass) DarkColors.Accent else DarkColors.AccentInk) else PlayerInk.on(0.9f), tween(180), label = "segFg")
    Row(
        modifier.height(44.dp).clip(shape)
            .background(bg)
            .lagrima(shape, on = glass && selected, light = false)
            .clickable(role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(if (retro) 17.dp else 20.dp), tint = if (retro && !selected && label == "Labs") DarkColors.Accent else fg)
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
        else if (inline && !PlayerInk.retro) CircleButton(
            OndaIcons.More, "Mais opções", { open = true }, size = inlineSize.coerceAtLeast(44.dp), iconSize = 22.dp,
            background = Color.Transparent, tint = DarkColors.Text, border = false,
        )
        else if (inline) GlassCircle(OndaIcons.More, "Mais opções", { open = true }, size = inlineSize, background = PlayerInk.on(0.08f), line = Color.Transparent)
        else GlassCircle(OndaIcons.More, "Mais opções", { open = true })
        OndaMenu(open, { open = false; timerMenu = false }, MenuLook.player) {
            // Timer: abre as opções dentro do próprio menu.
            OndaMenuItem(
                "Timer para dormir", OndaIcons.Timer, { timerMenu = !timerMenu },
                trailing = (if (sleepAt != null) "${(left / 60000) + 1} min" else "Desligado") + if (timerMenu) "  ▴" else "  ▾",
            )
            if (timerMenu) {
                val standard = OndaSettings.playback.collectAsState().value.defaultTimer
                val mins = (listOf(15, 30, 45, 60, 90) + standard).distinct().sorted()
                val labels = mins.map { if (it == standard) "$it ★" else "$it" } + if (sleepAt != null) listOf("Desligar") else emptyList()
                labels.chunked(3).forEach { row ->
                    OndaMenuSegments(row, -1) { i ->
                        val label = row[i]
                        if (label == "Desligar") OndaSettings.setSleepTimer(null)
                        else OndaSettings.setSleepTimer(label.removeSuffix(" ★").toInt())
                        open = false
                        timerMenu = false
                    }
                    Spacer(Modifier.height(4.dp))
                }
                OndaMenuLabel("Minutos · ★ é o padrão (Ajustes)")
            }
            OndaMenuDivider()
            if (track != null) {
                OndaMenuItem("Informações da música", OndaIcons.Info, {
                    open = false
                    nav.showInfo(track)
                })
                OndaMenuItem("Editar informações", OndaIcons.Pencil, {
                    open = false
                    TrackActions.edit(track)
                })
                OndaMenuItem("Ir para o álbum", OndaIcons.Disc, {
                    open = false
                    onClose()
                    nav.open(Route.AlbumR(track.albumId))
                })
            }
            OndaMenuItem("Ir para o artista", OndaIcons.Person, {
                open = false
                onClose()
                nav.open(Route.ArtistR(artist))
            })
        }
    }
}
