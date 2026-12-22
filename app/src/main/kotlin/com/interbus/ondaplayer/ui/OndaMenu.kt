package com.interbus.ondaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Mini menus do Onda: cartão arredondado grudado no botão que abriu, ícone no destaque do tema em
 * cada item, ações rápidas em blocos no topo e escolhas (ordenar, timer, grade) dentro do próprio
 * menu. As cores vêm do tema ativo: [MenuLook.app] nas telas e [MenuLook.player] no player.
 */
class MenuLook(
    val surface: Color,
    val tile: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    /** Ícones e textos de destaque sobre o cartão. */
    val icon: Color,
    /** Preenchimento do escolhido e a tinta sobre ele. */
    val accent: Color,
    val accentInk: Color,
    val body: TextStyle,
    val small: TextStyle,
    /** Contorno do cartão: na interface nova escura, o tom mais claro do cartão já o separa do fundo. */
    val outline: Boolean = true,
) {
    companion object {
        private val darkFlat: Boolean get() = OndaShapes.flat && !OndaColors.isLight
        val app: MenuLook
            get() = MenuLook(
                // No Glass, menu quase sólido: vidro fumê, mas o texto de trás não atrapalha a leitura.
                surface = if (OndaColors.isGlass) OndaColors.Solid.copy(alpha = 0.95f) else if (darkFlat) OndaColors.Surface2 else OndaColors.Surface,
                tile = if (darkFlat) OndaColors.Surface3 else OndaColors.Surface2,
                outline = !darkFlat,
                line = OndaColors.Text.copy(alpha = 0.10f), text = OndaColors.Text, muted = OndaColors.Muted,
                icon = OndaColors.AccentOnBg, accent = OndaColors.Accent, accentInk = OndaColors.AccentInk,
                body = OndaType.Body, small = OndaType.Tiny,
            )
        val player: MenuLook
            get() = MenuLook(
                surface = if (OndaShapes.flat) DarkColors.Surface2 else DarkColors.Surface,
                tile = if (OndaShapes.flat) DarkColors.Surface3 else DarkColors.Surface2,
                outline = !OndaShapes.flat,
                line = DarkColors.Text.copy(alpha = 0.10f), text = DarkColors.Text, muted = DarkColors.Muted,
                icon = DarkColors.AccentOnBg, accent = DarkColors.Accent, accentInk = DarkColors.AccentInk,
                body = PlayerType.Body, small = PlayerType.Tiny,
            )
    }
}

private val LocalMenuLook = staticCompositionLocalOf { MenuLook.app }

@Composable
fun OndaMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    look: MenuLook = MenuLook.app,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = newCorner(OndaShapes.card, 24.dp),
        containerColor = look.surface,
        tonalElevation = 0.dp,
        // Sem sombra: o popup do Material desenha a sombra dentro da própria janela e ela vira uma faixa
        // escura retangular embaixo do menu (tema escuro, sobre capa). A borda fina já separa o cartão.
        shadowElevation = 0.dp,
        border = if (look.outline) BorderStroke(1.dp, look.line) else null,
        modifier = Modifier.widthIn(min = 236.dp, max = 300.dp),
    ) {
        CompositionLocalProvider(LocalMenuLook provides look) {
            Column(Modifier.padding(horizontal = 6.dp)) { content() }
        }
    }
}

/** Uma linha do menu: ícone no destaque, texto e, se tiver, um valor à direita. */
@Composable
fun OndaMenuItem(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    trailing: String? = null,
    danger: Boolean = false,
) {
    val l = LocalMenuLook.current
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(newCorner(OndaShapes.control, 14.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (danger) Color(0xFFE5675A) else if (OndaShapes.flat) l.muted else l.icon)
            Spacer(Modifier.width(12.dp))
        }
        Text(
            label, style = l.body.copy(fontSize = 13.5.sp, color = l.text),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = l.body.copy(fontSize = 12.5.sp, color = l.icon), maxLines = 1, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

class MenuTile(val label: String, val icon: ImageVector, val onClick: () -> Unit, val on: Boolean = false)

/** Ações rápidas lado a lado no topo do menu (A seguir, Fila, Favoritar). */
@Composable
fun OndaMenuTiles(tiles: List<MenuTile>) {
    val l = LocalMenuLook.current
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tiles.forEach { t ->
            Column(
                Modifier.weight(1f).height(62.dp).clip(newCorner(OndaShapes.control, 18.dp)).background(l.tile)
                    .clickable(role = Role.Button, onClick = t.onClick),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Interface nova: destaque só no que está ligado (a favorita).
                Icon(t.icon, null, Modifier.size(20.dp), tint = if (OndaShapes.flat && !t.on) l.text else l.icon)
                Text(t.label, style = l.small.copy(fontSize = 11.sp, color = l.text), maxLines = 1, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
    OndaMenuDivider()
}

@Composable
fun OndaMenuDivider() {
    val l = LocalMenuLook.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).height(1.dp).background(l.line))
}

/** Título miúdo de um grupo (Mostrar, Tamanho da grade…). */
@Composable
fun OndaMenuLabel(text: String) {
    val l = LocalMenuLook.current
    Text(text, style = l.small.copy(color = l.muted), modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp))
}

/** Escolha única em cápsula (o escolhido fica no destaque do tema). */
@Composable
fun OndaMenuSegments(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val l = LocalMenuLook.current
    Row(
        Modifier.fillMaxWidth().clip(newCorner(OndaShapes.segment, 25.dp)).background(l.tile).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            val bg by animateColorAsState(if (on) l.accent else Color.Transparent, label = "seg")
            Box(
                Modifier.weight(1f).height(44.dp).clip(newCorner(OndaShapes.segmentItem, 22.dp)).background(bg)
                    .clickable(role = Role.RadioButton) { onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(o, style = l.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = if (on) l.accentInk else l.text), maxLines = 1)
            }
        }
    }
}

/** Lista de opções com ✓ no escolhido (ordenar). */
@Composable
fun OndaMenuChoices(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val l = LocalMenuLook.current
    Column(
        Modifier.fillMaxWidth().clip(newCorner(OndaShapes.segment, 18.dp)).background(l.tile).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(newCorner(OndaShapes.segmentItem, 14.dp))
                    .background(if (on) l.accent else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onPick(i) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(o, style = l.body.copy(fontSize = 13.sp, color = if (on) l.accentInk else l.text), maxLines = 1, modifier = Modifier.weight(1f))
                if (on) Icon(OndaIcons.Check, null, Modifier.size(16.dp), tint = l.accentInk)
            }
        }
    }
}

/** Botões de grade com o desenho de quantos por linha (1×1 vira lista). */
@Composable
fun OndaMenuGrids(options: List<Int>, selected: Int, label: (Int) -> String = { "$it×$it" }, onPick: (Int) -> Unit) {
    val l = LocalMenuLook.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { n ->
            val on = n == selected
            Column(
                Modifier.weight(1f).height(74.dp).clip(newCorner(OndaShapes.control, 18.dp))
                    .border(2.dp, if (on) l.accent else Color.Transparent, newCorner(OndaShapes.control, 18.dp))
                    .background(l.tile)
                    .clickable(role = Role.RadioButton) { onPick(n) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                GridGlyph(n, if (on) l.accent else l.muted)
                Text(label(n), style = l.small.copy(fontSize = 11.sp, color = l.text), modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun GridGlyph(n: Int, color: Color) {
    Canvas(Modifier.size(26.dp)) {
        val gap = 2.dp.toPx()
        if (n == 1) {
            // Lista: três linhas.
            val h = (size.height - 2 * gap * 2) / 3
            repeat(3) { r ->
                drawRoundRect(color, Offset(0f, r * (h + gap * 2)), Size(size.width, h), CornerRadius(2.dp.toPx()))
            }
            return@Canvas
        }
        val s = (size.width - (n - 1) * gap) / n
        for (y in 0 until n) for (x in 0 until n) {
            drawRoundRect(color, Offset(x * (s + gap), y * (s + gap)), Size(s, s), CornerRadius(2.dp.toPx()))
        }
    }
}

/** Ícone de cada item conhecido dos menus de coleção (pasta, álbum, playlist…). */
fun menuIconFor(label: String): ImageVector? = when {
    label.startsWith("Pesquisar") -> OndaIcons.Search
    label.startsWith("Detalhes") || label.startsWith("Informações") -> OndaIcons.Info
    label == "Favoritar pasta" || label == "Favoritar playlist" -> OndaIcons.Star
    label == "Tirar dos favoritos" -> OndaIcons.StarFilled
    label == "Favoritar" -> OndaIcons.Heart
    label == "Remover das favoritas" -> OndaIcons.HeartFilled
    label.startsWith("Ir para o artista") -> OndaIcons.Person
    label.startsWith("Ir para o álbum") -> OndaIcons.Disc
    label.startsWith("Editar") || label.startsWith("Renomear") -> OndaIcons.Pencil
    label.startsWith("Apagar") || label.startsWith("Excluir") -> OndaIcons.Trash
    label.startsWith("Ocultar") -> OndaIcons.EyeOff
    label.startsWith("Remover") -> OndaIcons.Close
    label.contains("a seguir") -> OndaIcons.PlayNext
    label.contains("à fila") -> OndaIcons.AddQueue
    label.contains("playlist") -> OndaIcons.Plus
    else -> null
}

/** Um seletor "Ordenar" dentro do menu ⋯ de uma coleção. */
class MenuSort(
    val options: List<String>,
    val selected: Int,
    val descending: Boolean,
    val onDirection: (Boolean) -> Unit,
    val onPick: (Int) -> Unit,
)
