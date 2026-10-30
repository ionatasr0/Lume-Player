package com.interbus.ondaplayer

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** One launch per Activity. A finished timeline never bypasses content readiness. */
internal class LaunchGate(skip: Boolean) {
    var timelineDone = skip
    var contentReady = false
    var homeDrawn = false
    var needsHome = true
    var finished = false
    fun canReveal() = !finished && timelineDone && contentReady && (!needsHome || homeDrawn)
}

class OndaLaunchHost(
    private val activity: ComponentActivity,
    root: FrameLayout,
    theme: String,
    skip: Boolean,
    private val onFinished: Runnable,
    private val retry: Runnable
) {
    private val prefs = activity.getSharedPreferences("onda-launch", 0)
    private val gate = LaunchGate(skip)
    private var revision by mutableIntStateOf(0)
    private var reduced by mutableStateOf(!ValueAnimator.areAnimatorsEnabled() || !prefs.getBoolean("animations", true) || !prefs.getBoolean("launch", true))
    private var stopped by mutableStateOf(false)
    private var slow by mutableStateOf(false)
    private var destroyed = false
    private var dismissed = false
    private val handler = Handler(Looper.getMainLooper())
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) { refreshMotion() }
    }
    private val view = ComposeView(activity).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        isClickable = true
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    init {
        if (reduced) gate.timelineDone = true
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        activity.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        view.setContent {
            val tick = revision
            val ready = remember(tick) { gate.canReveal() }
            val alpha = remember { Animatable(1f) }
            LaunchedEffect(ready, reduced, stopped) {
                if (ready) {
                    if (!reduced && !stopped) alpha.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
                    else alpha.snapTo(0f)
                    finish()
                }
            }
            LaunchedEffect(Unit) { delay(10_000); if (!gate.contentReady || (gate.needsHome && !gate.homeDrawn)) slow = true }
            LaunchScene(theme, reduced || stopped || skip, slow, { skipAnimation() }, { retry.run() }, Modifier.graphicsLayer { this.alpha = alpha.value }) {
                gate.timelineDone = true; revision++
            }
        }
    }
    private fun refreshMotion() {
        if (destroyed) return
        reduced = !ValueAnimator.areAnimatorsEnabled() || !prefs.getBoolean("animations", true) || !prefs.getBoolean("launch", true)
        if (reduced) skipAnimation()
    }
    fun configure(animations: Boolean, launch: Boolean, systemReduced: Boolean) {
        prefs.edit().putBoolean("animations", animations).putBoolean("launch", launch).apply()
        reduced = systemReduced || !ValueAnimator.areAnimatorsEnabled() || !animations || !launch
        if (reduced) skipAnimation()
    }
    fun contentReady(needsHome: Boolean) { if (!destroyed) { gate.needsHome = needsHome; gate.contentReady = true; revision++ } }
    fun homeDrawn() { if (!destroyed && !gate.homeDrawn) { gate.homeDrawn = true; revision++ } }
    fun skipAnimation() { if (!destroyed) { gate.timelineDone = true; stopped = true; revision++ } }
    fun pause() { skipAnimation() }
    fun resume() { refreshMotion() }
    private fun finish() {
        if (destroyed || dismissed) return
        dismissed = true; gate.finished = true
        (view.parent as? ViewGroup)?.removeView(view)
        view.disposeComposition()
        activity.contentResolver.unregisterContentObserver(observer)
        onFinished.run()
    }
    fun isActive(): Boolean = !destroyed && !dismissed
    fun back(): Boolean {
        if (!isActive()) return false
        if (stopped) activity.moveTaskToBack(true) else skipAnimation()
        return true
    }
    fun destroy() {
        if (destroyed) return
        destroyed = true
        if (!dismissed) activity.contentResolver.unregisterContentObserver(observer)
        (view.parent as? ViewGroup)?.removeView(view)
        view.disposeComposition()
    }
}

/** 2026.2 reference: 560ms fall, splash/bounce, water, word, phrase, signature; 2060+340ms exit. */
@Composable internal fun LaunchScene(
    theme: String, reduced: Boolean, slow: Boolean,
    skip: () -> Unit, retry: () -> Unit, modifier: Modifier = Modifier,
    timelineFinished: () -> Unit
) {
    val palette = OndaPalette.forTheme(theme)
    val brand = Color(palette.brand)
    val clock = remember { Animatable(0f) }
    val done by rememberUpdatedState(timelineFinished)
    LaunchedEffect(reduced) {
        if (reduced) clock.snapTo(2060f) else clock.animateTo(2060f, tween(2060, easing = LinearEasing))
        done()
    }
    fun progress(start: Float, duration: Float) = ((clock.value - start) / duration).coerceIn(0f, 1f)
    val font = remember { FontFamily(Font(R.font.inter)) }
    BoxWithConstraints(modifier.fillMaxSize().background(Color(palette.background)).safeDrawingPadding()
        .clickable(role = Role.Button, onClickLabel = "Entrar no Onda", onClick = skip), contentAlignment = Alignment.Center) {
        val compact=maxHeight<450.dp
        val markSize=if(compact)96.dp else minOf(150.dp,maxWidth*.38f)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if(compact)12.dp else 22.dp), modifier = Modifier.padding(24.dp)) {
            Canvas(Modifier.size(markSize)) {
                val t = clock.value
                val s = size.width / 512f
                val fall = if (reduced) 1f else progress(0f, 560f)
                val y = if (reduced) 0f else -size.height * 3.3f * (1f - CubicBezierEasing(.55f,0f,1f,.45f).transform(fall))
                val land = progress(560f, 620f)
                val bounce = if (reduced) 0f else sin(land * PI.toFloat() * 3f) * (1f-land) * 12.dp.toPx()
                val line = Stroke(26*s, cap = StrokeCap.Round)
                val arc = Path().apply { moveTo(116*s, 244*s+y-bounce); cubicTo(116*s,57*s+y-bounce,396*s,57*s+y-bounce,396*s,244*s+y-bounce) }
                drawPath(arc,brand,style=line)
                drawRoundRect(brand,Offset(85*s,244*s+y-bounce),Size(62*s,132*s),androidx.compose.ui.geometry.CornerRadius(31*s),style=line)
                drawRoundRect(brand,Offset(365*s,244*s+y-bounce),Size(62*s,132*s),androidx.compose.ui.geometry.CornerRadius(31*s),style=line)
                if (t >= 560f && !reduced) {
                    for (i in 0..2) {
                        val p = progress(560f+i*140f,950f)
                        if(p>0f && p<1f)drawOval(brand.copy(alpha=(1f-p)*.8f),Offset(size.width*(.5f-.65f*p),size.height*(.74f-.08f*p)),Size(size.width*1.3f*p,size.height*.16f*p),style=Stroke(2.dp.toPx()))
                    }
                    val p=progress(560f,700f)
                    if(p>0f && p<1f)for(i in 0..3){val dx=listOf(-46,-18,20,44)[i].dp.toPx();val dy=listOf(34,52,48,30)[i].dp.toPx();drawCircle(brand.copy(alpha=1f-p),3.5.dp.toPx(),Offset(size.width/2+dx*p*1.45f,size.height*.76f-dy*sin(p*PI.toFloat())+18.dp.toPx()*p))}
                }
                if(t>=590f) {
                    val fill=if(reduced)1f else progress(590f,980f)
                    for(back in listOf(true,false)) {
                        val wave=Path()
                        for(i in 0..96){val x=size.width*(.3125f+.375f*i/96f);val waveY=size.height*(.60f+(1f-fill)*.34f)+sin(i/96f*4f*PI.toFloat()+(if(reduced)0f else t/(if(back)1400f else 900f)*2*PI.toFloat()))*size.height*.065f; if(i==0)wave.moveTo(x,waveY) else wave.lineTo(x,waveY)}
                        clipRect(size.width*.3125f,size.height*.4414f,size.width*.6875f,size.height*.7617f) {
                            drawPath(wave,brand.copy(alpha=if(back).35f else 1f),style=Stroke(3.dp.toPx(),cap=StrokeCap.Round))
                        }
                    }
                }
            }
            BasicText(androidx.compose.ui.text.buildAnnotatedString { append("onda"); pushStyle(androidx.compose.ui.text.SpanStyle(color=brand)); append("."); pop() },Modifier.graphicsLayer { alpha=if(reduced)1f else progress(1000f,560f);translationY=10.dp.toPx()*(1-alpha) },style=TextStyle(color=Color(palette.text),fontFamily=font,fontWeight=FontWeight.ExtraBold,fontSize=if(compact)34.sp else 44.sp,letterSpacing=(-2.5).sp))
            BasicText("Aperte o play. Desligue o resto.",Modifier.widthIn(max=280.dp).graphicsLayer {alpha=if(reduced)1f else progress(1150f,560f);translationY=10.dp.toPx()*(1-alpha)},style=TextStyle(color=Color(palette.text),fontFamily=font,fontWeight=FontWeight.Medium,fontSize=if(compact)19.sp else 22.sp,lineHeight=if(compact)26.sp else 30.sp,textAlign=TextAlign.Center))
        }
        BasicText("JoojDevs",Modifier.align(Alignment.BottomCenter).padding(bottom=if(compact)14.dp else 30.dp).graphicsLayer { alpha=if(reduced).85f else progress(1350f,600f)*.85f },style=TextStyle(color=Color(palette.text2),fontFamily=font,fontSize=12.5.sp,letterSpacing=2.sp))
        if(slow)BasicText("Ainda carregando. Tentar novamente",Modifier.align(Alignment.BottomCenter).padding(bottom=64.dp).clickable(role=Role.Button,onClick=retry),style=TextStyle(color=Color(palette.text),fontFamily=font,fontSize=14.sp,textAlign=TextAlign.Center))
    }
}
