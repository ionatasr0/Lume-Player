package com.interbus.ondaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.interbus.ondaplayer.data.Folder
import com.interbus.ondaplayer.data.Library
import com.interbus.ondaplayer.data.PLAYLIST_COVER_ALBUMS
import com.interbus.ondaplayer.data.Track
import com.interbus.ondaplayer.data.UserStore
import com.interbus.ondaplayer.playback.Playback
import com.interbus.ondaplayer.playback.QueueEntry
import java.util.Locale

// ───────────────────────── Capas de playlist ─────────────────────────

private data class CoverStyle(val key: String, val label: String, val bg: Color, val ink: Color, val text: Color)

private val CoverStyles = listOf(
    CoverStyle("onda", "Capa Onda", OndaColors.Accent, OndaColors.AccentInk, OndaColors.AccentInk),
    CoverStyle("noite", "Capa escura", OndaColors.Surface3, OndaColors.Accent, OndaColors.Text),
    CoverStyle("clara", "Capa clara", OndaColors.Text, OndaColors.Bg, OndaColors.Bg),
)

/** Capa da playlist: as desenhadas da V2 (onda com o nome) ou o mosaico das capas dos álbuns. */
@Composable
fun PlaylistCover(cover: String, name: String, tracks: List<Track>, modifier: Modifier, corner: Dp = 14.dp, showName: Boolean = true) {
    val style = CoverStyles.firstOrNull { it.key == cover }
    if (style == null) {
        Mosaic(tracks, modifier)
        return
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(style.bg)) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(OndaIcons.Wave, null, Modifier.size(if (showName) 30.dp else 26.dp), tint = style.ink)
            if (showName) {
                Text(
                    name.ifBlank { "Sua playlist" },
                    style = OndaType.CardTitle.copy(color = style.text, fontSize = 13.sp, lineHeight = 14.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ───────────────────────── Árvore de pastas ─────────────────────────

/** Pastas do aparelho como árvore: cada pasta conhece as subpastas que também têm músicas. */
internal class FolderTree(private val lib: Library) {
    private val paths = lib.folders.map { it.path }.toSet()

    fun parent(path: String): String? {
        var p = path
        while (true) {
            val i = p.lastIndexOf('/')
            if (i <= 0) return if (path != "/" && "/" in paths) "/" else null
            p = p.substring(0, i)
            if (p in paths) return p
        }
    }

    private val kids: Map<String?, List<Folder>> = lib.folders.groupBy { parent(it.path) }

    fun children(path: String?): List<Folder> = kids[path].orEmpty()

    /** Todas as faixas da pasta e das subpastas. */
    fun subtree(path: String): List<Track> =
        if (path == "/") lib.tracks
        else lib.folders.filter { it.path == path || it.path.startsWith("$path/") }.flatMap { it.tracks }

    fun name(path: String): String = lib.folderByPath[path]?.name ?: path.substringAfterLast('/')

    fun ancestors(path: String): List<String> = generateSequence(parent(path)) { parent(it) }.toList().asReversed()
}

// ───────────────────────── Nova playlist (V2) ─────────────────────────

private enum class NpStep { Pick, Review, Done }

/**
 * Nova playlist V2: nome e capa no topo, faixas escolhidas pelas pastas (com "Todas" de uma vez)
 * ou pela biblioteca, revisão com arrastar para ordenar e, no fim, Abrir ou Tocar.
 */
@Composable
fun NewPlaylistScreen(lib: Library) {
    val nav = LocalNav.current
    val wide = LocalLandscape.current
    val tree = remember(lib) { FolderTree(lib) }

    var step by rememberSaveable { mutableStateOf(NpStep.Pick) }
    var name by rememberSaveable { mutableStateOf("") }
    var cover by rememberSaveable { mutableStateOf("onda") }
    var fromLibrary by rememberSaveable { mutableStateOf(false) }
    var path by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    var createdId by rememberSaveable { mutableLongStateOf(0L) }

    // Faixas que sumiram do aparelho enquanto a tela estava aberta saem da seleção.
    val selected = selectedIds.filter { it in lib.byId }
    val selSet = selected.toHashSet()
    val selTracks = selected.mapNotNull { lib.byId[it] }
    val summary = if (selected.isEmpty()) "Nenhuma faixa ainda"
        else "${plural(selected.size, "faixa", "faixas")} · ${formatLong(selTracks.sumOf { it.durationMs }).ifBlank { "0 min" }}"
    val nFolders = selTracks.map { it.folderPath }.distinct().size
    val summarySub = if (selected.isEmpty()) "Marque músicas ou uma pasta inteira" else "de ${plural(nFolders, "pasta", "pastas")}"
    val canCreate = name.isNotBlank() && selected.isNotEmpty()

    fun setSel(ids: List<Long>) { selectedIds = ids.toLongArray() }
    fun toggleAll(ids: List<Long>) {
        val full = ids.isNotEmpty() && ids.all { it in selSet }
        if (full) setSel(selected.filterNot { it in ids.toHashSet() }) else setSel(selected + ids.filterNot { it in selSet })
    }
    fun create() {
        if (!canCreate) return
        createdId = UserStore.createPlaylist(name, selected, cover)
        step = NpStep.Done
    }

    BackHandler {
        when {
            step == NpStep.Review -> step = NpStep.Pick
            step == NpStep.Pick && !fromLibrary && path != null -> path = tree.parent(path!!)
            else -> nav.back()
        }
    }

    Box(
        Modifier.fillMaxSize().background(OndaColors.Bg)
            .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)),
    ) {
        AnimatedContent(step, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) }, label = "np") { s ->
            when (s) {
                NpStep.Pick -> {
                    val header: @Composable () -> Unit = {
                        NpHeader(OndaIcons.Close, "Fechar", { nav.back() }, "Nova playlist") {
                            CreateButton(canCreate, ::create)
                        }
                    }
                    val identity: @Composable () -> Unit = {
                        NameAndCover(name, { name = it }, cover, { cover = it }, selTracks, if (wide) 84.dp else 108.dp)
                    }
                    val tabs: @Composable () -> Unit = { SourceTabs(fromLibrary) { fromLibrary = it } }
                    val browser: @Composable (Modifier, PaddingValues) -> Unit = { m, pad ->
                        Browser(
                            lib, tree, fromLibrary, path, { path = it }, query, { query = it }, selSet,
                            toggleOne = { id -> setSel(if (id in selSet) selected - id else selected + id) },
                            toggleAll = ::toggleAll, modifier = m, contentPadding = pad,
                        )
                    }
                    val bar: @Composable (Modifier) -> Unit = { m -> SummaryBar(summary, summarySub, selected.isNotEmpty(), { step = NpStep.Review }, m) }
                    if (wide) {
                        Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                            Column(Modifier.width(330.dp).fillMaxHeight().padding(start = 20.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                header(); identity(); tabs()
                                Spacer(Modifier.weight(1f))
                                bar(Modifier.fillMaxWidth())
                            }
                            browser(Modifier.weight(1f).fillMaxHeight(), PaddingValues(start = 16.dp, end = 20.dp, top = 8.dp, bottom = 16.dp))
                        }
                    } else {
                        Column(Modifier.fillMaxSize().statusBarsPadding()) {
                            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                header(); identity(); tabs()
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                browser(Modifier.fillMaxSize(), PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp))
                                bar(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 16.dp).fillMaxWidth())
                            }
                        }
                    }
                }
                NpStep.Review -> {
                    val entries = selTracks.mapIndexed { i, t -> i to QueueEntry("np_${t.id}", t.id, t.title, "${t.artist} · ${t.folderName}", t.albumId) }
                    val header: @Composable () -> Unit = {
                        NpHeader(OndaIcons.Back, "Voltar para escolher faixas", { step = NpStep.Pick }, "Revisar") {
                            CircleButton(OndaIcons.Shuffle, "Embaralhar a ordem", { setSel(selected.shuffled()) })
                        }
                    }
                    val identity: @Composable () -> Unit = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlaylistCover(cover, name, selTracks, Modifier.size(64.dp), showName = false)
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(name.ifBlank { "Sua playlist" }, style = OndaType.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(summary, style = OndaType.Small)
                            }
                        }
                    }
                    val hint: @Composable () -> Unit = { Text("Segure ⠿ e arraste para mudar a ordem.", style = OndaType.Small) }
                    val list: @Composable (Modifier) -> Unit = { m ->
                        QueueUpcomingList(
                            entries, m, onJump = {}, onRemove = { i -> selected.getOrNull(i)?.let { id -> setSel(selected - id) } },
                            showRemove = true, playable = false,
                            onReorder = { from, to, expected ->
                                if (expected == entries.map { it.second.key }) setSel(selected.toMutableList().apply { add(to, removeAt(from)) })
                            },
                        )
                    }
                    val actions: @Composable (Modifier) -> Unit = { m ->
                        Row(m, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Mais", OndaIcons.Plus, { step = NpStep.Pick }, background = OndaColors.Surface2, content = OndaColors.Text, height = 56.dp)
                            if (canCreate) {
                                PillButton("Criar playlist", null, ::create, Modifier.weight(1f), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 56.dp)
                            } else {
                                PillButton(
                                    if (name.isBlank()) "Dê um nome à playlist" else "Escolha faixas", null, { step = NpStep.Pick },
                                    Modifier.weight(1f), background = OndaColors.Surface2, content = OndaColors.Text, height = 56.dp,
                                )
                            }
                        }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                            Column(Modifier.width(330.dp).fillMaxHeight().padding(start = 20.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                header(); identity(); hint()
                                Spacer(Modifier.weight(1f))
                                actions(Modifier.fillMaxWidth())
                            }
                            list(Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp, end = 12.dp, top = 8.dp))
                        }
                    } else {
                        Column(Modifier.fillMaxSize().statusBarsPadding()) {
                            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                header(); identity(); hint()
                            }
                            list(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp))
                            actions(Modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 16.dp, top = 8.dp).fillMaxWidth())
                        }
                    }
                }
                NpStep.Done -> DoneView(
                    cover, name, selTracks, summary, wide,
                    onOpen = {
                        nav.back()
                        nav.open(Route.PlaylistR("u:$createdId"))
                    },
                    onPlay = {
                        nav.back()
                        if (selTracks.isNotEmpty()) {
                            Playback.play(selTracks, 0, from = name.trim())
                            nav.openPlayer()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun NpHeader(icon: ImageVector, iconLabel: String, onIcon: () -> Unit, title: String, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleButton(icon, iconLabel, onIcon)
        Text(
            title, style = OndaType.Title.copy(fontSize = 26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        trailing()
    }
}

@Composable
private fun CreateButton(enabled: Boolean, onCreate: () -> Unit) {
    PillButton(
        "Criar", null, onCreate, height = 44.dp, enabled = enabled,
        background = if (enabled) OndaColors.Accent else OndaColors.Surface2,
        content = if (enabled) OndaColors.AccentInk else OndaColors.Faint,
    )
}

@Composable
private fun NameAndCover(name: String, onName: (String) -> Unit, cover: String, onCover: (String) -> Unit, tracks: List<Track>, previewSize: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PlaylistCover(cover, name, tracks, Modifier.size(previewSize), corner = 20.dp, showName = previewSize >= 100.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicTextField(
                value = name, onValueChange = onName, singleLine = true,
                textStyle = OndaType.Body.copy(color = OndaColors.Text),
                cursorBrush = SolidColor(OndaColors.Accent),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(
                        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface)
                            .border(1.dp, OndaColors.Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (name.isEmpty()) Text("Nome da playlist", style = OndaType.Body.copy(color = OndaColors.Faint))
                        inner()
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CoverStyles.forEach { st -> CoverOption(cover == st.key, st.label, st.bg, st.ink, OndaIcons.Wave) { onCover(st.key) } }
                CoverOption(cover == PLAYLIST_COVER_ALBUMS, "Capas dos álbuns", OndaColors.Surface2, OndaColors.Soft, OndaIcons.Disc) { onCover(PLAYLIST_COVER_ALBUMS) }
            }
        }
    }
}

@Composable
private fun CoverOption(on: Boolean, label: String, bg: Color, ink: Color, icon: ImageVector, onPick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(bg)
            .border(2.dp, if (on) OndaColors.Text else OndaColors.Line, RoundedCornerShape(13.dp))
            .selectable(selected = on, role = Role.RadioButton, onClick = onPick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = ink) }
}

@Composable
private fun SourceTabs(fromLibrary: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(false to ("Pastas" to OndaIcons.Folder), true to ("Biblioteca" to OndaIcons.Disc)).forEach { (lib, pair) ->
            val on = fromLibrary == lib
            Row(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) OndaColors.Surface3 else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab) { onChange(lib) },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(pair.second, null, Modifier.size(17.dp), tint = if (on) OndaColors.Text else OndaColors.Soft)
                Text(pair.first, style = OndaType.Button.copy(color = if (on) OndaColors.Text else OndaColors.Soft), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Browser(
    lib: Library, tree: FolderTree, fromLibrary: Boolean, path: String?, onPath: (String?) -> Unit,
    query: String, onQuery: (String) -> Unit, selSet: Set<Long>,
    toggleOne: (Long) -> Unit, toggleAll: (List<Long>) -> Unit,
    modifier: Modifier, contentPadding: PaddingValues,
) {
    val folders = if (fromLibrary) emptyList() else tree.children(path)
    val songs = when {
        fromLibrary -> {
            val q = query.trim().lowercase(Locale.ROOT)
            val all = remember(lib) { lib.tracks.sortedBy { it.title.lowercase(Locale.ROOT) } }
            if (q.isEmpty()) all else all.filter { "${it.title} ${it.artist} ${it.album}".lowercase(Locale.ROOT).contains(q) }
        }
        path != null -> lib.folderByPath[path]?.tracks.orEmpty()
        else -> emptyList()
    }
    LazyColumn(modifier, contentPadding = contentPadding) {
        if (fromLibrary) {
            item(key = "search") {
                BasicTextField(
                    value = query, onValueChange = onQuery, singleLine = true,
                    textStyle = OndaType.Body.copy(color = OndaColors.Text), cursorBrush = SolidColor(OndaColors.Accent),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    decorationBox = { inner ->
                        Row(
                            Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(OndaColors.Surface)
                                .border(1.dp, OndaColors.Line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(OndaIcons.Search, null, Modifier.size(18.dp), tint = OndaColors.Soft)
                            Box(Modifier.weight(1f).padding(start = 10.dp)) {
                                if (query.isEmpty()) Text("Buscar na biblioteca", style = OndaType.Body.copy(color = OndaColors.Faint))
                                inner()
                            }
                        }
                    },
                )
            }
        } else if (path == null) {
            item(key = "hint") { Text("Toque numa pasta para escolher faixas", style = OndaType.Small, modifier = Modifier.padding(vertical = 12.dp)) }
        } else {
            item(key = "here:$path") {
                val here = tree.subtree(path).map { it.id }
                val full = here.isNotEmpty() && here.all { it in selSet }
                Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(OndaIcons.Back, "Voltar", { onPath(tree.parent(path)) }, size = 40.dp, iconSize = 18.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text((listOf("Pastas") + tree.ancestors(path).map { tree.name(it) }).joinToString(" › "), style = OndaType.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tree.name(path), style = OndaType.CardTitle.copy(fontSize = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    PillButton(
                        if (full) "Todas" else "Todas (${here.size})", if (full) OndaIcons.Check else OndaIcons.Plus, { toggleAll(here) },
                        height = 40.dp, background = if (full) OndaColors.Accent else OndaColors.Surface2,
                        content = if (full) OndaColors.AccentInk else OndaColors.Text,
                    )
                }
            }
        }
        items(folders, key = { "f:${it.path}" }) { f ->
            val ids = tree.subtree(f.path).map { it.id }
            val n = ids.count { it in selSet }
            val full = n == ids.size && n > 0
            val subs = tree.children(f.path).size
            val meta = buildString {
                append(if (n > 0) "$n de ${plural(ids.size, "faixa", "faixas")}" else plural(ids.size, "faixa", "faixas"))
                if (subs > 0) append(" · ${plural(subs, "subpasta", "subpastas")}")
            }
            Row(Modifier.fillMaxWidth().height(66.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Abrir ${f.name}") { onPath(f.path) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(OndaColors.Surface2), contentAlignment = Alignment.Center) {
                        Icon(OndaIcons.Folder, null, Modifier.size(22.dp), tint = if (n > 0) OndaColors.Accent else OndaColors.Soft)
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(f.name, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(meta, style = OndaType.Small.copy(color = if (n > 0) OndaColors.Accent else OndaColors.Muted), maxLines = 1)
                    }
                    Icon(OndaIcons.ChevronRight, null, Modifier.padding(end = 6.dp).size(18.dp), tint = OndaColors.Faint)
                }
                CircleButton(
                    if (full) OndaIcons.Check else OndaIcons.Plus,
                    if (full) "Tirar todas de ${f.name}" else "Adicionar todas de ${f.name}",
                    { toggleAll(ids) },
                    background = if (full) OndaColors.Accent else Color.Transparent,
                    tint = if (full) OndaColors.AccentInk else OndaColors.Text,
                )
            }
        }
        items(songs, key = { "s:${it.id}" }) { t ->
            val on = t.id in selSet
            Row(
                Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(14.dp))
                    .toggleable(value = on, role = Role.Checkbox) { toggleOne(t.id) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.padding(horizontal = 10.dp).size(24.dp).clip(CircleShape)
                        .background(if (on) OndaColors.Accent else Color.Transparent)
                        .border(2.dp, if (on) OndaColors.Accent else OndaColors.Faint, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (on) Icon(OndaIcons.Check, null, Modifier.size(14.dp), tint = OndaColors.AccentInk) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(t.title, style = OndaType.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (fromLibrary) "${t.artist} · ${t.folderName}" else t.artist, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(formatDuration(t.durationMs), style = OndaType.Small, modifier = Modifier.padding(end = 6.dp))
            }
        }
        if (fromLibrary && songs.isEmpty()) {
            item(key = "empty") { Text("Nada encontrado.", style = OndaType.Small, modifier = Modifier.padding(vertical = 20.dp)) }
        }
    }
}

@Composable
private fun SummaryBar(summary: String, sub: String, hasSel: Boolean, onReview: () -> Unit, modifier: Modifier) {
    Row(
        modifier.height(76.dp).clip(RoundedCornerShape(24.dp)).background(OndaColors.Surface2)
            .border(1.dp, OndaColors.Line, RoundedCornerShape(24.dp)).padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(summary, style = OndaType.Body.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = OndaType.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PillButton(
            "Revisar", null, onReview, height = 52.dp, enabled = hasSel,
            background = if (hasSel) OndaColors.Text else OndaColors.Surface3,
            content = if (hasSel) OndaColors.Bg else OndaColors.Faint,
        )
    }
}

@Composable
private fun DoneView(cover: String, name: String, tracks: List<Track>, summary: String, wide: Boolean, onOpen: () -> Unit, onPlay: () -> Unit) {
    val content: @Composable ColumnScope.() -> Unit = {
        Text("Playlist criada", style = OndaType.Display.copy(fontSize = 28.sp), textAlign = TextAlign.Center)
        Text("$summary · em Playlists", style = OndaType.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Abrir", null, onOpen, Modifier.weight(1f), background = OndaColors.Surface2, content = OndaColors.Text, height = 56.dp)
            PillButton("Tocar", OndaIcons.Play, onPlay, Modifier.weight(1f), background = OndaColors.Accent, content = OndaColors.AccentInk, height = 56.dp)
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            PlaylistCover(cover, name, tracks, Modifier.size(168.dp), corner = 32.dp)
            Column(Modifier.weight(1f).padding(start = 36.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
    } else {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlaylistCover(cover, name, tracks, Modifier.size(168.dp), corner = 32.dp)
            Spacer(Modifier.height(18.dp))
            content()
        }
    }
}
