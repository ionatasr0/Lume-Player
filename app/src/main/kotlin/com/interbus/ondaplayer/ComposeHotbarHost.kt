package com.interbus.ondaplayer

import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** One hotbar entry, mirrored from the WebView navigation (which keeps all navigation logic). */
internal data class HotbarItem(val id: String, val kind: String, val label: String, val active: Boolean)

internal object HotbarModel {
    private val KINDS = mapOf("nav-sua-onda" to "sua", "section-home" to "home", "section-files" to "files", "section-settings" to "settings",
        "nav-shortcut-pastas" to "pastas", "nav-shortcut-player" to "player", "nav-shortcut-labs" to "labs", "nav-player-cover" to "cover")
    fun kind(id: String) = KINDS[id]
    /** Only known entries: a stray element in the WebView bar never becomes a native button. */
    fun items(value: JSONObject): List<HotbarItem> {
        val a = value.optJSONArray("items") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id"); val kind = kind(id) ?: return@mapNotNull null
            HotbarItem(id, kind, o.optString("label").take(40), o.optBoolean("active"))
        }.distinctBy { it.id }.take(7)
    }
}

/**
 * The hotbar in Compose. The WebView bar stays in the page, invisible, as the geometry the other screens already use
 * and as the place where navigation happens: a native tap clicks the same WebView button. The native bar draws above
 * the content screens (translationZ) and below full-screen overlays (Labs, playlist editor, launch).
 */
class ComposeHotbarHost internal constructor(private val activity: ComponentActivity, root: FrameLayout, private val web: WebView, private val openSuaOnda: Runnable? = null) {
    private var items by mutableStateOf(emptyList<HotbarItem>())
    private var vertical by mutableStateOf(false)
    private var colors by mutableStateOf(PlaylistColors(emptyList()))
    private var radius by mutableStateOf(28f)
    private var motion by mutableStateOf(true)
    private var last = ""
    private var barActive by mutableStateOf(false)
    private var pending by mutableStateOf<String?>(null)
    private val compose = ComposeView(activity).apply {
        id = R.id.onda_compose_hotbar; visibility = View.GONE
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }

    init {
        root.addView(compose, FrameLayout.LayoutParams(1, 1))
        compose.setContent {
            val playback = observeNativePlayer(activity, barActive && !SmoothPlayerHandoff.playerVisible && items.any { it.kind == "cover" })
            val cover = if (items.any { it.kind == "cover" }) rememberPreparedTrackArt(activity, playback.track.takeIf { playback.state.id.isNotBlank() }, 160).art?.image else null
            val shown=barActive && !SmoothPlayerHandoff.playerVisible
            val enabled=smoothMotion(motion)
            val reveal=remember{Animatable(0f)}
            LaunchedEffect(shown,enabled){if(!shown)reveal.snapTo(0f) else reveal.animateTo(1f,tween(if(enabled)280 else 0,easing=FastOutSlowInEasing))}
            LaunchedEffect(pending){if(pending!=null){kotlinx.coroutines.delay(350);pending=null}}
            Box(Modifier.fillMaxSize().graphicsLayer{alpha=reveal.value;translationY=if(vertical)0f else (1f-reveal.value)*24.dp.toPx();translationX=if(vertical)(reveal.value-1f)*16.dp.toPx() else 0f}){
                OndaHotbar(if(pending==null)items else items.map{it.copy(active=it.id==pending)}, vertical, colors, radius.dp, enabled, cover, playback.state.playing) { id ->
                    pending=id
                    if(id=="nav-sua-onda"&&openSuaOnda!=null)openSuaOnda.run()
                    else web.evaluateJavascript("window.__ondaHotbarTap&&window.__ondaHotbarTap(" + JSONObject.quote(id) + ")", null)
                }
            }
        }
    }

    /** {active, rect, scale, radius, vertical, colors, motion, items:[{id,label,active}]}. */
    fun update(raw: String) {
        if (raw.length > 32768 || raw == last) return
        last = raw
        activity.runOnUiThread {
            runCatching {
                val v = JSONObject(raw)
                if (!v.optBoolean("active")) { barActive=false;compose.visibility = View.GONE; return@runCatching }
                val scale = v.optDouble("scale", 1.0)
                val r = v.getJSONObject("rect")
                val params = FrameLayout.LayoutParams((r.optDouble("width") * scale).toInt().coerceAtLeast(1), (r.optDouble("height") * scale).toInt().coerceAtLeast(1))
                params.leftMargin = (r.optDouble("x") * scale).toInt(); params.topMargin = (r.optDouble("y") * scale).toInt()
                if (compose.layoutParams?.let { it is FrameLayout.LayoutParams && it.width == params.width && it.height == params.height && it.leftMargin == params.leftMargin && it.topMargin == params.topMargin } != true)
                    compose.layoutParams = params
                v.optJSONArray("colors")?.let { a -> if (a.length() > 0) colors = PlaylistColors((0 until a.length()).map { playlistColor(a.optString(it)) }) }
                vertical = v.optBoolean("vertical"); radius = v.optDouble("radius", 28.0).toFloat().coerceIn(0f, 60f); motion = v.optBoolean("motion", true)
                items = HotbarModel.items(v)
                if(items.any{it.active&&it.id==pending})pending=null
                barActive=true
                compose.visibility = View.VISIBLE
            }.onFailure { barActive=false;compose.visibility = View.GONE }
        }
    }
    fun destroy() { compose.disposeComposition() }
}

@Composable internal fun OndaHotbar(items: List<HotbarItem>, vertical: Boolean, c: PlaylistColors, radius: Dp, motion: Boolean, cover: ImageBitmap?, playing: Boolean, tap: (String) -> Unit) {
    val shape = RoundedCornerShape(radius)
    val container = Modifier.fillMaxSize().clip(shape).background(c.surface).border(1.dp, c.border, shape).testTag("onda-hotbar")
    val content: @Composable (HotbarItem) -> Unit = { item -> HotbarButton(item, c, motion, cover, playing, tap) }
    if (vertical) Column(container.padding(vertical = 8.dp), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) { items.forEach { content(it) } }
    else Row(container.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { items.forEach { content(it) } }
}

@Composable private fun HotbarButton(item: HotbarItem, c: PlaylistColors, motion: Boolean, cover: ImageBitmap?, playing: Boolean, tap: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && motion) .9f else 1f, tween(if (motion) 120 else 0), label = "Hotbar press")
    val identity = item.kind == "sua"
    val tint by animateColorAsState(if (item.active || identity) c.brand else c.text.copy(alpha = .85f), tween(if (motion) 180 else 0), label = "Hotbar tint")
    val fill by animateColorAsState(if (item.active) c.chip else Color.Transparent, tween(if (motion) 180 else 0), label = "Hotbar fill")
    val base = Modifier.size(52.dp, 48.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(16.dp))
        .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClickLabel = item.label) { tap(item.id) }
        .semantics { contentDescription = item.label; selected = item.active }
    if (item.kind == "cover") {
        // Onda Resumido: only the cover of what is playing; tapping it opens the player.
        Box(base, contentAlignment = Alignment.Center) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(c.chip).border(if (playing) 2.dp else 1.dp, if (playing) c.brand else c.border, RoundedCornerShape(12.dp))) {
                if (cover != null) Image(cover, null, Modifier.fillMaxSize().padding(if (playing) 2.dp else 1.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { SettingsGlyph("player", c.muted, 18.dp) }
            }
        }
        return
    }
    Box(base.background(if (identity && !item.active) c.bg else fill).then(if (identity) Modifier.border(1.dp, c.border, RoundedCornerShape(16.dp)) else Modifier), contentAlignment = Alignment.Center) {
        SettingsGlyph(item.kind, tint, 24.dp)
    }
}

