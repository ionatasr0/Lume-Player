package com.interbus.ondaplayer.ui


import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.unit.em
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.interbus.ondaplayer.lyrics.LyricLine
import com.interbus.ondaplayer.lyrics.LyricRow
import com.interbus.ondaplayer.lyrics.LyricRows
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
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.LyricsConfig
import com.interbus.ondaplayer.data.Connectivity
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.lyrics.Lyrics
import com.interbus.ondaplayer.lyrics.LYRICS_SHIFT_STEP_MS
import com.interbus.ondaplayer.lyrics.LyricsChoice
import com.interbus.ondaplayer.lyrics.LyricsOrigin
import com.interbus.ondaplayer.lyrics.shiftLabel
import com.interbus.ondaplayer.lyrics.LyricsRepository
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Letras no player. Sincronizadas acompanham a música (palavra por palavra quando a letra
 * tiver esse tempo e o ajuste estiver ligado); tocar numa linha pula para ela.
 * Tudo segue Ajustes › Letras.
 */
@Composable
fun LyricsPanel(track: Track?, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Tela ligada enquanto as letras estão à vista: ao sair das letras (ou do player),
    // a tela volta a apagar no tempo normal do sistema.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val cfg by OndaSettings.lyrics.collectAsState()
    val network by OndaSettings.network.collectAsState()
    // Modo avião ligou/desligou, Wi-Fi caiu ou voltou: online ↔ arquivo.
    val hasInternet by Connectivity.online.collectAsState()
    var reload by remember { mutableIntStateOf(0) }
    // Mudou a música, de onde buscar, a permissão de rede ou a internet: busca de novo.
    val loadKey = listOf(track?.id, cfg.sourcesKey, network, hasInternet)
    var loading by remember(loadKey) { mutableStateOf(true) }
    var lyrics by remember(loadKey) { mutableStateOf<Lyrics?>(track?.let { LyricsRepository.peek(it.id) }) }
    LaunchedEffect(loadKey, reload) {
        if (track == null) { loading = false; return@LaunchedEffect }
        loading = true
        lyrics = LyricsRepository.load(context, track, force = reload > 0)
        loading = false
    }
    // A busca online passou de ~4 s e a tela ficou com a do arquivo: quando a online chega, troca.
    LaunchedEffect(track?.id) {
        val id = track?.id ?: return@LaunchedEffect
        LyricsRepository.arrived.collect { arrivedId ->
            if (arrivedId == id) LyricsRepository.peek(id)?.let { lyrics = it }
        }
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Letra escolhida à mão para esta música (vale acima da online e do arquivo da música).
    val hasManual = remember(track?.id, reload) { track != null && LyricsRepository.hasManual(context, track.id) }
    val choice = remember(track?.id, reload) { track?.let { LyricsRepository.choice(context, it.id) } ?: LyricsChoice.Auto }
    val shift = remember(track?.id, reload) { track?.let { LyricsRepository.shift(it.id) } ?: 0L }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && track != null) scope.launch {
            if (LyricsRepository.setManual(context, track.id, uri)) {
                reload++
            } else {
                android.widget.Toast.makeText(context, "Esse arquivo não parece uma letra (.lrc, .ttml ou texto)", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            LyricsRepository.grantFolder(context, uri)
            reload++
        }
    }

    val l = lyrics
    // Pergunta uma vez, só quando buscar online pode melhorar o que está na tela.
    val asked by OndaSettings.onlineAsked.collectAsState()
    var later by rememberSaveable { mutableStateOf(false) }
    val couldImprove = l == null || LyricsRepository.rank(l, cfg) < LyricsRepository.bestRank(cfg)
    if (track != null && !loading && cfg.useOnline && !network && !asked && !later && couldImprove) {
        AlertDialog(
            onDismissRequest = { later = true },
            containerColor = DarkColors.Surface2,
            title = { Text("Letras animadas online?", style = PlayerType.CardTitle) },
            text = {
                Text(
                    "O Lume pode buscar letras animadas na internet (Better Lyrics e LRCLIB) sempre que possível, enviando o nome da música, artista, álbum e duração. Dá para mudar em Ajustes › Rede e privacidade.",
                    style = PlayerType.Small.copy(color = PlayerInk.on(0.8f)),
                )
            },
            confirmButton = { TextButton(onClick = { OndaSettings.answerOnlineLyrics(true) }) { Text("Sempre permitir", color = DarkColors.Accent) } },
            dismissButton = { TextButton(onClick = { OndaSettings.answerOnlineLyrics(false) }) { Text("Não, só as locais", color = DarkColors.Text) } },
        )
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            l == null && loading -> CircularProgressIndicator(color = DarkColors.Text.copy(alpha = 0.6f), strokeWidth = 2.dp)
            l == null -> NoLyrics(
                cfg = cfg,
                network = network,
                canAuthorize = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                onAllowOnline = { OndaSettings.setNetworkAllowed(true) },
                onPickFile = { pickFile.launch(arrayOf("*/*")) },
                onPickFolder = { pickFolder.launch(null) },
            )
            l.isSynced && cfg.synced -> SyncedLyrics(l, isPlaying, cfg, Modifier.fillMaxSize()) {
                // Letra automática: selinho miúdo no fim. As do arquivo já têm o selo no topo.
                if (l.origin == LyricsOrigin.Online) SourceFooter(l, Modifier.padding(top = 24.dp))
            }
            else -> Column(Modifier.fillMaxSize().fadeEdges().verticalScroll(rememberScrollState()).padding(vertical = 40.dp)) {
                Text(
                    l.plain,
                    style = PlayerType.Title.copy(
                        fontSize = (cfg.textSize.sp - 2f).sp,
                        lineHeight = ((cfg.textSize.sp - 2f) * 1.45f).sp,
                        color = DarkColors.Text.copy(alpha = 0.92f),
                    ),
                )
                SourceFooter(l, Modifier.padding(top = 20.dp))
            }
        }
        if (l != null && track != null) LyricsMenu(
            origin = l.origin,
            canShift = l.isSynced && cfg.synced,
            choice = choice,
            hasManual = hasManual,
            shift = shift,
            hasTrackLyrics = { LyricsRepository.hasTrackLyrics(context, track) },
            onChoice = { c -> LyricsRepository.setChoice(context, track.id, c); reload++ },
            onPickFile = { pickFile.launch(arrayOf("*/*")) },
            onClearFile = { LyricsRepository.clearManual(context, track.id); reload++ },
            onShift = { ms -> LyricsRepository.setShift(context, track.id, ms); reload++ },
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp),
        )
    }
}

/** Crédito no fim da letra. Letra automática: bem pequeno, "Letra automática · LRCLIB (online)". */
@Composable
private fun SourceFooter(l: Lyrics, modifier: Modifier = Modifier) {
    val online = l.origin == LyricsOrigin.Online
    Text(
        if (online) "${l.origin.label} · ${l.source}" else l.source,
        style = PlayerType.Tiny.copy(
            color = PlayerInk.on(if (online) 0.45f else 0.6f),
            fontSize = PlayerType.Tiny.fontSize * (if (online) 0.85f else 1f),
        ),
        modifier = modifier,
    )
}

/**
 * Canto da tela de letras. Da faixa / arquivo escolhido: selo com a origem. Letra automática:
 * só um "⋯" discreto (o selo dela fica no fim da letra). Tocar abre o menu: qual letra usar,
 * escolher um .lrc e ajustar a sincronia.
 */
@Composable
private fun LyricsMenu(
    origin: LyricsOrigin,
    canShift: Boolean,
    choice: LyricsChoice,
    hasManual: Boolean,
    shift: Long,
    hasTrackLyrics: suspend () -> Boolean,
    onChoice: (LyricsChoice) -> Unit,
    onPickFile: () -> Unit,
    onClearFile: () -> Unit,
    onShift: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var hasTrack by remember { mutableStateOf(choice == LyricsChoice.Track) }
    LaunchedEffect(open) { if (open) hasTrack = hasTrackLyrics() }
    val online = origin == LyricsOrigin.Online
    Box(modifier) {
        Text(
            if (online) "⋯" else "${origin.label} ▾",
            style = PlayerType.Tiny.copy(color = PlayerInk.on(if (online) 0.6f else 0.75f)),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(DarkColors.Text.copy(alpha = if (online) 0.06f else 0.10f))
                .clickable(onClickLabel = "Opções da letra") { open = true }
                .semantics { contentDescription = "Letra: ${origin.label}. Tocar para escolher a letra ou ajustar a sincronia" }
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        OndaMenu(open, { open = false }, MenuLook.player) {
            OndaMenuLabel("Qual letra")
            val options = buildList {
                add(LyricsChoice.Auto)
                if (hasTrack) add(LyricsChoice.Track)
                if (hasManual) add(LyricsChoice.Chosen)
            }
            OndaMenuChoices(options.map { it.label }, options.indexOf(choice)) { i ->
                open = false
                if (options[i] != choice) onChoice(options[i])
            }
            OndaMenuItem("Escolher arquivo .lrc…", null, { open = false; onPickFile() })
            if (hasManual) OndaMenuItem("Remover arquivo escolhido", null, { open = false; onClearFile() }, danger = true)
            if (canShift) {
                OndaMenuDivider()
                OndaMenuLabel("Sincronia · ${shiftLabel(shift)}")
                // Fica aberto: dá para tocar várias vezes até acertar.
                OndaMenuSegments(listOf("Mais cedo", "Mais tarde"), -1) { i ->
                    onShift(shift + if (i == 0) -LYRICS_SHIFT_STEP_MS else LYRICS_SHIFT_STEP_MS)
                }
                if (shift != 0L) OndaMenuItem("Zerar sincronia", null, { onShift(0L) })
            }
        }
    }
}

@Composable
private fun SyncedLyrics(l: Lyrics, isPlaying: Boolean, cfg: LyricsConfig, modifier: Modifier, footer: @Composable () -> Unit = {}) {
    val wordMode = cfg.wordByWord && l.hasWordTiming
    // Palavra por palavra ou numa pausa: relógio a cada quadro (preenchimento liso). Senão, a cada 120 ms.
    var inPause by remember(l) { mutableStateOf(false) }
    val position = rememberLyricsClock(isPlaying, perFrame = wordMode || inPause)
    // Brilho que acompanha a intensidade da música (só palavra por palavra, tocando, com o brilho ligado).
    val intensity = rememberLyricsIntensity(Playback.now?.id, enabled = wordMode && isPlaying && cfg.glow)
    // Versos e pausas: quando a voz para, o verso apaga e a bolinha conta o tempo até o próximo.
    val rows = remember(l) { LyricRows.build(l.synced) }
    // A posição só é lida dentro do derivedStateOf: a tela só recompõe quando a linha ou a palavra muda.
    val active by remember(rows) {
        derivedStateOf { lastAtOrBefore(rows.size, position.value + 150) { rows[it].timeMs } }
    }
    LaunchedEffect(active, rows) { inPause = rows.getOrNull(active) is LyricRow.Pause }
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
            itemsIndexed(rows) { i, row ->
                val isActive = i == active
                // Sem blur: a hierarquia vem só da transparência, que cai com a distância da linha atual.
                // Mais leve para a bateria e igual em todos os aparelhos.
                val dist = if (active < 0) 0 else kotlin.math.abs(i - active)
                val alpha = when {
                    isActive -> 1f
                    else -> (0.62f - 0.09f * (dist - 1)).coerceAtLeast(0.22f) * (if (i < active) 0.85f else 1f)
                }
                val seek = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        Playback.seekTo(row.timeMs)
                        lastTouch = 0L
                    }
                if (row is LyricRow.Pause) {
                    PauseDot(row, isActive, position, seek.fillMaxWidth().padding(vertical = 10.dp))
                    return@itemsIndexed
                }
                val verse = row as LyricRow.Verse
                val line = verse.line
                val color by animateColorAsState(
                    DarkColors.Text.copy(alpha = alpha),
                    animationSpec = androidx.compose.animation.core.tween(260),
                    label = "c",
                )
                // Só a linha atual lê a palavra atual: as outras não recompõem a cada palavra.
                val karaoke = isActive && wordMode && line.words.isNotEmpty()
                val lineStyle = PlayerType.Title.copy(
                    fontSize = fontSp.sp,
                    lineHeight = (fontSp * 1.34f).sp,
                    letterSpacing = (-0.01).em,
                    color = color,
                    fontWeight = FontWeight.Bold,
                    shadow = null,
                )
                // O verso que está tocando cresce; os outros ficam um pouco menores (a partir da esquerda).
                val scale by androidx.compose.animation.core.animateFloatAsState(
                    if (isActive || active < 0) 1f else 0.88f,
                    androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 380f),
                    label = "lineScale",
                )
                val lineModifier = Modifier.fillMaxWidth()
                // Voz de fundo: menor e mais apagada, logo abaixo do verso.
                val bgStyle = lineStyle.copy(
                    fontSize = (fontSp * 0.68f).sp,
                    lineHeight = (fontSp * 0.92f).sp,
                    color = color.copy(alpha = color.alpha * 0.75f),
                    shadow = null,
                )
                val grow = Modifier.graphicsLayer {
                    scaleX = scale; scaleY = scale
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                }
                Column(grow.then(seek).fillMaxWidth().padding(vertical = 6.dp)) {
                    if (karaoke) {
                        val until = verse.endMs.takeIf { it >= 0 }
                            ?: (rows.getOrNull(i + 1)?.timeMs ?: (line.timeMs + 5_000L))
                        KaraokeLine(line, until, position, lineStyle, cfg.glow, lineModifier, intensity)
                    } else {
                        Text(line.text, style = lineStyle, modifier = lineModifier)
                    }
                    if (line.background.isNotEmpty()) {
                        val bgModifier = lineModifier.padding(top = 4.dp)
                        // Voz de fundo que ainda está cantando quando o verso principal já passou:
                        // continua acesa (e andando, no palavra por palavra) até acabar.
                        // Só os versos com voz de fundo leem o relógio aqui, e só recompõem ao entrar/sair.
                        val bgStart = line.background.first().timeMs
                        val bgEnd = line.background.last().endMs.takeIf { it >= 0 } ?: verse.endMs
                        val bgLive by remember(line, bgEnd) {
                            derivedStateOf { bgEnd >= 0 && position.value + 150 in bgStart until bgEnd }
                        }
                        val bgOverhang = bgLive && i < active
                        if ((isActive || bgOverhang) && wordMode) {
                            val bg = remember(line) { LyricLine(line.background.first().timeMs, line.backgroundText, line.background) }
                            val style = if (bgOverhang) bgStyle.copy(color = DarkColors.Text.copy(alpha = 0.75f)) else bgStyle
                            KaraokeLine(bg, bgEnd, position, style, false, bgModifier)
                        } else {
                            val style = if (bgOverhang) bgStyle.copy(color = DarkColors.Text.copy(alpha = 0.75f)) else bgStyle
                            Text(line.backgroundText, style = style, modifier = bgModifier)
                        }
                    }
                }
            }
            item(key = "fim") { footer() }
        }
    }
}

/** Bolinha da pausa: o anel se completa exatamente até a voz voltar. */
@Composable
private fun PauseDot(pause: LyricRow.Pause, isActive: Boolean, clock: State<Long>, modifier: Modifier) {
    val accent = DarkColors.Accent
    val faint = DarkColors.Text.copy(alpha = if (isActive) 0.22f else 0.14f)
    Box(modifier) {
        Canvas(Modifier.size(28.dp)) {
            val stroke = 3.dp.toPx()
            val radius = (size.minDimension - stroke) / 2f
            drawCircle(faint, radius, style = Stroke(stroke))
            if (!isActive) return@Canvas
            // Lido só no desenho: a lista não recompõe a cada quadro.
            val p = ((clock.value - pause.timeMs).toFloat() / (pause.endMs - pause.timeMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
            drawArc(accent, -90f, 360f * p, useCenter = false, topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(radius * 2f, radius * 2f), style = Stroke(stroke, cap = StrokeCap.Round))
            drawCircle(accent, radius * 0.42f)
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
        Text("Sem letra para esta música", style = PlayerType.CardTitle, textAlign = TextAlign.Center)
        Text(
            when {
                askOnline -> "O Lume pode buscar a letra online (Better Lyrics e LRCLIB). Para isso, permita o acesso à rede — só as letras usam a internet."
                cfg.useOnline -> "Não achamos a letra no aparelho nem online. Coloque um .lrc com o mesmo nome ao lado da música, ou escolha o arquivo."
                canAuthorize -> "O Lume procura um .lrc com o mesmo nome ao lado da música e a letra embutida no arquivo. " +
                    "Para ler os .lrc, autorize a pasta das suas músicas uma vez."
                else -> "Coloque um .lrc com o mesmo nome ao lado da música, ou escolha o arquivo."
            },
            style = PlayerType.Small.copy(color = PlayerInk.on(0.8f)),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (askOnline) PillButton("Permitir busca online", null, onAllowOnline, background = DarkColors.Accent, content = DarkColors.AccentInk, height = 46.dp)
            if (canAuthorize) PillButton(
                "Autorizar pasta de músicas", null, onPickFolder,
                background = if (askOnline) PlayerInk.on(0.15f) else DarkColors.Text,
                content = if (askOnline) DarkColors.Text else DarkColors.Bg,
                height = 46.dp,
            )
            PillButton("Escolher arquivo .lrc", null, onPickFile, background = PlayerInk.on(0.15f), content = DarkColors.Text, height = 46.dp)
        }
    }
}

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
