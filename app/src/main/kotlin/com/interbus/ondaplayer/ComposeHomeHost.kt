package com.interbus.ondaplayer

import android.graphics.Color as AndroidColor
import android.view.View
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateFloatAsState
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
class ComposeHomeHost(private val activity: ComponentActivity, root: FrameLayout, private val web: WebView) {
    private var model by mutableStateOf<JSONObject?>(null)
    private var onContentReady: Runnable? = null
    private var contentReadySent = false
    fun setOnContentReady(callback: Runnable) { onContentReady = callback }
    private var latestRevision = 0
    private val tabMotion=NativeTabMotion()
    private var failed by mutableStateOf(false)
    private var presentationActive by mutableStateOf(false)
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
                else model?.let { value -> Home(value, presentationActive, ::action) }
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
    private companion object { val STAY_ON_HOME = setOf("resumido-resume", "agora-auto", "agora-moment", "agora-toggle") }
}

private val HomeFont = FontFamily(Font(R.font.inter))
private val TitleFont = FontFamily(Font(R.font.inter_tight))
private fun color(raw: String): Color {
    val parts = Regex("[\\d.]+").findAll(raw).map { it.value.toFloat() }.toList()
    return if(parts.size>=3) Color(parts[0]/255f,parts[1]/255f,parts[2]/255f,parts.getOrElse(3){1f}) else Color(AndroidColor.parseColor(raw))
}
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun Home(data: JSONObject, active: Boolean = true, action: (String,String)->Unit) {
    val colors = data.getJSONArray("colors")
    val palette = remember(colors.toString()) { (0 until colors.length()).map { color(colors.getString(it)) } }
    val bg=palette[0]; val text=palette[1]; val surface=palette[2]; val folder=palette[3]; val border=palette[4]; val brand=palette[5]
    val scroll = rememberScrollState()
    val labsInteraction = remember { MutableInteractionSource() }
    val labsPressed by labsInteraction.collectIsPressedAsState()
    val labsScale by animateFloatAsState(if(labsPressed && data.optBoolean("motion")) .99f else 1f, label="Labs press")
    val swipe = data.optBoolean("swipe")
    // V2: the top bar (logo + search) is native too. The WebView only says where its own bar was.
    val header=data.optJSONObject("header")
    Column(Modifier.fillMaxSize().background(bg).sectionSwipe(swipe){if(it>0)action("files","")}.verticalScroll(scroll).padding(top=if(header==null)28.dp else 0.dp,bottom=data.optDouble("bottomInset",24.0).toFloat().coerceAtLeast(24f).dp), verticalArrangement=Arrangement.spacedBy(28.dp)) {
        if(header!=null)Column {
            val top=header.optDouble("top",20.0).toFloat().coerceIn(0f,400f)
            Spacer(Modifier.height(top.dp))
            HomeHeader(text,surface,border,brand,header.optDouble("brandSize",26.0).toFloat().coerceIn(18f,40f),settings=if(data.optString("style")=="agora"){{action("settings","")}}else null){action("search","")}
            Spacer(Modifier.height((header.optDouble("content",top+44.0).toFloat()-top-44f).coerceIn(0f,200f).dp))
            val welcome=data.optJSONObject("welcome")
            if(welcome?.optBoolean("enabled")==true&&data.optString("style")!="agora")HomeWelcome(welcome.optString("name"),text,palette[9],brand,Modifier.padding(top=4.dp),active)
        }
        // Configurações 2.0 › Onda Resumido: a simpler Home (continue, four entries, recent songs).
        val resumido=data.optJSONObject("resumido")?.takeIf{data.optString("style")=="resumido"}
        // Onda Agora: moments the person creates and colored cards to navigate (HomeAgora.kt).
        val agora=data.optJSONObject("agora")?.takeIf{data.optString("style")=="agora"}
        if(agora!=null)HomeAgora(agora,palette,data.optBoolean("motion"),active,agora.optString("name"),action)
        else if(resumido!=null)HomeResumido(resumido,palette,action) else Column(verticalArrangement=Arrangement.spacedBy(28.dp)){
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom=2.dp),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Label("Pastas",text,30,true)
                Label(data.optString("total","0"),palette[9],14)
            }
            val folders=data.getJSONArray("folders")
            val count=folders.length()+2
            for(start in 0 until count step 2){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    for(index in start until minOf(start+2,count)) {
                        val item=if(index<folders.length())folders.getJSONObject(index) else null
                        val device=index==folders.length()
                        val key=item?.optString("key")?:""
                        val name=item?.optString("name")?:if(device)"No aparelho" else "Todas as pastas"
                        val fill=if(item!=null)folder else if(device)bg else brand
                        val ink=if(item!=null||device)text else palette[6]
                        // Immediate press response on the folder card (no wait for the tap to resolve).
                        val press=remember(key,name){MutableInteractionSource()}
                        val pressed by press.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(if(pressed&&data.optBoolean("motion")).97f else 1f,label="Folder press")
                        Box(Modifier.weight(1f).padding(top=10.dp).graphicsLayer{scaleX=pressScale;scaleY=pressScale}) {
                            Box(Modifier.offset(y=(-10).dp).size(64.dp,12.dp).background(fill,RoundedCornerShape(topStart=10.dp,topEnd=10.dp)))
                            Column(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(4.dp,18.dp,18.dp,18.dp)).background(fill)
                                .then(if(device)Modifier.drawBehind {drawRoundRect(palette[10],cornerRadius=androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()),style=Stroke(1.5.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),4.dp.toPx()))))} else Modifier)
                                .combinedClickable(interactionSource=press,indication=LocalIndication.current,role=Role.Button,onClick={action(if(item!=null)"folder" else if(device)"device" else "all",key)},onLongClick=if(item!=null){{action("folder-menu",key)}}else null)
                                .padding(horizontal=16.dp,vertical=14.dp),verticalArrangement=Arrangement.SpaceBetween) {
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                    if(item!=null)Label(item.optString("count"),ink,34,true) else Glyph(if(device)"phone" else "arrow",if(device)brand else ink,26)
                                    if(item?.optBoolean("favorite")==true)Label("★",brand,18)
                                }
                                Label(name,ink,14)
                            }
                        }
                    }
                    if(start+1>=count)Spacer(Modifier.weight(1f))
                }
            }
        }
        // Configurações 2.0: Sua Onda fora da hotbar ganha um cartão; Onda Resumido deixa o Início só com o essencial.
        if(data.optBoolean("suaOnda"))Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface).border(1.dp,border,RoundedCornerShape(24.dp))
            .clickable(role=Role.Button,onClickLabel="Abrir Sua Onda"){action("sua","")}.padding(horizontal=20.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){Label("Sua Onda",text,24,true);Label("O que você mais ouviu",palette[9],13)}
            SettingsGlyph("sua",brand,32.dp,2.4f)
        }
        if(data.optString("style")!="resumido")Row(Modifier.fillMaxWidth().graphicsLayer {scaleX=labsScale;scaleY=labsScale}.clip(RoundedCornerShape(24.dp)).background(surface).border(1.dp,border,RoundedCornerShape(24.dp))
            .clickable(interactionSource=labsInteraction,indication=null,role=Role.Button) { action("labs","") }.padding(horizontal=20.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Label("Onda Labs",text,24,true)
                val chips=data.getJSONArray("chips")
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    for(i in 0 until chips.length())Box(Modifier.background(palette[7],RoundedCornerShape(50)).padding(horizontal=10.dp,vertical=6.dp)) { Label(chips.getString(i),text,12) }
                }
            }
            Canvas(Modifier.size(76.dp,84.dp)) {
                val sx=size.width/100; val sy=size.height/110
                fun p(x:Float,y:Float)=Offset(x*sx,y*sy)
                val liquid=Path().apply {moveTo(27*sx,68*sy);quadraticTo(38*sx,61*sy,50*sx,68*sy);quadraticTo(61*sx,75*sy,73*sx,68*sy);lineTo(82*sx,92*sy);quadraticTo(85*sx,99*sy,76*sx,99*sy);lineTo(24*sx,99*sy);quadraticTo(15*sx,99*sy,18*sx,92*sy);close()}
                drawPath(liquid,palette[8])
                for((x,y,r) in listOf(Triple(44f,82f,3f),Triple(56f,76f,4f),Triple(38f,90f,2f)))drawCircle(text,r*sx,p(x,y))
                val glass=Path().apply {moveTo(34*sx,8*sy);lineTo(66*sx,8*sy);moveTo(40*sx,8*sy);lineTo(40*sx,42*sy);lineTo(16*sx,92*sy);quadraticTo(12*sx,102*sy,24*sx,102*sy);lineTo(76*sx,102*sy);quadraticTo(88*sx,102*sy,84*sx,92*sy);lineTo(60*sx,42*sy);lineTo(60*sx,8*sy)}
                drawPath(glass,text,style=Stroke(4*sx))
            }
        }
        }
    }
}
/** Logo "onda." and the search button, as in the V2 design. */
/** Onda Agora has no hotbar: Configurações sits next to the search, at the top. */
@Composable private fun HomeHeader(text:Color,surface:Color,border:Color,brand:Color,brandSize:Float,settings:(()->Unit)?=null,search:()->Unit){
    Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically){
        Row(Modifier.weight(1f).semantics(mergeDescendants=true){heading();contentDescription="Onda"},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
            Canvas(Modifier.size(brandSize.dp)){
                val s=size.width/32f
                val wave=Path().apply{moveTo(3*s,17*s);cubicTo(6*s,4*s,10*s,4*s,13*s,17*s);cubicTo(16*s,30*s,20*s,30*s,23*s,17*s);cubicTo(26*s,4*s,28*s,4*s,29*s,13*s)}
                drawPath(wave,brand,style=Stroke(3.8f*s,cap=androidx.compose.ui.graphics.StrokeCap.Round))
            }
            BasicText("onda.",style=TextStyle(color=text,fontSize=brandSize.sp,fontFamily=TitleFont,fontWeight=FontWeight.ExtraBold,letterSpacing=(-brandSize*.045f).sp,lineHeight=(brandSize+4).sp),maxLines=1)
        }
        Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(surface).border(1.dp,border,androidx.compose.foundation.shape.CircleShape).clickable(role=Role.Button,onClickLabel="Pesquisar",onClick=search).semantics{contentDescription="Pesquisar"},contentAlignment=Alignment.Center){
            Canvas(Modifier.size(20.dp)){
                val s=size.width/24f
                drawCircle(text,7*s,Offset(11*s,11*s),style=Stroke(2*s))
                drawLine(text,Offset(16*s,16*s),Offset(20*s,20*s),2*s,cap=androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        if(settings!=null){
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(surface).border(1.dp,border,androidx.compose.foundation.shape.CircleShape).clickable(role=Role.Button,onClickLabel="Configurações",onClick=settings).semantics{contentDescription="Configurações"},contentAlignment=Alignment.Center){
                SettingsGlyph("settings",text,20.dp,2f)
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
@Composable private fun HomeWelcome(name:String,text:Color,muted:Color,brand:Color,modifier:Modifier=Modifier,visible:Boolean=true){
    var now by remember{mutableStateOf(java.time.LocalDateTime.now())}
    val activity = androidx.compose.ui.platform.LocalContext.current as? ComponentActivity
    var started by remember { mutableStateOf(activity?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true) }
    DisposableEffect(activity) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> started = activity?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(visible,started){if(visible&&started)while(true){now=java.time.LocalDateTime.now();kotlinx.coroutines.delay(60_000)}}
    Column(modifier.fillMaxWidth().semantics(mergeDescendants=true){},verticalArrangement=Arrangement.spacedBy(6.dp)){
        BasicText(HomeGreeting.eyebrow(now.dayOfWeek,now.hour),style=TextStyle(color=muted,fontSize=12.sp,fontFamily=HomeFont,fontWeight=FontWeight.SemiBold,letterSpacing=3.sp),maxLines=1,overflow=TextOverflow.Ellipsis)
        BasicText(androidx.compose.ui.text.buildAnnotatedString{append(HomeGreeting.title(name,now.hour));pushStyle(androidx.compose.ui.text.SpanStyle(color=brand));append("!");pop()},
            Modifier.semantics{heading()},style=TextStyle(color=text,fontSize=36.sp,fontFamily=TitleFont,fontWeight=FontWeight.ExtraBold,lineHeight=40.sp,letterSpacing=(-1.4).sp),maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}
@Composable private fun Label(value:String,color:Color,size:Int,title:Boolean=false) {
    BasicText(value,style=TextStyle(color=color,fontSize=size.sp,fontFamily=if(title)TitleFont else HomeFont,fontWeight=if(title)FontWeight.ExtraBold else FontWeight.SemiBold,lineHeight=(if(size==24)29 else if(size==30)36 else if(size==34)34 else size+6).sp,letterSpacing=if(title)(-.8).sp else 0.sp),maxLines=1,overflow=TextOverflow.Ellipsis)
}
@Composable private fun Glyph(kind:String,color:Color,size:Int) {
    Canvas(Modifier.size(size.dp)) {val w=this.size.width;val h=this.size.height
        if(kind=="phone"){drawRoundRect(color,Offset(w*.3f,h*.1f),androidx.compose.ui.geometry.Size(w*.4f,h*.8f),androidx.compose.ui.geometry.CornerRadius(3f),style=Stroke(2.dp.toPx()));drawLine(color,Offset(w*.45f,h*.8f),Offset(w*.55f,h*.8f),2.dp.toPx())}
        else{drawLine(color,Offset(w*.2f,h*.5f),Offset(w*.8f,h*.5f),2.dp.toPx());drawLine(color,Offset(w*.55f,h*.25f),Offset(w*.8f,h*.5f),2.dp.toPx());drawLine(color,Offset(w*.55f,h*.75f),Offset(w*.8f,h*.5f),2.dp.toPx())}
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


