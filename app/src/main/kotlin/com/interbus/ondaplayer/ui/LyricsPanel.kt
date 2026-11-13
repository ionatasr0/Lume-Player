package com.interbus.ondaplayer.ui

import androidx.compose.ui.unit.em
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.LyricsConfig
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.lyrics.Lyrics
import com.interbus.ondaplayer.lyrics.LyricsRepository
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay

/**
 * Letras no player. Sincronizadas acompanham a música (palavra por palavra quando a letra
 * tiver esse tempo e o ajuste estiver ligado); tocar numa linha pula para ela.
 * Tudo segue Ajustes › Letras. Músicas do streaming buscam no LRCLIB.
 */
@Composable
fun LyricsPanel(track: Track?, isPlaying: Boolean, modifier: Modifier = Modifier, online: OnlineTrack? = null) {
    val context = LocalContext.current
    val cfg by OndaSettings.lyrics.collectAsState()
    val network by OndaSettings.network.collectAsState()
    var reload by remember { mutableIntStateOf(0) }
    // Mudou a música, de onde buscar ou a rede: busca de novo.
    val loadKey = Triple(online?.videoId ?: track?.id, cfg.sourcesKey, network)
    var loading by remember(loadKey) { mutableStateOf(true) }
    var lyrics by remember(loadKey) {
        mutableStateOf<Lyrics?>(online?.let { LyricsRepository.peekOnline(it.videoId) } ?: track?.let { LyricsRepository.peek(it.id) })
    }
    LaunchedEffect(loadKey, reload) {
        when {
            online != null -> {
                loading = true
                lyrics = LyricsRepository.loadOnline(context, online, force = reload > 0)
                loading = false
            }
            track == null -> loading = false
            else -> {
                loading = true
                lyrics = LyricsRepository.load(context, track, force = reload > 0)
                loading = false
            }
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && track != null) {
            LyricsRepository.setManual(context, track.id, uri)
            reload++
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            LyricsRepository.grantFolder(context, uri)
            reload++
        }
    }

    val l = lyrics
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            l == null && loading -> CircularProgressIndicator(color = OndaColors.Text.copy(alpha = 0.6f), strokeWidth = 2.dp)
            l == null && online != null -> NoOnlineLyrics { reload++ }
            l == null -> NoLyrics(
                cfg = cfg,
                network = network,
                canAuthorize = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                onAllowOnline = { OndaSettings.setNetworkAllowed(true) },
                onPickFile = { pickFile.launch(arrayOf("*/*")) },
                onPickFolder = { pickFolder.launch(null) },
            )
            l.isSynced && cfg.synced -> SyncedLyrics(l, isPlaying, cfg, Modifier.fillMaxSize())
            else -> Column(Modifier.fillMaxSize().fadeEdges().verticalScroll(rememberScrollState()).padding(vertical = 40.dp)) {
                Text(
                    l.plain,
                    style = OndaType.Title.copy(
                        fontSize = (cfg.textSize.sp - 2f).sp,
                        lineHeight = ((cfg.textSize.sp - 2f) * 1.45f).sp,
                        color = OndaColors.Text.copy(alpha = 0.92f),
                    ),
                )
                Text(l.source, style = OndaType.Tiny.copy(color = Color(0x99FFFFFF)), modifier = Modifier.padding(top = 20.dp))
            }
        }
    }
}

@Composable
private fun SyncedLyrics(l: Lyrics, isPlaying: Boolean, cfg: LyricsConfig, modifier: Modifier) {
    val wordMode = cfg.wordByWord && l.hasWordTiming
    val position = remember { mutableLongStateOf(Playback.position()) }
    // Palavra por palavra lê a posição a cada 50 ms; linha por linha, a cada 120 ms. Pausado, para.
    LaunchedEffect(isPlaying, wordMode) {
        while (true) {
            position.longValue = Playback.position()
            if (!isPlaying) break
            delay(if (wordMode) 50 else 120)
        }
    }
    // Linhas vazias (pausas instrumentais) não aparecem: a linha anterior fica acesa até a próxima entrar.
    val lines = remember(l) { l.synced.filter { it.text.isNotBlank() } }
    // A posição só é lida dentro do derivedStateOf: a tela só recompõe quando a linha ou a palavra muda.
    val active by remember(lines) {
        derivedStateOf { lastAtOrBefore(lines.size, position.longValue + 150) { lines[it].timeMs } }
    }
    val activeWord by remember(lines, wordMode) {
        derivedStateOf {
            val i = active
            val words = if (wordMode && i >= 0) lines[i].words else emptyList()
            if (words.isEmpty()) -1 else lastAtOrBefore(words.size, position.longValue + 60) { words[it].timeMs }
        }
    }
    val state = rememberLazyListState()
    val userDragging by state.interactionSource.collectIsDraggedAsState()
    var lastTouch by remember { mutableLongStateOf(0L) }
    LaunchedEffect(userDragging) { if (userDragging) lastTouch = System.currentTimeMillis() }

    val fontSp = cfg.textSize.sp
    BoxWithConstraints(modifier) {
        // Só rola sozinho quando a linha muda e a pessoa não está mexendo — nada de "letra voltando".
        // Com o espaço no topo, o item "primeiro" fica a ~38% da altura.
        LaunchedEffect(active) {
            if (active < 0 || userDragging || System.currentTimeMillis() - lastTouch < 3000) return@LaunchedEffect
            // Subida macia: desliza só a distância até a linha nova, com aceleração e freio suaves.
            val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active }
            if (item != null) {
                state.animateScrollBy(item.offset.toFloat(), tween(durationMillis = 620, easing = FastOutSlowInEasing))
            } else {
                state.scrollToItem(active)
            }
        }
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().fadeEdges(),
            contentPadding = PaddingValues(top = maxHeight * 0.38f, bottom = maxHeight * 0.5f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(lines) { i, line ->
                val isActive = i == active
                val color by animateColorAsState(
                    OndaColors.Text.copy(alpha = if (isActive) 1f else if (i < active) 0.38f else 0.5f),
                    animationSpec = androidx.compose.animation.core.tween(260),
                    label = "c",
                )
                // Só a linha atual lê a palavra atual: as outras não recompõem a cada palavra.
                val karaoke = isActive && wordMode && line.words.isNotEmpty()
                val word = if (karaoke) activeWord else -1
                val text = remember(line, karaoke, word, cfg.glow) {
                    if (!karaoke) {
                        AnnotatedString(line.text)
                    } else buildAnnotatedString {
                        line.words.forEachIndexed { w, part ->
                            val style = when {
                                w < word -> SpanStyle(color = OndaColors.Text)
                                w == word -> SpanStyle(
                                    color = OndaColors.Accent,
                                    shadow = if (cfg.glow) Shadow(OndaColors.Accent.copy(alpha = 0.55f), Offset.Zero, 22f) else null,
                                )
                                else -> SpanStyle(color = OndaColors.Text.copy(alpha = 0.42f))
                            }
                            withStyle(style) { append(part.text) }
                        }
                    }
                }
                // A linha que está tocando cresce (como no Spotify). O crescimento é feito por
                // graphicsLayer — só redesenha, sem medir o texto de novo a cada quadro — e a
                // linha é medida um pouco mais estreita para, já crescida, caber na largura.
                val grow by animateFloatAsState(
                    if (isActive) 1f else 0f,
                    spring(dampingRatio = 0.82f, stiffness = 320f),
                    label = "grow",
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            Playback.seekTo(line.timeMs)
                            lastTouch = 0L
                        }
                        // Espaço fixo: mudar o tamanho da linha enquanto a lista rola deixava a subida travada.
                        .padding(vertical = 10.dp),
                ) {
                    Text(
                        text,
                        style = OndaType.Title.copy(
                            fontSize = fontSp.sp,
                            lineHeight = (fontSp * 1.34f).sp,
                            letterSpacing = (-0.01).em,
                            color = color,
                            fontWeight = FontWeight.Bold,
                            // Linha atual brilha de leve mesmo sem tempo por palavra.
                            shadow = if (isActive && cfg.glow && !karaoke) Shadow(OndaColors.Text.copy(alpha = 0.35f), Offset.Zero, 18f) else null,
                        ),
                        modifier = Modifier
                            .fillMaxWidth(1f / ActiveLyricScale)
                            .graphicsLayer {
                                val sc = 1f + (ActiveLyricScale - 1f) * grow
                                scaleX = sc
                                scaleY = sc
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            },
                    )
                }
            }
        }
    }
}

/** Busca binária: último índice com tempo ≤ t (as linhas e palavras já vêm em ordem). */
private inline fun lastAtOrBefore(size: Int, t: Long, time: (Int) -> Long): Int {
    var lo = 0
    var hi = size - 1
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (time(mid) <= t) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

@Composable
private fun NoLyrics(
    cfg: LyricsConfig,
    network: Boolean,
    canAuthorize: Boolean,
    onAllowOnline: () -> Unit,
    onPickFile: () -> Unit,
    onPickFolder: () -> Unit,
) {
    val askOnline = cfg.useOnline && !network
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text("Sem letra para esta música", style = OndaType.CardTitle, textAlign = TextAlign.Center)
        Text(
            when {
                askOnline -> "O Onda pode buscar a letra online, no LRCLIB. Para isso, permita o acesso à rede — só as letras usam a internet."
                cfg.useOnline -> "Não achamos a letra no aparelho nem online. Coloque um .lrc com o mesmo nome ao lado da música, ou escolha o arquivo."
                canAuthorize -> "O Onda procura um .lrc com o mesmo nome ao lado da música e a letra embutida no arquivo. " +
                    "Para ler os .lrc, autorize a pasta das suas músicas uma vez."
                else -> "Coloque um .lrc com o mesmo nome ao lado da música, ou escolha o arquivo."
            },
            style = OndaType.Small.copy(color = Color(0xCCFFFFFF)),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (askOnline) PillButton("Permitir busca online", null, onAllowOnline, background = OndaColors.Accent, content = OndaColors.AccentInk, height = 46.dp)
            if (canAuthorize) PillButton(
                "Autorizar pasta de músicas", null, onPickFolder,
                background = if (askOnline) Color(0x26FFFFFF) else OndaColors.Text,
                content = if (askOnline) OndaColors.Text else OndaColors.Bg,
                height = 46.dp,
            )
            PillButton("Escolher arquivo .lrc", null, onPickFile, background = Color(0x26FFFFFF), content = OndaColors.Text, height = 46.dp)
        }
    }
}

@Composable
private fun NoOnlineLyrics(onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text("Sem letra para esta música", style = OndaType.CardTitle, textAlign = TextAlign.Center)
        Text(
            "O Onda procura letras sincronizadas no LRCLIB, uma base aberta. Nem toda música online tem letra lá.",
            style = OndaType.Small.copy(color = Color(0xCCFFFFFF)),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        PillButton("Procurar de novo", null, onRetry, Modifier.padding(top = 18.dp), background = Color(0x26FFFFFF), content = OndaColors.Text, height = 46.dp)
    }
}

/** Quanto a linha que está tocando cresce em relação às outras. */
private const val ActiveLyricScale = 1.16f

/** Some suavemente nas bordas de cima e de baixo. */
fun Modifier.fadeEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.85f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
