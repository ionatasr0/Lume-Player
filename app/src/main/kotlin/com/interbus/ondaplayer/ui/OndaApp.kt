package com.interbus.ondaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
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
import com.interbus.ondaplayer.online.CatalogState
import com.interbus.ondaplayer.playback.Playback

private data class ScreenEntry(
    val id: Int,
    val route: Route,
    val search: CatalogState? = null,
    val browse: OnlineBrowseState? = null,
)

@Composable
fun OndaApp(onRequestPermission: () -> Unit) {
    val libState by LibraryRepository.state.collectAsState()
    val user by UserStore.data.collectAsState()
    val tabsCfg by OndaSettings.tabs.collectAsState()

    var chosenTab by rememberSaveable { mutableStateOf(OndaTab.Inicio) }
    val stack = remember { mutableStateListOf<ScreenEntry>() }
    val screenState = rememberSaveableStateHolder()
    var nextEntryId by rememberSaveable { mutableStateOf(0) }
    val onlineScope = rememberCoroutineScope()
    val tabSearch = remember { CatalogState(onlineScope) }
    DisposableEffect(tabSearch) {
        onDispose {
            tabSearch.close()
            stack.forEach { it.search?.close() }
        }
    }
    fun newEntry(route: Route) = ScreenEntry(
        nextEntryId++, route,
        search = if (route is Route.OnlineSearch) CatalogState(onlineScope) else null,
        browse = if (route is Route.OnlineBrowse) OnlineBrowseState() else null,
    )
    fun release(entry: ScreenEntry) {
        screenState.removeState(entry.id)
        entry.search?.close()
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
    val queueListState=rememberLazyListState()
    var infoTrack by remember { mutableStateOf<com.interbus.ondaplayer.data.Track?>(null) }

    val fileActions=remember { FileActions() }
    var managedTrack by remember { mutableStateOf<com.interbus.ondaplayer.data.Track?>(null) }
    var managedFolder by remember { mutableStateOf<com.interbus.ondaplayer.data.Folder?>(null) }
    var managedOnline by remember { mutableStateOf<com.interbus.ondaplayer.online.OnlineTrack?>(null) }
    // Sem permissão de músicas locais, o usuário pode seguir só com o Onda Online.
    var onlineOnly by rememberSaveable { mutableStateOf(false) }
    var managedExtras by remember { mutableStateOf<List<Pair<String,()->Unit>>>(emptyList()) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.interbus.ondaplayer.files.LibraryFileOperations.changes.collect { change ->
            val updated = stack.mapNotNull { entry ->
                val route = entry.route
                val next = when(route) {
                    is Route.FolderR -> change.folder?.let { (old,new) ->
                        if(route.path==old || route.path.startsWith(old+"/")) Route.FolderR(new+route.path.removePrefix(old)) else route
                    } ?: route
                    is Route.Mix -> if(route.trackId in change.deleted) null else Route.Mix(change.mapping[route.trackId] ?: route.trackId)
                    else -> route
                }
                if (next == route) entry else {
                    release(entry)
                    next?.let(::newEntry)
                }
            }
            stack.clear()
            stack.addAll(updated)
        }
    }

    // Se a aba atual for escondida nos ajustes, mostra o Início.
    val tab = if (chosenTab in tabsCfg.visible) chosenTab else OndaTab.Inicio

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
            manageTrack = { t, extra -> managedTrack=t;managedExtras=extra },
            manageFolder = { f -> managedFolder=f },
            manageOnline = { t -> managedOnline = t },
        )
    }

    // Link do YouTube/YouTube Music compartilhado com o Onda (ou colado na busca): toca no player nativo.
    val pendingLink = Playback.pendingOnlineLink
    androidx.compose.runtime.LaunchedEffect(pendingLink, Playback.controller) {
        val raw = pendingLink ?: return@LaunchedEffect
        if (Playback.controller == null) return@LaunchedEffect
        Playback.pendingOnlineLink = null
        val link = com.interbus.ondaplayer.online.YouTubeSelection.parse(raw) ?: return@LaunchedEffect
        val videoId = link.videoId
        if (videoId != null) {
            val known = com.interbus.ondaplayer.data.OnlineStore.data.value.track(videoId)
            val track = known ?: runCatching { com.interbus.ondaplayer.online.OnlineDataSources.resolver.resolve(videoId) }.getOrNull()?.let {
                com.interbus.ondaplayer.online.OnlineTrack(videoId, it.title ?: "Música online", it.artist?.removeSuffix(" - Topic").orEmpty(), durationMs = it.durationMs)
            } ?: com.interbus.ondaplayer.online.OnlineTrack(videoId, "Música online", "")
            Playback.playOnline(listOf(track), 0, from = "Link compartilhado")
            playerOpen = true
        } else if (link.playlistId != null) {
            nav.open(Route.OnlineBrowse("VL${link.playlistId}", com.interbus.ondaplayer.online.CatalogKind.PLAYLIST.name, "Playlist"))
        }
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
    androidx.compose.runtime.LaunchedEffect(pending, readyLib, Playback.controller) {
        val q = pending ?: return@LaunchedEffect
        val lib = readyLib ?: return@LaunchedEffect
        if (Playback.controller == null || lib.tracks.isEmpty()) return@LaunchedEffect
        Playback.pendingSearch = null
        val needle = q.trim().lowercase()
        val hits = if (needle.isEmpty()) emptyList() else lib.tracks.filter {
            "${it.title} ${it.artist} ${it.album}".lowercase().contains(needle)
        }
        if (hits.isNotEmpty()) Playback.play(hits, 0, from = "Busca")
        else Playback.play(lib.tracks, shuffle = true, from = "Todas as músicas")
        playerOpen = true
    }

    val hasMusic = Playback.now != null
    val topEntry = stack.lastOrNull()
    val top = topEntry?.route
    val showNav = top !is Route.Labs && top !is Route.Mix && top !is Route.NavSettings && top !is Route.Search &&
        top !is Route.Settings && top !is Route.LyricsSettings && top !is Route.SettingsPage &&
        top !is Route.PlaylistOrder && top !is Route.NewPlaylist && top !is Route.OnlineSearch && top !is Route.Login

    // Deitado, a tela tem pouca altura: a barra vai para a lateral esquerda e o miniplayer flutua
    // no canto direito, em vez de empilhar barra + miniplayer embaixo como no celular de pé.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val landscape = maxWidth > maxHeight && maxHeight < 600.dp
    val bottomSpace = when {
        landscape && hasMusic -> 100.dp
        landscape -> 32.dp
        showNav && hasMusic -> 190.dp
        showNav -> 120.dp
        hasMusic -> 110.dp
        else -> 32.dp
    }
    val sideInsets = WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)
    val railSpace = if (landscape && showNav) 100.dp else 0.dp

    CompositionLocalProvider(LocalNav provides nav, LocalBottomSpace provides bottomSpace, LocalFileActions provides fileActions, LocalLandscape provides landscape) {
        Box(Modifier.fillMaxSize().background(OndaColors.Bg)) {
            // Onda Max é streaming primeiro: sem permissão de músicas (ou enquanto o aparelho carrega),
            // o app abre com a biblioteca local vazia. Só a aba Aparelho pede o acesso.
            val emptyLibrary = remember { com.interbus.ondaplayer.data.Library(emptyList()) }
            val needsPermission = libState is LibraryState.NoPermission
            val shown: LibraryState = if (libState is LibraryState.Ready) libState else LibraryState.Ready(emptyLibrary)
            when (val s = shown) {
                LibraryState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OndaColors.Accent)
                }
                LibraryState.NoPermission -> PermissionScreen(onRequestPermission, onOnlineOnly = { onlineOnly = true; chosenTab = OndaTab.Inicio })
                is LibraryState.Ready -> Box(
                    Modifier.fillMaxSize().then(if (landscape) Modifier.windowInsetsPadding(sideInsets).padding(start = railSpace) else Modifier),
                ) {
                    val lib = s.library
                    val screenKey: Any = topEntry ?: tab
                    AnimatedContent(
                        targetState = screenKey,
                        transitionSpec = {
                            val from = initialState
                            val to = targetState
                            when {
                                // Abrindo álbum, pasta, Labs…: a tela vem de leve, crescendo e aparecendo.
                                to is ScreenEntry -> (fadeIn(tween(260)) + scaleIn(OndaMotion.soft(), initialScale = 0.94f) +
                                    slideInVertically(OndaMotion.soft()) { it / 14 }) togetherWith
                                    (fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.97f))
                                // Voltando: a tela atual encolhe e some, a de baixo reaparece.
                                from is ScreenEntry -> (fadeIn(tween(240)) + scaleIn(OndaMotion.soft(), initialScale = 0.97f)) togetherWith
                                    (fadeOut(tween(200)) + scaleOut(tween(240), targetScale = 0.94f) + slideOutVertically(tween(240)) { it / 14 })
                                // Entre abas: rápido, com um leve deslize.
                                else -> (fadeIn(tween(200)) + slideInVertically(OndaMotion.snappy()) { it / 30 }) togetherWith fadeOut(tween(90))
                            }.apply { targetContentZIndex = if (to is ScreenEntry) 1f else 0f }
                        },
                        label = "screen",
                        modifier = Modifier.fillMaxSize(),
                    ) { entry ->
                        val route = entry as? ScreenEntry
                        screenState.SaveableStateProvider(route?.id ?: (entry as OndaTab).name) {
                            when (val key = route?.route ?: entry) {
                                is Route.AlbumR -> AlbumDetail(lib, key.id)
                                is Route.ArtistR -> ArtistDetail(lib, key.name)
                                is Route.FolderR -> FolderDetail(lib, user, key.path)
                                is Route.PlaylistR -> PlaylistDetail(lib, user, key.key)
                                is Route.PlaylistOrder -> PlaylistOrderScreen(lib,user,key.id)
                                is Route.Mix -> lib.byId[key.trackId]?.let { OndaMixScreen(it) }
                                Route.Labs -> LabsScreen()
                                Route.NavSettings -> NavSettingsScreen()
                                Route.Settings -> SettingsHomeScreen()
                                Route.LyricsSettings -> LyricsSettingsScreen()
                                is Route.SettingsPage -> SettingsPageScreen(key.page)
                                Route.Search -> SearchScreen(lib)
                                Route.NewPlaylist -> NewPlaylistScreen(lib)
                                is Route.OnlineSearch -> OnlineSearchScreen(key.query, retainedState = requireNotNull(route?.search))
                                is Route.OnlineBrowse -> OnlineBrowseScreen(key, requireNotNull(route?.browse))
                                Route.OnlineLibrary -> OnlineLibraryScreen()
                                Route.OnlineHistory -> OnlineLibraryScreen(initialTab = 1)
                                Route.Login -> LoginScreen()
                                is Route.OndaPlaylist -> OndaPlaylistScreen(key.id)
                                is Route.AccountCollection -> AccountCollectionScreen(key.id, key.title)
                                OndaTab.Inicio -> OnlineHomeScreen(refreshScope = onlineScope)
                                OndaTab.Buscar -> OnlineSearchScreen(asTab = true, retainedState = tabSearch)
                                OndaTab.Biblioteca -> MaxLibraryScreen()
                                OndaTab.Aparelho -> DeviceHubScreen(lib, user, needsPermission = needsPermission, loading = libState is LibraryState.Loading, onRequestPermission = onRequestPermission)
                                else -> Unit
                            }
                        }
                    }
                }
            }

            if (landscape) {
                if (hasMusic && !playerOpen) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp)
                            .background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to OndaColors.Bg.copy(alpha = 0.9f), 1f to OndaColors.Bg)),
                    )
                }
                if (showNav) {
                    GlassNavRail(
                        tabsCfg.visible, if (top == null) tab else null,
                        { t -> clearStack(); chosenTab = t },
                        Modifier.align(Alignment.CenterStart).windowInsetsPadding(sideInsets).padding(start = 12.dp),
                    )
                }
                AnimatedVisibility(
                    visible = hasMusic && !playerOpen,
                    enter = slideInHorizontally(OndaMotion.soft()) { it } + fadeIn(tween(240)),
                    exit = slideOutHorizontally(tween(220)) { it / 2 } + fadeOut(tween(160)),
                    modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(sideInsets).navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 12.dp).fillMaxWidth(0.46f).widthIn(max = 380.dp),
                ) {
                    MiniPlayer()
                }
            }

            // Véu para o conteúdo não brigar com a barra e o miniplayer.
            if (!landscape && (showNav || hasMusic)) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (showNav && hasMusic) 210.dp else 130.dp)
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to OndaColors.Bg.copy(alpha = 0.92f), 1f to OndaColors.Bg)),
                )
            }

            if (!landscape) Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                AnimatedVisibility(
                    visible = hasMusic && !playerOpen,
                    enter = slideInVertically(OndaMotion.soft()) { it } + fadeIn(tween(240)),
                    exit = slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(160)),
                ) {
                    MiniPlayer(Modifier.padding(bottom = if (showNav) 12.dp else 0.dp))
                }
                if (showNav) {
                    GlassNavBar(tabsCfg.visible, if (top == null) tab else null, { t ->
                        clearStack()
                        chosenTab = t
                    })
                }
            }

            AnimatedVisibility(
                visible = playerOpen && hasMusic,
                enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 260f)) { it } + fadeIn(tween(260)) +
                    scaleIn(spring(dampingRatio = 0.88f, stiffness = 260f), initialScale = 0.96f),
                exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 380f)) { it } + fadeOut(tween(260)),
            ) {
                PlayerScreen((libState as? LibraryState.Ready)?.library, onClose = { playerOpen = false }, onOpenQueue = { queueOpen = true })
            }

            AnimatedVisibility(
                visible = queueOpen && hasMusic,
                enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 300f)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 400f)) { it } + fadeOut(tween(220)),
            ) {
                QueueScreen((libState as? LibraryState.Ready)?.library,queueListState) { queueOpen = false }
            }

            managedTrack?.let { t -> TrackManagementDialog(t,managedExtras) { managedTrack=null } }
            managedFolder?.let { f -> FolderManagementDialog(f) { managedFolder=null } }
            managedOnline?.let { t -> OnlineTrackDialog(t) { managedOnline = null } }
            FileActionsHost(fileActions) { managedTrack=null;managedFolder=null }
            infoTrack?.let { t -> TrackInfoSheet(t) { infoTrack = null } }
        }
    }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit, onOnlineOnly: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(OndaIcons.Wave, null, Modifier.size(64.dp), tint = OndaColors.Accent)
        Text("Bem-vindo ao Onda.", style = OndaType.Display, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 20.dp))
        Text(
            "Para tocar suas músicas, o Onda precisa ler os arquivos de áudio do aparelho. Nada sai do seu celular.",
            style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize * 0.95f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        PillButton("Permitir acesso às músicas", null, onRequest, Modifier.padding(top = 28.dp), background = OndaColors.Accent, content = OndaColors.AccentInk)
        PillButton("Continuar só com o Onda Online", OndaIcons.Globe, onOnlineOnly, Modifier.padding(top = 12.dp), background = Color.Transparent, content = OndaColors.Soft)
    }
}

