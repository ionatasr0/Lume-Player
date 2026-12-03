package com.interbus.ondaplayer.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.interbus.ondaplayer.data.OnlineArtistStat
import com.interbus.ondaplayer.data.OnlineCollection
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.flow.OnlineForYou
import com.interbus.ondaplayer.playback.CoverRef
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import com.interbus.ondaplayer.online.CatalogKind
import com.interbus.ondaplayer.online.OnlineHomeFeed
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home do Onda Online: descoberta de verdade, na linguagem do Onda.
 * Cada seção tem o próprio estado (carregando, conteúdo, vazio, erro) e some quando não há
 * dado real para mostrar. Uma seção que falha nunca bloqueia as outras.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineHomeScreen(refreshScope: CoroutineScope? = null) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val screenScope = rememberCoroutineScope()
    val scope = refreshScope ?: screenScope
    val data by OnlineStore.data.collectAsState()
    val feedState by OnlineHomeFeed.state.collectAsState()
    val forYouState by OnlineForYou.state.collectAsState()
    val nowOnline by remember { derivedStateOf { Playback.now?.onlineId } }
    val resume = remember(data.resume, data.tracks, nowOnline) {
        data.resume?.takeUnless { it.videoId == nowOnline }?.let { r ->
            data.track(r.videoId)?.let { it to r.positionMs }
        }
    }
    val recent = remember(data.recent, data.tracks) { data.recentTracks.take(20) }
    val favorites = remember(data.favorites, data.tracks) { data.favoriteTracks.take(20) }
    val artists = remember(data.playCounts, data.favorites, data.tracks) { data.topArtists() }
    val collections = remember(data.collections) { data.collections.take(16) }
    LaunchedEffect(Unit) {
        scope.launch {
            withContext(Dispatchers.IO) { OnlineHomeFeed.init(context.applicationContext) }
            launch { OnlineHomeFeed.refresh() }
            launch { OnlineForYou.refresh() }
        }
    }
    // Histórico novo (primeira música tocada) libera as seções pessoais.
    LaunchedEffect(data.recent.isNotEmpty()) {
        if (data.recent.isNotEmpty() && forYouState is OnlineForYou.State.NotEnoughHistory) OnlineForYou.refresh(force = true)
    }
    val refreshAll: () -> Unit = {
        scope.launch { OnlineHomeFeed.refresh(force = true) }
        scope.launch { OnlineForYou.refresh(force = true) }
    }
    val feed = feedState.feed
    val refreshing = (feedState is OnlineHomeFeed.State.Loading && feed != null) ||
        (forYouState is OnlineForYou.State.Loading && forYouState.picks != null)
    val picks = forYouState.picks

    PullToRefreshBox(isRefreshing = refreshing, onRefresh = refreshAll, modifier = Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        enterItem(0) { OnlineHomeHeader(onRefresh = refreshAll) }
        enterItem(1) {
            // O campo abre a busca de verdade: aqui ele é só o convite.
            Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                OnlineSearchField("", {}, {}, Modifier.fillMaxWidth(), hint = "Pesquisar músicas, artistas, álbuns…")
                Box(Modifier.matchParentSize().clickable(onClickLabel = "Pesquisar no catálogo") { nav.open(Route.OnlineSearch()) })
            }
        }

        // ── Continuar ouvindo ──
        if (resume != null || collections.isNotEmpty()) {
            item(key = "continue") {
                Column(Modifier.enter(2)) {
                    OnlineSectionHeader("Continuar ouvindo")
                    resume?.let { (track, position) -> ContinueOnlineCard(track, position) }
                    if (collections.isNotEmpty()) CollectionCarousel(collections.take(8), Modifier.padding(top = 14.dp))
                }
            }
        }

        // ── Feitas para sua Onda ──
        when {
            picks != null && picks.forYou.isNotEmpty() -> item(key = "foryou") {
                Column(Modifier.enter(3)) {
                    OnlineSectionHeader("Feitas para sua Onda", subtitle = "A partir de ${picks.seeds.joinToString(", ") { "“$it”" }}")
                    OnlineTrackShelf(picks.forYou, "Feitas para sua Onda", large = true)
                }
            }
            forYouState is OnlineForYou.State.Loading || (forYouState is OnlineForYou.State.Idle && data.recent.isNotEmpty()) -> item(key = "foryou_loading") {
                Column { OnlineSectionHeader("Feitas para sua Onda"); ShelfSkeleton(large = true) }
            }
            forYouState is OnlineForYou.State.Error -> item(key = "foryou_error") {
                Column {
                    OnlineSectionHeader("Feitas para sua Onda")
                    InlineSectionError("Não foi possível falar com o catálogo agora.") { scope.launch { OnlineForYou.refresh(force = true) } }
                }
            }
            else -> Unit // Sem histórico: a seção não existe ainda.
        }

        // ── Descobrir músicas ──
        if (picks != null && picks.discover.isNotEmpty()) {
            item(key = "discover") {
                Column(Modifier.enter(4)) {
                    OnlineSectionHeader("Descobrir músicas", subtitle = "Novas para você, perto do que você ouve")
                    OnlineTrackShelf(picks.discover, "Descobrir")
                }
            }
        }

        // ── Seus artistas ──
        if (artists.isNotEmpty()) {
            item(key = "artists") {
                Column(Modifier.enter(5)) {
                    OnlineSectionHeader("Seus artistas")
                    ArtistCarousel(artists)
                }
            }
        }

        // ── Álbuns e playlists (abertos recentemente além dos que já estão em "Continuar") ──
        val moreCollections = collections.drop(8)
        if (moreCollections.isNotEmpty()) {
            item(key = "collections") {
                Column(Modifier.enter(6)) {
                    OnlineSectionHeader("Álbuns e playlists")
                    CollectionCarousel(moreCollections, Modifier.padding(top = 14.dp))
                }
            }
        }

        // ── Ouvidas recentemente ──
        if (recent.isNotEmpty()) {
            item(key = "recent") {
                Column(Modifier.enter(7)) {
                    OnlineSectionHeader("Ouvidas recentemente", "Histórico") { nav.open(Route.OnlineHistory) }
                    OnlineTrackShelf(recent, "Ouvidas recentemente")
                }
            }
        }
        if (favorites.isNotEmpty()) {
            item(key = "favorites") {
                Column(Modifier.enter(8)) {
                    OnlineSectionHeader("Favoritas online", "Ver todas") { nav.open(Route.OnlineLibrary) }
                    OnlineTrackShelf(favorites, "Favoritas online")
                }
            }
        }

        // ── Do catálogo: só prateleiras que a API realmente devolveu ──
        val sections = feed?.sections.orEmpty()
        sections.forEachIndexed { i, section ->
            item(key = "shelf:${section.title}") {
                Column(Modifier.enter((9 + i).coerceAtMost(14))) {
                    OnlineSectionHeader(section.title, if (section.browseId != null) "Ver mais" else null) {
                        section.browseId?.let { nav.open(Route.OnlineBrowse(it, CatalogKind.PLAYLIST.name, section.title)) }
                    }
                    val kind = remember(section) { OnlineHomeFeed.dominantKind(section) }
                    when (kind) {
                        CatalogKind.SONG -> {
                            val tracks = remember(section) { section.items.mapNotNull { it.toTrack() } }
                            OnlineTrackShelf(tracks, section.title)
                        }
                        else -> OnlineCatalogShelf(section.items, Modifier.padding(top = 14.dp), narrowArtists = true)
                    }
                }
            }
        }
        when (val st = feedState) {
            is OnlineHomeFeed.State.Loading -> if (feed == null) item("feedLoading") {
                Column { OnlineSectionHeader("Do catálogo"); ShelfSkeleton(); ShelfSkeleton() }
            }
            is OnlineHomeFeed.State.Error -> item("feedError") {
                if (feed == null) OnlineError(st.message, { scope.launch { OnlineHomeFeed.refresh(force = true) } }, Modifier.padding(top = 24.dp))
                else Text(st.message, style = OndaType.Tiny, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
            }
            else -> Unit
        }
        val nothingYet = recent.isEmpty() && favorites.isEmpty() && resume == null && collections.isEmpty() &&
            sections.isEmpty() && feedState !is OnlineHomeFeed.State.Loading && feedState !is OnlineHomeFeed.State.Error
        if (nothingYet) {
            enterItem(9) { OnlineEmptyState() }
        }
        item { Spacer(Modifier.height(LocalBottomSpace.current)) }
    }
    }
}

/** Cabeçalho: identidade Onda Max, atualizar, histórico e ajustes. Busca e biblioteca têm abas próprias. */
@Composable
private fun OnlineHomeHeader(onRefresh: () -> Unit) {
    val nav = LocalNav.current
    val look by com.interbus.ondaplayer.data.OndaSettings.appearance.collectAsState()
    Column {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // Toque longo no logo abre direto o Audio Lab.
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = {}, onLongClick = { nav.open(Route.Labs) }, onLongClickLabel = "Abrir o Audio Lab"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(OndaIcons.Globe, null, Modifier.size(28.dp), tint = OndaColors.Accent)
            Spacer(Modifier.width(8.dp))
            Text("onda max.", style = OndaType.Display.copy(fontSize = OndaType.Title.fontSize * 1.22f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CircleButton(OndaIcons.Refresh, "Atualizar", onRefresh, size = 40.dp, iconSize = 18.dp)
            CircleButton(OndaIcons.History, "Histórico", { nav.open(Route.OnlineHistory) }, size = 40.dp, iconSize = 18.dp)
            CircleButton(OndaIcons.Sliders, "Ajustes", { nav.open(Route.Settings) }, size = 40.dp, iconSize = 18.dp)
        }
    }
    if (look.welcome && look.name.isNotBlank()) {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val hello = when (hour) { in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; else -> "Boa noite" }
        Text("$hello, ${look.name.trim()}", style = OndaType.Title, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp))
    }
    }
}

@Composable
private fun OnlineEmptyState() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(OndaIcons.Globe, null, Modifier.size(44.dp), tint = OndaColors.Faint)
        Text("Seu Onda, agora online", style = OndaType.CardTitle, modifier = Modifier.padding(top = 14.dp))
        Text(
            "Pesquise uma música ou cole um link. O que você tocar aparece aqui, e o Onda Flow começa a aprender o seu gosto.",
            style = OndaType.Small, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Erro de uma seção só: discreto, com tentar de novo, sem bloquear a Home. */
@Composable
private fun InlineSectionError(message: String, onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).clip(RoundedCornerShape(18.dp))
            .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(18.dp))
            .clickable(onClickLabel = "Tentar de novo", onClick = onRetry).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Info, null, Modifier.size(18.dp), tint = OndaColors.Soft)
        Text(message, style = OndaType.Small, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
        Icon(OndaIcons.Refresh, "Tentar de novo", Modifier.size(18.dp), tint = OndaColors.Soft)
    }
}

/** Esqueleto discreto de uma prateleira enquanto carrega. */
@Composable
private fun ShelfSkeleton(large: Boolean = false) {
    val size = if (large) 148.dp else 112.dp
    Row(Modifier.padding(start = 20.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(4) {
            Column {
                Box(Modifier.size(size).clip(RoundedCornerShape(18.dp)).background(Color(0x12FFFFFF)))
                Box(Modifier.padding(top = 10.dp).width(size * 0.8f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x12FFFFFF)))
                Box(Modifier.padding(top = 6.dp).width(size * 0.5f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x0CFFFFFF)))
            }
        }
    }
}

/** Seus artistas: capa redonda de uma música deles, nome e quanto você ouviu. */
@Composable
private fun ArtistCarousel(artists: List<OnlineArtistStat>) {
    val nav = LocalNav.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 14.dp)) {
        items(artists, key = { it.name }) { a ->
            Column(
                Modifier.width(96.dp).clickable(onClickLabel = "Procurar ${a.name}") { nav.open(Route.OnlineSearch(a.name)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Cover(CoverRef(0L, 0L, a.artUrl), Modifier.size(96.dp), androidx.compose.foundation.shape.CircleShape)
                Text(a.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                Text(
                    when {
                        a.favorites > 0 && a.plays > 0 -> "${plural(a.plays, "vez", "vezes")} · ♥ ${a.favorites}"
                        a.favorites > 0 -> "♥ ${a.favorites}"
                        else -> plural(a.plays, "vez", "vezes")
                    },
                    style = OndaType.Tiny, maxLines = 1,
                )
            }
        }
    }
}

/** Álbuns, playlists e artistas abertos: tocar volta para a página deles. */
@Composable
private fun CollectionCarousel(collections: List<OnlineCollection>, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
        items(collections, key = { it.id }) { c ->
            val artist = c.kind == CatalogKind.ARTIST.name
            Column(Modifier.width(132.dp).clickable { nav.open(Route.OnlineBrowse(c.id, c.kind, c.title, c.subtitle, c.artUrl)) }) {
                Cover(CoverRef(0L, 0L, c.artUrl), Modifier.size(132.dp), if (artist) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(18.dp))
                Text(c.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                val kind = runCatching { CatalogKind.valueOf(c.kind).label }.getOrDefault("")
                Text(listOf(kind, c.subtitle).filter { it.isNotBlank() }.joinToString(" · "), style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun OnlineSectionHeader(title: String, action: String? = null, subtitle: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 26.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OndaType.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        if (action != null && onAction != null) {
            Text(action, style = OndaType.Small.copy(color = OndaColors.Soft), modifier = Modifier.clickable(onClick = onAction))
        }
    }
}

/** Prateleira horizontal de músicas online (capa quadrada + título + artista). */
@Composable
internal fun OnlineTrackShelf(tracks: List<OnlineTrack>, origin: String, large: Boolean = false) {
    val size = if (large) 148.dp else 112.dp
    val trackKeys = remember(tracks) { tracks.keysById { "track:${it.videoId}" } }
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 14.dp)) {
        itemsIndexed(tracks, key = { i, _ -> trackKeys[i] }) { index, t ->
            Column(Modifier.width(size).clickable { Playback.playOnline(tracks, index, from = origin) }) {
                Cover(t.coverRef(), Modifier.size(size), RoundedCornerShape(18.dp), large = large)
                Text(t.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                Text(t.artist, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Continuar ouvindo": a última música online, do ponto em que parou. */
@Composable
private fun ContinueOnlineCard(track: OnlineTrack, positionMs: Long) {
    val nav = LocalNav.current
    Box(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp).height(150.dp).clip(RoundedCornerShape(26.dp))
            .border(1.dp, OndaColors.Line, RoundedCornerShape(26.dp))
            .clickable {
                Playback.playOnline(listOf(track), 0, from = "Continuar ouvindo")
                Playback.controller?.let { if (positionMs > 5000) it.seekTo(positionMs) }
                nav.openPlayer()
            },
    ) {
        BlurredBackdrop(track.coverRef(), Modifier.fillMaxSize(), radius = 60.dp, alpha = 0.9f)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xCC0B0B0A), 0.6f to Color(0x660B0B0A), 1f to Color(0x1A0B0B0A))))
        Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.coverRef(), Modifier.size(118.dp), RoundedCornerShape(20.dp))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                SectionLabel("Continuar ouvindo")
                Text(track.title, style = OndaType.CardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(track.artist, style = OndaType.Small.copy(color = OndaColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (track.durationMs > 0) {
                    Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF))) {
                        Box(Modifier.fillMaxWidth((positionMs.toFloat() / track.durationMs).coerceIn(0.02f, 1f)).height(3.dp).background(OndaColors.Accent))
                    }
                    Text("${formatDuration(positionMs)} de ${formatDuration(track.durationMs)}", style = OndaType.Tiny, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** Favoritas e histórico online. */
@Composable
fun OnlineLibraryScreen(initialTab: Int = 0) {
    val nav = LocalNav.current
    val online by OnlineStore.data.collectAsState()
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(initialTab) }
    val favorites = remember(online.favorites, online.tracks) { online.favoriteTracks }
    val recent = remember(online.recent, online.tracks) { online.recentTracks }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackHeader("Biblioteca online", nav.back)
        Row(Modifier.padding(start = 20.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Favoritas (${favorites.size})", tab == 0) { tab = 0 }
            Chip("Histórico (${recent.size})", tab == 1) { tab = 1 }
        }
        val list = if (tab == 0) favorites else recent
        val origin = if (tab == 0) "Favoritas online" else "Histórico online"
        androidx.compose.runtime.key(tab) {
            LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp)) {
                if (list.isNotEmpty()) {
                    item("actions") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Tocar", OndaIcons.Play, { Playback.playOnline(list, 0, from = origin) }, height = 44.dp)
                            PillButton("Aleatório", OndaIcons.Shuffle, { Playback.playOnline(list, shuffle = true, from = origin) }, background = Color(0x1AFFFFFF), content = OndaColors.Text, height = 44.dp)
                            if (tab == 1) PillButton("Limpar", null, { OnlineStore.clearHistory() }, background = Color.Transparent, content = OndaColors.Muted, height = 44.dp)
                        }
                    }
                    itemsIndexed(list, key = { _, t -> t.videoId }) { i, t -> OnlineRow(t, list, i, origin) }
                } else {
                    item("empty") {
                        Text(
                            if (tab == 0) "Toque no coração de uma música online para guardá-la aqui." else "O que você ouvir online aparece aqui.",
                            style = OndaType.Small, modifier = Modifier.padding(24.dp),
                        )
                    }
                }
                item { Spacer(Modifier.height(LocalBottomSpace.current)) }
            }
        }
    }
}
