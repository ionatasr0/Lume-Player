@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.interbus.ondaplayer.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.OndaTab
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.delay

fun OndaTab.icon(): ImageVector = when (this) {
    OndaTab.Inicio -> OndaIcons.Home
    OndaTab.Pastas -> OndaIcons.Folder
    OndaTab.Albuns -> OndaIcons.Disc
    OndaTab.Artistas -> OndaIcons.Mic
    OndaTab.Playlists -> OndaIcons.Playlist
}

/**
 * Base fixa do app: ocupa a largura toda e fica colada embaixo. Leva o miniplayer (quando há
 * música) e as abas, cada uma com ícone e nome. A aba ativa fica no verde do Onda.
 */
@Composable
fun OndaDock(
    tabs: List<OndaTab>,
    selected: OndaTab?,
    showTabs: Boolean,
    showMini: Boolean,
    onSelect: (OndaTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        // Sem miniplayer, só um degradê curto para a lista sumir suave atrás das abas.
        if (!showMini && showTabs) {
            Box(Modifier.fillMaxWidth().height(28.dp).background(Brush.verticalGradient(0f to Color.Transparent, 1f to OndaColors.Dock)))
        }
        AnimatedVisibility(
            visible = showMini,
            enter = androidx.compose.animation.expandVertically(OndaMotion.soft()) + fadeIn(tween(220)),
            exit = androidx.compose.animation.shrinkVertically(tween(200)) + fadeOut(tween(140)),
        ) {
            // O miniplayer flutua: um cartão solto, com margem e sombra, sobre um degradê.
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to Color.Transparent, 1f to OndaColors.Bg.copy(alpha = 0.85f)))
                    .then(if (showTabs) Modifier else Modifier.navigationBarsPadding())
                    .then(SideInsets)
                    .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
            ) { MiniPlayer() }
        }
        if (showTabs) {
            Box(
                Modifier.fillMaxWidth().background(OndaColors.Dock).drawTopLine().navigationBarsPadding().then(SideInsets),
            ) { DockTabs(tabs, selected, onSelect) }
        }
    }
}

private fun Modifier.drawTopLine(): Modifier = this.drawBehind {
    drawLine(OndaColors.Line, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
}

/** As abas da base: todas do mesmo tamanho, ícone em cima e nome embaixo. */
@Composable
fun DockTabs(tabs: List<OndaTab>, selected: OndaTab?, onSelect: (OndaTab) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(62.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        tabs.forEach { tab ->
            val active = tab == selected
            val tint by animateColorAsState(if (active) OndaColors.AccentOnBg else OndaColors.Muted, tween(160), label = "tabTint")
            val lift by animateFloatAsState(if (active) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 900f), label = "tabLift")
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(onClickLabel = tab.label, role = Role.Tab) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(tab.icon(), null, Modifier.size(22.dp).graphicsLayer { translationY = -2.dp.toPx() * lift }, tint = tint)
                Text(
                    tab.label,
                    style = OndaType.Tiny.copy(
                        fontFamily = Sora,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = tint,
                    ),
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Miniplayer em faixa: a linha verde no topo é o progresso da música. */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, subtitle: String? = null) {
    val now = Playback.now ?: return
    val nav = LocalNav.current
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(now.id, now.isPlaying, now.durationMs) {
        while (true) {
            progress = if (now.durationMs > 0) Playback.position().toFloat() / now.durationMs else 0f
            if (!now.isPlaying) break
            delay(500)
        }
    }
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(OndaColors.Float)
            .border(1.dp, OndaColors.Line, shape)
            .clickable(onClickLabel = "Abrir o player") { nav.openPlayer() },
    ) {
        // Progresso: um fio na base do cartão.
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(OndaColors.Line)) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(OndaColors.Accent))
        }
        Row(Modifier.fillMaxHeight().padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.animation.AnimatedContent(
                targetState = now,
                contentKey = { it.id },
                transitionSpec = {
                    (fadeIn(tween(280)) + androidx.compose.animation.slideInHorizontally(tween(280)) { it / 10 }) togetherWith fadeOut(tween(140))
                },
                label = "mini",
                modifier = Modifier.weight(1f),
            ) { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(n.albumId, Modifier.size(44.dp), RoundedCornerShape(12.dp), n.id ?: 0L)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500, repeatDelayMillis = 1500, velocity = 40.dp))
                        Text(subtitle ?: n.artist, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            CircleButton(
                if (now.isPlaying) OndaIcons.Pause else OndaIcons.Play,
                if (now.isPlaying) "Pausar" else "Tocar",
                { Playback.toggle() },
                background = OndaColors.Text, tint = OndaColors.Bg, border = false, iconSize = 18.dp,
            )
            CircleButton(OndaIcons.Next, "Próxima", { Playback.next() }, background = Color.Transparent, border = false)
        }
    }
}

@Composable
fun LogoMark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (OndaColors.isRetro) RetroRadioIcon(Modifier.size(34.dp))
        else Icon(OndaIcons.Wave, null, Modifier.size(30.dp), tint = OndaColors.AccentOnBg)
        Spacer(Modifier.width(8.dp))
        Text("onda.", style = OndaType.Display.copy(fontSize = OndaType.Title.fontSize * 1.22f))
    }
}

@Composable
fun BackHeader(label: String?, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleButton(OndaIcons.Back, "Voltar", onBack)
        if (label != null) {
            Spacer(Modifier.width(12.dp))
            SectionLabel(label)
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun GlassCircle(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    background: Color = Color(0x40000000),
    line: Color = Color(0x1FFFFFFF),
    tint: Color = Color(0xFFF4F3EE),
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, line, CircleShape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = tint) }
}
