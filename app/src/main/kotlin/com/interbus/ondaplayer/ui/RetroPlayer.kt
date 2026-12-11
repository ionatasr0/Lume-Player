package com.interbus.ondaplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.engine.OndaEngine
import com.interbus.ondaplayer.playback.NowPlaying
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

/** Cores fixas do visual retrô (as mesmas do tema Retrô). */
internal object RetroInk {
    val Paper = Color(0xFFEFE4D0)
    val Toasted = Color(0xFFE3D3B8)
    val Espresso = Color(0xFF3A2A1F)
    val Rust = Color(0xFFA8431F)
    val Amber = Color(0xFFF2B84B)
    val Lcd = Color(0xFF2C1F17)
    val LcdEdge = Color(0xFF5A4433)
    val LcdOff = Color(0xFF5A4433)
    val Cream = Color(0xFFF6EEDD)
}

/** Rádio retrô com a ondinha do Onda no visor. Desenhado em vetor, sem arquivo de imagem. */
@Composable
fun RetroRadioIcon(modifier: Modifier = Modifier, body: Color = RetroInk.Espresso, window: Color = RetroInk.Amber, wave: Color = RetroInk.Espresso) {
    Canvas(modifier) {
        val k = size.minDimension / 96f
        fun o(x: Float, y: Float) = Offset(x * k, y * k)
        val stroke = 4f * k
        drawLine(body, o(66f, 28f), o(80f, 10f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(body, 4.5f * k, o(81f, 9f))
        drawRoundRect(body, o(12f, 26f), Size(72f * k, 58f * k), CornerRadius(11f * k))
        drawRoundRect(window, o(20f, 34f), Size(56f * k, 18f * k), CornerRadius(4f * k))
        val w = Path().apply {
            val pts = listOf(25f to 43f, 31f to 43f, 35f to 37f, 40f to 49f, 45f to 38f, 50f to 48f, 55f to 40f, 58f to 43f, 71f to 43f)
            moveTo(pts[0].first * k, pts[0].second * k)
            pts.drop(1).forEach { (x, y) -> lineTo(x * k, y * k) }
        }
        drawPath(w, wave, style = Stroke(width = 3f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(window.copy(alpha = 0.35f), 10f * k, o(35f, 68f))
        listOf(35f to 68f, 31f to 64f, 39f to 64f, 31f to 72f, 39f to 72f).forEach { (x, y) -> drawCircle(body, 1.7f * k, o(x, y)) }
        drawCircle(window, 5f * k, o(62f, 68f))
        drawCircle(window, 5f * k, o(74f, 68f))
    }
}

/** Capa com borda espresso e sombra deslocada, como um encarte. */
@Composable
fun RetroCover(albumId: Long, trackId: Long, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)) {
        Box(
            Modifier.fillMaxSize().padding(start = 9.dp, top = 9.dp)
                .clip(shape).background(RetroInk.Espresso),
        )
        Box(Modifier.fillMaxSize().padding(end = 9.dp, bottom = 9.dp)) {
            Cover(albumId, Modifier.fillMaxSize().border(3.dp, RetroInk.Espresso, shape), shape, trackId, large = true)
        }
    }
}

/**
 * Visor LCD: formato, VU que pulsa com a música e serve de barra de progresso (toque ou arraste
 * para ir a outro ponto), tempo corrido e o que falta.
 */
@Composable
fun RetroLcd(now: NowPlaying, track: Track?, modifier: Modifier = Modifier, compact: Boolean = false) {
    var position by remember { mutableLongStateOf(Playback.position()) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(now.id, now.isPlaying) {
        while (true) {
            if (seeking == null) position = Playback.position()
            if (!now.isPlaying) break
            delay(250)
        }
    }
    // Relógio dos quadros só para o VU dançar (só redesenha; nada é recomposto).
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(now.isPlaying) {
        while (now.isPlaying) withFrameNanos { frame = it }
    }
    val duration = now.durationMs.coerceAtLeast(1L)
    val shown = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f)
    val engine by OndaEngine.status.collectAsState()
    val format = when {
        track == null -> "ONDA FM"
        engine.active && track.format == "FLAC" -> {
            val r = engine.sampleRate
            val khz = if (r % 1000 == 0) "${r / 1000}" else "%.1f".format(r / 1000f).replace('.', ',')
            "FLAC ${engine.bitsPerSample}/$khz"
        }
        else -> track.format.uppercase()
    }
    val channels = if (engine.active && engine.channels == 1) "MONO" else "STEREO"
    val seed = now.id ?: now.title.hashCode().toLong()
    val heights = remember(seed) {
        var x = seed xor 0x5DEECE66DL
        FloatArray(30) {
            x = (x * 6364136223846793005L + 1442695040888963407L)
            0.35f + 0.65f * (abs((x ushr 33).toInt()) % 1000) / 1000f
        }
    }
    val label = PlayerType.Label.copy(color = RetroInk.Amber, fontSize = 11.sp)

    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(RetroInk.Lcd)
            .border(3.dp, RetroInk.LcdEdge, RoundedCornerShape(18.dp))
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 7.dp else 12.dp),
    ) {
        Row {
            Text(format, style = label, modifier = Modifier.weight(1f), maxLines = 1)
            Text(channels, style = label)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(if (compact) 34.dp else 46.dp).padding(vertical = if (compact) 4.dp else 6.dp)) {
            val w = constraints.maxWidth.toFloat()
            fun at(x: Float) = (x / w).coerceIn(0f, 1f)
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(duration) {
                        detectTapGestures { o ->
                            val ms = (at(o.x) * duration).toLong()
                            Playback.seekTo(ms); position = ms
                        }
                    }
                    .pointerInput(duration) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> seeking = at(o.x) },
                            onDragEnd = {
                                seeking?.let { val ms = (it * duration).toLong(); Playback.seekTo(ms); position = ms }
                                seeking = null
                            },
                            onDragCancel = { seeking = null },
                        ) { change, _ -> seeking = at(change.position.x) }
                    },
            ) {
                val n = heights.size
                val gap = size.width * 0.012f
                val bw = (size.width - gap * (n - 1)) / n
                val t = frame / 1_000_000_000.0
                for (i in 0 until n) {
                    val lit = (i + 0.5f) / n <= shown
                    val wiggle = if (now.isPlaying) 0.72f + 0.28f * sin(t * (4.0 + (i % 5) * 1.3) + i).toFloat() else 1f
                    val h = if (lit) size.height * heights[i] * wiggle else size.height * 0.22f
                    drawRoundRect(
                        if (lit) RetroInk.Amber else RetroInk.LcdOff,
                        Offset(i * (bw + gap), size.height - h),
                        Size(bw, h),
                        CornerRadius(bw * 0.25f),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                formatDuration((shown * duration).toLong()),
                style = PlayerType.Numbers.copy(color = RetroInk.Amber, fontSize = if (compact) 17.sp else 24.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
            Text(
                "-" + formatDuration(duration - (shown * duration).toLong()),
                style = PlayerType.Numbers.copy(color = RetroInk.Cream, fontSize = if (compact) 15.sp else 18.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/** Botão de tocar retrô: ferrugem, com a sombra "de plástico" embaixo. */
@Composable
fun RetroPlayButton(playing: Boolean, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(Modifier.padding(bottom = 6.dp)) {
        Box(Modifier.offset(y = 6.dp).matchSize(size).clip(RoundedCornerShape(50)).background(RetroInk.Espresso))
        CircleButton(
            if (playing) OndaIcons.Pause else OndaIcons.Play,
            if (playing) "Pausar" else "Tocar",
            onClick,
            size = size, iconSize = 30.dp, background = RetroInk.Rust, tint = RetroInk.Paper, border = false,
        )
    }
}

private fun Modifier.matchSize(s: androidx.compose.ui.unit.Dp): Modifier = this.then(Modifier.height(s).aspectRatio(1f))
