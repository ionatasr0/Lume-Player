package com.interbus.ondaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.OnlineStore
import com.interbus.ondaplayer.online.CatalogFilter
import com.interbus.ondaplayer.online.CatalogItem
import com.interbus.ondaplayer.online.CatalogKind
import com.interbus.ondaplayer.online.CatalogPage
import com.interbus.ondaplayer.online.CatalogSource
import com.interbus.ondaplayer.online.CatalogState
import com.interbus.ondaplayer.online.OnlineCatalog
import com.interbus.ondaplayer.online.OnlineIds
import com.interbus.ondaplayer.online.OnlineTrack
import com.interbus.ondaplayer.playback.CoverRef
import com.interbus.ondaplayer.playback.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

// ───────────────────────── Peças compartilhadas ─────────────────────────

internal fun CatalogItem.coverRef(): CoverRef = CoverRef(0L, 0L, thumbnail ?: if (kind == CatalogKind.SONG) OnlineIds.fallbackThumbnail(id) else null)
internal fun OnlineTrack.coverRef(): CoverRef = CoverRef(0L, 0L, artUrl)

/** Marca de teste das linhas de música online (busca, álbum, biblioteca). */
internal const val ONLINE_SONG_ROW = "online-song-row"

/** Linha de música online: igual à [TrackRow], mas com capa por URL e fila online. */
@Composable
fun OnlineRow(
    track: OnlineTrack,
    queue: List<OnlineTrack>,
    index: Int,
    origin: String,
    leading: TrackLeading = TrackLeading.Cover,
    onPlay: (List<OnlineTrack>, Int) -> Unit = { q, i -> Playback.playOnline(q, i, from = origin) },
) {
    val nav = LocalNav.current
    val playing by remember(track.videoId) {
        derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
            Playback.now?.onlineId == track.videoId
        }
    }
    val titleColor by animateColorAsState(if (playing) OndaColors.Accent else OndaColors.Text, label = "onlineRowTitle")
    val rowBg by animateColorAsState(if (playing) Color(0x14FFFFFF) else Color.Transparent, label = "onlineRowBg")
    Row(
        Modifier
            .then(if (index < 14) Modifier.enter(index) else Modifier)
            .testTag(ONLINE_SONG_ROW)
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .clickable { onPlay(queue, index) }
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (leading) {
            TrackLeading.Cover -> Cover(track.coverRef(), Modifier.size(46.dp), RoundedCornerShape(12.dp))
            TrackLeading.Number -> Text(
                "${index + 1}",
                style = OndaType.Small.copy(color = if (playing) OndaColors.Accent else OndaColors.Muted),
                modifier = Modifier.width(28.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = OndaType.Body.copy(color = titleColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                track.artist.takeIf { it.isNotBlank() && leading == TrackLeading.Cover },
                track.durationMs.takeIf { it > 0 }?.let(::formatDuration),
            ).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Opções da faixa", role = Role.Button) { nav.manageOnline(track) },
            contentAlignment = Alignment.Center,
        ) { Icon(OndaIcons.MoreVert, "Opções da faixa", Modifier.size(18.dp), tint = OndaColors.Muted) }
    }
}

/** Álbum, artista ou playlist do catálogo em linha (busca) — artista com capa redonda. */
@Composable
internal fun OnlineItemRow(item: CatalogItem, index: Int, onClick: () -> Unit) {
    Row(
        Modifier.then(if (index < 14) Modifier.enter(index) else Modifier)
            .fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(item.coverRef(), Modifier.size(46.dp), if (item.kind == CatalogKind.ARTIST) CircleShape else RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(item.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(item.kind.label, item.description).filter(String::isNotBlank).joinToString(" · "),
                style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(OndaIcons.ChevronRight, null, Modifier.size(18.dp), tint = OndaColors.Faint)
    }
}

/** Cartão quadrado para prateleiras (Home, álbuns do artista). */
@Composable
internal fun OnlineTile(item: CatalogItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Cover(item.coverRef(), Modifier.fillMaxWidth().aspectRatio(1f), if (item.kind == CatalogKind.ARTIST) CircleShape else RoundedCornerShape(18.dp))
        Text(item.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        val sub = item.description.ifBlank { item.kind.label }
        Text(sub, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun OnlineCatalogShelf(entries: List<CatalogItem>, modifier: Modifier = Modifier, narrowArtists: Boolean = false) {
    val nav = LocalNav.current
    val keys = remember(entries) { entries.keysById { "${it.kind}:${it.id}" } }
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
        itemsIndexed(entries, key = { index, _ -> keys[index] }, contentType = { _, entry -> entry.kind }) { _, entry ->
            OnlineTile(entry, Modifier.width(if (narrowArtists && entry.kind == CatalogKind.ARTIST) 112.dp else 132.dp)) {
                nav.openCatalogItem(entry)
            }
        }
    }
}

internal fun OndaNav.openCatalogItem(item: CatalogItem) {
    when (item.kind) {
        CatalogKind.SONG -> item.toTrack()?.let { Playback.playOnline(listOf(it), 0, from = "Onda Online") }
        else -> open(Route.OnlineBrowse(item.id, item.kind.name, item.title, item.description, item.thumbnail))
    }
}

/** Campo de busca do Onda (o mesmo desenho da busca local). */
@Composable
internal fun OnlineSearchField(
    query: String,
    onChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null,
    hint: String = "Músicas, artistas, álbuns ou link",
) {
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(OndaColors.Surface)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Muted)
        Box(Modifier.weight(1f).padding(start = 10.dp)) {
            if (query.isEmpty()) Text(hint, style = OndaType.Body.copy(color = OndaColors.Faint, fontWeight = FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = OndaType.Body.copy(fontWeight = FontWeight.Normal),
                cursorBrush = SolidColor(OndaColors.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
            )
        }
        if (query.isNotEmpty()) {
            Icon(OndaIcons.Close, "Limpar", Modifier.size(18.dp).clip(CircleShape).clickable { onChange("") }, tint = OndaColors.Muted)
        }
    }
}

@Composable
internal fun OnlineError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(OndaIcons.Info, null, Modifier.size(28.dp), tint = OndaColors.Soft)
        Text(message, style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        PillButton("Tentar de novo", OndaIcons.Refresh, onRetry, Modifier.padding(top = 16.dp), background = Color(0x26FFFFFF), content = OndaColors.Text, height = 44.dp)
    }
}

@Composable
internal fun OnlineLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = OndaColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
    }
}

// ───────────────────────── Busca online ─────────────────────────

@Composable
internal fun OnlineSearchScreen(
    initialQuery: String = "",
    /** Como aba da barra: sem voltar e sem abrir o teclado sozinha. */
    asTab: Boolean = false,
    catalog: () -> CatalogSource = { OnlineCatalog.handle() },
    // Resultado de busca não é uma playlist: toca só a música escolhida, e o Onda Flow continua
    // com músicas parecidas. Antes, os ~20 resultados entravam na fila como escolhas do usuário.
    onPlaySong: (List<OnlineTrack>, Int) -> Unit = ::playSearchResult,
) = OnlineSearchContent(initialQuery, asTab, catalog, null, onPlaySong)

@Composable
internal fun OnlineSearchScreen(initialQuery: String = "", asTab: Boolean = false, retainedState: CatalogState) =
    OnlineSearchContent(initialQuery, asTab, { OnlineCatalog.handle() }, retainedState, ::playSearchResult)

private fun playSearchResult(queue: List<OnlineTrack>, index: Int) {
    queue.getOrNull(index)?.let { Playback.playOnline(listOf(it), 0, from = "Busca online") }
}

@Composable
private fun OnlineSearchContent(
    initialQuery: String,
    asTab: Boolean,
    catalog: () -> CatalogSource,
    retainedState: CatalogState?,
    onPlaySong: (List<OnlineTrack>, Int) -> Unit,
) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val state = retainedState ?: remember { CatalogState(scope, catalog) }
    if (retainedState == null) {
        DisposableEffect(state) { onDispose { state.close() } }
    }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (!state.searched && initialQuery.isNotBlank()) state.search(initialQuery)
        else if (!opened && !asTab) runCatching { focus.requestFocus() }
        opened = true
    }
    val submit = {
        val link = com.interbus.ondaplayer.online.YouTubeSelection.parse(query)
        focusManager.clearFocus()
        if (link != null) Playback.pendingOnlineLink = query.trim() else state.search(query)
    }
    val entries = state.page.items
    val songQueue = remember(entries) { entries.mapNotNull { it.toTrack() } }
    val others = remember(entries) { entries.filter { it.kind != CatalogKind.SONG } }
    val songKeys = remember(songQueue) { songQueue.keysById { "track:${it.videoId}" } }
    val otherKeys = remember(others) { others.keysById { "${it.kind}:${it.id}" } }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!asTab) CircleButton(OndaIcons.Back, "Voltar", nav.back)
            OnlineSearchField(query, { query = it }, submit, Modifier.weight(1f).padding(start = if (asTab) 0.dp else 10.dp), focus)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CatalogFilter.entries.forEach { f ->
                Chip(f.label, state.filter == f) { if (query.isNotBlank()) state.search(query, f) }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (state.loading && state.page.items.isEmpty()) item("loading") { OnlineLoading() }
            state.error?.let { e -> item("error") { OnlineError(e, { state.retry() }) } }
            if (!state.loading && state.error == null && state.searched && state.page.items.isEmpty()) {
                item("empty") { Text("Nada encontrado para “${query.trim()}”.", style = OndaType.Small, modifier = Modifier.padding(24.dp)) }
            }
            if (!state.searched && !state.loading) {
                item("hint") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(OndaIcons.Globe, null, Modifier.size(40.dp), tint = OndaColors.Faint)
                        Text("Pesquise no catálogo online", style = OndaType.CardTitle, modifier = Modifier.padding(top = 14.dp))
                        Text("Músicas, artistas, álbuns e playlists. Cole um link do YouTube Music para abrir direto.", style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (others.isNotEmpty()) {
                item("othersLabel") { SectionLabel(if (state.filter == CatalogFilter.ALL) "Álbuns, artistas e playlists" else state.filter.label, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp)) }
                itemsIndexed(others, key = { i, _ -> otherKeys[i] }, contentType = { _, entry -> entry.kind }) { i, item -> OnlineItemRow(item, i) { nav.openCatalogItem(item) } }
            }
            if (songQueue.isNotEmpty()) {
                if (others.isNotEmpty()) item("songsLabel") { SectionLabel("Músicas", Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp)) }
                itemsIndexed(songQueue, key = { i, _ -> songKeys[i] }, contentType = { _, _ -> CatalogKind.SONG }) { i, t -> OnlineRow(t, songQueue, i, "Busca online", onPlay = onPlaySong) }
            }
            if (state.page.continuation != null && state.error == null) {
                item("more") {
                    if (state.loading) OnlineLoading() else Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        PillButton("Carregar mais", null, state::more, background = Color(0x1AFFFFFF), content = OndaColors.Text, height = 44.dp)
                    }
                }
            }
            item { Spacer(Modifier.height(LocalBottomSpace.current)) }
        }
    }
}

// ───────────────────────── Álbum · Artista · Playlist ─────────────────────────

private class BrowseContent(val page: CatalogPage) {
    val tracks = page.items.mapNotNull { it.toTrack() }
    val trackKeys = tracks.keysById { "track:${it.videoId}" }
    val durationMs = tracks.sumOf { it.durationMs }
    val shelves = page.sections.mapNotNull { section ->
        val items = section.items.filter { it.kind != CatalogKind.SONG }
        section.copy(items = items).takeIf { items.isNotEmpty() }
    }
    val shelfKeys = shelves.keysById { "shelf:${it.browseId ?: it.title}" }
}

internal class OnlineBrowseState {
    private var content by mutableStateOf<BrowseContent?>(null)
    val page get() = content?.page
    val tracks get() = content?.tracks.orEmpty()
    val trackKeys get() = content?.trackKeys.orEmpty()
    val durationMs get() = content?.durationMs ?: 0L
    val shelves get() = content?.shelves.orEmpty()
    val shelfKeys get() = content?.shelfKeys.orEmpty()

    suspend fun show(page: CatalogPage) {
        content = withContext(Dispatchers.Default) { BrowseContent(page) }
    }
}

/** Página de uma coleção do catálogo: a capa se dissolve no fundo, como no álbum local. */
@Composable
fun OnlineBrowseScreen(route: Route.OnlineBrowse) =
    OnlineBrowseScreen(route, remember(route.id) { OnlineBrowseState() })

@Composable
internal fun OnlineBrowseScreen(route: Route.OnlineBrowse, state: OnlineBrowseState) {
    val nav = LocalNav.current
    val landscape = LocalLandscape.current
    var loading by remember(route.id) { mutableStateOf(state.page == null) }
    var error by remember(route.id) { mutableStateOf<String?>(null) }
    var attempt by remember(route.id) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(route.id, attempt) {
        if (state.page != null && attempt == 0) return@LaunchedEffect
        loading = true
        error = null
        try {
            val loaded = OnlineCatalog.browse(route.id)
            state.show(loaded)
            // Volta a ela pela Home ("Continuar ouvindo" / "Álbuns e playlists").
            if (route.kind != CatalogKind.SONG.name && !route.id.startsWith("FE")) {
                val h = loaded.header
                OnlineStore.rememberCollection(com.interbus.ondaplayer.data.OnlineCollection(
                    id = route.id, kind = route.kind,
                    title = h?.title ?: route.title,
                    subtitle = h?.subtitle?.ifBlank { null } ?: route.subtitle,
                    artUrl = route.artUrl ?: h?.thumbnail,
                    at = System.currentTimeMillis(),
                ))
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            error = "Não foi possível abrir ${route.kind.lowercase().let { if (it == "album") "o álbum" else if (it == "artist") "o artista" else "a playlist" }}. Confira a conexão."
        } finally { loading = false }
    }
    fun loadMore() {
        val current = state.page ?: return
        val cursor = current.continuation ?: return
        if (loading) return
        loading = true
        scope.launch {
            try {
                val next = OnlineCatalog.browse(route.id, cursor)
                val merged = withContext(Dispatchers.Default) {
                    val known = current.items.mapTo(HashSet()) { it.kind to it.id }
                    current.copy(
                        items = current.items + next.items.filter { known.add(it.kind to it.id) },
                        continuation = next.continuation.takeIf { it != cursor },
                    )
                }
                state.show(merged)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                state.show(current.copy(continuation = null))
            } finally {
                loading = false
            }
        }
    }

    val page = state.page
    val header = page?.header
    val title = header?.title ?: route.title
    val subtitle = header?.subtitle?.ifBlank { null } ?: route.subtitle
    val art = route.artUrl ?: header?.thumbnail
    val tracks = state.tracks
    val shelves = state.shelves
    val trackKeys = state.trackKeys
    val shelfKeys = state.shelfKeys
    val durationMs = state.durationMs
    val cover = CoverRef(0L, 0L, art)
    val listState = rememberLazyListState()
    val heroShift by remember { derivedStateOf { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 2000 } }
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, page?.continuation) { if (nearEnd && page?.continuation != null) loadMore() }

    Box(Modifier.fillMaxSize().background(OndaColors.Bg)) {
        BlurredBackdrop(cover, Modifier.fillMaxSize(), alpha = 0.85f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x1A0C0806), 0.45f to Color(0x8C0C0806), 0.8f to Color(0xF20B0B0A), 1f to OndaColors.Bg)))
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item(key = "hero") {
                Box(Modifier.fillMaxWidth()) {
                    FadingCover(
                        cover,
                        Modifier.fillMaxWidth().then(if (landscape) Modifier.height(260.dp) else Modifier.aspectRatio(1f))
                            .graphicsLayer { translationY = heroShift * 0.4f },
                    )
                    Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(title, style = OndaType.Hero, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotBlank()) Text(subtitle, style = OndaType.Small.copy(color = Color(0xB8F4F3EE)), modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val meta = listOfNotNull(
                            "Online",
                            tracks.takeIf { it.isNotEmpty() }?.let { plural(it.size, "música", "músicas") },
                            durationMs.takeIf { it > 0 }?.let(::formatLong),
                        ).joinToString(" · ")
                        Text(meta, style = OndaType.Small.copy(color = Color(0xB8F4F3EE)), modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (tracks.isNotEmpty()) item(key = "actions") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassCircle(OndaIcons.Shuffle, "Aleatório", { Playback.playOnline(tracks, shuffle = true, from = title) }, size = 52.dp)
                    PillButton("Tocar", OndaIcons.Play, { Playback.playOnline(tracks, 0, from = title) })
                    OnlineQueueAllMenu(tracks)
                }
            }
            if (loading && page == null) item("loading") { OnlineLoading(Modifier.padding(top = 24.dp)) }
            error?.let { e -> item("error") { OnlineError(e, { attempt++ }, Modifier.padding(top = 16.dp)) } }
            shelves.forEachIndexed { index, shelf ->
                item(key = shelfKeys[index]) {
                    Column(Modifier.padding(bottom = 18.dp)) {
                        SectionLabel(shelf.title, Modifier.padding(horizontal = 20.dp))
                        OnlineCatalogShelf(shelf.items, Modifier.padding(top = 12.dp))
                    }
                }
            }
            if (tracks.isNotEmpty() && shelves.isNotEmpty()) item("tracksLabel") { SectionLabel("Músicas", Modifier.padding(start = 20.dp, bottom = 6.dp)) }
            if (page != null && tracks.isEmpty() && shelves.isEmpty() && error == null && !loading) {
                item("empty") { Text("Nada para tocar aqui.", style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp)) }
            }
            itemsIndexed(tracks, key = { i, _ -> trackKeys[i] }, contentType = { _, _ -> CatalogKind.SONG }) { i, t ->
                OnlineRow(t, tracks, i, title, if (route.kind == CatalogKind.ALBUM.name) TrackLeading.Number else TrackLeading.Cover)
            }
            if (page?.continuation != null && loading) item("more") { OnlineLoading() }
            item { Spacer(Modifier.height(LocalBottomSpace.current)) }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            GlassCircle(OndaIcons.Back, "Voltar", nav.back)
        }
    }
}

@Composable
private fun OnlineQueueAllMenu(tracks: List<OnlineTrack>) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.background(Color(0x40000000), RoundedCornerShape(50))) {
            GlassCircle(OndaIcons.Plus, "Adicionar tudo à fila", { open = true }, size = 52.dp)
        }
        androidx.compose.material3.DropdownMenu(open, { open = false }, containerColor = OndaColors.Surface2) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Tocar tudo a seguir", style = OndaType.Body) }, onClick = { open = false; Playback.playNextOnline(tracks) })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Adicionar tudo à fila", style = OndaType.Body) }, onClick = { open = false; Playback.addToQueueOnline(tracks) })
        }
    }
}

// ───────────────────────── Opções da música online ─────────────────────────

@Composable
internal fun OnlineTrackDialog(track: OnlineTrack, onDismiss: () -> Unit) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val online by OnlineStore.data.collectAsState()
    val favorite = online.isFavorite(track.videoId)
    var addingToPlaylist by remember { mutableStateOf(false) }
    if (addingToPlaylist) AddToPlaylistDialog(track) { addingToPlaylist = false }
    ManagementFrame(onDismiss) {
        Column(Modifier.fillMaxSize().background(ManagementColors.Background).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 39.dp, bottom = 48.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 112.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1B374D)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track.coverRef(), Modifier.size(81.dp), RoundedCornerShape(18.dp))
                Column(Modifier.weight(1f).padding(start = 13.dp).align(Alignment.Top)) {
                    Text(track.title, style = OndaType.Small.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(7.dp))
                    Text(track.artist, style = OndaType.Small.copy(fontSize = 14.sp, color = Color(0xFFD1DCE5)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(12.dp))
                    Text(listOfNotNull("Online", track.album.ifBlank { null }, track.durationMs.takeIf { it > 0 }?.let(::formatDuration)).joinToString(" · "), style = OndaType.Small.copy(fontSize = 11.sp, color = Color(0xFFD1DCE5)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("☷", "Tocar a seguir") { Playback.playNextOnline(listOf(track)); onDismiss() },
                    Triple("☷+", "Fim da fila") { Playback.addToQueueOnline(listOf(track)); onDismiss() },
                    Triple(if (favorite) "♥" else "♡", if (favorite) "Favoritada" else "Favoritar") {
                        OnlineStore.toggleFavorite(track)
                        com.interbus.ondaplayer.flow.OndaFlow.onFavoriteToggled(com.interbus.ondaplayer.flow.FlowTrack.of(track), favorite = !favorite)
                    },
                ).forEach { (symbol, label, action) ->
                    Column(
                        Modifier.weight(1f).heightIn(min = 83.dp).clip(RoundedCornerShape(20.dp)).background(ManagementColors.Surface).clickable(role = Role.Button, onClick = action).padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically),
                    ) {
                        Text(symbol, style = OndaType.Small.copy(fontSize = 23.sp, color = if (label == "Favoritada") ManagementColors.Accent else ManagementColors.Text))
                        Text(label, style = OndaType.Small.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White), maxLines = 1)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 30.dp).clip(RoundedCornerShape(25.dp)).background(ManagementColors.Surface)) {
                ManagementAction("▶", "Tocar agora", { Playback.playOnline(listOf(track), 0, from = "Onda Online"); onDismiss() }, height = 65)
                ManagementAction("☰", "Adicionar a uma playlist", { addingToPlaylist = true }, height = 65)
                ManagementAction("♙", "Procurar o artista", { onDismiss(); nav.open(Route.OnlineSearch(track.artist)) }, height = 65)
                if (track.album.isNotBlank()) ManagementAction("◎", "Procurar o álbum", { onDismiss(); nav.open(Route.OnlineSearch("${track.album} ${track.artist}".trim())) }, height = 65)
                ManagementAction("↗", "Compartilhar link", { shareOnline(context, track) }, height = 65)
                ManagementAction("⧉", "Abrir no YouTube Music", {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(OnlineIds.shareUrl(track.videoId))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, height = 65)
                HorizontalDivider(Modifier.padding(horizontal = 15.dp, vertical = 8.dp), color = Color(0xFF34343A))
                Text(
                    "Música transmitida pela internet. A disponibilidade depende do catálogo.",
                    style = OndaType.Small.copy(fontSize = 11.sp, color = Color(0xFF9C9CA4)),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
        }
    }
}
