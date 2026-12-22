@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.interbus.ondaplayer.ui

import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.Composable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
    OndaTab.Playlists -> OndaIcons.Playlist
    OndaTab.Labs -> OndaIcons.Flask
    OndaTab.Colecao -> OndaIcons.Disc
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
    position: androidx.compose.runtime.State<Float>? = null,
    compact: Boolean = false,
) {
    if (OndaShapes.flat && showTabs) {
        FlatDock(tabs, selected, showMini, onSelect, modifier, position)
        return
    }
    Column(modifier.fillMaxWidth().enterFromBottom(250L)) {
        // Sem miniplayer, só um degradê curto para a lista sumir suave atrás das abas.
        if (!showMini && showTabs) {
            Box(Modifier.fillMaxWidth().height(28.dp).background(Brush.verticalGradient(0f to Color.Transparent, 1f to OndaColors.Bg.copy(alpha = 0.85f))))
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
                    // Toque na margem, na sombra ou no canto arredondado do cartão não pode cair na lista atrás.
                    .consumeTouches()
                    .then(if (compact) Modifier else Modifier.background(Brush.verticalGradient(0f to Color.Transparent, 1f to OndaColors.Bg.copy(alpha = 0.85f))))
                    .then(if (showTabs) Modifier else Modifier.navigationBarsPadding())
                    .then(SideInsets)
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            ) { MiniPlayer() }
        }
        if (showTabs) {
            // Cápsula flutuante só com ícones + um botão redondo de busca ao lado.
            val nav = LocalNav.current
            Row(
                Modifier.fillMaxWidth()
                    // Espaços vazios da base (entre a cápsula e a busca, margens) não passam o toque para a lista.
                    .consumeTouches()
                    .background(
                        if (OndaColors.isGlass) Brush.verticalGradient(0f to OndaColors.Bg.copy(alpha = 0.55f), 1f to OndaColors.Bg.copy(alpha = 0.8f))
                        else androidx.compose.ui.graphics.SolidColor(OndaColors.Bg.copy(alpha = 0.85f)),
                    )
                    .navigationBarsPadding().then(SideInsets)
                    .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockTabs(tabs, selected, onSelect, Modifier.weight(1f), position, dropTarget = true)
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(56.dp).shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(RoundedCornerShape(22.dp)).background(OndaColors.Float).border(1.dp, OndaColors.Line, RoundedCornerShape(22.dp))
                        .clickable(onClickLabel = "Buscar", role = Role.Button) { nav.open(Route.Search) },
                    contentAlignment = Alignment.Center,
                ) { Icon(OndaIcons.Search, "Buscar", Modifier.size(24.dp), tint = OndaColors.Text) }
            }
        }
    }
}

/**
 * Base da interface nova: um bloco sólido, de ponta a ponta, com a faixa atual e as abas juntas.
 * Sem sombra, degradê ou transparência: nada da lista vaza por trás e é mais leve de desenhar.
 */
@Composable
private fun FlatDock(
    tabs: List<OndaTab>,
    selected: OndaTab?,
    showMini: Boolean,
    onSelect: (OndaTab) -> Unit,
    modifier: Modifier,
    position: androidx.compose.runtime.State<Float>?,
) {
    Column(
        modifier.fillMaxWidth().enterFromBottom(250L)
            .consumeTouches()
            .background(OndaColors.Solid)
            .navigationBarsPadding().then(SideInsets),
    ) {
        AnimatedVisibility(
            visible = showMini,
            enter = androidx.compose.animation.expandVertically(OndaMotion.soft()) + fadeIn(tween(220)),
            exit = androidx.compose.animation.shrinkVertically(tween(200)) + fadeOut(tween(140)),
        ) { MiniPlayer(flat = true) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
        DockTabs(tabs, selected, onSelect, Modifier.fillMaxWidth().padding(horizontal = 6.dp), position, dropTarget = true)
    }
}

/**
 * Abas numa cápsula, só ícones. A aba ativa ganha uma pílula por dentro que desliza: segue o
 * arrastar das páginas e, arrastando o dedo pela própria cápsula, vai trocando de aba.
 */
@Composable
fun DockTabs(
    tabs: List<OndaTab>,
    selected: OndaTab?,
    onSelect: (OndaTab) -> Unit,
    modifier: Modifier = Modifier,
    position: androidx.compose.runtime.State<Float>? = null,
    /** Só a barra de verdade (e não a prévia dos Ajustes) recebe faixas arrastadas. */
    dropTarget: Boolean = false,
) {
    val n = tabs.size.coerceAtLeast(1)
    if (dropTarget) androidx.compose.runtime.DisposableEffect(Unit) { onDispose { PlaylistDrag.tabBounds = null } }
    // Quadrada arredondada (e não cápsula): a barra e a pílula da aba ativa seguem o mesmo desenho.
    val shape = RoundedCornerShape(22.dp)
    val pillShape = RoundedCornerShape(17.dp)
    val selIndex = tabs.indexOf(selected)
    val sel by androidx.compose.runtime.rememberUpdatedState(selected)
    val pick by androidx.compose.runtime.rememberUpdatedState(onSelect)
    var dragX by remember { androidx.compose.runtime.mutableStateOf<Float?>(null) }
    val fallback by animateFloatAsState(selIndex.coerceAtLeast(0).toFloat(), spring(dampingRatio = 0.88f, stiffness = 420f), label = "tabPill")
    val shown by animateFloatAsState(if (selIndex >= 0 || dragX != null) 1f else 0f, tween(180), label = "tabPillIn")
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    // Interface nova: ícone com nome embaixo, sem cápsula nem pílula; a aba ativa fica na cor de destaque.
    val flat = OndaShapes.flat
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.height(if (flat) 60.dp else 56.dp)
            .then(
                if (!dropTarget) Modifier else Modifier.onGloballyPositioned { c ->
                    val r = c.boundsInRoot()
                    val i = tabs.indexOf(OndaTab.Playlists)
                    PlaylistDrag.tabBounds = if (i < 0) null else androidx.compose.ui.geometry.Rect(r.left + r.width * i / n, r.top, r.left + r.width * (i + 1) / n, r.bottom)
                },
            )
            .then(
                if (flat) Modifier
                else Modifier.shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(shape).background(OndaColors.Float).border(1.dp, OndaColors.Line, shape).glassRim(shape)
                    .padding(5.dp),
            )
            .pointerInput(tabs) {
                val slot = size.width.toFloat() / n
                fun idx(x: Float) = (x / slot).toInt().coerceIn(0, n - 1)
                fun go(x: Float) {
                    val t = tabs[idx(x)]
                    if (t != sel) {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        pick(t)
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragX = o.x; go(o.x) },
                    onDragEnd = { dragX = null },
                    onDragCancel = { dragX = null },
                ) { change, _ ->
                    change.consume()
                    dragX = change.position.x
                    go(change.position.x)
                }
            },
    ) {
        val slotDp = maxWidth / n
        val slotPx = constraints.maxWidth.toFloat() / n
        fun pillPosition(): Float =
            dragX?.let { (it / slotPx - 0.5f).coerceIn(0f, (n - 1).toFloat()) }
                ?: position?.value?.coerceIn(0f, (n - 1).toFloat())
                ?: fallback
        if (!flat) Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset((pillPosition() * slotPx).toInt(), 0) }
                .width(slotDp).fillMaxHeight()
                .graphicsLayer { alpha = shown; val k = if (dragX != null) 1.06f else 1f; scaleX = k; scaleY = k }
                .clip(pillShape).background(OndaColors.On).border(1.dp, OndaColors.Line, pillShape)
                .lagrima(pillShape),
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { i, tab ->
                fun proximity(): Float =
                    if (selIndex < 0 && dragX == null) 0f
                    else (1f - kotlin.math.abs(pillPosition() - i)).coerceIn(0f, 1f)
                val muted = OndaColors.Muted
                val accent = OndaColors.AccentOnBg
                val painter = rememberVectorPainter(tab.icon())
                // Na abertura do app os ícones estouram um depois do outro, logo depois da barra subir.
                val pop = rememberEntrancePop(i, 430L)
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(pillShape)
                        .clickable(onClickLabel = tab.label, role = Role.Tab) { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(Modifier.size(if (flat) 22.dp else 24.dp).graphicsLayer {
                        val scale = (1f + 0.1f * proximity()) * (0.3f + 0.7f * pop.value)
                        scaleX = scale
                        scaleY = scale
                        alpha = pop.value.coerceIn(0f, 1f)
                    }.semantics { contentDescription = tab.label }) {
                        val tint = androidx.compose.ui.graphics.lerp(muted, accent, proximity())
                        with(painter) { draw(size, colorFilter = ColorFilter.tint(tint)) }
                    }
                    // O nome já é lido pelo ícone (contentDescription); aqui é só para os olhos.
                    if (flat) androidx.compose.foundation.text.BasicText(
                        tab.label,
                        style = OndaType.Tiny.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        color = { androidx.compose.ui.graphics.lerp(muted, accent, proximity()) },
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                    }
                }
            }
        }
    }
}

/** Miniplayer em faixa: a linha verde no topo é o progresso da música. */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier, subtitle: String? = null, flat: Boolean = false) {
    val now = Playback.now ?: return
    val nav = LocalNav.current
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedWhileStarted(now.id, now.isPlaying, now.durationMs, Playback.positionRevision) {
        while (true) {
            progress = if (now.durationMs > 0) Playback.position().toFloat() / now.durationMs else 0f
            if (!now.isPlaying) break
            delay(500)
        }
    }
    val shape = RoundedCornerShape(22.dp)
    // Deslizar para cima abre o player: o cartão acompanha o dedo (um pouco) e volta suave.
    var dragY by remember { mutableFloatStateOf(0f) }
    val follow by animateFloatAsState(dragY, spring(dampingRatio = 0.86f, stiffness = 380f), label = "miniDrag")
    Box(
        modifier
            .fillMaxWidth()
            .height(if (flat) 62.dp else 58.dp)
            .graphicsLayer { translationY = (follow * 0.5f).coerceIn(-28.dp.toPx(), 0f) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragY < -40.dp.toPx()) nav.openPlayer()
                        dragY = 0f
                    },
                    onDragCancel = { dragY = 0f },
                ) { change, dy ->
                    change.consume()
                    dragY = (dragY + dy).coerceAtMost(0f)
                }
            }
            .then(
                // Dentro da base sólida é só uma faixa. Tem fundo próprio porque sobe um pouco ao ser arrastado.
                if (flat) Modifier.background(OndaColors.Solid)
                else Modifier.shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(shape)
                    .background(OndaColors.Float)
                    .border(1.dp, OndaColors.Line, shape)
                    .lagrima(shape),
            )
            .clickable(onClickLabel = "Abrir o player") { nav.openPlayer() }
            // Segurar e arrastar leva a faixa que toca até a aba Playlists.
            .playlistDragSource(now.id?.let { DragItem(it, now.title, now.artist, now.albumId) }, square = false),
    ) {
        // Progresso: um fio na base do cartão.
        val progressColor = OndaColors.AccentOnBg
        Canvas(Modifier.align(if (flat) Alignment.TopStart else Alignment.BottomStart).padding(horizontal = if (flat) 0.dp else 18.dp).fillMaxWidth().height(2.dp)
            .clip(RoundedCornerShape(1.dp)).background(OndaColors.Line)) {
            drawRect(progressColor, size = size.copy(width = size.width * progress.coerceIn(0f, 1f)))
        }
        Row(Modifier.fillMaxHeight().padding(start = if (flat) 16.dp else 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.animation.AnimatedContent(
                targetState = now,
                contentKey = { it.id },
                transitionSpec = {
                    (fadeIn(tween(320)) + androidx.compose.animation.slideInHorizontally(tween(360, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 10 }) togetherWith fadeOut(tween(160))
                },
                label = "mini",
                modifier = Modifier.weight(1f),
            ) { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(n.albumId, Modifier.size(44.dp), OndaShapes.coverSmall, n.id ?: 0L)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        // Janelinha do nome rolante: respiro antes do botão e esfumado na borda direita.
                        Box(
                            Modifier.fillMaxWidth()
                                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(Brush.horizontalGradient(0.9f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                                },
                        ) {
                            Text(n.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000, repeatDelayMillis = 2000, velocity = 40.dp))
                        }
                        Text(subtitle ?: n.artist, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            CircleButton(
                if (now.isPlaying) OndaIcons.Pause else OndaIcons.Play,
                if (now.isPlaying) "Pausar" else "Tocar",
                { Playback.toggle() },
                background = if (flat) Color.Transparent else OndaColors.Text, tint = if (flat) OndaColors.Text else OndaColors.Bg, border = false, iconSize = if (flat) 22.dp else 18.dp,
            )
            CircleButton(OndaIcons.Next, "Próxima", { Playback.next() }, background = Color.Transparent, border = false)
        }
    }
}

@Composable
fun LogoIcon(modifier: Modifier = Modifier) {
    if (OndaColors.isRetro) RetroRadioIcon(modifier.size(34.dp))
    else androidx.compose.foundation.Canvas(modifier.size(34.dp)) { drawLumeOrb(Offset(size.width / 2f, size.height / 2f), size.minDimension / 2f) }
}

/** Logo com o nome "lume." (boas-vindas e Ajustes). A Início usa só o [LogoIcon]. */
@Composable
fun LogoMark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LogoIcon()
        Spacer(Modifier.width(8.dp))
        Text("lume.", style = OndaType.Display.copy(fontSize = OndaType.Title.fontSize * 1.22f))
    }
}

@Composable
fun BackHeader(label: String?, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = if (OndaShapes.flat) 8.dp else 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(OndaIcons.Back, "Voltar", onBack)
        if (label != null) {
            Spacer(Modifier.width(if (OndaShapes.flat) 4.dp else 12.dp))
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
            .glassRim(CircleShape, light = false)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = tint) }
}

/** Largura da barra lateral do modo deitado (sem contar o recorte da câmera). */
/** Largura da cápsula lateral; [RailWidth] é o espaço que o conteúdo deixa para ela. */
val RailCapsule = 68.dp
val RailWidth = 100.dp

/** O celular está deitado? */
val isLandscape: Boolean
    @Composable get() = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE

/**
 * Só o lado esquerdo (câmera / botões do sistema se estiverem à esquerda). A barra lateral NÃO pode
 * usar o SideInsets, que também desvia do lado direito: era isso que deixava a barra larga demais
 * e cortava o começo de todas as telas.
 */
val StartInsets: Modifier
    @Composable get() = Modifier.windowInsetsPadding(
        androidx.compose.foundation.layout.WindowInsets.displayCutout
            .union(androidx.compose.foundation.layout.WindowInsets.navigationBars)
            .only(androidx.compose.foundation.layout.WindowInsetsSides.Start),
    )

/**
 * Deitado, as abas saem de baixo e viram uma cápsula flutuante na lateral esquerda (como no
 * Onda Max): só ícones, a aba escolhida num círculo em destaque, e a busca num botão redondo
 * logo abaixo, igual ao par cápsula + busca da base em pé.
 */
@Composable
fun OndaRail(
    tabs: List<OndaTab>,
    selected: OndaTab?,
    onSelect: (OndaTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val nav = LocalNav.current
    val retro = OndaColors.isRetro
    val edge = if (retro) OndaColors.Text else OndaColors.Line
    val edgeW = if (retro) 2.dp else 1.dp
    Column(
        modifier.fillMaxHeight().then(StartInsets)
            .windowInsetsPadding(
                androidx.compose.foundation.layout.WindowInsets.statusBars
                    .union(androidx.compose.foundation.layout.WindowInsets.navigationBars)
                    .only(androidx.compose.foundation.layout.WindowInsetsSides.Vertical),
            ).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Column(
            Modifier.width(RailCapsule).shadow(14.dp, RoundedCornerShape(RailCapsule / 2), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(RailCapsule / 2)).background(OndaColors.Float)
                .border(edgeW, edge, RoundedCornerShape(RailCapsule / 2)).glassRim(RoundedCornerShape(RailCapsule / 2)).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEach { t ->
                val on = t == selected
                val bg by animateColorAsState(if (on) (if (OndaColors.isGlass) OndaColors.On else OndaColors.Surface3) else Color.Transparent, tween(180), label = "railBg")
                val fg by animateColorAsState(if (on) OndaColors.AccentOnBg else OndaColors.Soft, tween(180), label = "railFg")
                Box(
                    Modifier.size(if (tabs.size > 4) 44.dp else RailCapsule - 12.dp).clip(CircleShape).background(bg)
                        .lagrima(CircleShape, on = on && OndaColors.isGlass)
                        .clickable(onClickLabel = t.label, role = Role.Tab) { onSelect(t) }
                        .semantics { contentDescription = t.label },
                    contentAlignment = Alignment.Center,
                ) { Icon(t.icon(), null, Modifier.size(24.dp), tint = fg) }
            }
        }
        Box(
            Modifier.size(RailCapsule - 4.dp).shadow(14.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape).background(OndaColors.Float).border(edgeW, edge, CircleShape).glassRim(CircleShape)
                .clickable(onClickLabel = "Buscar", role = Role.Button) { nav.open(Route.Search) },
            contentAlignment = Alignment.Center,
        ) { Icon(OndaIcons.Search, "Buscar", Modifier.size(22.dp), tint = OndaColors.Text) }
    }
}
