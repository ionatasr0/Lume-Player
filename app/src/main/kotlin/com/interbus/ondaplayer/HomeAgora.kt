package com.interbus.ondaplayer

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Novo Onda: the only Home. No library screen: Músicas, Artistas and Álbuns sit on the Home, colored cards lead
 * everywhere else, and every list (all songs, an artist, an album, a playlist, the search) opens inside the Home.
 */
internal object AgoraStore {
    const val CARDS = "agoraCards3"
    /** The cards everyone needs: always there, always first. */
    val FIXED_CARDS = listOf("todas", "pastas", "playlists", "favoritas")
    /** The rest can be added, removed and reordered (they come after the fixed ones). */
    val EXTRA_CARDS = listOf("pro", "recentes", "flac", "labs", "novas")
    val CARD_IDS = FIXED_CARDS + EXTRA_CARDS
    val CARDS_DEFAULT = emptyList<String>()
    /** Cards that open a list inside the Home, and which list. */
    val CARD_LIST = mapOf("todas" to "all", "playlists" to "playlists", "favoritas" to "fav", "recentes" to "recent", "flac" to "flac", "novas" to "new")

    /** Sections of the Home, top to bottom (Organizar o Início can reorder and hide them). */
    const val SECTIONS_KEY = "agoraSections"
    const val LIBRARY_OPEN = "agoraLibraryOpen"
    val SECTION_IDS = listOf("sua", "library", "cards", "folders", "labs")
    data class Section(val id: String, val on: Boolean)
    val SECTIONS_DEFAULT = SECTION_IDS.map { Section(it, true) }
    fun cleanSections(raw: String?): List<Section> {
        val a = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return SECTIONS_DEFAULT
        val seen = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("id") in SECTION_IDS }
            .distinctBy { it.optString("id") }.map { Section(it.optString("id"), it.optBoolean("on", true)) }
        // A section the saved order does not know yet (a new one) goes back to its default place.
        val out = seen.toMutableList()
        SECTION_IDS.forEachIndexed { i, id -> if (out.none { it.id == id }) out.add(i.coerceAtMost(out.size), Section(id, true)) }
        return out
    }
    fun sectionsJson(list: List<Section>): String = JSONArray(list.map { JSONObject().put("id", it.id).put("on", it.on) }).toString()
    fun sections(c: Context) = cleanSections(prefs(c).getString(SECTIONS_KEY, null))
    fun setSections(c: Context, list: List<Section>) { prefs(c).edit().putString(SECTIONS_KEY, sectionsJson(list)).apply() }
    /** Músicas/Artistas/Álbuns starts closed; tapping the active tab opens or closes it, and that is remembered. */
    fun libraryOpen(c: Context) = prefs(c).getBoolean(LIBRARY_OPEN, false)
    fun setLibraryOpen(c: Context, open: Boolean) { prefs(c).edit().putBoolean(LIBRARY_OPEN, open).apply() }
    fun <T> moved(list: List<T>, from: Int, by: Int): List<T> { val to = from + by; if (from !in list.indices || to !in list.indices) return list; return list.toMutableList().apply { add(to, removeAt(from)) } }

    fun cleanCards(items: List<String>): List<String> = items.filter { it in EXTRA_CARDS }.distinct()
    private fun prefs(c: Context) = c.getSharedPreferences(OndaSettings.FILE, Context.MODE_PRIVATE)
    fun cards(c: Context): List<String> = prefs(c).getString(CARDS, null)
        ?.let { raw -> runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.optString(it) } } }.getOrNull() }
        ?.let(::cleanCards) ?: CARDS_DEFAULT
    fun setCards(c: Context, list: List<String>) { prefs(c).edit().putString(CARDS, JSONArray(cleanCards(list)).toString()).apply() }

    /** What the WebView needs to play one list from the Home. */
    fun playKey(kind: String, key: String = "", id: String = "", shuffle: Boolean = false): String =
        JSONObject().put("kind", kind).put("key", key).apply { if (id.isNotEmpty()) put("id", id); if (shuffle) put("shuffle", true) }.toString()
}

/** A list opened inside the Home. */
internal data class AgoraPage(val kind: String, val key: String = "", val title: String = "")
/** The Home's own back stack (the Android back button pops it before leaving the Home). */
internal class AgoraNav {
    val stack: SnapshotStateList<AgoraPage> = mutableStateListOf()
    val top: AgoraPage? get() = stack.lastOrNull()
    fun push(page: AgoraPage) { if (stack.size < 12) stack.add(page) else { stack.removeAt(0); stack.add(page) } }
    fun pop(): Boolean = if (stack.isEmpty()) false else { stack.removeAt(stack.lastIndex); true }
}
/** What the person organized: section order/visibility, cards and whether the library row is open. Saved at once. */
internal class AgoraLayout(private val context: Context) {
    var sections by mutableStateOf(AgoraStore.sections(context)); private set
    var cards by mutableStateOf(AgoraStore.cards(context)); private set
    var libraryOpen by mutableStateOf(AgoraStore.libraryOpen(context)); private set
    fun updateSections(v: List<AgoraStore.Section>) { sections = v; AgoraStore.setSections(context, v) }
    fun updateCards(v: List<String>) { cards = AgoraStore.cleanCards(v); AgoraStore.setCards(context, cards) }
    fun updateLibraryOpen(v: Boolean) { libraryOpen = v; AgoraStore.setLibraryOpen(context, v) }
    fun reset() { updateSections(AgoraStore.SECTIONS_DEFAULT); updateCards(AgoraStore.CARDS_DEFAULT); updateLibraryOpen(false) }
}
/** Audio Lab on/off from the Home's top switch: the same path as Configurações › Equalizador. */
internal object AgoraAudioLab {
    fun isOn(c: Context): Boolean = runCatching { JSONObject(PlaybackService.audioLabSnapshot(c)).optBoolean("enabled") }.getOrDefault(false)
    fun set(c: Context, on: Boolean, dispatch: (String) -> Unit) {
        val snap = runCatching { JSONObject(PlaybackService.audioLabSnapshot(c)) }.getOrDefault(JSONObject())
        val config = if (snap.optBoolean("pro")) LabConfig.pro(snap) else LabConfig.basic(snap)
        if (config.enabled != on) dispatch(JSONObject().put("action", "audioLab").put("settings", config.copy(enabled = on).json()).toString())
        OndaSettings.set(c, OndaSettings.EQUALIZER.name, if (on) "lab" else "off")
    }
}
/** Sua Onda on the Home: time listened this week and the most played song (from the native listening history). */
internal data class AgoraWeek(val totalMs: Long, val title: String, val artist: String, val id: String, val plays: Long, val days: List<Long>)
internal fun agoraWeek(report: JSONObject?): AgoraWeek? {
    if (report == null || report.has("error")) return null
    val top = report.optJSONArray("tracks")?.optJSONObject(0)
    val series = report.optJSONArray("series")
    val days = (0 until (series?.length() ?: 0)).map { series!!.optJSONObject(it)?.optLong("ms") ?: 0L }.takeLast(7)
    return AgoraWeek(report.optLong("totalMs"), top?.optString("title").orEmpty(), top?.optString("artist").orEmpty(), top?.optString("id").orEmpty(), top?.optLong("plays") ?: 0, days)
}
internal fun agoraDuration(ms: Long): String {
    val minutes = ms / 60000; val h = minutes / 60; val m = minutes % 60
    return when { h > 0 && m > 0 -> "$h h $m min"; h > 0 -> "$h h"; else -> "$m min" }
}

/** Page margins of the Home. Rows of cards ignore them and slide to the screen edges. */
internal val LocalAgoraInset = compositionLocalOf { 20.dp to 20.dp }
@Composable internal fun Modifier.agoraBleed(): Modifier {
    val (l, r) = LocalAgoraInset.current
    return this.layout { m, c ->
        val lp = l.roundToPx(); val rp = r.roundToPx()
        if (!c.hasBoundedWidth) { val p = m.measure(c); return@layout layout(p.width, p.height) { p.place(0, 0) } }
        val w = c.maxWidth + lp + rp; val p = m.measure(c.copy(minWidth = w, maxWidth = w))
        layout(c.maxWidth, p.height) { p.place(-lp, 0) }
    }
}
@Composable internal fun agoraRowPadding(top: Dp = 0.dp): PaddingValues { val (l, r) = LocalAgoraInset.current; return PaddingValues(start = l, end = r, top = top) }
/** Pages of a list, asked from the WebView (it owns the library). */
internal fun interface AgoraLists { fun load(kind: String, key: String, offset: Int, done: (JSONObject?) -> Unit) }

private val AgoraTitle = FontFamily(Font(R.font.inter_tight))
private val AgoraBody = FontFamily(Font(R.font.inter))

private class AgoraCard(val name: String, val kind: String, val icon: String, val from: Long, val to: Long)
private val CARD_LOOK = mapOf(
    "todas" to AgoraCard("Todas as músicas", "NO APARELHO", "M9 18V5l12-2v13M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0M21 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0", 0xff6BBF3A, 0xff1F4A12),
    "pastas" to AgoraCard("Pastas", "NAVEGAR", PlIcons.FOLDER, 0xffD9A23C, 0xff6E4A12),
    "playlists" to AgoraCard("Playlists", "SUAS", "M4 6h12M4 12h12M4 18h8M18 15v6M15 18h6", 0xff4C5BD4, 0xff1E1F5A),
    "favoritas" to AgoraCard("Favoritas", "SUAS", "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z", 0xffE2506E, 0xff5A1430),
    "pro" to AgoraCard("Audio Lab Pro", "ÁUDIO", "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4", 0xffF07A3C, 0xff7A2410),
    "recentes" to AgoraCard("Recentes", "SUAS", "M12 7v5l3 2M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z", 0xff2FA88E, 0xff0F3D33),
    "flac" to AgoraCard("Só FLAC", "AUDIÓFILO", "M3 13c3-8 6-8 8 0s6 8 9 0", 0xff2D7A8C, 0xff132A4A),
    "labs" to AgoraCard("Onda Labs", "LABS", "M9 3h6M10 3v6l-5 9a2 2 0 0 0 2 3h10a2 2 0 0 0 2-3l-5-9V3", 0xff8A5CE0, 0xff2A1A5A),
    "novas" to AgoraCard("Adicionadas", "NOVAS", PlIcons.PLUS, 0xffC9A82C, 0xff4A3A08)
)

private fun cardMeta(id: String, data: JSONObject): String {
    val counts = data.optJSONObject("counts") ?: JSONObject()
    fun n(v: Int, one: String, many: String) = "$v ${if (v == 1) one else many}"
    return when (id) {
        "todas" -> n(data.optInt("all"), "música", "músicas")
        "pastas" -> n(counts.optInt("folders"), "pasta", "pastas")
        "playlists" -> n(counts.optInt("playlists"), "playlist", "playlists")
        "favoritas" -> n(counts.optInt("favorites"), "música", "músicas")
        "pro" -> "Equalizador e presets"
        "recentes" -> "Tocadas há pouco"
        "flac" -> n(counts.optInt("flac"), "música", "músicas") + " em FLAC"
        "labs" -> "Pulse Engine e testes"
        else -> "As mais novas"
    }
}

@Composable internal fun AText(value: String, color: Color, size: Int, weight: FontWeight = FontWeight.SemiBold, title: Boolean = false, lines: Int = 1, spacing: Float = 0f, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp, fontFamily = if (title) AgoraTitle else AgoraBody, fontWeight = if (title) FontWeight.ExtraBold else weight,
        letterSpacing = if (title) (-size * .035f).sp else spacing.sp, lineHeight = (size * if (title) 1.06f else 1.3f).sp), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

/**
 * The wave of the Home. Drawn once; it only slides (a layer translation, no redraw), and only while music plays
 * and the Home is on screen. Paused or hidden, it stands still and costs nothing.
 */
@Composable internal fun AgoraWave(color: Color, moving: Boolean, modifier: Modifier = Modifier, height: Dp = 56.dp, periodMs: Int = 16000) {
    val shift = if (moving) {
        val t = rememberInfiniteTransition(label = "Agora wave")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "Agora wave shift")
    } else null
    val waveAlpha by animateFloatAsState(if (moving) 1f else .45f, tween(400), label = "Agora wave alpha")
    BoxWithConstraints(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(0.dp))) {
        val w = maxWidth
        Canvas(Modifier.requiredWidth(w * 2).fillMaxHeight().align(Alignment.CenterStart).offset(x = w / 2)
            .graphicsLayer { translationX = -(shift?.value ?: 0f) * w.toPx(); alpha = waveAlpha }) {
            val half = size.width / 2; val h = size.height
            fun wave(y: Float, amp: Float) = Path().apply {
                moveTo(0f, y); var x = 0f; val step = half / 4; var up = true
                while (x < size.width) { cubicTo(x + step * .33f, y + if (up) -amp else amp, x + step * .66f, y + if (up) -amp else amp, x + step, y); x += step; up = !up }
            }
            drawPath(wave(h * .45f, h * .38f), color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawPath(wave(h * .6f, h * .24f), color.copy(alpha = .3f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Cover of a song (or of the first song of an artist/album/playlist). */
@Composable private fun AgoraArt(id: String, size: Dp, shape: Shape, fallback: Color, ink: Color) {
    val context = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val art = if (MainActivity.validId(id)) rememberPreparedTrackArt(context, JSONObject().put("id", id), px).art?.image else null
    Box(Modifier.size(size).clip(shape).background(fallback), contentAlignment = Alignment.Center) {
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else PlGlyph("M3 13c3-8 6-8 8 0s6 8 9 0", ink.copy(alpha = .4f), size * .4f, 2.4f)
    }
}

@Composable private fun RoundIcon(label: String, d: String, surface: Color, border: Color, ink: Color, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(surface).border(1.dp, border, CircleShape)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        PlGlyph(d, ink, 20.dp, 2.2f)
    }
}
private const val SETTINGS_ICON = "M4 7h9M19 7h1M4 17h3M13 17h7M16 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM10 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z"

/** Top of the Home: the day and the greeting where the logo used to be; search and Configurações on the right. */
@Composable internal fun AgoraTop(name: String, visible: Boolean, palette: List<Color>, labOn: Boolean = false, onLab: (Boolean) -> Unit = {}, onSearch: () -> Unit, onSettings: () -> Unit) {
    val text = palette[1]; val surface = palette[2]; val border = palette[4]; val muted = palette[9]; val brand = palette[5]
    val clock = rememberAgoraClock(visible)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AText(clock.first, muted, 12, FontWeight.Bold, spacing = 2f)
            AText(HomeGreeting.title(name, clock.second), text, 32, title = true, lines = 2, modifier = Modifier.semantics { heading() })
        }
        // Audio Lab switch: the equalizer on and off in one tap, without leaving the Home.
        val knob by animateFloatAsState(if (labOn) 1f else 0f, tween(180), label = "Audio Lab switch")
        Row(Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(if (labOn) brand.copy(alpha = .14f) else surface).border(1.dp, if (labOn) brand.copy(alpha = .6f) else border, RoundedCornerShape(22.dp))
            .semantics { selected = labOn; contentDescription = if (labOn) "Audio Lab ligado" else "Audio Lab desligado" }
            .clickable(role = Role.Switch, onClickLabel = if (labOn) "Desligar o Audio Lab" else "Ligar o Audio Lab") { onLab(!labOn) }
            .padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlGlyph("M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4", if (labOn) brand else text, 18.dp, 2.2f)
            Box(Modifier.size(34.dp, 20.dp).clip(RoundedCornerShape(10.dp)).background(if (labOn) brand else border).padding(2.dp)) {
                Box(Modifier.offset(x = 14.dp * knob).size(16.dp).clip(CircleShape).background(Color.White))
            }
        }
        RoundIcon("Pesquisar", PlIcons.SEARCH, surface, border, text, onSearch)
        RoundIcon("Configurações", SETTINGS_ICON, surface, border, text, onSettings)
    }
}

private val FOLDER_TINTS = listOf(0xffE9B44C to 0xff1A1206, 0xffC5F06A to 0xff101B16, 0xffF2708A to 0xff2A0716, 0xff8C9BFF to 0xff0E1240)

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun HomeAgora(data: JSONObject, root: JSONObject, palette: List<Color>, motion: Boolean, visible: Boolean, nav: AgoraNav, layout: AgoraLayout, action: (String, String) -> Unit) {
    val text = palette[1]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val muted = palette[9]
    val playing = data.optJSONObject("current")?.optBoolean("playing") == true
    Column {
        AgoraWave(brand, moving = playing && motion && visible, height = 48.dp)
        // Entrance: the sections rise in one after another (a single animation for the whole Home; nothing runs after).
        val enter = remember { androidx.compose.animation.core.Animatable(if (motion) 0f else 1f) }
        LaunchedEffect(Unit) { if (motion) enter.animateTo(1f, tween(560, easing = FastOutSlowInEasing)) }
        layout.sections.filter { it.on }.forEachIndexed { i, section ->
            Box(Modifier.graphicsLayer { val t = ((enter.value - i * .1f) / .6f).coerceIn(0f, 1f); alpha = t; translationY = (1f - t) * 28.dp.toPx() }) {
                Column { when (section.id) {
                    "sua" -> AgoraSuaOnda(data, palette, visible, action)
                    "library" -> AgoraLibraryRow(data, palette, motion, nav, layout, action)
                    "cards" -> AgoraCards(data, palette, motion, nav, layout, action)
                    "folders" -> AgoraFolders(root, palette, motion, action)
                    "labs" -> AgoraLabs(root, palette, action)
                } }
            }
        }
        // Always reachable, even with every section hidden: a clear card, not a hidden link.
        Row(Modifier.padding(top = 28.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(brand.copy(alpha = .08f)).border(1.5.dp, brand.copy(alpha = .55f), RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClickLabel = "Organizar o Início") { nav.push(AgoraPage("organize")) }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(brand), contentAlignment = Alignment.Center) { PlGlyph(SETTINGS_ICON, palette[6], 22.dp, 2.2f) }
            Column(Modifier.weight(1f)) {
                AText("Organizar o Início", text, 16, FontWeight.Bold)
                AText("Ordem das seções, cartões extras, o que aparece", muted, 12, FontWeight.Normal, lines = 2)
            }
            PlGlyph(PlIcons.CHEVRON, brand, 20.dp, 2.4f)
        }
    }
}

/** Músicas, Artistas, Álbuns. Closed by default: a tab opens its row; tapping the open tab closes it. */
@Composable private fun AgoraLibraryRow(data: JSONObject, palette: List<Color>, motion: Boolean, nav: AgoraNav, layout: AgoraLayout, action: (String, String) -> Unit) {
    val text = palette[1]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val muted = palette[9]
    var tab by rememberSaveable { mutableStateOf("songs") }
    val open = layout.libraryOpen
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((id, label) in listOf("songs" to "Músicas", "artists" to "Artistas", "albums" to "Álbuns")) {
            val sel = tab == id; val on = sel && open
            Row(Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(if (on) text else Color.Transparent)
                .border(1.dp, if (on) Color.Transparent else if (sel) muted else border, RoundedCornerShape(21.dp))
                .semantics { selected = on }
                .clickable(role = Role.Tab, onClickLabel = if (on) "Fechar $label" else "Abrir $label") { if (sel) layout.updateLibraryOpen(!open) else { tab = id; layout.updateLibraryOpen(true) } }
                .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AText(label, if (on) palette[0] else text, 14, FontWeight.Bold)
                if (sel) AText(if (on) "▴" else "▾", if (on) palette[0].copy(alpha = .6f) else muted, 11, FontWeight.Bold)
            }
        }
        Spacer(Modifier.weight(1f))
        if (open) AText("Ver tudo", brand, 13, FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { nav.push(AgoraPage(if (tab == "songs") "all" else tab)) }.padding(8.dp))
    }
    androidx.compose.animation.AnimatedVisibility(open, Modifier.agoraBleed(), enter = androidx.compose.animation.expandVertically(tween(if (motion) 260 else 0, easing = FastOutSlowInEasing)) + fadeIn(tween(if (motion) 200 else 0)),
        exit = androidx.compose.animation.shrinkVertically(tween(if (motion) 240 else 0, easing = FastOutSlowInEasing)) + fadeOut(tween(if (motion) 140 else 0))) {
        val list = data.optJSONArray(tab)
        val entries = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }
        Box(Modifier.padding(top = 14.dp)) {
            if (entries.isEmpty()) AText(modifier = Modifier.padding(agoraRowPadding()).height(60.dp), value = if (tab == "songs") "Suas músicas aparecem aqui assim que a biblioteca carregar." else "Nada por aqui ainda.", color = muted, size = 14, weight = FontWeight.Normal, lines = 2)
            else LazyRow(Modifier.fillMaxWidth(), contentPadding = agoraRowPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(entries, key = { it.optString("id").ifEmpty { it.optString("key") } }) { item ->
                    val artist = tab == "artists"
                    val size = if (artist) 112.dp else 132.dp
                    Column(Modifier.width(size).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = if (tab == "songs") "Tocar ${item.optString("title")}" else "Abrir ${item.optString("name")}") {
                        when (tab) {
                            "artists" -> nav.push(AgoraPage("artist", item.optString("key"), item.optString("name")))
                            "albums" -> nav.push(AgoraPage("album", item.optString("key"), item.optString("name")))
                            else -> action("agora-play", AgoraStore.playKey("songs", id = item.optString("id")))
                        } }, horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AgoraArt(if (tab == "songs") item.optString("id") else item.optString("art"), size, if (artist) CircleShape else RoundedCornerShape(18.dp), surface2, text)
                        AText(if (tab == "songs") item.optString("title") else item.optString("name"), text, 14, FontWeight.Bold)
                        AText(when (tab) { "songs", "albums" -> item.optString("artist"); else -> item.optInt("count").let { "$it ${if (it == 1) "música" else "músicas"}" } }, muted, 12, FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun AgoraCards(data: JSONObject, palette: List<Color>, motion: Boolean, nav: AgoraNav, layout: AgoraLayout, action: (String, String) -> Unit) {
    val text = palette[1]; val border = palette[4]; val brand = palette[5]
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AText("Navegar", text, 22, title = true, modifier = Modifier.weight(1f).semantics { heading() })
        Row(Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).border(1.5.dp, brand, RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = "Organizar os cartões") { nav.push(AgoraPage("organize")) }
            .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlGlyph(SETTINGS_ICON, brand, 16.dp, 2.2f); AText("Organizar", brand, 13, FontWeight.Bold)
        }
    }
    LazyRow(Modifier.agoraBleed().fillMaxWidth(), contentPadding = agoraRowPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(AgoraStore.FIXED_CARDS + layout.cards, key = { it }) { id ->
            val look = CARD_LOOK.getValue(id)
            val press = remember { MutableInteractionSource() }
            val pressed by press.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed && motion) .97f else 1f, label = "Agora card press")
            Column(Modifier.animateItem().size(160.dp, 196.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(look.from), Color(look.to))))
                .combinedClickable(interactionSource = press, indication = null, role = Role.Button, onClickLabel = "Abrir ${look.name}",
                    onLongClickLabel = "Organizar os cartões", onLongClick = { nav.push(AgoraPage("organize", id)) }) {
                    val list = AgoraStore.CARD_LIST[id]
                    if (list != null) nav.push(AgoraPage(list, title = look.name)) else action("agora-card", id)
                }
                .padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AText(look.kind, Color.White.copy(alpha = .85f), 11, FontWeight.Bold, spacing = 1.5f, modifier = Modifier.weight(1f))
                    PlGlyph(look.icon, Color.White.copy(alpha = .85f), 20.dp, 2.2f)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AText(look.name, Color.White, 22, title = true, lines = 2)
                    AText(cardMeta(id, data), Color.White.copy(alpha = .85f), 12, FontWeight.Normal, lines = 2)
                }
            }
        }
        if (layout.cards.size < AgoraStore.EXTRA_CARDS.size) item(key = "+") {
            Column(Modifier.animateItem().size(116.dp, 196.dp).clip(RoundedCornerShape(24.dp))
                .drawBehind { drawRoundRect(border, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) }
                .clickable(role = Role.Button, onClickLabel = "Adicionar cartão") { nav.push(AgoraPage("organize")) }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                AText("+", brand, 28, FontWeight.Bold); AText("Cartão", text, 13, FontWeight.Bold)
            }
        }
    }
}

/** Pastas favoritas: folder-shaped cards. Tap opens the folder; long press opens its menu (favoritar, fixar…). */
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun AgoraFolders(root: JSONObject, palette: List<Color>, motion: Boolean, action: (String, String) -> Unit) {
    val text = palette[1]; val border = palette[4]; val brand = palette[5]
    val list = root.optJSONArray("folders")
    val folders = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }
    val anyFavorite = folders.any { it.optBoolean("favorite") }
    Row(Modifier.fillMaxWidth().padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        AText(if (anyFavorite || folders.isEmpty()) "Pastas favoritas" else "Suas pastas", text, 22, title = true, modifier = Modifier.weight(1f).semantics { heading() })
        AText("Todas as pastas", brand, 13, FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { action("all", "") }.padding(8.dp))
    }
    LazyRow(Modifier.agoraBleed().fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = agoraRowPadding(top = 10.dp)) {
        itemsIndexed(folders, key = { _, f -> f.optString("key") }) { i, f ->
            val (fill, ink) = FOLDER_TINTS[i % FOLDER_TINTS.size].let { Color(it.first) to Color(it.second) }
            val press = remember { MutableInteractionSource() }
            val pressed by press.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed && motion) .97f else 1f, label = "Folder press")
            Box(Modifier.size(156.dp, 118.dp).graphicsLayer { scaleX = scale; scaleY = scale }) {
                Box(Modifier.offset(y = (-10).dp).size(62.dp, 14.dp).background(fill, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)))
                Column(Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp, 22.dp, 22.dp, 22.dp)).background(fill)
                    .combinedClickable(interactionSource = press, indication = null, role = Role.Button, onClickLabel = "Abrir pasta ${f.optString("name")}",
                        onLongClickLabel = "Opções da pasta", onLongClick = { action("folder-menu", f.optString("key")) }) { action("folder", f.optString("key")) }
                    .padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        AText(f.optString("count"), ink, 32, title = true, modifier = Modifier.weight(1f))
                        if (f.optBoolean("favorite")) Box(Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = .16f)), contentAlignment = Alignment.Center) { PlGlyph(PlIcons.STAR, ink, 15.dp, fill = true) }
                    }
                    AText(f.optString("name"), ink, 15, FontWeight.Bold)
                }
            }
        }
        item(key = "+") {
            Column(Modifier.size(108.dp, 118.dp).clip(RoundedCornerShape(22.dp))
                .drawBehind { drawRoundRect(border, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) }
                .clickable(role = Role.Button, onClickLabel = "Favoritar uma pasta") { action("device", "") }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                PlGlyph(PlIcons.STAR, brand, 22.dp, 2f); Spacer(Modifier.height(6.dp)); AText("Favoritar", text, 12, FontWeight.Bold); AText("pasta", text, 12, FontWeight.Bold)
            }
        }
    }
}

/** Sua Onda: hours listened this week, the most played song and the week in small bars. Opens the Sua Onda page. */
@Composable private fun AgoraSuaOnda(data: JSONObject, palette: List<Color>, visible: Boolean, action: (String, String) -> Unit) {
    val context = LocalContext.current
    val text = palette[1]; val surface = palette[2]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val muted = palette[9]
    var week by remember { mutableStateOf<AgoraWeek?>(null) }
    val current = data.optJSONObject("current")?.optString("id").orEmpty()
    // Read when the Home shows up and when the song changes: no timers.
    LaunchedEffect(visible, current) { if (visible) week = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { agoraWeek(runCatching { ListeningStats.get(context).report("week") }.getOrNull()) } }
    val w = week
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(surface).border(1.dp, border, RoundedCornerShape(26.dp))
        .clickable(role = Role.Button, onClickLabel = "Abrir Sua Onda") { action("sua", "") }.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AText("SUA ONDA · ESTA SEMANA", brand, 11, FontWeight.Bold, spacing = 1.5f)
                AText(if (w == null || w.totalMs < 60000) "Comece a ouvir" else agoraDuration(w.totalMs), text, 30, title = true)
                AText(if (w == null || w.totalMs < 60000) "Suas horas aparecem aqui." else "escutadas", muted, 13, FontWeight.Normal)
            }
            val days = w?.days.orEmpty()
            if (days.isNotEmpty()) Canvas(Modifier.size(84.dp, 48.dp)) {
                val max = (days.maxOrNull() ?: 0L).coerceAtLeast(1L); val n = 7; val bw = size.width / (n * 2 - 1)
                val padded = List(n - days.size) { 0L } + days
                padded.forEachIndexed { i, v -> val h = (size.height * v / max).coerceAtLeast(4.dp.toPx())
                    drawRoundRect(if (i == n - 1) brand else text.copy(alpha = .25f), topLeft = androidx.compose.ui.geometry.Offset(i * 2 * bw, size.height - h),
                        size = androidx.compose.ui.geometry.Size(bw, h), cornerRadius = CornerRadius(bw / 2)) }
            }
        }
        if (w != null && w.title.isNotBlank()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(surface2).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AgoraArt(w.id, 48.dp, RoundedCornerShape(12.dp), border, text)
            Column(Modifier.weight(1f)) {
                AText("MAIS ESCUTADA", muted, 10, FontWeight.Bold, spacing = 1.5f)
                AText(w.title, text, 15, FontWeight.Bold)
                AText(w.artist + if (w.plays > 0) " · ${w.plays} ${if (w.plays == 1L) "vez" else "vezes"}" else "", muted, 12, FontWeight.Normal)
            }
            PlGlyph(PlIcons.CHEVRON, muted, 18.dp, 2f)
        }
    }
}

/** Onda Labs in the spotlight: what is on right now, and the door to the Labs. */
@Composable private fun AgoraLabs(root: JSONObject, palette: List<Color>, action: (String, String) -> Unit) {
    val context = LocalContext.current
    val lilac = Color(0xffB98CFF); val green = Color(0xffC5F06A)
    val eq = OndaSettings.choice(context, OndaSettings.EQUALIZER)
    val pulse = OndaFlavor.NAME == "labs" && OndaSettings.choice(context, OndaSettings.DECODER) == "pulse"
    val chips = root.optJSONArray("chips")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { it.isNotBlank() && !it.startsWith("Audio Lab") }
    data class Lab(val name: String, val state: String, val tag: String, val on: Boolean, val key: String)
    val rows = buildList {
        add(Lab("Audio Lab Pro", if (eq == "lab") "Equalizador ligado" else "Desligado · toque para ajustar", if (eq == "lab") "LIGADO" else "DESLIGADO", eq == "lab", "pro"))
        if (OndaFlavor.NAME == "labs") add(Lab("Onda Pulse Engine", if (pulse) "Saída de áudio do Onda" else "Usando o Media3", if (pulse) "ATIVO" else "OPCIONAL", pulse, "labs"))
        for (c in chips.take(2)) add(Lab(c.substringBefore(" ·"), "Experimento", c.substringAfter("· ", "BETA").uppercase(), false, "labs"))
    }
    Column(Modifier.padding(top = 28.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
        .background(Brush.linearGradient(listOf(Color(0xff3E2A7A), Color(0xff1A1430), Color(0xff0E0C18))))
        .clickable(role = Role.Button, onClickLabel = "Abrir o Onda Labs") { action("labs", "") }.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AText("EXPERIMENTOS DO ONDA", Color(0xffC9B6FF), 11, FontWeight.Bold, spacing = 2f)
                AText("Onda Labs", Color.White, 30, title = true, modifier = Modifier.semantics { heading() })
                AText("O som do jeito que você gosta.", Color.White.copy(alpha = .72f), 13, FontWeight.Normal)
            }
            Canvas(Modifier.size(58.dp, 68.dp)) {
                val sx = size.width / 100; val sy = size.height / 110
                val liquid = Path().apply { moveTo(27 * sx, 68 * sy); quadraticTo(38 * sx, 61 * sy, 50 * sx, 68 * sy); quadraticTo(61 * sx, 75 * sy, 73 * sx, 68 * sy); lineTo(82 * sx, 92 * sy); quadraticTo(85 * sx, 99 * sy, 76 * sx, 99 * sy); lineTo(24 * sx, 99 * sy); quadraticTo(15 * sx, 99 * sy, 18 * sx, 92 * sy); close() }
                drawPath(liquid, lilac)
                val glass = Path().apply { moveTo(34 * sx, 8 * sy); lineTo(66 * sx, 8 * sy); moveTo(40 * sx, 8 * sy); lineTo(40 * sx, 42 * sy); lineTo(16 * sx, 92 * sy); quadraticTo(12 * sx, 102 * sy, 24 * sx, 102 * sy); lineTo(76 * sx, 102 * sy); quadraticTo(88 * sx, 102 * sy, 84 * sx, 92 * sy); lineTo(60 * sx, 42 * sy); lineTo(60 * sx, 8 * sy) }
                drawPath(glass, Color.White, style = Stroke(4 * sx))
            }
        }
        for (r in rows) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .07f))
            .clickable(role = Role.Button, onClickLabel = "Abrir ${r.name}") { if (r.key == "pro") action("agora-card", "pro") else action("labs", "") }
            .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (r.on) green else lilac.copy(alpha = .7f)))
            Column(Modifier.weight(1f)) { AText(r.name, Color.White, 14, FontWeight.Bold); AText(r.state, Color.White.copy(alpha = .65f), 12, FontWeight.Normal) }
            AText(r.tag, if (r.on) green else Color(0xffC9B6FF), 11, FontWeight.Bold, spacing = 1f)
        }
        Box(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(lilac).clickable(role = Role.Button, onClickLabel = "Abrir o Labs") { action("labs", "") }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { AText("Abrir o Labs", Color(0xff1A1033), 13, FontWeight.ExtraBold) }
    }
}

/** Organizar o Início: order and visibility of the sections, and the cards (order, add, remove). */
@Composable internal fun AgoraOrganizer(page: AgoraPage, palette: List<Color>, nav: AgoraNav, layout: AgoraLayout) {
    val text = palette[1]; val surface = palette[2]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val onBrand = palette[6]; val muted = palette[9]
    var picked by rememberSaveable(page) { mutableStateOf(page.key) }
    val names = mapOf("sua" to ("Sua Onda" to "Horas escutadas e a mais tocada"), "library" to ("Músicas, Artistas, Álbuns" to "Abre e fecha tocando na aba"), "cards" to ("Navegar" to "Os cartões coloridos"),
        "folders" to ("Pastas favoritas" to "As pastas com estrela"), "labs" to ("Onda Labs" to "O destaque dos experimentos"))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundIcon("Voltar", PlIcons.BACK, surface, border, text) { nav.pop() }
            AText("Organizar o Início", text, 24, title = true, modifier = Modifier.weight(1f).semantics { heading() })
            Pill("Padrão", surface2, text, 38.dp, click = { layout.reset(); picked = "" })
        }
        AText("SEÇÕES, DE CIMA PARA BAIXO", muted, 12, FontWeight.Bold, spacing = 1.5f, modifier = Modifier.padding(top = 8.dp))
        layout.sections.forEachIndexed { i, sec ->
            val (name, hint) = names.getValue(sec.id)
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).background(surface).border(1.dp, border, RoundedCornerShape(18.dp))
                .graphicsLayer { alpha = if (sec.on) 1f else .55f }.padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.weight(1f)) { AText(name, text, 15, FontWeight.Bold); AText(hint, muted, 12, FontWeight.Normal) }
                RoundIcon("Subir $name", "M12 19V5M6 11l6-6 6 6", Color.Transparent, Color.Transparent, if (i > 0) text else muted.copy(alpha = .4f)) { layout.updateSections(AgoraStore.moved(layout.sections, i, -1)) }
                RoundIcon("Descer $name", "M12 5v14M6 13l6 6 6-6", Color.Transparent, Color.Transparent, if (i < layout.sections.lastIndex) text else muted.copy(alpha = .4f)) { layout.updateSections(AgoraStore.moved(layout.sections, i, 1)) }
                Box(Modifier.size(50.dp, 30.dp).clip(RoundedCornerShape(15.dp)).background(if (sec.on) brand else border)
                    .semantics { selected = sec.on }.clickable(role = Role.Switch, onClickLabel = if (sec.on) "Ocultar $name" else "Mostrar $name") {
                        layout.updateSections(layout.sections.map { if (it.id == sec.id) it.copy(on = !it.on) else it }) }.padding(3.dp),
                    contentAlignment = if (sec.on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White)) }
            }
        }
        AText("CARTÕES FIXOS", muted, 12, FontWeight.Bold, spacing = 1.5f, modifier = Modifier.padding(top = 14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (id in AgoraStore.FIXED_CARDS) { val look = CARD_LOOK.getValue(id)
                Box(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(look.from), Color(look.to)))).padding(8.dp), contentAlignment = Alignment.BottomStart) {
                    AText(look.name, Color.White, 11, title = true, lines = 2)
                } }
        }
        AText("Sempre no começo: Todas as músicas, Pastas, Playlists e Favoritas.", muted, 12, FontWeight.Normal, lines = 2)
        AText("CARTÕES EXTRAS · TOQUE PARA ESCOLHER, SETAS PARA MOVER", muted, 12, FontWeight.Bold, spacing = 1.5f, modifier = Modifier.padding(top = 14.dp))
        if (layout.cards.isEmpty()) AText("Nenhum cartão extra. Adicione abaixo.", muted, 13, FontWeight.Normal)
        val cards = layout.cards
        for (row in cards.chunked(3)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (id in row) {
                val look = CARD_LOOK.getValue(id); val sel = picked == id
                Box(Modifier.weight(1f).height(112.dp)) {
                    Box(Modifier.fillMaxSize().padding(top = 6.dp, end = 6.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Color(look.from), Color(look.to))))
                        .border(2.5.dp, if (sel) Color.White else Color.Transparent, RoundedCornerShape(18.dp))
                        .semantics { selected = sel }.clickable(role = Role.Button, onClickLabel = "Escolher ${look.name}") { picked = id }.padding(10.dp), contentAlignment = Alignment.BottomStart) {
                        AText(look.name, Color.White, 14, title = true, lines = 2)
                    }
                    Box(Modifier.align(Alignment.TopEnd).size(28.dp).clip(CircleShape).background(surface2).border(2.dp, palette[0], CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Tirar ${look.name} do Início") { layout.updateCards(cards - id); if (picked == id) picked = "" }, contentAlignment = Alignment.Center) {
                        PlGlyph(PlIcons.CLOSE, text, 12.dp, 2.4f)
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
        val at = cards.indexOf(picked)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AText(if (at >= 0) "${CARD_LOOK.getValue(picked).name} · posição ${at + 1} de ${cards.size}" else "Toque num cartão para mudar a posição.", muted, 13, FontWeight.Normal, lines = 2, modifier = Modifier.weight(1f))
            RoundIcon("Mover para trás", PlIcons.BACK, surface, border, if (at > 0) text else muted.copy(alpha = .4f)) { if (at > 0) layout.updateCards(AgoraStore.moved(cards, at, -1)) }
            RoundIcon("Mover para frente", PlIcons.CHEVRON, surface, border, if (at in 0 until cards.lastIndex) text else muted.copy(alpha = .4f)) { if (at >= 0) layout.updateCards(AgoraStore.moved(cards, at, 1)) }
        }
        val extra = AgoraStore.EXTRA_CARDS.filter { it !in cards }
        if (extra.isNotEmpty()) {
            AText("ADICIONAR CARTÃO", muted, 12, FontWeight.Bold, spacing = 1.5f, modifier = Modifier.padding(top = 10.dp))
            for (id in extra) {
                val look = CARD_LOOK.getValue(id)
                Row(Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(18.dp)).background(surface)
                    .clickable(role = Role.Button, onClickLabel = "Adicionar ${look.name}") { layout.updateCards(cards + id); picked = id }
                    .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(listOf(Color(look.from), Color(look.to)))), contentAlignment = Alignment.Center) { PlGlyph(look.icon, Color.White, 18.dp, 2.2f) }
                    AText(look.name, text, 15, FontWeight.Bold, modifier = Modifier.weight(1f))
                    AText("+", brand, 22, FontWeight.Bold)
                }
            }
        }
        AText("Tudo fica salvo no aparelho. \"Padrão\" volta a ordem original.", muted, 12, FontWeight.Normal, lines = 2, modifier = Modifier.padding(top = 8.dp))
        Pill("Concluir", brand, onBrand, 50.dp, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), click = { nav.pop() })
    }
}

/**
 * A list inside the Home: all songs, favorites, an artist, an album, a playlist, the search… It asks the WebView for
 * 60 rows at a time; "Mostrar mais" asks for the next ones.
 */
@Composable internal fun AgoraPageView(page: AgoraPage, palette: List<Color>, nav: AgoraNav, lists: AgoraLists, stamp: String = "", action: (String, String) -> Unit) {
    val text = palette[1]; val surface = palette[2]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val onBrand = palette[6]; val muted = palette[9]
    val search = page.kind == "search"
    var query by rememberSaveable(page) { mutableStateOf(page.key) }
    val key = if (search) query.trim() else page.key
    var info by remember(page) { mutableStateOf<JSONObject?>(null) }
    var items by remember(page) { mutableStateOf(listOf<JSONObject>()) }
    var loading by remember(page) { mutableStateOf(true) }
    val latestKey by rememberUpdatedState(key)
    fun rows(v: JSONObject?) = v?.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    // The library changed (a playlist was created, songs arrived): read the page again.
    LaunchedEffect(page, key, stamp) {
        if (search) { if (key.isEmpty()) { info = null; items = emptyList(); loading = false; return@LaunchedEffect }; kotlinx.coroutines.delay(200) }
        loading = true
        lists.load(page.kind, key, 0) { v -> if (latestKey == key) { info = v; items = rows(v); loading = false } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundIcon("Voltar", PlIcons.BACK, surface, border, text) { nav.pop() }
            Column(Modifier.weight(1f)) {
                AText(if (search) "Pesquisar" else info?.optString("title")?.ifBlank { null } ?: page.title.ifBlank { "…" }, text, 26, title = true, lines = 2, modifier = Modifier.semantics { heading() })
                if (!search) AText(info?.optString("subtitle").orEmpty(), muted, 13, FontWeight.Normal)
            }
        }
        if (search) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(surface).border(1.dp, if (query.isEmpty()) border else brand, RoundedCornerShape(26.dp)).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) AText("Músicas, artistas ou álbuns", muted, 15, FontWeight.Normal)
                BasicTextField(query, { query = it.take(60) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, cursorBrush = SolidColor(brand),
                    textStyle = TextStyle(color = text, fontSize = 16.sp, fontFamily = AgoraBody))
            }
        }
        if (page.kind == "playlists") Pill("Nova playlist", brand, onBrand, 48.dp, modifier = Modifier.fillMaxWidth(), click = { action("agora-new-playlist", "") },
            lead = { PlGlyph(PlIcons.PLUS, onBrand, 16.dp, 2.4f) })
        if (page.kind == "playlist") Pill("Editar playlist", surface2, text, 44.dp, click = { action("agora-edit-playlist", page.key) })
        if (info?.optBoolean("playable") == true && items.any { it.optString("kind") == "song" }) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Tocar", brand, onBrand, 48.dp, modifier = Modifier.weight(1f), click = { action("agora-play", AgoraStore.playKey(page.kind, key)) },
                lead = { PlGlyph(PlIcons.PLAY, onBrand, 16.dp, fill = true) })
            Pill("Aleatório", surface2, text, 48.dp, modifier = Modifier.weight(1f), click = { action("agora-play", AgoraStore.playKey(page.kind, key, shuffle = true)) },
                lead = { PlGlyph(PlIcons.SHUFFLE, text, 16.dp, 2f) })
        }
        if (!loading && items.isEmpty() && (!search || key.isNotEmpty())) AText(if (search) "Nada encontrado para “$key”." else "Nada por aqui ainda.", muted, 15, FontWeight.Normal, lines = 2)
        Column {
            for (item in items) AgoraRow(item, palette) {
                when (item.optString("kind")) {
                    "song" -> action("agora-play", AgoraStore.playKey(page.kind, key, id = item.optString("id")))
                    else -> nav.push(AgoraPage(item.optString("kind"), item.optString("key"), item.optString("name")))
                }
            }
        }
        val total = info?.optInt("total") ?: 0
        if (items.size < total) Pill(if (loading) "Carregando…" else "Mostrar mais (${total - items.size})", surface2, text, 48.dp, enabled = !loading, modifier = Modifier.fillMaxWidth(), click = {
            loading = true
            lists.load(page.kind, key, items.size) { v -> if (latestKey == key) { items = items + rows(v); loading = false } }
        })
    }
}

@Composable private fun AgoraRow(item: JSONObject, palette: List<Color>, onClick: () -> Unit) {
    val text = palette[1]; val surface2 = palette[3]; val muted = palette[9]
    val kind = item.optString("kind")
    val title = if (kind == "song") item.optString("title") else item.optString("name")
    val sub = when (kind) {
        "song" -> item.optString("artist")
        "album" -> item.optString("artist") + " · " + item.optInt("count").let { "$it ${if (it == 1) "música" else "músicas"}" }
        else -> (if (kind == "artist") "Artista · " else if (kind == "playlist") "Playlist · " else "") + item.optInt("count").let { "$it ${if (it == 1) "música" else "músicas"}" }
    }
    Row(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = if (kind == "song") "Tocar $title" else "Abrir $title", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AgoraArt(if (kind == "song") item.optString("id") else item.optString("art"), 50.dp, if (kind == "artist") CircleShape else RoundedCornerShape(12.dp), surface2, text)
        Column(Modifier.weight(1f)) { AText(title, text, 15, FontWeight.SemiBold); AText(sub, muted, 13, FontWeight.Normal) }
        if (kind != "song") PlGlyph(PlIcons.CHEVRON, muted, 18.dp, 2f)
    }
}

/** "SÁBADO · 20:47", refreshed once a minute while the Home is visible and the app is started. */
@Composable private fun rememberAgoraClock(visible: Boolean): Pair<String, Int> {
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    val activity = LocalContext.current as? ComponentActivity
    var started by remember { mutableStateOf(activity?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) != false) }
    DisposableEffect(activity) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> started = activity?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) != false }
        activity?.lifecycle?.addObserver(observer); onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(visible, started) {
        if (visible && started) while (true) {
            now = java.time.LocalDateTime.now()
            kotlinx.coroutines.delay((60 - now.second) * 1000L + 50)
        }
    }
    return agoraEyebrow(now) to now.hour
}
internal fun agoraEyebrow(now: java.time.LocalDateTime): String {
    val pt = java.util.Locale("pt", "BR")
    val day = now.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, pt).substringBefore('-').uppercase(pt)
    return "$day · %02d:%02d".format(now.hour, now.minute)
}
