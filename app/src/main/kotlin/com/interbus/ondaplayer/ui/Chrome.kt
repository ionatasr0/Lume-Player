package com.interbus.ondaplayer.ui

import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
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
    OndaTab.Buscar -> OndaIcons.Search
    OndaTab.Biblioteca -> OndaIcons.Playlist
    OndaTab.Aparelho -> OndaIcons.Folder
}

/** Barra flutuante: a aba ativa mostra ícone + nome, as outras só o ícone. */
@Composable
fun GlassNavBar(tabs: List<OndaTab>, selected: OndaTab?, onSelect: (OndaTab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .shadow(24.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(32.dp))
            .background(OndaColors.Glass)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(32.dp))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Cada aba é um peso na linha: a ativa cresce para caber o nome. Uma mola rápida e sem
        // quique anima só o peso (layout barato), e o nome entra com um fade curto.
        tabs.forEach { tab ->
            val active = tab == selected
            val weight by animateFloatAsState(
                if (active) 2.3f else 1f,
                spring(dampingRatio = 1f, stiffness = 1600f),
                label = "tabWeight",
            )
            val labelAlpha by animateFloatAsState(if (active) 1f else 0f, tween(if (active) 140 else 60), label = "tabLabel")
            val bg by animateColorAsState(if (active) Color(0x1FFFFFFF) else Color.Transparent, tween(120), label = "tabBg")
            Row(
                Modifier
                    .weight(weight)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(bg)
                    .clickable(onClickLabel = tab.label, role = Role.Tab) { onSelect(tab) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(tab.icon(), tab.label, Modifier.size(22.dp), tint = if (active) OndaColors.Text else OndaColors.Soft)
                if (labelAlpha > 0.01f) {
                    Text(
                        tab.label, style = OndaType.Button, maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(start = 8.dp).graphicsLayer { alpha = labelAlpha },
                    )
                }
            }
        }
    }
}

/**
 * A mesma barra da vertical, de pé na lateral esquerda para o celular deitado: o mesmo vidro, a
 * aba ativa com o realce claro, ícone em branco e o nome logo abaixo; as outras só com o ícone.
 */
@Composable
fun GlassNavRail(tabs: List<OndaTab>, selected: OndaTab?, onSelect: (OndaTab) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .width(76.dp)
            .shadow(24.dp, RoundedCornerShape(38.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(38.dp))
            .background(OndaColors.Glass)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(38.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Como na barra de baixo: a ativa cresce para caber o nome, com a mesma mola rápida e sem
        // quique, e o nome entra com um fade curto.
        tabs.forEach { tab ->
            val active = tab == selected
            val height by animateDpAsState(
                if (active) 72.dp else 52.dp,
                spring(dampingRatio = 1f, stiffness = 1600f),
                label = "railHeight",
            )
            val labelAlpha by animateFloatAsState(if (active) 1f else 0f, tween(if (active) 140 else 60), label = "railLabel")
            val bg by animateColorAsState(if (active) Color(0x1FFFFFFF) else Color.Transparent, tween(120), label = "railBg")
            Column(
                Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(26.dp)).background(bg)
                    .clickable(onClickLabel = tab.label, role = Role.Tab) { onSelect(tab) },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(tab.icon(), tab.label, Modifier.size(22.dp), tint = if (active) OndaColors.Text else OndaColors.Soft)
                if (labelAlpha > 0.01f) {
                    Text(
                        tab.label, style = OndaType.Button.copy(fontSize = 11.sp), maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(top = 4.dp).graphicsLayer { alpha = labelAlpha },
                    )
                }
            }
        }
    }
}

@Composable
fun MiniPlayer(modifier: Modifier = Modifier, subtitle: String? = null) {
    val now = Playback.now ?: return
    val nav = LocalNav.current
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(now.trackKey, now.isPlaying, now.durationMs) {
        while (true) {
            progress = if (now.durationMs > 0) Playback.position().toFloat() / now.durationMs else 0f
            if (!now.isPlaying) break
            delay(500)
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xF2202020))
            .border(1.dp, OndaColors.Line, RoundedCornerShape(22.dp))
            .clickable(onClickLabel = "Abrir o player") { nav.openPlayer() },
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.animation.AnimatedContent(
                targetState = now,
                contentKey = { it.trackKey },
                transitionSpec = {
                    (fadeIn(tween(280)) + androidx.compose.animation.slideInHorizontally(tween(280)) { it / 10 }) togetherWith fadeOut(tween(140))
                },
                label = "mini",
                modifier = Modifier.weight(1f),
            ) { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(n.cover, Modifier.size(46.dp), RoundedCornerShape(14.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when {
                                subtitle != null -> subtitle
                                n.error != null -> "Erro ao tocar · toque para ver"
                                n.buffering && n.isOnline -> "Carregando…"
                                else -> n.artist
                            },
                            style = OndaType.Small.copy(color = if (n.error != null) OndaColors.Accent else OndaColors.Muted),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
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
        Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp).fillMaxWidth().height(2.dp).background(Color(0x1AFFFFFF)),
        ) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(2.dp).background(OndaColors.Accent))
        }
    }
}

@Composable
fun LogoMark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(OndaIcons.Wave, null, Modifier.size(30.dp), tint = OndaColors.Accent)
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
fun GlassCircle(icon: ImageVector, label: String, onClick: () -> Unit, size: androidx.compose.ui.unit.Dp = 44.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0x40000000))
            .border(1.dp, Color(0x1FFFFFFF), CircleShape)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = OndaColors.Text) }
}
