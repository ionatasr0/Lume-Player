package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import org.json.JSONObject

internal data class PlayerTool(val id:String,val title:String,val subtitle:String="")
internal val playerTools=listOf(
    PlayerTool("eq","Equalizador"),PlayerTool("sleep","Timer de sono"),PlayerTool("playlist","Adicionar à playlist"),
    PlayerTool("folder","Abrir pasta de origem"),PlayerTool("artist","Ver artista"),
    PlayerTool("share","Compartilhar","Cartão \"ouvindo agora\" para os amigos ou a galeria"),
    PlayerTool("trim","Cortar áudio","Salvar um trecho como música nova ou toque"),
    PlayerTool("info","Informações da faixa","Formato, qualidade e arquivo"),PlayerTool("boost","Forçar volume","Volume da faixa de 100% a 300%"))

@Composable internal fun PlayerOptionsSheet(track:JSONObject,art:ImageBitmap?,speed:Float,text:Color,base:Color,
    close:()->Unit,action:(String)->Unit,setSpeed:(Float)->Unit) {
    val motion=LocalPlayerMotion.current;val scope=rememberCoroutineScope()
    val entry=remember{Animatable(if(motion)0f else 1f)}
    var drag by remember{mutableFloatStateOf(0f)};var closing by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<Job?>(null)}
    val latestClose by rememberUpdatedState(close)
    val dismiss:((()->Unit)?)->Unit={after->if(!closing){closing=true;job?.cancel();job=scope.launch{entry.animateTo(0f,tween(if(motion)240 else 0));if(after!=null)after() else latestClose()}}}
    val restore:()->Unit={closing=false;job?.cancel();job=scope.launch{
        launch{entry.animateTo(1f,tween(if(motion)180 else 0))}
        Animatable(drag).animateTo(0f,tween(if(motion)180 else 0)){drag=value}
    }}
    LaunchedEffect(Unit){entry.animateTo(1f,tween(if(motion)300 else 0,easing=FastOutSlowInEasing))}
    Dialog(onDismissRequest={dismiss(null)},properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        val dialogView=androidx.compose.ui.platform.LocalView.current
        SideEffect{(dialogView.parent as? DialogWindowProvider)?.window?.apply{setDimAmount(0f);setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))}}
        BoxWithConstraints(Modifier.fillMaxSize().drawBehind{drawRect(Color.Black.copy(alpha=.42f*(entry.value-drag/size.height).coerceIn(0f,1f)))}.clickable(indication=null,interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}){dismiss(null)}.systemBarsPadding(),contentAlignment=Alignment.BottomCenter){
            val panel=if(base==Color(OndaPalette.CLASSIC.background))Color(OndaPalette.CLASSIC.surface) else if(text.luminance()>.5f)Color(0xff1b1b1b) else Color(0xfff2f2f2)
            Column(Modifier.fillMaxWidth().height(maxHeight*.945f).graphicsLayer{translationY=(1-entry.value)*size.height+drag}.clickable(indication=null,interactionSource=remember{androidx.compose.foundation.interaction.MutableInteractionSource()}){}.clip(RoundedCornerShape(topStart=28.dp,topEnd=28.dp)).background(panel).padding(horizontal=20.dp)){
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top=10.dp,bottom=12.dp).size(40.dp,4.dp).background(text.copy(alpha=.08f),RoundedCornerShape(3.dp)))
                Row(Modifier.fillMaxWidth().height(66.dp).pointerInput(motion){detectVerticalDragGestures(onDragStart={job?.cancel();closing=false;scope.launch{entry.stop()}},onVerticalDrag={change,y->change.consume();drag=(drag+y).coerceAtLeast(0f)},onDragCancel={restore()},onDragEnd={if(drag>72*viewConfiguration.touchSlop/8f)dismiss(null) else restore()})},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(base)){if(art!=null)Image(art,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
                    Column(Modifier.weight(1f)){PlayerText(track.optString("title"),text,18,true);Spacer(Modifier.height(4.dp));PlayerText(track.optString("artist"),text.copy(alpha=.6f),14)}
                    Box(Modifier.size(44.dp).clickable(onClickLabel="Fechar mais opções",onClick={dismiss(null)}),contentAlignment=Alignment.Center){PlayerText("×",text.copy(alpha=.6f),26)}
                }
                ToolDivider(text)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(vertical=8.dp)){
                    items(playerTools,key={it.id}){tool->Row(Modifier.fillMaxWidth().heightIn(min=if(tool.subtitle.isBlank())60.dp else 76.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel=tool.title){dismiss{action(tool.id)}}.padding(horizontal=10.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)){
                        ToolGlyph(tool.id,text,Modifier.size(22.dp))
                        Column(Modifier.weight(1f)){PlayerText(tool.title,text,16,true);if(tool.subtitle.isNotBlank())androidx.compose.foundation.text.BasicText(tool.subtitle,style=TextStyle(color=text.copy(alpha=.55f),fontSize=14.sp,lineHeight=19.sp),modifier=Modifier.padding(top=3.dp))}
                    }}
                }
                ToolDivider(text)
                Row(Modifier.padding(top=10.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){ToolGlyph("speed",text,Modifier.size(18.dp));PlayerText("Velocidade",text,14,true)}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    for(value in listOf(.5f,.75f,1f,1.25f,1.5f,2f)){
                        val selected=kotlin.math.abs(speed-value)<.01f
                        Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(18.dp)).background(if(selected)text else Color.Transparent).border(1.dp,text.copy(alpha=.055f),RoundedCornerShape(18.dp)).clickable(onClickLabel="Velocidade $value"){setSpeed(value)},contentAlignment=Alignment.Center){PlayerText(speedLabel(value),if(selected)panel else text,14,true)}
                    }
                }
                PlayerText(if(speed==1f)"Velocidade normal" else "Tocando em ${speedLabel(speed)}",text.copy(alpha=.55f),13,modifier=Modifier.padding(top=8.dp,bottom=4.dp))
            }
        }
    }
}
internal fun speedLabel(value:Float)=value.toString().removeSuffix(".0").replace('.',',')+"×"
@Composable private fun ToolDivider(text:Color)=Box(Modifier.fillMaxWidth().height(1.dp).background(text.copy(alpha=.07f)))

@Composable internal fun NativeToolDialog(title:String,text:Color,base:Color,close:()->Unit,content:@Composable ColumnScope.()->Unit){
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.5f)).systemBarsPadding().padding(horizontal=12.dp),contentAlignment=Alignment.BottomCenter){
            Column(Modifier.widthIn(max=640.dp).fillMaxWidth().heightIn(max=maxHeight*.94f).clip(RoundedCornerShape(24.dp)).background(base).padding(20.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){PlayerText(title,text,22,true,Modifier.weight(1f));PlayerToolButton("Fechar",text,close)}
                Column(Modifier.weight(1f,false).verticalScroll(rememberScrollState()),content=content)
            }
        }
    }
}
@Composable internal fun ToolInput(value:String,label:String,text:Color,change:(String)->Unit){
    Column(Modifier.fillMaxWidth().padding(vertical=8.dp)){PlayerText(label,text.copy(alpha=.65f),12);BasicTextField(value,change,Modifier.fillMaxWidth().padding(top=6.dp).border(1.dp,text.copy(alpha=.2f),RoundedCornerShape(12.dp)).padding(12.dp),textStyle=TextStyle(color=text,fontSize=16.sp),cursorBrush=SolidColor(text))}
}
@Composable internal fun ToolGlyph(kind:String,color:Color,modifier:Modifier=Modifier){
    Canvas(modifier){
        val w=size.width;val h=size.height;val stroke=1.7.dp.toPx()
        fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(color,Offset(x*w,y*h),Offset(a*w,b*h),stroke,StrokeCap.Round)
        fun circle(x:Float,y:Float,r:Float)=drawCircle(color,r*w,Offset(x*w,y*h),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        when(kind){
            "wave"->{line(.1f,.4f,.1f,.7f);line(.35f,.1f,.35f,.9f);line(.6f,.3f,.6f,.8f);line(.85f,.2f,.85f,.7f)}
            "drag"->{line(.1f,.4f,.9f,.4f);line(.1f,.65f,.9f,.65f)}
            "eq"->{for((x,y)in listOf(.15f to .3f,.5f to .65f,.85f to .4f)){line(x,.1f,x,.9f);drawCircle(color,stroke*1.7f,Offset(x*w,y*h))}}
            "sleep"->{drawArc(color,30f,270f,false,Offset(.08f*w,.08f*h),androidx.compose.ui.geometry.Size(w*.8f,h*.8f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke));line(.65f,.1f,.9f,.1f);line(.9f,.1f,.65f,.4f);line(.65f,.4f,.9f,.4f)}
            "folder"->{drawPath(Path().apply{moveTo(.05f*w,.9f*h);lineTo(.05f*w,.2f*h);lineTo(.4f*w,.2f*h);lineTo(.52f*w,.35f*h);lineTo(.95f*w,.35f*h);lineTo(.95f*w,.9f*h);close()},color,style=androidx.compose.ui.graphics.drawscope.Stroke(stroke))}
            "share"->{line(.2f,.5f,.75f,.2f);line(.2f,.5f,.75f,.8f);circle(.18f,.5f,.12f);circle(.8f,.16f,.12f);circle(.8f,.84f,.12f)}
            "trim"->{circle(.2f,.2f,.16f);circle(.2f,.8f,.16f);line(.3f,.3f,.9f,.9f);line(.3f,.7f,.9f,.1f)}
            "info"->{circle(.5f,.5f,.45f);line(.5f,.45f,.5f,.75f);drawCircle(color,stroke/1.5f,Offset(.5f*w,.25f*h))}
            "artist"->{drawArc(color,180f,180f,false,Offset(.08f*w,.05f*h),androidx.compose.ui.geometry.Size(w*.84f,h*.9f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke));line(.1f,.5f,.1f,.9f);line(.25f,.55f,.25f,.9f);line(.75f,.55f,.75f,.9f);line(.9f,.5f,.9f,.9f)}
            "speed"->{drawArc(color,135f,270f,false,Offset(.05f*w,.05f*h),androidx.compose.ui.geometry.Size(w*.9f,h*.9f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke));line(.5f,.65f,.75f,.25f)}
            else->{for(y in listOf(.2f,.5f,.8f))line(.1f,y,.8f,y);if(kind=="playlist"){line(.75f,.6f,.75f,1f);line(.55f,.8f,.95f,.8f)}}
        }
    }
}
