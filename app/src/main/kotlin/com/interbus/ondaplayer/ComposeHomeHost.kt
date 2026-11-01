package com.interbus.ondaplayer

import android.graphics.Color as AndroidColor
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import kotlin.math.roundToInt

/** Single content viewport. WebView retains chrome, all routes and the single audio session. */
class ComposeHomeHost(private val activity: ComponentActivity, root: FrameLayout, private val web: WebView, private val dispatch: java.util.function.Consumer<String>? = null) {
    private var model by mutableStateOf<JSONObject?>(null)
    private var onContentReady: Runnable? = null
    private var contentReadySent = false
    fun setOnContentReady(callback: Runnable) { onContentReady = callback }
    private var latestRevision = 0
    private val tabMotion=NativeTabMotion()
    private var failed by mutableStateOf(false)
    private var presentationActive by mutableStateOf(false)
    /** Lists opened inside the Home (Novo Onda) and where their rows come from: the WebView owns the library. */
    private val agoraNav = AgoraNav()
    private val lists = AgoraLists { kind, key, offset, done ->
        web.evaluateJavascript("window.__ondaAgoraList?.(${JSONObject.quote(kind)},${JSONObject.quote(key)},$offset)") { v ->
            done(runCatching { if (v == null || v == "null" || v == "undefined") null else JSONObject(v) }.getOrNull())
        }
    }
    /** Android back: close the list open inside the Home before leaving it. */
    fun back(): Boolean = presentationActive && view.visibility == View.VISIBLE && agoraNav.pop()
    private val compose = ComposeView(activity).apply {
        id = R.id.onda_compose_home
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        visibility = View.VISIBLE
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    }
    private val view=HomeContentViewport(activity).apply{addView(compose,FrameLayout.LayoutParams(-1,-1));visibility=View.GONE}
    init {
        root.addView(view, FrameLayout.LayoutParams(1, 1))
        compose.setContent {
            Box(Modifier.onGloballyPositioned {
                if (!contentReadySent && (model != null || failed)) {
                    contentReadySent = true
                    compose.post { onContentReady?.run() }
                }
            }) {
                if(failed)Column(Modifier.fillMaxSize().background(Color.Black).padding(24.dp),verticalArrangement=Arrangement.Center){PlayerText("Não foi possível carregar a Home",Color.White,18);PlayerToolButton("Tentar novamente",Color.White){action("retry")}}
                else model?.let { value -> Home(value, presentationActive, agoraNav, lists, { dispatch?.accept(it) }, ::action) }
            }
        }
    }
    fun update(raw: String) {
        if (raw.length > 65536) { fail(); return }
        activity.runOnUiThread {
            try {
                val value = JSONObject(raw)
                val revision = value.getInt("revision")
                if (revision < latestRevision) return@runOnUiThread
                latestRevision = revision
                require(value.getInt("version") == 1)
                var active = value.optBoolean("active")
                if (active) {
                    val r = value.getJSONObject("rect")
                    val scale = value.getDouble("scale")
                    require(scale.isFinite() && scale in 0.5..8.0)
                    val x = (r.getDouble("x") * scale).roundToInt().coerceAtLeast(0)
                    val y = (r.getDouble("y") * scale).roundToInt().coerceAtLeast(0)
                    val width = (r.getDouble("width") * scale).roundToInt().coerceIn(0, web.width - x.coerceAtMost(web.width))
                    val height = (r.getDouble("height") * scale).roundToInt().coerceIn(0, web.height - y.coerceAtMost(web.height))
                    active = width > 0 && height > 0
                    if (active) {
                        applyNativeViewport(view,width,height,x,y)
                        require(value.getJSONArray("colors").length() == 11)
                        for (i in 0..10) {
                            color(value.getJSONArray("colors").getString(i))
                        }
                        require(value.getJSONArray("folders").length() <= 4 && value.getJSONArray("chips").length() <= 4)
                        val nav=value.optJSONObject("navigation")
                        view.chrome=nav?.let{android.graphics.RectF((it.getDouble("x")*scale-x).toFloat(),(it.getDouble("y")*scale-y).toFloat(),((it.getDouble("x")+it.getDouble("width"))*scale-x).toFloat(),((it.getDouble("y")+it.getDouble("height"))*scale-y).toFloat())}
                        view.radius=((nav?.optDouble("radius",28.0)?:28.0)*scale).toFloat()
                        view.invalidate();failed=false
                        model = value
                    }
                }
                presentationActive = active
                view.visibility = if (active) View.VISIBLE else View.GONE
                tabMotion.update(compose,active,value.optJSONObject("transition"))
                web.evaluateJavascript("window.__ondaComposeHomeAck?.($revision,$active)", null)
            } catch (_: Exception) { fail() }
        }
    }
    private fun fail() = activity.runOnUiThread {
        failed=true
        if(view.width<=1||view.height<=1)view.layoutParams=FrameLayout.LayoutParams(web.width,web.height)
        view.visibility = View.VISIBLE
        web.evaluateJavascript("window.__ondaComposeHomeFailed?.()", null)
    }
    private fun action(name: String, key: String = "") {
        // Hide synchronously before WebView dialogs/routes become visible.
        // Playing from the Home stays on the Home: no hide/show flash.
        if (name != "noop" && name != "retry" && name !in STAY_ON_HOME) view.visibility = View.GONE
        web.evaluateJavascript("window.__ondaComposeHomeAction?.(${JSONObject.quote(name)},${JSONObject.quote(key)})", null)
    }
    fun destroy() { compose.disposeComposition() }
    private companion object { val STAY_ON_HOME = setOf("agora-play", "agora-toggle") }
}

private val HomeFont = FontFamily(Font(R.font.inter))
private val TitleFont = FontFamily(Font(R.font.inter_tight))
private fun color(raw: String): Color {
    val parts = Regex("[\\d.]+").findAll(raw).map { it.value.toFloat() }.toList()
    return if(parts.size>=3) Color(parts[0]/255f,parts[1]/255f,parts[2]/255f,parts.getOrElse(3){1f}) else Color(AndroidColor.parseColor(raw))
}
/**
 * Novo Onda: the only Home. The day and the greeting at the top (search and Configurações beside them), then
 * Músicas/Artistas/Álbuns and the cards. Lists open inside the Home; Android back closes them first.
 */
@Composable internal fun Home(data: JSONObject, active: Boolean = true, nav: AgoraNav = remember { AgoraNav() }, lists: AgoraLists = AgoraLists { _, _, _, done -> done(null) }, dispatch: (String) -> Unit = {}, action: (String,String)->Unit) {
    val colors = data.getJSONArray("colors")
    val palette = remember(colors.toString()) { (0 until colors.length()).map { color(colors.getString(it)) } }
    val scroll = rememberScrollState()
    val page = nav.top
    LaunchedEffect(page) { scroll.scrollTo(0) }
    val header = data.optJSONObject("header")
    val agora = data.optJSONObject("agora") ?: JSONObject()
    val motion = data.optBoolean("motion")
    val context = androidx.compose.ui.platform.LocalContext.current
    val layout = remember { AgoraLayout(context) }
    val stamp = agora.optInt("all").toString() + "|" + (agora.optJSONObject("counts")?.toString() ?: "")
    // Page margins come from the WebView page; rows of cards slide past them to the screen edges.
    val inset = data.optJSONObject("inset")
    val left = (inset?.optDouble("left", 20.0) ?: 20.0).toFloat().coerceIn(0f, 400f).dp
    val right = (inset?.optDouble("right", 20.0) ?: 20.0).toFloat().coerceIn(0f, 400f).dp
    androidx.compose.runtime.CompositionLocalProvider(LocalAgoraInset provides (left to right)) {
    Column(Modifier.fillMaxSize().background(palette[0]).verticalScroll(scroll).padding(start = left, end = right)
        .padding(top = (header?.optDouble("top", 20.0)?.toFloat()?.coerceIn(0f, 400f) ?: 28f).dp, bottom = data.optDouble("bottomInset", 24.0).toFloat().coerceAtLeast(24f).dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        androidx.compose.animation.AnimatedContent(page, transitionSpec = {
            // Opening goes forward (the old page stays in the stack); going back removed it.
            val forward = targetState != null && (initialState == null || nav.stack.contains(initialState))
            if (!motion) (androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None).using(androidx.compose.animation.SizeTransform(clip = false))
            else ((androidx.compose.animation.slideInHorizontally(tween(240)) { (if (forward) 1 else -1) * it / 6 } + androidx.compose.animation.fadeIn(tween(200))) togetherWith androidx.compose.animation.fadeOut(tween(120)))
                .using(androidx.compose.animation.SizeTransform(clip = false))
        }, label = "Agora page") { shown ->
            if (shown == null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Audio Lab switch: read from the engine when the Home shows up; flipped optimistically on tap.
                var labOn by remember { mutableStateOf(AgoraAudioLab.isOn(context)) }
                LaunchedEffect(active) { if (active) labOn = AgoraAudioLab.isOn(context) }
                AgoraTop(agora.optString("name"), active, palette, labOn, onLab = { on -> labOn = on; AgoraAudioLab.set(context, on, dispatch) }, onSearch = { nav.push(AgoraPage("search")) }, onSettings = { action("settings", "") })
                HomeAgora(agora, data, palette, motion, active, nav, layout, action)
            } else if (shown.kind == "organize") AgoraOrganizer(shown, palette, nav, layout)
            else AgoraPageView(shown, palette, nav, lists, stamp, action)
        }
    }
    }
}
/** Optional greeting (Boas-vindas on in Configurações): "Bom dia, Jooj!" with the day above it. */
internal object HomeGreeting{
    private val salute=mapOf("madrugada" to "Boa madrugada","manha" to "Bom dia","tarde" to "Boa tarde","noite" to "Boa noite")
    private val phrase=mapOf("madrugada" to "O SOM BAIXINHO É TODO SEU","manha" to "O DIA NO SEU RITMO","tarde" to "SUA FREQUÊNCIA","noite" to "A NOITE PEDE TRILHA SONORA")
    fun period(hour:Int)=when{hour<5->"madrugada";hour<12->"manha";hour<18->"tarde";else->"noite"}
    fun title(name:String,hour:Int):String{val n=name.replace(Regex("[\\u0000-\\u001f<>]"),"").trim().take(24);val base=salute.getValue(period(hour));return if(n.isEmpty())base else "$base, $n"}
    fun eyebrow(day:java.time.DayOfWeek,hour:Int):String{
        val weekday=day.getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale("pt","BR")).substringBefore('-').uppercase(java.util.Locale("pt","BR"))
        return "$weekday · ${phrase.getValue(period(hour))}"
    }
}
internal class HomeContentViewport(context:android.content.Context):FrameLayout(context){
    init{setBackgroundColor(android.graphics.Color.TRANSPARENT)}
    var chrome:android.graphics.RectF?=null
    var radius=28f
    override fun dispatchDraw(canvas:android.graphics.Canvas){
        val save=canvas.save()
        chrome?.let{rect->val path=android.graphics.Path().apply{addRoundRect(rect,radius,radius,android.graphics.Path.Direction.CW)};canvas.clipOutPath(path)}
        super.dispatchDraw(canvas);canvas.restoreToCount(save)
    }
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean{
        if(event.actionMasked==android.view.MotionEvent.ACTION_DOWN&&chrome?.contains(event.x,event.y)==true)return false
        return super.dispatchTouchEvent(event)
    }
}


