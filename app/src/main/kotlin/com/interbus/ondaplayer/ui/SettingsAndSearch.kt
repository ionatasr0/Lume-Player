package com.interbus.ondaplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.OndaSettings
import com.interbus.ondaplayer.data.OndaTab
import java.text.Normalizer
import java.util.Locale

// ───────────────────────── Ajustes › Barra de navegação ─────────────────────────

private val tabNotes = mapOf(
    OndaTab.Inicio to "Sempre visível",
    OndaTab.Pastas to "Navegar pelo armazenamento",
    OndaTab.Playlists to "Suas listas e as automáticas",
    OndaTab.Labs to "Equalizador e efeitos",
    OndaTab.Radio to "FM e rádios pela internet",
)

@Composable
fun NavSettingsScreen() {
    val nav = LocalNav.current
    val cfg by OndaSettings.tabs.collectAsState()
    val rowHeight = 64.dp
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    var dragging by remember { mutableStateOf<OndaTab?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
            BackHeader("Ajustes", nav.back)
            Text("Barra de navegação", style = OndaType.Display.copy(fontSize = OndaType.Display.fontSize * 0.94f), modifier = Modifier.padding(start = 20.dp, top = 18.dp, end = 20.dp))
            Text(
                "Tire o que você não usa. Segure e arraste ⠿ para mudar a ordem.",
                style = OndaType.Small.copy(fontSize = OndaType.Body.fontSize * 0.93f),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
            )
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp).clip(RoundedCornerShape(24.dp))
                    .background(OndaColors.Surface).border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
            ) {
                cfg.order.forEachIndexed { index, tab -> key(tab) {
                    val isDragging = dragging == tab
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffset else 0f
                                shadowElevation = if (isDragging) 16f else 0f
                            }
                            .background(if (isDragging) OndaColors.Surface2 else Color.Transparent),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(36.dp).pointerInput(tab) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = tab; dragOffset = 0f },
                                    onDragEnd = { dragging = null; dragOffset = 0f },
                                    onDragCancel = { dragging = null; dragOffset = 0f },
                                ) { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val current = OndaSettings.tabs.value.order
                                    val pos = current.indexOf(tab)
                                    if (dragOffset > rowPx * 0.6f && pos < current.lastIndex) {
                                        OndaSettings.updateTabs { it.copy(order = it.order.toMutableList().apply { add(pos + 1, removeAt(pos)) }) }
                                        dragOffset -= rowPx
                                    } else if (dragOffset < -rowPx * 0.6f && pos > 0) {
                                        OndaSettings.updateTabs { it.copy(order = it.order.toMutableList().apply { add(pos - 1, removeAt(pos)) }) }
                                        dragOffset += rowPx
                                    }
                                }
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(OndaIcons.Grip, "Arrastar ${tab.label}", Modifier.size(18.dp), tint = OndaColors.Faint) }
                        Box(Modifier.padding(start = 6.dp).size(38.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface3), contentAlignment = Alignment.Center) {
                            Icon(tab.icon(), null, Modifier.size(20.dp), tint = OndaColors.Text)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(tab.label, style = OndaType.Body)
                            Text(tabNotes[tab].orEmpty(), style = OndaType.Tiny)
                        }
                        val locked = tab == OndaTab.Inicio
                        OndaSwitch(locked || tab !in cfg.hidden, { on ->
                            OndaSettings.updateTabs { c -> c.copy(hidden = if (on) c.hidden - tab else c.hidden + tab) }
                        }, enabled = !locked)
                    }
                    if (index < cfg.order.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(OndaColors.Line))
                } }
            }
            Text("Prévia", style = OndaType.Label, modifier = Modifier.padding(start = 20.dp, top = 26.dp, bottom = 12.dp))
            DockTabs(cfg.visible, OndaTab.Inicio, {}, Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(LocalBottomSpace.current + 24.dp))
        }
    }
}

// ───────────────────────── Busca ─────────────────────────

private val accents = Regex("\\p{M}+")

private fun String.fold(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(accents, "")

/** Textos da biblioteca já sem acento e em minúsculas, montados uma vez fora da tela. */
private class SearchIndex(val tracks: List<String>, val albums: List<String>, val artists: List<String>)

@Composable
fun SearchScreen(lib: Library) {
    val nav = LocalNav.current
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val q = query.trim().fold()
    // Antes, cada letra digitada tirava o acento de todas as músicas de novo, na thread da tela.
    val index by androidx.compose.runtime.produceState<SearchIndex?>(null, lib) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            SearchIndex(
                lib.tracks.map { "${it.title} ${it.artist} ${it.album}".fold() },
                lib.albums.map { "${it.title} ${it.artist}".fold() },
                lib.artists.map { it.name.fold() },
            )
        }
    }
    fun <T> pick(all: List<T>, keys: List<String>?, max: Int): List<T> {
        if (q.isEmpty() || keys == null) return emptyList()
        val out = ArrayList<T>()
        for (i in keys.indices) if (keys[i].contains(q)) { out += all[i]; if (out.size == max) break }
        return out
    }
    val tracks = remember(q, index) { pick(lib.tracks, index?.tracks, 60) }
    val albums = remember(q, index) { pick(lib.albums, index?.albums, 20) }
    val artists = remember(q, index) { pick(lib.artists, index?.artists, 20) }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CircleButton(OndaIcons.Back, "Voltar", nav.back)
            Row(
                Modifier.weight(1f).padding(start = 10.dp).height(48.dp).clip(RoundedCornerShape(24.dp)).background(OndaColors.Surface)
                    .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Muted)
                Box(Modifier.weight(1f).padding(start = 10.dp)) {
                    if (query.isEmpty()) Text("Músicas, álbuns, artistas", style = OndaType.Body.copy(color = OndaColors.Faint, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = OndaType.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                        cursorBrush = SolidColor(OndaColors.AccentOnBg),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(OndaIcons.Close, "Limpar", Modifier.size(18.dp).clip(CircleShape).clickable { query = "" }, tint = OndaColors.Muted)
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (artists.isNotEmpty()) {
                item {
                    SectionLabel("Artistas", Modifier.padding(start = 20.dp, top = 20.dp))
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp), modifier = Modifier.padding(top = 12.dp)) {
                        items(artists, key = { it.name }) { a ->
                            Column(Modifier.width(84.dp).padding(end = 8.dp).clickable { nav.open(Route.ArtistR(a.name)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Cover(a.coverAlbum?.id ?: 0L, Modifier.size(72.dp), CircleShape, a.coverAlbum?.firstTrackId ?: 0L)
                                Text(a.name, style = OndaType.Tiny.copy(color = OndaColors.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
            if (albums.isNotEmpty()) {
                item {
                    SectionLabel("Álbuns", Modifier.padding(start = 20.dp, top = 20.dp))
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp), modifier = Modifier.padding(top = 12.dp)) {
                        items(albums, key = { it.id }) { a ->
                            AlbumTile(a, Modifier.width(120.dp).padding(end = 12.dp)) { nav.open(Route.AlbumR(a.id)) }
                        }
                    }
                }
            }
            if (tracks.isNotEmpty()) {
                item { SectionLabel("Músicas", Modifier.padding(start = 20.dp, top = 20.dp, bottom = 6.dp)) }
                itemsIndexed(tracks, key = { _, t -> t.id }) { i, t -> TrackRow(t, tracks, i, origin = "Busca") }
            }
            if (q.isNotEmpty() && tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
                item { Text("Nada encontrado para “${query.trim()}”.", style = OndaType.Small, modifier = Modifier.padding(24.dp)) }
            }
            item { Spacer(Modifier.height(LocalBottomSpace.current)) }
        }
    }
}
