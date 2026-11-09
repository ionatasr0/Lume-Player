package com.interbus.ondaplayer.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.lyrics.Lyrics
import com.interbus.ondaplayer.lyrics.LyricsRepository
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay

/** Letras no player: sincronizadas acompanham a música; tocar numa linha pula para ela. */
@Composable
fun LyricsPanel(track: Track?, isPlaying: Boolean, modifier: Modifier = Modifier, online: com.interbus.ondaplayer.online.OnlineTrack? = null) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val key: Any? = online?.videoId ?: track?.id
    var loading by remember(key) { mutableStateOf(true) }
    var lyrics by remember(key) {
        mutableStateOf<Lyrics?>(online?.let { LyricsRepository.peekOnline(it.videoId) } ?: track?.let { LyricsRepository.peek(it.id) })
    }
    LaunchedEffect(key, reload) {
        when {
            online != null -> {
                loading = true
                lyrics = LyricsRepository.loadOnline(online, force = reload > 0)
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
                canAuthorize = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
                onPickFile = { pickFile.launch(arrayOf("*/*")) },
                onPickFolder = { pickFolder.launch(null) },
            )
            l.isSynced -> SyncedLyrics(l, isPlaying, Modifier.fillMaxSize())
            else -> Column(Modifier.fillMaxSize().fadeEdges().verticalScroll(rememberScrollState()).padding(vertical = 40.dp)) {
                Text(
                    l.plain,
                    style = OndaType.Title.copy(fontSize = 22.sp, lineHeight = 32.sp, color = OndaColors.Text.copy(alpha = 0.92f)),
                )
                Text(l.source, style = OndaType.Tiny.copy(color = Color(0x99FFFFFF)), modifier = Modifier.padding(top = 20.dp))
            }
        }
    }
}

@Composable
private fun SyncedLyrics(l: Lyrics, isPlaying: Boolean, modifier: Modifier) {
    var position by remember { mutableLongStateOf(Playback.position()) }
    LaunchedEffect(isPlaying) {
        while (true) {
            position = Playback.position()
            if (!isPlaying) break
            delay(120)
        }
    }
    // Linhas vazias (pausas instrumentais) não aparecem: a linha anterior fica acesa até a próxima entrar.
    val lines = remember(l) { l.synced.filter { it.text.isNotBlank() } }
    val active = remember(position, lines) {
        var idx = -1
        for (i in lines.indices) { if (lines[i].timeMs <= position + 150) idx = i else break }
        idx
    }
    val state = rememberLazyListState()
    val userDragging by state.interactionSource.collectIsDraggedAsState()
    var lastTouch by remember { mutableLongStateOf(0L) }
    LaunchedEffect(userDragging) { if (userDragging) lastTouch = System.currentTimeMillis() }

    BoxWithConstraints(modifier) {
        // Só rola sozinho quando a linha muda e a pessoa não está mexendo — nada de "letra voltando".
        // Com o espaço no topo, o item "primeiro" fica a ~38% da altura.
        LaunchedEffect(active) {
            if (active < 0 || userDragging || System.currentTimeMillis() - lastTouch < 3000) return@LaunchedEffect
            val visible = state.layoutInfo.visibleItemsInfo.any { it.index == active }
            if (visible) state.animateScrollToItem(active) else state.scrollToItem(active)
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
                // A linha que está tocando cresce (como no Spotify). O crescimento é feito por
                // graphicsLayer — só redesenha, sem medir o texto de novo a cada quadro — e a
                // linha é medida um pouco mais estreita para, já crescida, caber na largura.
                val grow by animateFloatAsState(
                    if (isActive) 1f else 0f,
                    spring(dampingRatio = 0.82f, stiffness = 320f),
                    label = "grow",
                )
                val gap by animateDpAsState(if (isActive) 14.dp else 6.dp, spring(dampingRatio = 1f, stiffness = 380f), label = "gap")
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            Playback.seekTo(line.timeMs)
                            lastTouch = 0L
                        }
                        .padding(vertical = gap),
                ) {
                    Text(
                        line.text,
                        style = OndaType.Title.copy(fontSize = 24.sp, lineHeight = 32.sp, color = color, fontWeight = FontWeight.Bold),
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

@Composable
private fun NoLyrics(canAuthorize: Boolean, onPickFile: () -> Unit, onPickFolder: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text("Sem letra para esta música", style = OndaType.CardTitle, textAlign = TextAlign.Center)
        Text(
            if (canAuthorize) "O Onda procura um .lrc com o mesmo nome ao lado da música e a letra embutida no arquivo. " +
                "Para ler os .lrc, autorize a pasta das suas músicas uma vez."
            else "Coloque um .lrc com o mesmo nome ao lado da música, ou escolha o arquivo.",
            style = OndaType.Small.copy(color = Color(0xCCFFFFFF)),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (canAuthorize) PillButton("Autorizar pasta de músicas", null, onPickFolder, background = OndaColors.Text, content = OndaColors.Bg, height = 46.dp)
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
