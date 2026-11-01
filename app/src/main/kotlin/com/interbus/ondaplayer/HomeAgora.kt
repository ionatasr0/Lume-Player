package com.interbus.ondaplayer

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.json.JSONArray
import org.json.JSONObject

/**
 * Onda Agora: the Home style without a library. Moments the person creates (each one plays music from the
 * sources they chose) and colored cards to move around the app. Everything is saved in "onda_settings".
 * Plain functions here are tested on the JVM.
 */
internal object AgoraStore {
    const val MOMENTS = "agoraMoments"
    const val CARDS = "agoraCards"
    const val MAX_MOMENTS = 12
    const val MAX_SOURCES = 8
    /** Navigation cards, in the order offered. */
    val CARD_IDS = listOf("pastas", "playlists", "favoritas", "pro", "recentes", "flac", "labs", "novas")
    val CARDS_DEFAULT = listOf("pastas", "playlists", "favoritas", "pro")
    /** Sources a moment can play from; folders and playlists carry their id. */
    val FIXED_SOURCES = listOf("fav", "flac", "recent", "new")

    data class Moment(val id: String, val name: String, val sources: List<String>)

    fun cleanName(raw: String): String = raw.replace(Regex("[\\u0000-\\u001f<>]"), "").trim().take(24)
    fun validSource(s: String): Boolean = s in FIXED_SOURCES || Regex("(folder|playlist):[^\\u0000-\\u001f]{1,200}").matches(s)

    fun cleanMoments(raw: String?): List<Moment> {
        val a = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        val out = ArrayList<Moment>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val name = cleanName(o.optString("name"))
            val src = o.optJSONArray("sources")?.let { s -> (0 until s.length()).map { s.optString(it) } }.orEmpty().filter(::validSource).distinct().take(MAX_SOURCES)
            val id = o.optString("id").takeIf { Regex("[a-z0-9]{1,16}").matches(it) } ?: continue
            if (name.isEmpty() || src.isEmpty() || out.any { it.id == id }) continue
            out += Moment(id, name, src)
            if (out.size == MAX_MOMENTS) break
        }
        return out
    }
    fun momentsJson(list: List<Moment>): String = JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name).put("sources", JSONArray(it.sources)) }).toString()
    fun cleanCards(items: List<String>): List<String> = items.filter { it in CARD_IDS }.distinct()

    private fun prefs(c: Context) = c.getSharedPreferences(OndaSettings.FILE, Context.MODE_PRIVATE)
    fun moments(c: Context): List<Moment> = cleanMoments(prefs(c).getString(MOMENTS, null))
    fun setMoments(c: Context, list: List<Moment>) { prefs(c).edit().putString(MOMENTS, momentsJson(list.take(MAX_MOMENTS))).apply() }
    fun cards(c: Context): List<String> = prefs(c).getString(CARDS, null)
        ?.let { raw -> runCatching { JSONArray(raw).let { a -> (0 until a.length()).map { a.optString(it) } } }.getOrNull() }
        ?.let(::cleanCards) ?: CARDS_DEFAULT
    fun setCards(c: Context, list: List<String>) { prefs(c).edit().putString(CARDS, JSONArray(cleanCards(list)).toString()).apply() }
    fun newId(existing: List<Moment>): String { var n = existing.size + 1; while (existing.any { it.id == "m$n" }) n++; return "m$n" }

    /** What the WebView needs to build the queue of a moment. */
    fun playKey(m: Moment): String = JSONObject().put("name", m.name).put("sources", JSONArray(m.sources)).toString()
}

private val AgoraTitle = FontFamily(Font(R.font.inter_tight))
private val AgoraBody = FontFamily(Font(R.font.inter))

/** Card look: name, small label above, icon, gradient. */
private class AgoraCard(val name: String, val kind: String, val icon: String, val from: Long, val to: Long)
private val CARD_LOOK = mapOf(
    "pastas" to AgoraCard("Pastas", "NAVEGAR", PlIcons.FOLDER, 0xffD9A23C, 0xff6E4A12),
    "playlists" to AgoraCard("Playlists", "NAVEGAR", "M4 6h12M4 12h12M4 18h8M18 15v6M15 18h6", 0xff4C5BD4, 0xff1E1F5A),
    "favoritas" to AgoraCard("Favoritas", "SUAS", "M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z", 0xffE2506E, 0xff5A1430),
    "pro" to AgoraCard("Audio Lab Pro", "ÁUDIO", "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M16 4v4M10 10v4M18 16v4", 0xffF07A3C, 0xff7A2410),
    "recentes" to AgoraCard("Recentes", "SUAS", "M12 7v5l3 2M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18z", 0xff2FA88E, 0xff0F3D33),
    "flac" to AgoraCard("Só FLAC", "AUDIÓFILO", "M3 13c3-8 6-8 8 0s6 8 9 0", 0xff2D7A8C, 0xff132A4A),
    "labs" to AgoraCard("Onda Labs", "LABS", "M9 3h6M10 3v6l-5 9a2 2 0 0 0 2 3h10a2 2 0 0 0 2-3l-5-9V3", 0xff8A5CE0, 0xff2A1A5A),
    "novas" to AgoraCard("Adicionadas", "NOVAS", PlIcons.PLUS, 0xffC9A82C, 0xff4A3A08)
)
private val MOMENT_TINTS = listOf(0xffC5F06A, 0xffE9B44C, 0xff8C9BFF, 0xffF2708A, 0xff4FC3B0, 0xffB98CFF)

private fun cardMeta(id: String, counts: JSONObject): String {
    fun n(key: String, one: String, many: String) = counts.optInt(key).let { "$it ${if (it == 1) one else many}" }
    return when (id) {
        "pastas" -> n("folders", "pasta", "pastas")
        "playlists" -> n("playlists", "playlist", "playlists")
        "favoritas" -> n("favorites", "música", "músicas")
        "pro" -> "Equalizador e presets"
        "recentes" -> "Tocadas há pouco"
        "flac" -> n("flac", "música", "músicas") + " em FLAC"
        "labs" -> "Pulse Engine e testes"
        else -> "Nesta semana"
    }
}

@Composable private fun AText(value: String, color: Color, size: Int, weight: FontWeight = FontWeight.SemiBold, title: Boolean = false, lines: Int = 1, spacing: Float = 0f, modifier: Modifier = Modifier) {
    androidx.compose.foundation.text.BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp, fontFamily = if (title) AgoraTitle else AgoraBody, fontWeight = if (title) FontWeight.ExtraBold else weight,
        letterSpacing = if (title) (-size * .035f).sp else spacing.sp, lineHeight = (size * if (title) 1.06f else 1.3f).sp), maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/**
 * The wave of the moment. It is drawn once and only slides (a layer translation, no redraw), and it only moves
 * while music plays and the Home is on screen: when paused it stands still and costs nothing.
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
                moveTo(0f, y)
                var x = 0f; val step = half / 4
                var up = true
                while (x < size.width) { cubicTo(x + step * .33f, y + if (up) -amp else amp, x + step * .66f, y + if (up) -amp else amp, x + step, y); x += step; up = !up }
            }
            drawPath(wave(h * .45f, h * .38f), color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawPath(wave(h * .6f, h * .24f), color.copy(alpha = .3f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun HomeAgora(data: JSONObject, palette: List<Color>, motion: Boolean, visible: Boolean, name: String, action: (String, String) -> Unit) {
    val context = LocalContext.current
    val bg = palette[0]; val text = palette[1]; val surface = palette[2]; val surface2 = palette[3]; val border = palette[4]; val brand = palette[5]; val onBrand = palette[6]; val muted = palette[9]
    val now = data.optJSONObject("current")
    val counts = data.optJSONObject("counts") ?: JSONObject()
    val playing = now?.optBoolean("playing") == true
    var moments by remember { mutableStateOf(AgoraStore.moments(context)) }
    var cards by remember { mutableStateOf(AgoraStore.cards(context)) }
    var selected by rememberSaveable { mutableStateOf("") } // "" = Automático
    var started by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, String>?>(null) } // (kind, id)
    val moment = moments.firstOrNull { it.id == selected }
    val clock = rememberAgoraClock(visible)

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        AText(clock.first, muted, 12, FontWeight.Bold, spacing = 2f)
        AText(HomeGreeting.title(name, clock.second), text, 34, title = true, lines = 2, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
        AgoraWave(brand, moving = playing && motion && visible, modifier = Modifier.padding(top = 4.dp))

        // Momentos: começam vazios; a pessoa cria os seus.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MomentChip("Automático", selected == "", text, bg, border, onClick = { selected = "" })
            for (m in moments) MomentChip(m.name, selected == m.id, text, bg, border, onClick = { selected = m.id }, onLong = { confirm = "moment" to m.id })
            Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
                .drawBehind { drawRoundRect(border, cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))) }
                .clickable(role = Role.Button, onClickLabel = "Criar momento") { sheet = "moment" }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                AText("+ Criar momento", text, 13, FontWeight.Bold)
            }
        }

        // O cartão do momento: tocar começa; tocar de novo pausa.
        val key = moment?.id ?: "auto"
        val mine = playing && started == key
        val tint = moment?.let { Color(MOMENT_TINTS[(moments.indexOf(it) + 1) % MOMENT_TINTS.size]) } ?: brand
        val sourceNames = moment?.sources?.map { sourceName(it, data) }.orEmpty()
        Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(surface).border(1.dp, border, RoundedCornerShape(26.dp))
            .clickable(role = Role.Button, onClickLabel = if (mine) "Pausar" else "Tocar ${moment?.name ?: "Automático"}") {
                if (mine) action("agora-toggle", "")
                else { started = key; if (moment != null) action("agora-moment", AgoraStore.playKey(moment)) else action("agora-auto", "") }
            }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(tint), contentAlignment = Alignment.Center) {
                PlGlyph(if (mine) "M6 5h4v14H6zM14 5h4v14h-4z" else PlIcons.PLAY, Color(0xff101B16), 26.dp, fill = true)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                AText(if (moment != null) "SEU MOMENTO" else "AUTOMÁTICO", brand, 11, FontWeight.Bold, spacing = 1.5f)
                AText(moment?.name ?: "Do jeito que você ouve", text, 20, title = true)
                AText(if (moment != null) "Vem de: " + sourceNames.joinToString(" · ")
                    else now?.optString("title")?.takeIf { it.isNotBlank() }?.let { "Continua de $it · mais as de sempre" } ?: "As que você mais ouve e as favoritas", muted, 12, FontWeight.Normal)
            }
        }

        // Navegar: cartões coloridos.
        Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            AText("Navegar", text, 20, title = true, modifier = Modifier.weight(1f).semantics { heading() })
            AText("+ Cartão", brand, 13, FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { sheet = "cards" }.padding(8.dp))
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
                        onLongClickLabel = "Tirar do Início", onLongClick = { confirm = "card" to id }) { action("agora-card", id) }
                    .padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AText(look.kind, Color.White.copy(alpha = .85f), 11, FontWeight.Bold, spacing = 1.5f, modifier = Modifier.weight(1f))
                        PlGlyph(look.icon, Color.White.copy(alpha = .85f), 20.dp, 2.2f)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AText(look.name, Color.White, 22, title = true, lines = 2)
                        AText(cardMeta(id, counts), Color.White.copy(alpha = .85f), 12, FontWeight.Normal, lines = 2)
                    }
                }
            }
            if (cards.size < AgoraStore.CARD_IDS.size) item(key = "+") {
                Column(Modifier.animateItem().size(120.dp, 210.dp).clip(RoundedCornerShape(24.dp))
                    .drawBehind { drawRoundRect(border, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))) }
                    .clickable(role = Role.Button, onClickLabel = "Adicionar cartão") { sheet = "cards" }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    AText("+", brand, 28, FontWeight.Bold); AText("Adicionar cartão", text, 13, FontWeight.Bold)
                }
            }
        }
    }

    // ── Folhas ──
    when (sheet) {
        "moment" -> CreateMomentSheet(data, surface, surface2, text, muted, border, brand, onBrand, onDismiss = { sheet = null }) { name, sources ->
            val m = AgoraStore.Moment(AgoraStore.newId(moments), name, sources)
            moments = (moments + m).take(AgoraStore.MAX_MOMENTS); AgoraStore.setMoments(context, moments); selected = m.id; sheet = null
        }
        "cards" -> AgoraSheet("Adicionar cartão", surface, text, { sheet = null }) {
            val extra = AgoraStore.CARD_IDS.filter { it !in cards }
            if (extra.isEmpty()) AText("Todos os cartões já estão no Início.", muted, 14, FontWeight.Normal)
            for (id in extra) {
                val look = CARD_LOOK.getValue(id)
                Row(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(18.dp)).background(surface2)
                    .clickable(role = Role.Button, onClickLabel = "Adicionar ${look.name}") { cards = cards + id; AgoraStore.setCards(context, cards); sheet = null }
                    .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(look.from), Color(look.to)))), contentAlignment = Alignment.Center) { PlGlyph(look.icon, Color.White, 20.dp, 2.2f) }
                    AText(look.name, text, 15, FontWeight.Bold, modifier = Modifier.weight(1f))
                    AText("+", brand, 22, FontWeight.Bold)
                }
            }
        }
    }
    confirm?.let { (kind, id) ->
        val label = if (kind == "moment") moments.firstOrNull { it.id == id }?.name.orEmpty() else CARD_LOOK[id]?.name.orEmpty()
        AgoraSheet(if (kind == "moment") "Excluir o momento $label?" else "Tirar $label do Início?", surface, text, { confirm = null }) {
            AText(if (kind == "moment") "As músicas continuam no aparelho. Só o momento sai." else "Você pode colocar de volta em + Cartão.", muted, 14, FontWeight.Normal, lines = 3)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Cancelar", surface2, text, 50.dp, modifier = Modifier.weight(1f), click = { confirm = null })
                Pill(if (kind == "moment") "Excluir" else "Tirar", brand, onBrand, 50.dp, modifier = Modifier.weight(1f), click = {
                    if (kind == "moment") { moments = moments.filter { it.id != id }; AgoraStore.setMoments(context, moments); if (selected == id) selected = "" }
                    else { cards = cards - id; AgoraStore.setCards(context, cards) }
                    confirm = null
                })
            }
        }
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

private fun sourceName(id: String, data: JSONObject): String = when {
    id == "fav" -> "Favoritas"
    id == "flac" -> "Só FLAC"
    id == "recent" -> "Recentes"
    id == "new" -> "Adicionadas"
    id.startsWith("folder:") -> findName(data.optJSONArray("folders"), id.removePrefix("folder:"))?.let { "Pasta $it" } ?: "Uma pasta"
    id.startsWith("playlist:") -> findName(data.optJSONArray("playlists"), id.removePrefix("playlist:")) ?: "Uma playlist"
    else -> id
}
private fun findName(a: JSONArray?, id: String): String? { if (a == null) return null; for (i in 0 until a.length()) { val o = a.optJSONObject(i) ?: continue; if (o.optString("id") == id) return o.optString("name") }; return null }

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun MomentChip(label: String, on: Boolean, text: Color, bg: Color, border: Color, onClick: () -> Unit, onLong: (() -> Unit)? = null) {
    Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) text else Color.Transparent).border(1.dp, if (on) Color.Transparent else border, RoundedCornerShape(20.dp))
        .semantics { selected = on }
        .combinedClickable(role = Role.RadioButton, onClick = onClick, onLongClickLabel = if (onLong != null) "Excluir momento" else null, onLongClick = onLong)
        .padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        AText(label, if (on) bg else text, 13, FontWeight.Bold)
    }
}

/** A bottom sheet in its own window, so it sits above the hotbar and the keyboard. */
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

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun CreateMomentSheet(data: JSONObject, surface: Color, surface2: Color, text: Color, muted: Color, border: Color, brand: Color, onBrand: Color, onDismiss: () -> Unit, create: (String, List<String>) -> Unit) {
    var name by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(listOf<String>()) }
    AgoraSheet("Novo momento", surface, text, onDismiss) {
        Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).background(surface2).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
            if (name.isEmpty()) AText("Nome do momento (Estudo, Igreja, Dormir…)", muted, 15, FontWeight.Normal)
            BasicTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(), singleLine = true, cursorBrush = SolidColor(brand),
                textStyle = TextStyle(color = text, fontSize = 16.sp, fontFamily = AgoraBody))
        }
        AText("AS MÚSICAS VÊM DE", muted, 12, FontWeight.Bold, spacing = 1.5f)
        val options = buildList {
            add("fav" to "Favoritas"); add("flac" to "Só FLAC"); add("recent" to "Recentes"); add("new" to "Adicionadas")
            data.optJSONArray("playlists")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { add("playlist:" + it.optString("id") to it.optString("name")) } }
            data.optJSONArray("folders")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { add("folder:" + it.optString("id") to "Pasta " + it.optString("name")) } }
        }.filter { AgoraStore.validSource(it.first) }
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((id, label) in options) {
                    val on = id in picked
                    Box(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(if (on) brand.copy(alpha = .16f) else Color.Transparent).border(1.dp, if (on) brand else border, RoundedCornerShape(19.dp))
                        .clickable(role = Role.Checkbox, onClickLabel = label) { picked = if (on) picked - id else (picked + id).take(AgoraStore.MAX_SOURCES) }
                        .semantics { selected = on }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        AText(label, if (on) brand else text, 13, FontWeight.Bold)
                    }
                }
            }
        }
        val clean = AgoraStore.cleanName(name)
        val ok = clean.isNotEmpty() && picked.isNotEmpty()
        Pill("Criar momento", brand, onBrand, 54.dp, enabled = ok, modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = if (ok) 1f else .4f }, click = { if (ok) create(clean, picked) })
    }
}
