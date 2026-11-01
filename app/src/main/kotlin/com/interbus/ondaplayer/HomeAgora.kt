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
import androidx.compose.ui.window.Dialog
import org.json.JSONArray
import org.json.JSONObject

/**
 * Novo Onda: the only Home. No library screen: Músicas, Artistas and Álbuns sit on the Home, colored cards lead
 * everywhere else, and every list (all songs, an artist, an album, a playlist, the search) opens inside the Home.
 */
internal object AgoraStore {
    const val CARDS = "agoraCards2"
    /** Navigation cards, in the order offered. */
    val CARD_IDS = listOf("todas", "pastas", "playlists", "favoritas", "pro", "recentes", "flac", "labs", "novas")
    val CARDS_DEFAULT = listOf("todas", "pastas", "playlists", "favoritas", "pro")
    /** Cards that open a list inside the Home, and which list. */
    val CARD_LIST = mapOf("todas" to "all", "playlists" to "playlists", "favoritas" to "fav", "recentes" to "recent", "flac" to "flac", "novas" to "new")

    fun cleanCards(items: List<String>): List<String> = items.filter { it in CARD_IDS }.distinct()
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
@Composable internal fun AgoraTop(name: String, visible: Boolean, palette: List<Color>, onSearch: () -> Unit, onSettings: () -> Unit) {
    val text = palette[1]; val surface = palette[2]; val border = palette[4]; val muted = palette[9]
    val clock = rememberAgoraClock(visible)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AText(clock.first, muted, 12, FontWeight.Bold, spacing = 2f)
            AText(HomeGreeting.title(name, clock.second), text, 32, title = true, lines = 2, modifier = Modifier.semantics { heading() })
        }
        RoundIcon("Pesquisar", PlIcons.SEARCH, surface, border, text, onSearch)
        RoundIcon("Configurações", SETTINGS_ICON, surface, border, text, onSettings)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun HomeAgora(data: JSONObject, palette: List<Color>, motion: Boolean, visible: Boolean, nav: AgoraNav, action: (String, String) -> Unit) {
    val context = LocalContext.current
    val text = palette[1]; val surface = palette[2]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val onBrand = palette[6]; val muted = palette[9]
    val playing = data.optJSONObject("current")?.optBoolean("playing") == true
    var cards by remember { mutableStateOf(AgoraStore.cards(context)) }
    var tab by rememberSaveable { mutableStateOf("songs") }
    var sheet by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }

    Column {
        AgoraWave(brand, moving = playing && motion && visible, height = 48.dp)

        // Músicas, Artistas, Álbuns: the library lives here, on the Home.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((id, label) in listOf("songs" to "Músicas", "artists" to "Artistas", "albums" to "Álbuns")) {
                val on = tab == id
                Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) text else Color.Transparent).border(1.dp, if (on) Color.Transparent else border, RoundedCornerShape(20.dp))
                    .semantics { selected = on }.clickable(role = Role.Tab, onClickLabel = label) { tab = id }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    AText(label, if (on) palette[0] else text, 13, FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1f))
            AText("Ver tudo", brand, 13, FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) { nav.push(AgoraPage(if (tab == "songs") "all" else tab)) }.padding(8.dp))
        }
        AnimatedContent(tab, Modifier.padding(top = 14.dp), transitionSpec = { fadeIn(tween(if (motion) 180 else 0)) togetherWith fadeOut(tween(if (motion) 120 else 0)) }, label = "Agora tab") { current ->
            val list = data.optJSONArray(current)
            val entries = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }
            if (entries.isEmpty()) AText(if (current == "songs") "Suas músicas aparecem aqui assim que a biblioteca carregar." else "Nada por aqui ainda.", muted, 14, FontWeight.Normal, lines = 2, modifier = Modifier.height(80.dp))
            else LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(entries, key = { it.optString("id").ifEmpty { it.optString("key") } }) { item ->
                    when (current) {
                        "artists" -> Column(Modifier.width(112.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Abrir ${item.optString("name")}") {
                            nav.push(AgoraPage("artist", item.optString("key"), item.optString("name"))) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AgoraArt(item.optString("art"), 112.dp, CircleShape, surface2, text)
                            AText(item.optString("name"), text, 14, FontWeight.Bold)
                            AText(item.optInt("count").let { "$it ${if (it == 1) "música" else "músicas"}" }, muted, 12, FontWeight.Normal)
                        }
                        "albums" -> Column(Modifier.width(132.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Abrir ${item.optString("name")}") {
                            nav.push(AgoraPage("album", item.optString("key"), item.optString("name"))) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AgoraArt(item.optString("art"), 132.dp, RoundedCornerShape(18.dp), surface2, text)
                            AText(item.optString("name"), text, 14, FontWeight.Bold)
                            AText(item.optString("artist"), muted, 12, FontWeight.Normal)
                        }
                        else -> Column(Modifier.width(132.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Tocar ${item.optString("title")}") {
                            action("agora-play", AgoraStore.playKey("songs", id = item.optString("id"))) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AgoraArt(item.optString("id"), 132.dp, RoundedCornerShape(18.dp), surface2, text)
                            AText(item.optString("title"), text, 14, FontWeight.Bold)
                            AText(item.optString("artist"), muted, 12, FontWeight.Normal)
                        }
                    }
                }
            }
        }

        // Navegar: colored cards.
        Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            AText("Navegar", text, 20, title = true, modifier = Modifier.weight(1f).semantics { heading() })
            AText("+ Cartão", brand, 13, FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { sheet = true }.padding(8.dp))
        }
        LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(cards, key = { it }) { id ->
                val look = CARD_LOOK.getValue(id)
                val press = remember { MutableInteractionSource() }
                val pressed by press.collectIsPressedAsState()
                val scale by animateFloatAsState(if (pressed && motion) .97f else 1f, label = "Agora card press")
                Column(Modifier.animateItem().size(170.dp, 210.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(look.from), Color(look.to))))
                    .combinedClickable(interactionSource = press, indication = null, role = Role.Button, onClickLabel = "Abrir ${look.name}",
                        onLongClickLabel = "Tirar do Início", onLongClick = { confirm = id }) {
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
            if (cards.size < AgoraStore.CARD_IDS.size) item(key = "+") {
                Column(Modifier.animateItem().size(120.dp, 210.dp).clip(RoundedCornerShape(24.dp))
                    .drawBehind { drawRoundRect(border, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) }
                    .clickable(role = Role.Button, onClickLabel = "Adicionar cartão") { sheet = true }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    AText("+", brand, 28, FontWeight.Bold); AText("Adicionar cartão", text, 13, FontWeight.Bold)
                }
            }
        }
    }

    if (sheet) AgoraSheet("Adicionar cartão", surface, text, { sheet = false }) {
        val extra = AgoraStore.CARD_IDS.filter { it !in cards }
        if (extra.isEmpty()) AText("Todos os cartões já estão no Início.", muted, 14, FontWeight.Normal)
        for (id in extra) {
            val look = CARD_LOOK.getValue(id)
            Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(18.dp)).background(surface2)
                .clickable(role = Role.Button, onClickLabel = "Adicionar ${look.name}") { cards = cards + id; AgoraStore.setCards(context, cards); sheet = false }
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(look.from), Color(look.to)))), contentAlignment = Alignment.Center) { PlGlyph(look.icon, Color.White, 20.dp, 2.2f) }
                AText(look.name, text, 15, FontWeight.Bold, modifier = Modifier.weight(1f))
                AText("+", brand, 22, FontWeight.Bold)
            }
        }
    }
    confirm?.let { id ->
        val label = CARD_LOOK[id]?.name.orEmpty()
        AgoraSheet("Tirar $label do Início?", surface, text, { confirm = null }) {
            AText("Você pode colocar de volta em + Cartão.", muted, 14, FontWeight.Normal, lines = 3)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Cancelar", surface2, text, 50.dp, modifier = Modifier.weight(1f), click = { confirm = null })
                Pill("Tirar", brand, onBrand, 50.dp, modifier = Modifier.weight(1f), click = { cards = cards - id; AgoraStore.setCards(context, cards); confirm = null })
            }
        }
    }
}

/**
 * A list inside the Home: all songs, favorites, an artist, an album, a playlist, the search… It asks the WebView for
 * 60 rows at a time; "Mostrar mais" asks for the next ones.
 */
@Composable internal fun AgoraPageView(page: AgoraPage, palette: List<Color>, nav: AgoraNav, lists: AgoraLists, action: (String, String) -> Unit) {
    val text = palette[1]; val surface = palette[2]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val onBrand = palette[6]; val muted = palette[9]
    val search = page.kind == "search"
    var query by rememberSaveable(page) { mutableStateOf(page.key) }
    val key = if (search) query.trim() else page.key
    var info by remember(page) { mutableStateOf<JSONObject?>(null) }
    var items by remember(page) { mutableStateOf(listOf<JSONObject>()) }
    var loading by remember(page) { mutableStateOf(true) }
    val latestKey by rememberUpdatedState(key)
    fun rows(v: JSONObject?) = v?.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    LaunchedEffect(page, key) {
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

/** A bottom sheet in its own window, so it sits above the miniplayer and the keyboard. */
@Composable private fun AgoraSheet(title: String, surface: Color, text: Color, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(surface)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding().imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AText(title, text, 24, title = true, lines = 2, modifier = Modifier.semantics { heading() })
                content()
            }
        }
    }
}
