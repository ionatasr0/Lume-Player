package com.interbus.ondaplayer.ui

import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.LibraryRepository
import com.interbus.ondaplayer.data.LibraryState
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.OndaTab
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback

private data class ScreenEntry(val id: Int, val route: Route)

@Composable
fun OndaApp(onRequestPermission: () -> Unit) {
    val libState by LibraryRepository.state.collectAsState()
    val user by UserStore.data.collectAsState()
    val tabsCfg by OndaSettings.tabs.collectAsState()
    val appearance by OndaSettings.appearance.collectAsState()
    // A Coleção (Álbuns e Artistas) sempre tem aba própria na barra.
    val barTabs = remember(tabsCfg) { tabsCfg.visibleFor(true) }

    var chosenTab by rememberSaveable { mutableStateOf(OndaTab.Inicio) }
    val stack = remember { mutableStateListOf<ScreenEntry>() }
    // Posição contínua do pager de abas (ex.: 1,4 = entre a 2ª e a 3ª), para a pílula da base acompanhar.
    val tabPos = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val screenState = rememberSaveableStateHolder()
    var nextEntryId by rememberSaveable { mutableStateOf(0) }
    fun newEntry(route: Route) = ScreenEntry(nextEntryId++, route)
    fun release(entry: ScreenEntry) {
        screenState.removeState(entry.id)
    }
    fun pop() {
        if (stack.isNotEmpty()) release(stack.removeAt(stack.lastIndex))
    }
    fun clearStack() {
        stack.forEach(::release)
        stack.clear()
    }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var infoTrack by remember { mutableStateOf<com.interbus.ondaplayer.data.Track?>(null) }

    // Se a aba atual for escondida nos ajustes, mostra o Início.
    val tab = if (chosenTab in barTabs) chosenTab else OndaTab.Inicio

    val nav = remember {
        OndaNav(
            open = { r ->
                playerOpen = false
                queueOpen = false
                if (stack.lastOrNull()?.route != r) stack.add(newEntry(r))
            },
            back = ::pop,
            openPlayer = { playerOpen = true },
            openTab = { t ->
                clearStack()
                chosenTab = t
            },
            openQueue = { queueOpen = true },
            showInfo = { t -> infoTrack = t },
        )
    }

    BackHandler(enabled = queueOpen || playerOpen || stack.isNotEmpty() || tab != OndaTab.Inicio) {
        when {
            queueOpen -> queueOpen = false
            playerOpen -> playerOpen = false
            stack.isNotEmpty() -> pop()
            else -> chosenTab = OndaTab.Inicio
        }
    }

    // "Tocar música" pelo sistema: busca o pedido ou toca tudo no aleatório.
    val pending = Playback.pendingSearch
    val readyLib = (libState as? LibraryState.Ready)?.library
    // Músicas que chegaram depois (arquivos copiados) entram nas playlists restauradas que as esperavam.
    androidx.compose.runtime.LaunchedEffect(readyLib) {
        if (readyLib != null) com.interbus.ondaplayer.data.UserStore.resolveMissing(readyLib)
    }
    androidx.compose.runtime.LaunchedEffect(pending, readyLib, Playback.ready) {
        val q = pending ?: return@LaunchedEffect
        val lib = readyLib ?: return@LaunchedEffect
        if (!Playback.ready || lib.tracks.isEmpty()) return@LaunchedEffect
        Playback.pendingSearch = null
        val needle = q.trim().lowercase()
        val hits = if (needle.isEmpty()) emptyList() else lib.tracks.filter {
            "${it.title} ${it.artist} ${it.album}".lowercase().contains(needle)
        }
        if (hits.isNotEmpty()) Playback.play(hits, 0, from = "Busca")
        else Playback.play(lib.tracks, shuffle = true, from = "Todas as músicas")
        playerOpen = true
    }

    // Áudio aberto de outro app: salva em Música/Lume Recebidas, toca e oferece mover de pasta.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val openUri = Playback.pendingOpen
    var moveTrack by remember { androidx.compose.runtime.mutableStateOf<com.interbus.ondaplayer.data.Track?>(null) }
    androidx.compose.runtime.LaunchedEffect(openUri, readyLib, Playback.ready) {
        val uri = openUri ?: return@LaunchedEffect
        if (readyLib == null || !Playback.ready) return@LaunchedEffect
        Playback.pendingOpen = null
        val id = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.interbus.ondaplayer.data.IncomingAudio.import(appContext, uri)
        }
        if (id == null) {
            Notice.show(
                if (com.interbus.ondaplayer.data.IncomingAudio.supported) "Não consegui abrir esse áudio."
                else "Abrir áudio de outros apps precisa do Android 10 ou mais novo.",
            )
            return@LaunchedEffect
        }
        LibraryRepository.reload(appContext)
        var track: com.interbus.ondaplayer.data.Track? = null
        repeat(25) {
            track = ((LibraryRepository.state.value as? LibraryState.Ready)?.library)?.byId?.get(id)
            if (track != null) return@repeat
            kotlinx.coroutines.delay(200)
        }
        val t = track
        if (t == null) {
            Notice.show("Áudio salvo em Música/Lume Recebidas. Ele aparece na biblioteca em instantes.")
            return@LaunchedEffect
        }
        Playback.play(listOf(t), 0, from = "Recebidas")
        Notice.show("Salva em Música/Lume Recebidas", "Mover") { moveTrack = t }
    }
    moveTrack?.let { t ->
        val folders = readyLib?.folders.orEmpty().filter { it.path != t.folderPath }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { moveTrack = null },
            containerColor = OndaColors.Surface2,
            title = { androidx.compose.material3.Text("Mover “${t.title}” para…", style = OndaType.CardTitle, maxLines = 2) },
            text = {
                androidx.compose.foundation.layout.Column(
                    Modifier.androidxHeightMax().verticalScroll(androidx.compose.foundation.rememberScrollState()),
                ) {
                    folders.forEach { f ->
                        androidx.compose.material3.Text(
                            f.name, style = OndaType.Body, maxLines = 1,
                            modifier = Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .clickable {
                                    val rel = com.interbus.ondaplayer.data.PlaylistFiles.relativePath(f.path)
                                    val ok = com.interbus.ondaplayer.data.IncomingAudio.move(appContext, t.id, rel)
                                    moveTrack = null
                                    if (ok) LibraryRepository.reload(appContext)
                                    Notice.show(if (ok) "Movida para ${f.name}." else "Não deu para mover para essa pasta.")
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                    if (folders.isEmpty()) androidx.compose.material3.Text("Nenhuma outra pasta com músicas.", style = OndaType.Small)
                }
            },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton(onClick = { moveTrack = null }) { androidx.compose.material3.Text("Cancelar", style = OndaType.Button) } },
        )
    }

    // Atalhos dos widgets.
    val shortcut = Playback.pendingShortcut
    androidx.compose.runtime.LaunchedEffect(shortcut, readyLib, Playback.ready) {
        val sc = shortcut ?: return@LaunchedEffect
        when (sc) {
            "playlists" -> { Playback.pendingShortcut = null; clearStack(); chosenTab = OndaTab.Playlists }
            "search" -> { Playback.pendingShortcut = null; nav.open(Route.Search) }
            "shuffle", "favorites" -> {
                val lib = readyLib ?: return@LaunchedEffect
                if (!Playback.ready || lib.tracks.isEmpty()) return@LaunchedEffect
                Playback.pendingShortcut = null
                val favs = lib.tracks.filter { it.id in user.favorites }
                if (sc == "favorites" && favs.isNotEmpty()) Playback.play(favs, shuffle = true, from = "Favoritas")
                else Playback.play(lib.tracks, shuffle = true, from = "Todas as músicas")
                playerOpen = true
            }
            else -> Playback.pendingShortcut = null
        }
    }

    // Resumo para os widgets "Sua Onda" e "Aleatório".
    androidx.compose.runtime.LaunchedEffect(user.playCounts, user.favorites, readyLib) {
        val lib = readyLib ?: return@LaunchedEffect
        val counts = user.playCounts
        val favCount = user.favorites.size
        // Fora da thread da tela: roda a cada música que começa.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val top = counts.entries.filter { it.key in lib.byId }.maxByOrNull { it.value }
            val t = top?.let { lib.byId[it.key] }
            com.interbus.ondaplayer.widget.OndaWidgetBridge.saveStats(
                appContext, counts.values.sum(), t?.title.orEmpty(), t?.artist.orEmpty(), top?.value ?: 0,
                favCount, lib.tracks.size,
            )
        }
    }

    // Com o app parado há alguns segundos, prepara em disco as miniaturas que ainda faltam.
    androidx.compose.runtime.LaunchedEffect(readyLib) {
        val lib = readyLib ?: return@LaunchedEffect
        val ids = lib.tracks.map { it.id }
        kotlinx.coroutines.delay(1500)
        ArtCache.preload(appContext, ids)
        if (OndaLook.light) return@LaunchedEffect
        kotlinx.coroutines.delay(2500)
        ArtCache.warm(appContext, ids)
        ArtCache.preload(appContext, ids)
    }

    // Capa grande e fundo desfocado da música atual já prontos: o player abre com tudo no lugar.
    val nowArt = Playback.now?.let { it.albumId to (it.id ?: 0L) }
    androidx.compose.runtime.LaunchedEffect(nowArt, OndaLook.blur) {
        val (albumId, trackId) = nowArt ?: return@LaunchedEffect
        ArtCache.load(appContext, albumId, trackId, large = true)
        if (!OndaLook.light) ArtCache.blurred(appContext, albumId, trackId, backdropSigma(100.dp))
    }

    val hasMusic = Playback.now != null

    // Biblioteca pronta e primeira tela montada: agora o ícone do splash pode sair animado.
    val libReady = readyLib != null
    LaunchedEffect(libReady) {
        if (!libReady) return@LaunchedEffect
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        OndaEntrance.composed = true
    }

    // Player parado cobrindo a tela inteira: o que está atrás não precisa ser desenhado a cada quadro.
    val playerSettled = remember { mutableStateOf(false) }
    val playerDrag = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val behindPlayer = Modifier.drawWithContent {
        if (!playerSettled.value || playerDrag.floatValue > 0f) drawContent()
    }
    // Tema claro: ícones escuros na barra de status, menos com o player/fila (sempre escuros) por cima.
    val view = androidx.compose.ui.platform.LocalView.current
    // No Retrô o player e a fila também são claros (papel café).
    val lightBars = OndaColors.isLight && (OndaColors.isRetro || (!playerOpen && !queueOpen))
    androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
    }
    val topEntry = stack.lastOrNull()
    val top = topEntry?.route
    val showNav = top !is Route.Labs && top !is Route.NavSettings && top !is Route.Search &&
        top !is Route.Settings && top !is Route.LyricsSettings && top !is Route.SettingsPage && top !is Route.PlaylistEdit
    // Deitado, as abas vão para a barra lateral: embaixo fica só o miniplayer.
    val landscape = isLandscape
    val rail = landscape && showNav
    val railPad = if (rail) Modifier.padding(start = RailWidth) else Modifier
    // Valores de reserva para o primeiro quadro, antes de o dock ser medido.
    val fallbackSpace = when {
        landscape && hasMusic -> 96.dp
        landscape -> 32.dp
        showNav && hasMusic -> 156.dp
        showNav -> 100.dp
        hasMusic -> 96.dp
        else -> 32.dp
    }
    // O espaço de baixo é a altura REAL do dock (miniplayer + abas + barra do Android). Valores fixos
    // não contavam a barra de 3 botões e o miniplayer cobria o fim das páginas e o botão de confirmar.
    // O miniplayer anima a altura; só adotamos a medida quando ela para de mudar, para as páginas
    // não recomporem a cada quadro (abrir o player ficaria pesado).
    val density = LocalDensity.current
    var dockPx by remember { mutableIntStateOf(0) }
    var settledDockPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(dockPx) {
        delay(250)
        settledDockPx = dockPx
    }
    val navInset = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val dockSpace = maxOf(with(density) { settledDockPx.toDp() }, navInset)
    val bottomSpace = if (settledDockPx > 0 || !(hasMusic || showNav)) dockSpace + 12.dp else fallbackSpace

    val onboarded by OndaSettings.onboarded.collectAsState()
    CompositionLocalProvider(LocalNav provides nav, LocalBottomSpace provides bottomSpace, LocalDockSpace provides dockSpace) {
      if (!onboarded) {
        OnboardingScreen(onRequestPermission, onDone = { OndaSettings.setOnboarded(true) })
      } else {
        Box(Modifier.fillMaxSize().ondaBackground()) {
            when (val s = libState) {
                LibraryState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OndaColors.AccentOnBg)
                }
                LibraryState.NoPermission -> PermissionScreen(onRequestPermission)
                is LibraryState.Ready -> {
                    val lib = s.library
                    // As abas vivem num pager (arrasta para o lado); telas abertas por cima continuam animadas.
                    val screenKey: Any = topEntry ?: TabsKey
                    AnimatedContent(
                        targetState = screenKey,
                        transitionSpec = {
                            val from = initialState
                            val to = targetState
                            when {
                                // Abrindo álbum, pasta, Labs…: a tela sobe de leve e aparece. Sem mudar a escala:
                                // ampliar a tela inteira refaz os textos a cada quadro e pesa em aparelho fraco.
                                to is ScreenEntry -> (fadeIn(tween(220)) + slideInVertically(OndaMotion.soft()) { it / 14 }) togetherWith
                                    fadeOut(tween(140))
                                // Voltando: a tela atual desce e some, a de baixo reaparece.
                                from is ScreenEntry -> fadeIn(tween(200)) togetherWith
                                    (fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 14 })
                                // Entre abas: rápido, com um leve deslize.
                                else -> (fadeIn(tween(200)) + slideInVertically(OndaMotion.snappy()) { it / 30 }) togetherWith fadeOut(tween(90))
                            }.apply { targetContentZIndex = if (to is ScreenEntry) 1f else 0f }
                        },
                        label = "screen",
                        modifier = Modifier.fillMaxSize().then(behindPlayer).then(railPad).then(SideInsets),
                    ) { entry ->
                        val route = entry as? ScreenEntry
                        if (route == null) {
                            TabsPager(barTabs, tab, onTab = { t -> chosenTab = t }, onPosition = { tabPos.floatValue = it }) { t ->
                                screenState.SaveableStateProvider(t.name) {
                                    when (t) {
                                        OndaTab.Inicio -> HomeScreen(lib, user)
                                        OndaTab.Pastas -> FoldersScreen(lib, user)
                                        OndaTab.Playlists -> PlaylistsScreen(lib, user)
                                        OndaTab.Labs -> LabsScreen(asTab = true)
                                        OndaTab.Colecao -> ColecaoScreen(lib)
                                    }
                                }
                            }
                        } else screenState.SaveableStateProvider(route.id) {
                            when (val key = route.route) {
                                is Route.AlbumR -> AlbumDetail(lib, key.id)
                                is Route.ArtistR -> ArtistDetail(lib, key.name)
                                is Route.FolderR -> FolderDetail(lib, user, key.path)
                                is Route.PlaylistR -> PlaylistDetail(lib, user, key.key)
                                is Route.PlaylistEdit -> PlaylistEditorScreen(lib, user, key.id)
                                Route.Labs -> LabsScreen()
                                Route.NavSettings -> NavSettingsScreen()
                                Route.Settings -> SettingsHomeScreen()
                                Route.LyricsSettings -> LyricsSettingsScreen()
                                is Route.SettingsPage -> SettingsPageScreen(key.page)
                                Route.Search -> SearchScreen(lib)
                            }
                        }
                    }
                }
            }

            // Base fixa: miniplayer + abas, colada embaixo e da largura da tela.
            // Um degradê curto em cima dela para a lista sumir suave ao passar por trás.
            if (rail && libState is LibraryState.Ready) {
                OndaRail(
                    tabs = barTabs,
                    selected = if (top == null) tab else null,
                    onSelect = { t ->
                        clearStack()
                        chosenTab = t
                    },
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            // Deitado, o miniplayer é um cartão compacto no canto direito (como no Onda Max).
            val dockPlace = if (landscape) Modifier.align(Alignment.BottomEnd).fillMaxWidth(0.46f)
                else Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(railPad)
            Column(dockPlace.onSizeChanged { dockPx = it.height }) {
                if ((showNav && !landscape) || hasMusic) {
                    OndaDock(
                    tabs = barTabs,
                    selected = if (top == null) tab else null,
                    showTabs = showNav && !landscape,
                    showMini = hasMusic && !playerOpen,
                    onSelect = { t ->
                        clearStack()
                        chosenTab = t
                    },
                    position = if (top == null) tabPos else null,
                    compact = landscape,
                    )
                }
            }

            // Na hora em que o player abre, ele ainda está subindo de baixo: sem isto, um toque nesse
            // meio-tempo cairia na lista ou nas abas que estão atrás.
            if (playerOpen && hasMusic) Box(Modifier.fillMaxSize().consumeTouches())

            AnimatedVisibility(
                visible = playerOpen && hasMusic,
                // Só deslizar: transparência na tela cheia obriga a GPU a desenhar o player duas vezes por quadro.
                enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 260f)) { it },
                exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 380f)) { it },
            ) {
                val visible = androidx.compose.animation.EnterExitState.Visible
                val settled = transition.currentState == visible && transition.targetState == visible
                androidx.compose.runtime.SideEffect { playerSettled.value = settled }
                androidx.compose.runtime.DisposableEffect(Unit) {
                    onDispose {
                        playerSettled.value = false
                        playerDrag.floatValue = 0f
                    }
                }
                // "open" diz se o player está entrando ou saindo: se ele for reaberto no meio da
                // saída (toque no miniplayer), a tela volta para o lugar em vez de ficar fora dela.
                PlayerScreen(
                    (libState as? LibraryState.Ready)?.library,
                    open = transition.targetState == visible,
                    drag = playerDrag,
                    onClose = { playerOpen = false }, onOpenQueue = { queueOpen = true },
                )
            }

            AnimatedVisibility(
                visible = queueOpen && hasMusic,
                enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 300f)) { it },
                exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 400f)) { it },
            ) {
                Box(Modifier.fillMaxSize().ondaBackground().then(SideInsets).consumeTouches()) {
                    QueueScreen((libState as? LibraryState.Ready)?.library) { queueOpen = false }
                }
            }

            infoTrack?.let { t -> TrackInfoSheet(t) { infoTrack = null } }

            // Excluir e editar faixas (diálogos e permissões do Android) e o aviso com "Desfazer".
            TrackActionsHost()
            PlaylistDragOverlay()
            NoticeHost(Modifier.align(Alignment.BottomCenter).padding(bottom = if (playerOpen || queueOpen) 32.dp + navInset else dockSpace + 8.dp))
        }
      }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(OndaIcons.Logo, null, Modifier.size(72.dp), tint = OndaColors.AccentOnBg)
        Text("Bem-vindo ao Lume.", style = OndaType.Display, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
        Text(
            "Para tocar suas músicas, o Lume precisa ler os arquivos de áudio do aparelho. Nada sai do seu celular.",
            style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize * 0.95f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        PillButton("Permitir acesso às músicas", null, onRequest, Modifier.padding(top = 28.dp), background = OndaColors.Accent, content = OndaColors.AccentInk)
    }
}

/** Na horizontal, os botões do sistema e o recorte da câmera ficam do lado: o conteúdo desvia deles. */
val SideInsets: Modifier
    @Composable get() = Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.union(androidx.compose.foundation.layout.WindowInsets.navigationBars).only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal))

/** Chave da camada de abas no AnimatedContent (as abas em si ficam no pager). */
private object TabsKey

/** As abas lado a lado: arrastar troca de aba, e tocar numa aba desliza até ela. */
@Composable
private fun TabsPager(
    tabs: List<OndaTab>,
    current: OndaTab,
    onTab: (OndaTab) -> Unit,
    onPosition: (Float) -> Unit = {},
    page: @Composable (OndaTab) -> Unit,
) {
    val index = tabs.indexOf(current).coerceAtLeast(0)
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = index) { tabs.size }
    val cur by androidx.compose.runtime.rememberUpdatedState(current)
    val pick by androidx.compose.runtime.rememberUpdatedState(onTab)
    // Toque numa aba (ou voltar): o pager desliza até ela.
    // Enquanto o app leva o pager até a aba tocada, a página "de passagem" não vira a aba atual.
    val jumping = remember { booleanArrayOf(false) }
    androidx.compose.runtime.LaunchedEffect(index) {
        if (pager.currentPage == index) return@LaunchedEffect
        jumping[0] = true
        try {
            // Aba longe (Início → Labs): pula direto para a vizinha e só desliza o último passo.
            // Assim as abas do meio não são montadas e desenhadas no caminho.
            val gap = index - pager.currentPage
            if (kotlin.math.abs(gap) > 1) pager.scrollToPage(index - gap.coerceIn(-1, 1))
            pager.animateScrollToPage(index)
        } finally {
            jumping[0] = false
        }
    }
    // Arrastou e assentou numa página: essa vira a aba atual.
    androidx.compose.runtime.LaunchedEffect(pager, tabs) {
        androidx.compose.runtime.snapshotFlow { pager.settledPage }.collect { p ->
            if (jumping[0]) return@collect
            tabs.getOrNull(p)?.let { if (it != cur) pick(it) }
        }
    }
    val report by androidx.compose.runtime.rememberUpdatedState(onPosition)
    androidx.compose.runtime.LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { report(it) }
    }
    androidx.compose.foundation.pager.HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        key = { tabs[it].name },
        beyondViewportPageCount = 1,
    ) { p -> page(tabs[p]) }
}

private fun Modifier.androidxHeightMax(): Modifier = this.heightIn(max = 380.dp)
