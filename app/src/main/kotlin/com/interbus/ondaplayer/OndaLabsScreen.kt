@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/** Everything the Labs screens read; the host keeps it in sync with the service. */
internal class LabsUiState(val colors:PlaylistColors,val labsBuild:Boolean,motion:Boolean){
    var page by mutableStateOf("labs")
    var snapshot by mutableStateOf(JSONObject())
    var fade by mutableStateOf(false)
    var fadeMs by mutableIntStateOf(FadePolicy.DEFAULT_MS)
    var speed by mutableDoubleStateOf(1.0)
    var pitch by mutableStateOf(AudioPreferences.PITCH_PRESERVE)
    var motion by mutableStateOf(motion)
    /** Bumped when the service replaced the configuration (A/B, preset, back to basic): editors reload. */
    var revision by mutableIntStateOf(0)
    val pro get()=snapshot.optBoolean("pro")
    val rate get()=snapshot.optInt("sampleRate",0).takeIf{it>0}?:48000
}

/** Side effects of the Labs screens, implemented by the host. */
internal interface LabsActions{
    fun command(value:JSONObject)
    fun presets(operation:String,payload:JSONObject=JSONObject()):JSONObject
    fun message(text:String)
    fun copy(text:String)
    fun paste():String
    fun spectrum(enabled:Boolean):Pair<ShortArray,Int>?
    fun close()
}

// ───────────────────────── shared controls ─────────────────────────

@Composable internal fun LabSwitch(on:Boolean,label:String,c:PlaylistColors,enabled:Boolean=true,toggle:(Boolean)->Unit){
    val knob by androidx.compose.animation.core.animateFloatAsState(if(on)1f else 0f,label="Switch")
    Box(Modifier.size(52.dp,32.dp).clip(RoundedCornerShape(16.dp)).background(if(on)c.brand else c.dashed).toggleable(on,enabled=enabled,role=Role.Switch,onValueChange=toggle).semantics{contentDescription=label}.padding(4.dp)){
        Box(Modifier.offset(x=20.dp*knob).size(24.dp).clip(CircleShape).background(if(on)c.onBrand else c.text.copy(alpha=.85f)))
    }
}
@Composable internal fun LabCard(c:PlaylistColors,modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit){
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(24.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
}
@Composable internal fun LabSegmented(options:List<Pair<String,String>>,selected:String,c:PlaylistColors,label:String,modifier:Modifier=Modifier,pick:(String)->Unit){
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(c.surface).padding(4.dp).semantics{contentDescription=label},horizontalArrangement=Arrangement.spacedBy(4.dp)){
        for((key,text) in options){val on=key==selected
            Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(if(on)c.chip else Color.Transparent).selectable(on,role=Role.RadioButton){pick(key)},contentAlignment=Alignment.Center){PlText(text,if(on)c.text else c.muted,13)}
        }
    }
}
@Composable internal fun LabChip(text:String,on:Boolean,c:PlaylistColors,click:()->Unit){
    Box(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(if(on)c.brand else Color.Transparent).border(1.dp,if(on)c.brand else c.dashed,RoundedCornerShape(19.dp)).selectable(on,role=Role.RadioButton,onClick=click).padding(horizontal=14.dp),contentAlignment=Alignment.Center){PlText(text,if(on)c.onBrand else c.text,13)}
}
@Composable internal fun LabTag(text:String,c:PlaylistColors,accent:Boolean=false){
    Box(Modifier.clip(RoundedCornerShape(50)).background(if(accent)c.brand else c.chip).padding(horizontal=10.dp,vertical=6.dp)){PlText(text,if(accent)c.onBrand else c.text,12,if(accent)FontWeight.Bold else FontWeight.SemiBold)}
}
@Composable internal fun LabRow(title:String,value:String,c:PlaylistColors,sub:String=""){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){PlText(title,c.text,15);if(sub.isNotEmpty())PlText(sub,c.muted,12,FontWeight.Normal,lines=3)}
        PlText(value,c.text.copy(alpha=.85f),14,modifier=Modifier.padding(start=8.dp))
    }
}
/** Horizontal slider: drag or tap; snaps to [step]; [done] once when the finger lifts. */
@Composable internal fun LabSlider(value:Double,min:Double,max:Double,step:Double,label:String,c:PlaylistColors,enabled:Boolean=true,change:(Double)->Unit,done:(Double)->Unit){
    val currentChange by rememberUpdatedState(change);val currentDone by rememberUpdatedState(done)
    fun pick(f:Float)=(Math.round((min+(max-min)*f.coerceIn(0f,1f))/step)*step).coerceIn(min,max)
    var last by remember(label){mutableDoubleStateOf(value)}
    val fraction=((value-min)/(max-min)).toFloat().coerceIn(0f,1f)
    Canvas(Modifier.fillMaxWidth().height(36.dp).semantics{contentDescription=label;progressBarRangeInfo=ProgressBarRangeInfo(value.toFloat(),min.toFloat()..max.toFloat());if(enabled)setProgress{v->val x=pick(((v-min)/(max-min)).toFloat());currentChange(x);currentDone(x);true}}
        .pointerInput(label,enabled,min,max){if(enabled)detectHorizontalDragGestures(onDragEnd={currentDone(last)},onDragCancel={currentDone(last)}){p,_->p.consume();last=pick(p.position.x/size.width);currentChange(last)}}
        .pointerInput(label,enabled,min,max){if(enabled)detectTapGestures{last=pick(it.x/size.width);currentChange(last);currentDone(last)}}){
        val y=size.height/2;val ink=if(enabled)c.brand else c.dashed
        drawLine(c.dashed,Offset(0f,y),Offset(size.width,y),4.dp.toPx(),StrokeCap.Round)
        drawLine(ink,Offset(0f,y),Offset(size.width*fraction,y),4.dp.toPx(),StrokeCap.Round)
        drawCircle(if(enabled)c.text else c.muted,9.dp.toPx(),Offset(size.width*fraction,y))
    }
}
/** Vertical band slider for the graphic equalizer. */
@Composable internal fun LabVSlider(value:Double,label:String,c:PlaylistColors,enabled:Boolean,height:Dp=132.dp,range:Double=12.0,change:(Double)->Unit,done:()->Unit){
    val currentChange by rememberUpdatedState(change);val currentDone by rememberUpdatedState(done)
    fun pick(y:Float,h:Float)=(Math.round(((.5f-y/h)*2*range)*2)/2.0).coerceIn(-range,range)
    Canvas(Modifier.width(28.dp).height(height).semantics{contentDescription=label;progressBarRangeInfo=ProgressBarRangeInfo(value.toFloat(),-range.toFloat()..range.toFloat());if(enabled)setProgress{v->currentChange((Math.round(v*2)/2.0).coerceIn(-range,range));currentDone();true}}
        .pointerInput(label,enabled){if(enabled)detectVerticalDragGestures(onDragEnd={currentDone()},onDragCancel={currentDone()}){p,_->p.consume();currentChange(pick(p.position.y,size.height.toFloat()))}}
        .pointerInput(label,enabled){if(enabled)detectTapGestures{currentChange(pick(it.y,size.height.toFloat()));currentDone()}}){
        val x=size.width/2;val mid=size.height/2;val y=mid-(value/range).toFloat()*mid*.9f
        drawLine(c.dashed,Offset(x,size.height*.05f),Offset(x,size.height*.95f),3.dp.toPx(),StrokeCap.Round)
        drawLine(if(enabled)c.brand else c.dashed,Offset(x,mid),Offset(x,y),3.dp.toPx(),StrokeCap.Round)
        drawCircle(if(enabled)c.text else c.muted,7.dp.toPx(),Offset(x,y))
    }
}
/** Response curve (±12 dB on screen) with optional draggable points. */
@Composable internal fun LabCurve(config:LabConfig,rate:Int,c:PlaylistColors,height:Dp=150.dp,editable:Boolean=false,dim:Boolean=false,edit:(Int,Double,Double?)->Unit={_,_,_->},commit:()->Unit={}){
    val db=remember(config,rate){LabMath.response(config,rate)}
    val handles=remember(config){config.handles()}
    val top=LabMath.top(rate)
    val currentEdit by rememberUpdatedState(edit);val currentCommit by rememberUpdatedState(commit);val currentConfig by rememberUpdatedState(config)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.bg.copy(alpha=.6f)).border(1.dp,c.border,RoundedCornerShape(20.dp)).padding(horizontal=12.dp,vertical=10.dp)){
        Canvas(Modifier.fillMaxWidth().height(height).graphicsLayer{alpha=if(dim).45f else 1f}.semantics{contentDescription=if(editable)"Curva de equalização: arraste os pontos" else "Curva de equalização"}
            .pointerInput(editable,rate){
                if(!editable)return@pointerInput
                var drag=-1
                detectDragGestures(onDragStart={p->
                    val list=currentConfig.handles();val w=size.width.toFloat();val h=size.height.toFloat()
                    drag=list.indices.filter{list[it].frequency<=top}.minByOrNull{i->val x=(ln(list[i].frequency/20)/ln(top/20)*w).toFloat();abs(x-p.x)}?.takeIf{i->abs((ln(list[i].frequency/20)/ln(top/20)*w).toFloat()-p.x)<48.dp.toPx()}?:-1
                    if(drag<0)return@detectDragGestures
                    val y=h/2-(list[drag].gain.coerceIn(-12.0,12.0)/12*(h/2*.9)).toFloat()
                    if(abs(y-p.y)>96.dp.toPx())drag=-1
                },onDragEnd={if(drag>=0)currentCommit();drag=-1},onDragCancel={if(drag>=0)currentCommit();drag=-1}){change,_->
                    if(drag<0)return@detectDragGestures
                    change.consume();val w=size.width.toFloat();val h=size.height.toFloat()
                    val gain=Math.round(((h/2-change.position.y)/(h/2*.9f)*12)*2)/2.0
                    val freq=if(currentConfig.parametric)20*(top/20).pow((change.position.x/w).coerceIn(0f,1f).toDouble()) else null
                    currentEdit(drag,gain,freq)
                }
            }){
            val w=size.width;val h=size.height;val mid=h/2;val scale=mid*.9f/12f
            for(g in listOf(-12f,-6f,6f,12f))drawLine(c.border,Offset(0f,mid-g*scale),Offset(w,mid-g*scale),1f)
            drawLine(c.dashed,Offset(0f,mid),Offset(w,mid),1f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(6f,8f)))
            val n=db.size-1
            val line=Path();val area=Path().apply{moveTo(0f,mid)}
            db.forEachIndexed{k,v->val x=k.toFloat()/n*w;val y=mid-(v.coerceIn(-12.0,12.0)*scale).toFloat();if(k==0)line.moveTo(x,y) else line.lineTo(x,y);area.lineTo(x,y)}
            area.lineTo(w,mid);area.close()
            drawPath(area,c.brand.copy(alpha=.12f));drawPath(line,c.brand,style=Stroke(2.5.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
            if(editable)for(b in handles){if(b.frequency>top)continue
                val x=(ln(b.frequency/20)/ln(top/20)*w).toFloat();val y=mid-(b.gain.coerceIn(-12.0,12.0)*scale).toFloat()
                val r=if(handles.size>31)3.dp.toPx() else if(handles.size>16)4.dp.toPx() else 5.dp.toPx()
                drawCircle(c.bg,r+1.dp.toPx(),Offset(x,y));drawCircle(if(b.enabled)c.brand else c.dashed,r,Offset(x,y),style=Stroke(2.dp.toPx()))
            }
        }
        Box(Modifier.fillMaxWidth().height(16.dp)){
            for(hz in listOf(20.0,100.0,1000.0,10000.0))if(hz<top)BoxWithConstraints(Modifier.fillMaxWidth()){
                val f=(ln(hz/20)/ln(top/20)).toFloat()
                PlText(LabMath.shortHz(hz),c.muted,11,FontWeight.Normal,modifier=Modifier.offset(x=(maxWidth-24.dp)*f))
            }
        }
    }
}
private fun statusLine(s:JSONObject,pro:Boolean):Pair<String,Boolean>{
    val status=s.optString("status","OFF")
    if(pro&&!s.optBoolean("pro"))return "Pro pronto. Ligue para aplicar seus ajustes." to false
    return when(status){
        "ACTIVE"->"Ativo · ${s.optInt("bands")} bandas"+(s.optDouble("headroomDb",0.0).takeIf{it<0}?.let{" · margem ${LabMath.signed(it)} dB"}?:"") to true
        "BYPASSED_UNSUPPORTED"->"Formato não suportado. Reprodução sem os filtros." to false
        "OFF"->"Desligado. Seus ajustes ficam salvos." to false
        else->"Aguardando aplicação na reprodução." to false
    }
}
@Composable private fun Status(s:JSONObject,pro:Boolean,c:PlaylistColors){
    val (text,on)=statusLine(s,pro)
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite}){
        Box(Modifier.size(8.dp).clip(CircleShape).background(if(on)c.brand else c.dashed));PlText(text,c.muted,13,FontWeight.Normal,lines=2)
    }
}
/** Debounced sender: edits travel 48 ms after the last change, like the WebView panel. */
@Composable private fun rememberSender(actions:LabsActions):(JSONObject,Boolean)->Unit{
    val scope=rememberCoroutineScope();var job by remember{mutableStateOf<Job?>(null)};var pending by remember{mutableStateOf<JSONObject?>(null)}
    DisposableEffect(Unit){onDispose{pending?.let{actions.command(it)}}}
    return {value,now->job?.cancel();val cmd=JSONObject().put("action","audioLab").put("settings",value);pending=cmd
        if(now){actions.command(cmd);pending=null} else job=scope.launch{delay(48);actions.command(cmd);pending=null}}
}

// ───────────────────────── Onda Labs page ─────────────────────────

@Composable internal fun OndaLabsScreen(state:LabsUiState,actions:LabsActions){
    val c=state.colors
    Box(Modifier.fillMaxSize().background(c.bg).pointerInput(Unit){detectTapGestures{}}.windowInsetsPadding(WindowInsets.safeDrawing)){
        when(state.page){"pro"->AudioLabProScreen(state,actions);"pro-eq"->ProEqualizerEditor(state,actions);else->LabsHome(state,actions)}
    }
}

@Composable private fun LabsHome(state:LabsUiState,actions:LabsActions){
    val c=state.colors;val s=state.snapshot
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,top=16.dp,bottom=32.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            RoundButton("Voltar",c,click={actions.close()}){PlGlyph(PlIcons.BACK,c.text,20.dp,2.2f)}
            PlText("Onda Labs",c.text,30,title=true,modifier=Modifier.weight(1f).semantics{heading()})
            Flask(c)
        }
        PlText("Experimentos que você liga e desliga. Tudo acontece no aparelho, sem internet.",c.muted,14,FontWeight.Normal,lines=3)
        if(!state.pro)BasicEqualizer(state,actions)
        ProCard(state)
        FadeCard(state,actions)
        if(state.labsBuild)LabCard(c){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                LabIcon(c,true){PlGlyph("M6 6h12v12H6zM9 2v4M15 2v4M9 18v4M15 18v4M2 9h4M2 15h4M18 9h4M18 15h4",c.brand,24.dp)}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){PlText("Motor FLAC nativo",c.text,18,FontWeight.Bold);PlText("O FLAC é decodificado no aparelho e vai direto ao AudioTrack, em 16 ou 24 bits.",c.muted,13,FontWeight.Normal,lines=3)}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){LabTag("Ligado nesta versão",c,true);LabTag("Experimental",c)}
        }
        PlText("Experimentos podem mudar ou sair em versões futuras. Suas músicas originais nunca são alteradas.",c.muted.copy(alpha=.85f),12,FontWeight.Normal,lines=3,modifier=Modifier.padding(top=4.dp))
    }
}
@Composable private fun Flask(c:PlaylistColors){
    Canvas(Modifier.size(40.dp,44.dp)){
        val sx=size.width/100;val sy=size.height/110
        val liquid=Path().apply{moveTo(27*sx,68*sy);quadraticTo(38*sx,61*sy,50*sx,68*sy);quadraticTo(61*sx,75*sy,73*sx,68*sy);lineTo(82*sx,92*sy);quadraticTo(85*sx,99*sy,76*sx,99*sy);lineTo(24*sx,99*sy);quadraticTo(15*sx,99*sy,18*sx,92*sy);close()}
        drawPath(liquid,Color(0xff6e8bff))
        val glass=Path().apply{moveTo(34*sx,8*sy);lineTo(66*sx,8*sy);moveTo(40*sx,8*sy);lineTo(40*sx,42*sy);lineTo(16*sx,92*sy);quadraticTo(12*sx,102*sy,24*sx,102*sy);lineTo(76*sx,102*sy);quadraticTo(88*sx,102*sy,84*sx,92*sy);lineTo(60*sx,42*sy);lineTo(60*sx,8*sy)}
        drawPath(glass,c.text,style=Stroke(6*sx,cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
}
@Composable private fun LabIcon(c:PlaylistColors,on:Boolean,content:@Composable ()->Unit){Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(c.chip),contentAlignment=Alignment.Center){content()}}

@Composable private fun BasicEqualizer(state:LabsUiState,actions:LabsActions){
    val c=state.colors;val send=rememberSender(actions)
    var cfg by remember(state.revision){mutableStateOf(LabConfig.basic(state.snapshot))}
    fun edit(next:LabConfig,now:Boolean=false){cfg=next;send(next.json(),now)}
    LabCard(c){
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){PlText("Equalizador",c.text,18,FontWeight.Bold);Status(state.snapshot,false,c)}
            LabSwitch(cfg.enabled,"Equalizador",c){edit(cfg.copy(enabled=it),true)}
        }
        LabCurve(cfg,state.rate,c,96.dp,dim=!cfg.enabled)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            cfg.gains.forEachIndexed{i,g->
                val hz=LabMath.graphicFrequency(10,i);val available=hz<=.45*state.rate
                Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                    PlText(if(!available)"—" else if(g==0.0)"0" else LabMath.signed(g),c.text.copy(alpha=.85f),11)
                    LabVSlider(g,"${LabMath.shortHz(hz)} hertz",c,available,120.dp,change={v->cfg=cfg.copy(gains=cfg.gains.toMutableList().also{it[i]=v},preset="custom");send(cfg.json(),false)},done={send(cfg.json(),true)})
                    PlText(LabMath.shortHz(hz),c.muted,10,FontWeight.Normal)
                }
            }
        }
        Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
            LabRow("Graves","${LabMath.signed(cfg.bassDb)} dB",c,"Reforço abaixo de 100 Hz, fora das 10 bandas.")
            LabSlider(cfg.bassDb,0.0,6.0,.5,"Reforço de graves",c,change={cfg=cfg.copy(bassDb=it,preset="custom");send(cfg.json(),false)},done={send(cfg.json(),true)})
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            for((id,name,gains) in LabConfig.PROFILES)LabChip(name,cfg.preset==id,c){edit(cfg.copy(enabled=true,gains=gains,bassDb=0.0,preset=id),true)}
            LabChip("Zerar",false,c){edit(cfg.copy(gains=List(10){0.0},bassDb=0.0,preset="flat"),true)}
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.chip).clickable(role=Role.Button){state.page="pro"}.padding(horizontal=14.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
            PlText(if(state.labsBuild)"Mais bandas, filtros, efeitos, Slowed e Speed Up" else "Mais bandas, filtros paramétricos e A/B",c.text,13,lines=2,modifier=Modifier.weight(1f))
            PlGlyph(PlIcons.CHEVRON,c.muted,18.dp)
        }
    }
}
@Composable private fun ProCard(state:LabsUiState){
    val c=state.colors;val s=state.snapshot;val pro=state.pro
    val cfg=remember(s){LabConfig.pro(s)}
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(24.dp)).clickable(role=Role.Button,onClickLabel="Abrir Audio Lab Pro"){state.page="pro"}.padding(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            LabIcon(c,pro){PlGlyph("M6 4v16M12 4v16M18 4v16",c.brand,24.dp)}
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){PlText("Audio Lab Pro",c.text,18,FontWeight.Bold);PlText(if(state.labsBuild)"16, 31 ou 64 bandas, paramétrico, A/B, ambiência e Slowed/Speed Up" else "16 ou 31 bandas, paramétrico e comparação A/B",c.muted,13,FontWeight.Normal,lines=3)}
            PlGlyph(PlIcons.CHEVRON,c.muted,20.dp)
        }
        if(pro)LabCurve(cfg,state.rate,c,56.dp,dim=!cfg.enabled)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(pro){LabTag(if(cfg.enabled)"No comando do equalizador" else "No comando · desligado",c,cfg.enabled);LabTag(if(cfg.parametric)"Paramétrico · ${cfg.filters.size} filtros" else "${cfg.bandCount} bandas · Gráfico",c)}
            else LabTag("Beta",c)
        }
        if(pro)PlText("As 10 bandas do equalizador básico ficam guardadas. Para voltar a elas, use o fim do Pro.",c.muted,12,FontWeight.Normal,lines=3)
    }
}
@Composable private fun FadeCard(state:LabsUiState,actions:LabsActions){
    val c=state.colors
    fun send(enabled:Boolean,ms:Int){state.fade=enabled;state.fadeMs=ms;actions.command(JSONObject().put("action","fade").put("enabled",enabled).put("ms",ms))}
    LabCard(c){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            LabIcon(c,state.fade){Canvas(Modifier.size(24.dp)){val w=size.width;val h=size.height;val p=Path().apply{moveTo(.1f*w,.25f*h);cubicTo(.55f*w,.25f*h,.6f*w,.8f*h,.95f*w,.8f*h)};drawPath(p,if(state.fade)c.brand else c.muted,style=Stroke(2.dp.toPx(),cap=StrokeCap.Round))}}
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){PlText("Fade de saída",c.text,18,FontWeight.Bold);PlText(if(state.fade)"Desce o volume nos últimos ${fadeLabel(state.fadeMs)} de cada música." else "A música termina descendo o volume, sem corte seco.",c.muted,13,FontWeight.Normal,lines=3)}
            LabSwitch(state.fade,"Fade de saída",c){send(it,state.fadeMs)}
        }
        if(state.fade)Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.bg).padding(4.dp).semantics{contentDescription="Duração do fade"},horizontalArrangement=Arrangement.spacedBy(4.dp)){
            for(ms in listOf(2000,3000,6000,10000)){val on=state.fadeMs==ms
                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(if(on)c.chip else Color.Transparent).selectable(on,role=Role.RadioButton){send(true,ms)},contentAlignment=Alignment.Center){PlText(fadeLabel(ms),if(on)c.text else c.muted,13)}
            }
        }
    }
}
internal fun fadeLabel(ms:Int):String{val s=Math.round(ms/100.0)/10.0;return (if(s==floor(s))s.toInt().toString() else s.toString().replace('.',','))+" s"}

// ───────────────────────── Audio Lab Pro ─────────────────────────

@Composable private fun AudioLabProScreen(state:LabsUiState,actions:LabsActions){
    val c=state.colors;val s=state.snapshot;val send=rememberSender(actions)
    var cfg by remember(state.revision){mutableStateOf(LabConfig.pro(s))}
    fun edit(next:LabConfig,now:Boolean=true){cfg=next;send(next.json(),now)}
    val slot=s.optString("activeSlot","A")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,top=16.dp,bottom=32.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            RoundButton("Voltar para o Onda Labs",c,click={state.page="labs"}){PlGlyph(PlIcons.BACK,c.text,20.dp,2.2f)}
            Column(Modifier.weight(1f).padding(start=4.dp)){PlText("Onda Labs",c.muted,12,FontWeight.Normal);PlText("Audio Lab Pro",c.text,26,title=true,modifier=Modifier.semantics{heading()})}
            Row(Modifier.clip(RoundedCornerShape(22.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(22.dp)).padding(3.dp).semantics{contentDescription="Ouvir memória A ou B"}){
                for(x in listOf("A","B")){val on=state.pro&&slot==x
                    Box(Modifier.size(38.dp).clip(CircleShape).background(if(on)c.brand else Color.Transparent).selectable(on,role=Role.RadioButton){actions.command(JSONObject().put("action","audioLab").put("operation","select").put("slot",x))},contentAlignment=Alignment.Center){PlText(x,if(on)c.onBrand else c.text,14,FontWeight.Bold)}
                }
            }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(22.dp)).padding(horizontal=18.dp,vertical=16.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                PlText(if(cfg.enabled)"Ligado" else "Desligado",c.text,17,FontWeight.Bold);Status(s,true,c)
                if(state.pro&&s.optString("status")=="ACTIVE")PlText("${s.optInt("activeFilters")} filtros em uso · ${LabMath.signed(s.optDouble("sampleRate",48000.0)/1000).removePrefix("+")} kHz",c.muted,12,FontWeight.Normal)
            }
            LabSwitch(cfg.enabled,"Audio Lab Pro",c){edit(cfg.copy(enabled=it))}
        }
        // The curve here is only a preview: editing happens in its own screen, so a stray touch while scrolling never changes the sound.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surface).border(1.dp,c.border,RoundedCornerShape(24.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    PlText("Equalizador",c.text,17,FontWeight.Bold)
                    PlText(proSummary(cfg),c.muted,12,FontWeight.Normal)
                }
            }
            Box(Modifier.semantics(mergeDescendants=true){contentDescription="Prévia da curva do equalizador"}){LabCurve(cfg,state.rate,c,110.dp,editable=false,dim=!cfg.enabled)}
            Pill("Abrir equalizador",c.brand,c.onBrand,48.dp,modifier=Modifier.fillMaxWidth(),click={state.page="pro-eq"})
        }
        LabCard(c){
            LabRow("Pré-amplificação","${LabMath.signed(cfg.preampDb)} dB",c)
            LabSlider(cfg.preampDb,-24.0,12.0,.5,"Pré-amplificação",c,change={cfg=cfg.copy(preampDb=it);send(cfg.json(),false)},done={send(cfg.json(),true)})
            LabRow("Graves","${LabMath.signed(cfg.bassDb)} dB",c,"Reforço abaixo de 100 Hz.")
            LabSlider(cfg.bassDb,0.0,6.0,.5,"Graves",c,change={cfg=cfg.copy(bassDb=it);send(cfg.json(),false)},done={send(cfg.json(),true)})
        }
        LabCard(c){
            PlText("Ambiência e fones",c.text,16,FontWeight.Bold)
            LabRow("Reverb","${(cfg.reverb*100).roundToInt()}%",c,"Sala, cauda de 0,8 s.")
            LabSlider(cfg.reverb,0.0,.5,.01,"Reverb",c,change={cfg=cfg.copy(reverb=it);send(cfg.json(),false)},done={send(cfg.json(),true)})
            LabRow("Crossfeed","${(cfg.crossfeed*100).roundToInt()}%",c,"Mistura os graves entre os lados para fones. Em mono não se aplica.")
            LabSlider(cfg.crossfeed,0.0,.6,.01,"Crossfeed",c,change={cfg=cfg.copy(crossfeed=it);send(cfg.json(),false)},done={send(cfg.json(),true)})
        }
        if(state.labsBuild)SpeedCard(state,actions)
        Analyzer(state,actions)
        Presets(cfg,state,actions){value->cfg=value.copy(enabled=cfg.enabled);send(cfg.json(),true)}
        LabCard(c){
            PlText("Comparar A e B",c.text,16,FontWeight.Bold)
            PlText("Duas versões completas da curva, guardadas no aparelho. Toque em A ou B no topo para ouvir cada uma.",c.muted,13,FontWeight.Normal,lines=3)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                for(x in listOf("A","B"))Pill("Guardar em $x",c.chip,c.text,44.dp,modifier=Modifier.weight(1f),click={send(cfg.json(),true);actions.command(JSONObject().put("action","audioLab").put("operation","copy").put("slot",x));actions.message("Ajustes guardados em $x.")})
            }
        }
        LabCard(c){
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){PlText("Mais de 31 filtros",c.text,15);PlText("Experimental · ainda sem teste no aparelho",c.muted,12,FontWeight.Normal)}
                LabSwitch(cfg.experimental64,"Mais de 31 filtros",c){on->
                    val used=if(cfg.parametric)cfg.filters.size else cfg.bandCount
                    if(!on&&used>31)actions.message("Reduza para até 31 filtros antes de sair do modo experimental.") else edit(cfg.copy(experimental64=on))
                }
            }
        }
        PlText("Trocar a resolução ou voltar ao modo gráfico começa uma curva neutra: guarde a anterior em A ou B. Pré-amplificação positiva pode acionar o limitador de picos."+if(state.labsBuild)" FLAC de 24 bits é processado em float, sem cair para 16 bits." else "",c.muted,12,FontWeight.Normal,lines=5)
        Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).clickable(role=Role.Button){send(cfg.json(),true);actions.command(JSONObject().put("action","audioLab").put("operation","basic"));state.page="labs"},contentAlignment=Alignment.Center){
            PlText(if(state.labsBuild)"Voltar ao equalizador básico do Labs" else "Voltar ao Audio Lab de 10 bandas",c.muted,14)
        }
    }
}
internal fun proSummary(cfg:LabConfig):String{
    val active=if(cfg.parametric)cfg.filters.count{it.gain!=0.0} else cfg.gains.count{it!=0.0}
    val mode=if(cfg.parametric)"Paramétrico · ${cfg.filters.size} filtros" else "Gráfico · ${cfg.bandCount} bandas"
    return mode+" · "+if(active==0)"curva neutra" else "$active ${if(active==1)"ajuste" else "ajustes"}"
}

/** Audio Lab Pro › Equalizador: full screen editor. Opening it is deliberate; "Desfazer" brings back the curve it opened with. */
@Composable private fun ProEqualizerEditor(state:LabsUiState,actions:LabsActions){
    val c=state.colors;val s=state.snapshot;val send=rememberSender(actions)
    var cfg by remember(state.revision){mutableStateOf(LabConfig.pro(s))}
    val original=remember{LabConfig.pro(s)}
    fun edit(next:LabConfig,now:Boolean=true){cfg=next;send(next.json(),now)}
    val changed=cfg.json().toString()!=original.json().toString()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,top=16.dp,bottom=32.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            RoundButton("Voltar para o Audio Lab Pro",c,click={send(cfg.json(),true);state.page="pro"}){PlGlyph(PlIcons.BACK,c.text,20.dp,2.2f)}
            Column(Modifier.weight(1f).padding(start=4.dp)){PlText("Audio Lab Pro",c.muted,12,FontWeight.Normal);PlText("Equalizador",c.text,26,title=true,modifier=Modifier.semantics{heading()})}
            Pill("Concluir",c.brand,c.onBrand,40.dp,click={send(cfg.json(),true);state.page="pro"})
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            LabSegmented(listOf("graphic" to "Gráfico","parametric" to "Paramétrico"),if(cfg.parametric)"parametric" else "graphic",c,"Modo",Modifier.weight(1f)){m->if(m=="parametric"&&!cfg.parametric)edit(cfg.asParametric()) else if(m=="graphic"&&cfg.parametric)edit(cfg.asGraphic(cfg.bandCount))}
            if(!cfg.parametric)LabSegmented(LabConfig.COUNTS.filter{it!=64||cfg.experimental64}.map{it.toString() to it.toString()},cfg.bandCount.toString(),c,"Bandas",Modifier.width(if(cfg.experimental64)176.dp else 136.dp)){n->if(n.toInt()!=cfg.bandCount)edit(cfg.asGraphic(n.toInt()))}
        }
        LabCurve(cfg,state.rate,c,220.dp,editable=true,dim=!cfg.enabled,edit={i,g,f->cfg=cfg.withHandle(i,g,f);send(cfg.json(),false)},commit={send(cfg.json(),true)})
        PlText(if(cfg.parametric)"Arraste os pontos: altura é o ganho, lado é a frequência." else "Arraste os pontos ou as barras: ganho de ±12 dB por banda.",c.muted,12,FontWeight.Normal,lines=2)
        if(cfg.parametric)Filters(cfg,state,c){next,now->cfg=next;send(next.json(),now)}
        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(if(cfg.bandCount<=16)6.dp else 2.dp)){
            cfg.gains.forEachIndexed{i,g->val hz=LabMath.graphicFrequency(cfg.bandCount,i);val available=hz<=.45*state.rate
                Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                    PlText(if(g==0.0)"0" else LabMath.signed(g),c.text.copy(alpha=.85f),10)
                    LabVSlider(g,"${LabMath.shortHz(hz)} hertz",c,available,160.dp,change={v->cfg=cfg.withHandle(i,v);send(cfg.json(),false)},done={send(cfg.json(),true)})
                    PlText(LabMath.shortHz(hz),c.muted,9,FontWeight.Normal)
                }
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Pill("Desfazer",c.chip,if(changed)c.text else c.muted,44.dp,enabled=changed,modifier=Modifier.weight(1f),click={edit(original)})
            Pill("Curva neutra",c.chip,c.text,44.dp,modifier=Modifier.weight(1f),click={edit(if(cfg.parametric)cfg.copy(filters=cfg.filters.map{it.copy(gain=0.0)}) else cfg.copy(gains=cfg.gains.map{0.0}))})
        }
    }
}
@Composable private fun Filters(cfg:LabConfig,state:LabsUiState,c:PlaylistColors,change:(LabConfig,Boolean)->Unit){
    val limit=if(cfg.experimental64)64 else 31
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        cfg.filters.forEachIndexed{i,f->
            fun set(next:LabFilter,now:Boolean)=change(cfg.copy(filters=cfg.filters.toMutableList().also{it[i]=next}),now)
            val out=f.frequency>.45*state.rate
            LabCard(c){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Column(Modifier.weight(1f)){PlText("Filtro ${i+1}",c.text,15,FontWeight.Bold);PlText(if(out)"Fora da taxa atual" else if(f.enabled)"Ligado" else "Desligado",c.muted,12,FontWeight.Normal)}
                    LabSwitch(f.enabled,"Filtro ${i+1} ligado",c){set(f.copy(enabled=it),true)}
                    RoundButton("Remover filtro ${i+1}",c,40.dp,click={change(cfg.copy(filters=cfg.filters.filterIndexed{k,_->k!=i}),true)}){PlGlyph(PlIcons.CLOSE,c.muted,16.dp,2.2f)}
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    for((t,label) in listOf("peak" to "Pico","lowShelf" to "Prateleira grave","highShelf" to "Prateleira aguda"))LabChip(label,f.type==t,c){set(f.copy(type=t),true)}
                }
                LabRow("Frequência",if(f.frequency<1000)"${f.frequency.roundToInt()} Hz" else "${LabMath.shortHz(f.frequency)}Hz",c)
                LabSlider(ln(f.frequency/20)/ln(1000.0),0.0,1.0,.001,"Frequência do filtro ${i+1}",c,change={set(f.copy(frequency=(20*1000.0.pow(it)).coerceIn(20.0,20000.0)),false)},done={set(f,true)})
                LabRow("Ganho","${LabMath.signed(f.gain)} dB",c)
                LabSlider(f.gain,-24.0,24.0,.25,"Ganho do filtro ${i+1}",c,change={set(f.copy(gain=it),false)},done={set(f,true)})
                LabRow("Q",String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.2f",f.q),c)
                LabSlider(ln(f.q/.2)/ln(50.0),0.0,1.0,.001,"Q do filtro ${i+1}",c,change={set(f.copy(q=(.2*50.0.pow(it)).coerceIn(.2,10.0)),false)},done={set(f,true)})
            }
        }
        Pill("Adicionar filtro",c.chip,c.text,48.dp,enabled=cfg.filters.size<limit,modifier=Modifier.fillMaxWidth(),click={change(cfg.copy(filters=cfg.filters+LabFilter()),true)},lead={PlGlyph(PlIcons.PLUS,c.text,16.dp,2.4f)})
    }
}
@Composable private fun SpeedCard(state:LabsUiState,actions:LabsActions){
    val c=state.colors
    fun speed(v:Double){state.speed=LabMath.speed(v);actions.command(JSONObject().put("action","speed").put("value",state.speed))}
    var draft by remember{mutableDoubleStateOf(state.speed)};LaunchedEffect(state.speed){draft=state.speed}
    LabCard(c){
        LabRow("Velocidade",LabMath.speedLabel(draft),c,"Slowed e Speed Up. Vale para todo o player.")
        LabSlider(draft,.5,2.0,.01,"Velocidade da reprodução",c,change={draft=it},done={speed(it)})
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            for((v,name) in LabMath.SPEEDS)LabChip("$name · ${LabMath.speedLabel(v)}",abs(state.speed-v)<.001,c){speed(v)}
        }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Column(Modifier.weight(1f)){PlText("Tom",c.text,15);PlText(if(state.pitch==AudioPreferences.PITCH_VARY)"Acompanha: mais grave no Slowed, mais agudo no Speed Up." else "Mantido: só o andamento muda.",c.muted,12,FontWeight.Normal,lines=2)}
            LabSegmented(listOf(AudioPreferences.PITCH_PRESERVE to "Manter",AudioPreferences.PITCH_VARY to "Acompanhar"),state.pitch,c,"Tom ao mudar a velocidade",Modifier.width(196.dp)){m->state.pitch=m;actions.command(JSONObject().put("action","speed").put("mode",m))}
        }
        PlText("Fora de 1,00× o som é recalculado: a saída deixa de ser fiel ao arquivo.",c.muted,12,FontWeight.Normal,lines=2)
    }
}
@Composable private fun Analyzer(state:LabsUiState,actions:LabsActions){
    val c=state.colors
    var on by remember{mutableStateOf(false)};var data by remember{mutableStateOf<Pair<DoubleArray,Int>?>(null)};var note by remember{mutableStateOf("Desligado")}
    LaunchedEffect(on){
        if(!on){actions.spectrum(false);data=null;note="Desligado";return@LaunchedEffect}
        try{while(isActive){
            val window=actions.spectrum(true)
            if(window==null)note="Aguardando PCM · reprodução mono ou estéreo"
            else{val db=withContext(Dispatchers.Default){runCatching{LabMath.spectrum(window.first)}.getOrNull()};if(db!=null){data=db to window.second;note="FFT ${window.first.size/2} · dBFS antes do volume e do fade"}}
            delay(100)
        }}finally{actions.spectrum(false)}
    }
    LabCard(c){
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){PlText("Analisador",c.text,15);PlText("Espectro do som real, só com esta tela aberta",c.muted,12,FontWeight.Normal)}
            LabSwitch(on,"Analisador",c){on=it}
        }
        if(on)Canvas(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp)).background(c.bg).semantics{contentDescription="Espectro de saída"}){
            val d=data?:return@Canvas;val bins=d.first;val rate=d.second;val top=min(20000.0,rate/2.0);val n=(bins.size-1)*2
            val path=Path();val w=size.width.toInt().coerceAtLeast(1)
            for(x in 0 until w){val lo=20*(top/20).pow(x.toDouble()/w);val hi=20*(top/20).pow((x+1.0)/w);var db=-120.0
                for(k in max(1,floor(lo*n/rate).toInt())..min(bins.size-1,ceil(hi*n/rate).toInt()))db=max(db,bins[k])
                val y=size.height*(1-((db+90)/90).coerceIn(0.0,1.0)).toFloat();if(x==0)path.moveTo(0f,y) else path.lineTo(x.toFloat(),y)}
            drawPath(path,c.brand,style=Stroke(1.5.dp.toPx()))
        }
        PlText(note,c.muted,12,FontWeight.Normal)
    }
}
@Composable private fun Presets(cfg:LabConfig,state:LabsUiState,actions:LabsActions,apply:(LabConfig)->Unit){
    val c=state.colors
    var list by remember{mutableStateOf(actions.presets("list").optJSONArray("presets")?:JSONArray())}
    var name by remember{mutableStateOf("")}
    fun run(op:String,payload:JSONObject):Boolean{val r=actions.presets(op,payload);if(r.has("error")){actions.message(r.optString("error"));return false};list=r.optJSONArray("presets")?:JSONArray();return true}
    LabCard(c){
        PlText("Meus presets",c.text,16,FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            BasicTextField(name,{name=it.take(40)},Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp)).background(c.bg).border(1.dp,c.border,RoundedCornerShape(14.dp)).semantics{contentDescription="Nome do preset"},singleLine=true,
                textStyle=TextStyle(color=c.text,fontSize=15.sp,fontFamily=PlFont),cursorBrush=SolidColor(c.brand),
                decorationBox={inner->Box(Modifier.padding(horizontal=12.dp),contentAlignment=Alignment.CenterStart){if(name.isEmpty())PlText("Meu som",c.muted,15,FontWeight.Normal);inner()}})
            Pill("Guardar",c.brand,c.onBrand,44.dp,enabled=name.isNotBlank(),click={if(run("save",JSONObject().put("name",name.trim()).put("settings",cfg.json()))){actions.message("Preset guardado.");name=""}})
        }
        if(list.length()==0)PlText("Nenhum preset guardado ainda.",c.muted,13,FontWeight.Normal)
        for(i in 0 until list.length()){val p=list.optJSONObject(i)?:continue
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                PlText(p.optString("name"),c.text,15,modifier=Modifier.weight(1f))
                Pill("Aplicar",c.chip,c.text,40.dp,click={apply(LabConfig.pro(p.optJSONObject("settings")?.put("pro",true)))})
                RoundButton("Excluir ${p.optString("name")}",c,40.dp,click={run("delete",JSONObject().put("id",p.optString("id")))}){PlGlyph(PlIcons.TRASH,c.muted,16.dp)}
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Pill("Copiar JSON",Color.Transparent,c.text,40.dp,border=c.dashed,modifier=Modifier.weight(1f),click={
                actions.copy(JSONObject().put("format","onda-audio-lab-preset").put("version",1).put("name",name.trim().ifEmpty{"Meu som"}).put("settings",cfg.copy(enabled=false).json()).toString(2));actions.message("JSON do preset copiado.")})
            Pill("Colar JSON",Color.Transparent,c.text,40.dp,border=c.dashed,modifier=Modifier.weight(1f),click={
                runCatching{val raw=actions.paste();require(raw.length<=20000);val v=JSONObject(raw);require(v.optString("format")=="onda-audio-lab-preset"&&v.optInt("version")==1);val st=v.getJSONObject("settings");require(st.optBoolean("pro")&&st.optInt("version",1)<=3);v}
                    .onSuccess{v->if(run("save",JSONObject().put("name",v.optString("name","Importado").take(40)).put("settings",v.getJSONObject("settings"))))actions.message("Preset importado e guardado.")}
                    .onFailure{actions.message("A área de transferência não tem um preset do Onda.")}})
        }
    }
}
