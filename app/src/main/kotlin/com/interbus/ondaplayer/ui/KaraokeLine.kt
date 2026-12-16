package com.interbus.ondaplayer.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.lyrics.LyricLine
import com.interbus.ondaplayer.playback.Playback

/**
 * Relógio da letra. Palavra por palavra: avança a cada quadro da tela, pedindo a posição
 * real ao player a cada 250 ms e andando sozinho entre uma consulta e outra (o preenchimento
 * fica liso). Linha por linha basta a cada 120 ms. Pausado, para.
 */
@Composable
fun rememberLyricsClock(isPlaying: Boolean, perFrame: Boolean): State<Long> {
    val pos = remember { mutableLongStateOf(Playback.position()) }
    LaunchedWhileStarted(isPlaying, perFrame, Playback.positionRevision) {
        pos.longValue = Playback.position()
        if (!isPlaying) return@LaunchedWhileStarted
        if (!perFrame) {
            while (true) {
                kotlinx.coroutines.delay(120)
                pos.longValue = Playback.position()
            }
        } else {
            val speed = Playback.controller?.playbackParameters?.speed ?: 1f
            var base = Playback.position()
            var baseAt = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    if (now - baseAt > 250_000_000L) {
                        base = Playback.position()
                        baseAt = now
                    }
                    pos.longValue = base + ((now - baseAt) / 1_000_000.0 * speed).toLong()
                }
            }
        }
    }
    return pos
}

/** Uma palavra na tela: pode juntar várias sílabas com tempo próprio ("Pa", "la", "vra"). */
private class WordUnit(val text: String, val starts: LongArray, val ends: IntArray, val endMs: Long) {
    val startMs: Long get() = starts.first()

    /** Quanto da palavra já foi cantado, 0..1, seguindo o tempo de cada sílaba. */
    fun progress(t: Long): Float {
        if (t <= startMs) return 0f
        if (t >= endMs) return 1f
        var k = starts.size - 1
        while (k > 0 && starts[k] > t) k--
        val partStart = starts[k]
        val partEnd = if (k + 1 < starts.size) starts[k + 1] else endMs
        val from = if (k == 0) 0 else ends[k - 1]
        val to = ends[k]
        val f = ((t - partStart).toFloat() / (partEnd - partStart).coerceAtLeast(1)).coerceIn(0f, 1f)
        return ((from + (to - from) * f) / text.length.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
}

/** Junta as partes com tempo em palavras visuais (separadas por espaço). */
private fun units(line: LyricLine, lineEnd: Long): List<WordUnit> {
    data class Part(val text: String, val time: Long, val stop: Long)
    val groups = mutableListOf<MutableList<Part>>()
    var current = mutableListOf<Part>()
    for (w in line.words) {
        val raw = w.text
        if (raw.isEmpty()) continue
        if (raw.first().isWhitespace() && current.isNotEmpty()) {
            groups += current
            current = mutableListOf()
        }
        val core = raw.trim()
        if (core.isNotEmpty()) current += Part(core, w.timeMs, w.endMs)
        if (raw.last().isWhitespace() && current.isNotEmpty()) {
            groups += current
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) groups += current
    return groups.mapIndexed { i, g ->
        val next = groups.getOrNull(i + 1)?.first()?.time ?: lineEnd
        // Palavra segurada demais (pausa grande antes da próxima) não preenche devagar para sempre.
        // Com o fim marcado na letra, vale ele (nota longa preenche até o fim).
        val marked = g.last().stop
        val guess = if (marked >= 0) marked else minOf(next, g.first().time + 2_500L)
        val end = guess.coerceAtLeast(g.last().time + 120L)
        var acc = 0
        val ends = IntArray(g.size) { j -> acc += g[j].text.length; acc }
        WordUnit(g.joinToString("") { it.text }, LongArray(g.size) { g[it].time }, ends, end)
    }
}

/**
 * Linha cantando, palavra por palavra: cada palavra se preenche da esquerda para a direita no
 * ritmo da voz (sílaba por sílaba quando a letra tem), sobe um pouco enquanto é cantada, ganha
 * um brilho verde e assenta em branco quando termina. Tudo isso só redesenha: a posição é
 * lida dentro das camadas de desenho, nunca na composição.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaraokeLine(
    line: LyricLine,
    lineEnd: Long,
    clock: State<Long>,
    style: TextStyle,
    glow: Boolean,
    modifier: Modifier = Modifier,
) {
    val words = remember(line, lineEnd) { units(line, lineEnd) }
    val density = LocalDensity.current
    val space = with(density) { (style.fontSize * 0.27f).toDp() }
    val lift = with(density) { 3.dp.toPx() }
    val feather = with(density) { 14.dp.toPx() }
    val dim = style.copy(color = DarkColors.Text.copy(alpha = 0.40f), shadow = null)
    val bright = style.copy(color = DarkColors.Text, shadow = null)
    val glowStyle = style.copy(color = DarkColors.Accent, shadow = null)
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Retrô: em vez do brilho verde, um marca-texto âmbar que corre por trás da palavra.
    val retro = PlayerInk.retro
    val marker = RetroInk.Amber
    val padX = with(density) { 3.dp.toPx() }

    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(space)) {
        words.forEach { u ->
            Box(
                Modifier.graphicsLayer {
                    val t = clock.value
                    // Sobe ao começar e desce devagar depois de cantada.
                    val on = ((t - u.startMs) / 140f).coerceIn(0f, 1f) * (1f - ((t - u.endMs) / 420f).coerceIn(0f, 1f))
                    translationY = -lift * on
                },
            ) {
                if (retro) {
                    Box(
                        Modifier.matchParentSize().drawBehind {
                            val p = u.progress(clock.value)
                            if (p <= 0f) return@drawBehind
                            val h = size.height * 0.62f
                            drawRoundRect(
                                marker,
                                topLeft = androidx.compose.ui.geometry.Offset(-padX, size.height - h - size.height * 0.08f),
                                size = androidx.compose.ui.geometry.Size((size.width + padX * 2) * p, h),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(padX * 1.5f),
                            )
                        },
                    )
                }
                // Brilho verde atrás da palavra que está sendo cantada.
                if (glow && canBlur && !retro) {
                    Text(
                        u.text, style = glowStyle,
                        modifier = Modifier
                            .graphicsLayer {
                                val t = clock.value
                                val on = ((t - u.startMs) / 160f).coerceIn(0f, 1f) * (1f - ((t - u.endMs) / 520f).coerceIn(0f, 1f))
                                alpha = 0.85f * on
                            }
                            .blur(10.dp, BlurredEdgeTreatment.Unbounded),
                    )
                }
                Text(u.text, style = dim)
                Text(
                    u.text, style = bright,
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            val t = clock.value
                            val p = u.progress(t)
                            if (p <= 0f) return@drawWithContent
                            drawContent()
                            // Verde enquanto canta, clareando para branco depois.
                            val green = if (retro) 0f else 1f - ((t - u.endMs) / 450f).coerceIn(0f, 1f)
                            if (green > 0f) drawRect(DarkColors.Accent.copy(alpha = green), blendMode = BlendMode.SrcAtop)
                            if (p < 1f) {
                                val x = p * (size.width + feather)
                                drawRect(
                                    Brush.horizontalGradient(listOf(Color.White, Color.Transparent), startX = x - feather, endX = x),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        },
                )
            }
        }
    }
}
