@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.interbus.ondaplayer

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog

private val PastasFont=FontFamily(Font(R.font.inter,weight=FontWeight.Normal,variationSettings=FontVariation.Settings(FontVariation.weight(400))),Font(R.font.inter,weight=FontWeight.SemiBold,variationSettings=FontVariation.Settings(FontVariation.weight(600))))
private val PastasTitle=FontFamily(Font(R.font.inter_tight,weight=FontWeight.ExtraBold,variationSettings=FontVariation.Settings(FontVariation.weight(800))))
private val green=Color(0xffc5f06a);private val muted=Color(0xff999999);private val surface=Color(0xff151515)
@Composable private fun PText(value:String,size:Int=15,color:Color=Color.White,bold:Boolean=false,modifier:Modifier=Modifier,lines:Int=1){BasicText(value,modifier,style=TextStyle(fontFamily=if(bold&&size>=28)PastasTitle else PastasFont,fontSize=size.sp,fontWeight=if(bold&&size>=28)FontWeight.ExtraBold else if(bold)FontWeight.SemiBold else FontWeight.Normal,color=color,lineHeight=(size+5).sp),maxLines=lines,overflow=TextOverflow.Ellipsis)}
@Composable private fun PIcon(kind:String,label:String,color:Color=muted,fill:Boolean=false,background:Color=Color.Transparent,enabled:Boolean=true,click:()->Unit){Box(Modifier.size(48.dp).clip(CircleShape).background(background).clickable(enabled=enabled,role=Role.Button,onClickLabel=label,onClick=click).semantics{contentDescription=label;if(kind=="star")stateDescription=if(fill)"Na biblioteca" else "Fora da biblioteca"},contentAlignment=Alignment.Center){PastasGlyph(kind,color,Modifier.size(22.dp),fill)}}
internal fun pastasDuration(seconds:Double):String{val minutes=(seconds.coerceAtLeast(0.0)/60).toInt();return if(minutes>=60)"${minutes/60}h ${minutes%60}min" else "${minutes}min"}
internal fun pastasSummary(summary:PastasSummary)="${summary.count} ${if(summary.count==1)"música" else "músicas"} · ${if(summary.count>0&&summary.duration<=0)"duração indisponível"else pastasDuration(summary.duration)+if(!summary.durationComplete)" (parcial)"else ""}"
internal fun pastasPath(node:PastasNode):String{val location=org.json.JSONObject(node.location);val storage=if(PastasIdentity.removable(PastasIdentity.source(location)))"Cartão SD"else "Interno";val relative=if(location.optString("kind")=="media")location.optString("path")+(if(node.directory)""else node.name)else location.optString("documentId").substringAfter(':',node.name);return "$storage › "+relative.trim('/').replace("/"," › ")}
@Composable internal fun PastasScreen(state:PastasState,currentUri:String?,bottom:Float=170f,inset:Float=20f,motion:Boolean=true,swipe:Boolean=true,load:suspend(PastasNode)->ImageBitmap?,action:(String,PastasNode?)->Unit,query:(String)->Unit,sort:(String)->Unit,filter:(String)->Unit){
    var menu by remember{mutableStateOf<PastasNode?>(null)};var topMenu by remember{mutableStateOf(false)};var search by remember{mutableStateOf(false)};var details by remember{mutableStateOf<PastasNode?>(null)}
    val entries=remember(state.index,state.sd,state.trail,state.all,state.query,state.sort,state.filter){state.entries}
    val tracks=remember(state.index,state.sd,state.trail,state.all,state.query,state.sort,state.filter){state.tracks}
    // Re-reading storage in the background is silent: the list, buttons and counts stay as they are.
    val firstLoad=state.loading&&state.index.nodes.isEmpty()
    val current=state.current;val detail=state.all||current!=null&&state.index.children[current.key].orEmpty().any{state.index.nodes[it]?.let{n->!n.directory&&n.audio}==true}
    val route=if(state.all)"all"else state.trail.lastOrNull()?:"source:${state.sd}"
    // Interno/Cartão SD is a tab switch inside the same screen: no slide. Only real navigation moves.
    val place=state.position
    // Opening a folder slides in from the right, going back from the left, with a short fade: no hard cut.
    val depth=if(state.all)Int.MAX_VALUE else state.trail.size
    var lastPlace by remember{mutableStateOf(place)};var lastDepth by remember{mutableIntStateOf(depth)}
    val entry=remember(place){Animatable(if(lastPlace!=place&&motion)1f else 0f)};val side=remember(place){if(depth>=lastDepth)1f else -1f}
    SideEffect{lastPlace=place;lastDepth=depth}
    val leave=when(state.origin){"files"->"Voltar à Biblioteca";else->"Voltar ao Início"}
    // Leaves Pastas at the first page (or at the folder list); otherwise one folder up.
    val backLabel=if(state.exits||!state.all&&state.trail.isEmpty())leave else "Voltar uma pasta"
    LaunchedEffect(entry,motion){entry.animateTo(0f,tween(if(motion)260 else 0,easing=FastOutSlowInEasing))}
    val scrollStates=rememberSaveableStateHolder()
    scrollStates.SaveableStateProvider(route){
    val list=rememberLazyListState()
    Box(Modifier.fillMaxSize().background(Color.Black).clipToBounds()){
    LazyColumn(state=list,modifier=Modifier.fillMaxSize().graphicsLayer{translationX=entry.value*side*32.dp.toPx();alpha=1f-entry.value*.25f}.sectionSwipe(swipe){if(it<0)action("home",null)else action("library",null)},contentPadding=PaddingValues(start=inset.dp,end=inset.dp,top=12.dp,bottom=bottom.dp)){
        item("header"){
            if(detail){
                Row(Modifier.fillMaxWidth().height(44.dp),verticalAlignment=Alignment.CenterVertically){PIcon("back",backLabel,Color.White){action("back",null)}
                    Box(Modifier.weight(1f),contentAlignment=Alignment.Center){PText(if(state.all)"No aparelho"else (listOf(if(state.sd)"Cartão SD" else "Interno")+state.path.dropLast(1)).joinToString(" › "),13,muted)}
                    PIcon("more","Opções da pasta",Color.White){if(current!=null)menu=current else topMenu=true}
                }
                if(current!=null){
                    val summary=state.summary(current)
                    Row(Modifier.fillMaxWidth().padding(top=16.dp,bottom=18.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
                        PastasMosaic(summary.covers,load,Modifier.size(104.dp),16)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            PText(current.name,28,bold=true,lines=2);PText(pastasSummary(summary),13,muted)
                            if(state.selected(current))PText("★ Na biblioteca",12,green,true)
                        }
                    }
                }else{PText("Todas as músicas do aparelho",28,bold=true,modifier=Modifier.padding(top=24.dp,bottom=10.dp),lines=2);PText("${state.index.songs.size} faixas, de todas as pastas",13,muted)}
                Row(Modifier.fillMaxWidth().padding(top=if(current==null)18.dp else 0.dp,bottom=20.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    PPill("Tocar","play",true,Modifier.weight(1f),tracks.isNotEmpty()&&!firstLoad){action("play",current)}
                    PPill("Aleatório","shuffle",false,Modifier.weight(1f),tracks.isNotEmpty()&&!firstLoad){action("shuffle",current)}
                    if(current!=null)PIcon("star",if(state.selected(current))"Remover ${current.name} da Biblioteca"else "Adicionar ${current.name} à Biblioteca",if(state.selected(current))green else muted,state.selected(current),Color(0xff252525),current.key !in state.working){action("star",current)}
                }
            }else{
                Row(Modifier.fillMaxWidth().height(52.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){PIcon("back",backLabel,Color.White){action("back",null)};PText("Pastas",32,bold=true,modifier=Modifier.weight(1f));PIcon("more","Mais opções de Pastas",Color.White,background=surface){topMenu=true}}
                Row(Modifier.padding(top=16.dp,bottom=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    PSelector("Interno",!state.sd){action("internal",null)};PSelector("Cartão SD",state.sd){action("sd",null)}
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(surface).clickable(role=Role.Button){action("all",null)}.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Box(Modifier.size(44.dp).background(Color(0xff252525),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){PastasGlyph("music",green,Modifier.size(24.dp))}
                    Column(Modifier.weight(1f)){PText("Todas as músicas do aparelho",15,bold=true);PText(if(firstLoad)"Lendo músicas acessíveis…"else "${state.index.songs.size} faixas, de todas as pastas",12,muted)}
                    PastasGlyph("forward",muted,Modifier.size(20.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=12.dp).clickable(enabled=current!=null,onClickLabel="Voltar uma pasta"){action("back",null)},verticalAlignment=Alignment.CenterVertically){
                    PText((listOf(if(state.sd)"Cartão SD" else "Interno")+state.path).joinToString(" › "),13,muted,modifier=Modifier.weight(1f))
                }
            }
        }
        if(search)item("search"){BasicTextField(state.query,query,Modifier.fillMaxWidth().padding(bottom=16.dp).background(surface,RoundedCornerShape(14.dp)).padding(14.dp).semantics{contentDescription="Buscar nesta pasta"},textStyle=TextStyle(color=Color.White,fontFamily=PastasFont,fontSize=15.sp),singleLine=true,cursorBrush=SolidColor(green))}
        if(firstLoad)item("loading"){PText("Lendo armazenamento…",12,muted,modifier=Modifier.padding(vertical=12.dp))}
        if(state.error.isNotEmpty())item("error"){Column(Modifier.fillMaxWidth().padding(vertical=12.dp)){PText(state.error,13,muted,lines=5);PAction("Atualizar"){action("refresh",null)};PAction("Autorizar pasta pelo Android"){action("authorize",null)}}}
        if(!state.permitted)item("permission"){PAction("Permitir acesso aos áudios"){action("permission",null)}}
        if(!state.loading&&entries.isEmpty())item("empty"){Column(Modifier.padding(vertical=20.dp)){
            PText(if(state.sd&&!state.hasSd)"Nenhum cartão SD acessível."else if(state.query.isNotEmpty())"Nada com essa busca e esse filtro."else "Nenhuma pasta ou música acessível nesta seleção.",14,muted,lines=3)
            PAction("Autorizar pasta pelo Android"){action("authorize",null)}
        }}
        items(entries,key={it.key},contentType={if(it.directory)"directory"else "track"}){node->
            val summary=state.summary(node);val musical=node.directory&&summary.count>0&&summary.subfolders==0
            Row(Modifier.fillMaxWidth().heightIn(min=64.dp).combinedClickable(role=Role.Button,onClick={if(!node.directory&&!node.audio)details=node else action(if(node.directory)"open"else "track",node)},onLongClick={if(!node.directory&&!node.audio)details=node else menu=node}),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                if(!node.directory||musical)PastasMosaic(if(node.directory)summary.covers else listOf(node),load,Modifier.size(if(node.directory)48.dp else 44.dp),10)
                else Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xff1e1e1e)),contentAlignment=Alignment.Center){PastasGlyph("folder",muted,Modifier.size(24.dp))}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    PText(if(node.directory)node.name else node.title,15,if(!node.directory&&node.uri==currentUri)green else Color.White,true)
                    PText(if(node.directory){if(summary.subfolders>0)"${summary.subfolders} subpastas · ${summary.count} áudios"else pastasSummary(summary)}else listOf(node.artist,node.format).filter{it.isNotBlank()}.joinToString(" · "),13,muted)
                }
                if(node.directory){if(musical)PIcon("star",if(state.selected(node))"Remover ${node.name} da Biblioteca"else "Adicionar ${node.name} à Biblioteca",if(state.selected(node))green else muted,state.selected(node),enabled=node.key !in state.working){action("star",node)}else PastasGlyph("forward",muted,Modifier.size(20.dp))}
                else if(node.uri==currentUri)PastasGlyph("playing",green,Modifier.size(22.dp))else PIcon("vertical","Opções de ${node.title}"){if(node.audio)menu=node else details=node}
            }
        }
    }}
    }
    if(topMenu)PDialog("Pastas",{topMenu=false}){
        if(current!=null)PAction(backLabel){topMenu=false;action("back",null)}
        PAction("Buscar nesta pasta"){search=!search;topMenu=false}
        PAction("Atualizar"){topMenu=false;action("refresh",null)}
        PAction("Autorizar pasta pelo Android"){topMenu=false;action("authorize",null)}
        PAction("Selecionar arquivos"){topMenu=false;action("choose",null)}
        PAction("Ordenar por nome"){sort("name");topMenu=false};PAction("Mais recentes"){sort("date");topMenu=false};PAction("Ordenar por tamanho"){sort("size");topMenu=false}
        PAction(if(state.filter=="all")"Mostrar apenas áudios"else "Mostrar todos os arquivos"){filter(if(state.filter=="all")"audio"else "all");topMenu=false}
        PAction(if(state.filter=="flac")"Mostrar todos os áudios"else "Somente FLAC"){filter(if(state.filter=="flac")"audio"else "flac");topMenu=false}
    }
    menu?.let{node->PDialog(node.name,{menu=null}){
        listOf("play" to "Tocar","shuffle" to "Aleatório","next" to "Tocar a seguir","queue" to "Adicionar ao fim da fila").forEach{(command,label)->PAction(label){menu=null;action(command,node)}}
        if(node.directory&&state.summary(node).subfolders>0){PAction("Tocar apenas músicas desta pasta"){menu=null;action("play-direct",node)};PAction("Aleatório apenas nesta pasta"){menu=null;action("shuffle-direct",node)}}
        PAction(if(node.directory&&state.selected(node))"Remover pasta da Biblioteca — manter faixas"else "Adicionar à Biblioteca"){menu=null;action(if(node.directory)"star"else "import",node)}
        if(node.directory){PAction("Fixar ou desafixar no início"){menu=null;action("pin",node)};PAction("Adicionar à tela inicial do Android"){menu=null;action("shortcut",node)}}
        else{PAction("Compartilhar arquivo"){menu=null;action("share",node)};PAction("Mais ações da música / playlist"){menu=null;action("track-menu",node)}}
        PAction("Informações"){menu=null;details=node}
        PAction("Buscar nesta pasta"){menu=null;search=true}
        PAction("Filtros, ordem e gerenciamento"){menu=null;topMenu=true}
    }}
    details?.let{node->PDialog("Informações",{details=null}){
        PText(node.title,20,bold=true,lines=3);PText(pastasPath(node),12,muted,lines=5)
        PText(if(node.directory)pastasSummary(state.summary(node))else "${node.format} · ${pastasDuration(node.duration)} · ${node.size} bytes",13,muted,lines=3)
    }}
}
@Composable private fun PSelector(label:String,selected:Boolean,click:()->Unit){Box(Modifier.height(36.dp).clip(CircleShape).background(if(selected)Color.White else Color.Black).border(1.dp,if(selected)Color.White else Color(0xff292929),CircleShape).clickable(role=Role.Tab,onClick=click).semantics{this.selected=selected}.padding(horizontal=16.dp),contentAlignment=Alignment.Center){PText(label,14,if(selected)Color.Black else Color.White,bold=true)}}
@Composable private fun PPill(label:String,icon:String,primary:Boolean,modifier:Modifier,enabled:Boolean=true,click:()->Unit){Box(modifier.height(48.dp).clip(CircleShape).background(if(primary)Color.White else Color.Black).border(1.dp,if(primary)Color.White else Color(0xff292929),CircleShape).clickable(enabled=enabled,role=Role.Button,onClick=click),contentAlignment=Alignment.Center){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){PastasGlyph(icon,if(primary)Color.Black else Color.White,Modifier.size(18.dp));PText(label,16,if(primary)Color.Black else Color.White,true)}}}
@Composable private fun PAction(label:String,click:()->Unit){Box(Modifier.fillMaxWidth().heightIn(min=44.dp).clickable(role=Role.Button,onClick=click).padding(vertical=12.dp)){PText(label,14,green,lines=3)}}
@Composable private fun PDialog(title:String,close:()->Unit,content:@Composable ColumnScope.()->Unit){Dialog(onDismissRequest=close){Column(Modifier.fillMaxWidth().heightIn(max=620.dp).clip(RoundedCornerShape(24.dp)).background(surface).verticalScroll(rememberScrollState()).padding(20.dp)){PText(title,22,bold=true,lines=2);content();PAction("Fechar",close)}}}
@Composable internal fun PastasMosaic(nodes:List<PastasNode>,load:suspend(PastasNode)->ImageBitmap?,modifier:Modifier,radius:Int=12){Box(modifier.clip(RoundedCornerShape(radius.dp)).background(Color(0xff242424))){
    if(nodes.isEmpty())PastasGlyph("music",muted,Modifier.align(Alignment.Center).size(24.dp))
    else if(nodes.size==1)PImage(nodes[0],load,Modifier.fillMaxSize())
    else Column(Modifier.fillMaxSize()){repeat(2){row->Row(Modifier.weight(1f)){repeat(2){column->PImage(nodes[(row*2+column)%nodes.size],load,Modifier.weight(1f).fillMaxHeight())}}}}
}}
@Composable private fun PImage(node:PastasNode,load:suspend(PastasNode)->ImageBitmap?,modifier:Modifier){val image by produceState<ImageBitmap?>(null,node.uri,node.modified,node.size){value=load(node)};Box(modifier){image?.let{Image(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}?:PastasGlyph("music",muted,Modifier.align(Alignment.Center).size(20.dp))}}
@Composable private fun PastasGlyph(kind:String,color:Color,modifier:Modifier,filled:Boolean=false){Canvas(modifier){val w=size.width;val h=size.height;val s=1.6.dp.toPx();fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(color,Offset(x*w,y*h),Offset(a*w,b*h),s,StrokeCap.Round)
    when(kind){
        "more"->repeat(3){drawCircle(color,s,Offset(w*(.2f+it*.3f),h*.5f))}
        "vertical"->repeat(3){drawCircle(color,s,Offset(w*.5f,h*(.2f+it*.3f)))}
        "back"->{line(.65f,.12f,.25f,.5f);line(.25f,.5f,.65f,.88f)}
        "forward"->{line(.35f,.12f,.75f,.5f);line(.75f,.5f,.35f,.88f)}
        "star"->{val path=Path();repeat(10){val a=Math.PI*(it/5.0-.5);val r=if(it%2==0).46 else .21;val x=(.5+r*kotlin.math.cos(a)).toFloat()*w;val y=(.5+r*kotlin.math.sin(a)).toFloat()*h;if(it==0)path.moveTo(x,y)else path.lineTo(x,y)};path.close();if(filled)drawPath(path,color)else drawPath(path,color,style=Stroke(s))}
        "folder"->drawPath(Path().apply{moveTo(w*.1f,h*.8f);lineTo(w*.1f,h*.24f);lineTo(w*.39f,h*.24f);lineTo(w*.5f,h*.35f);lineTo(w*.88f,h*.35f);lineTo(w*.88f,h*.8f);close()},color,style=Stroke(s))
        "play"->drawPath(Path().apply{moveTo(w*.25f,h*.1f);lineTo(w*.85f,h*.5f);lineTo(w*.25f,h*.9f);close()},color)
        "shuffle"->{line(.08f,.18f,.85f,.82f);line(.08f,.82f,.85f,.18f);line(.64f,.18f,.85f,.18f);line(.85f,.18f,.85f,.4f);line(.64f,.82f,.85f,.82f);line(.85f,.82f,.85f,.6f)}
        "playing"->repeat(3){drawRect(color,Offset(w*(.2f+it*.25f),h*(if(it==1).15f else .4f)),androidx.compose.ui.geometry.Size(w*.15f,h*(if(it==1).7f else .45f)))}
        else->{line(.35f,.7f,.35f,.2f);line(.35f,.2f,.85f,.1f);line(.85f,.1f,.85f,.65f);drawOval(color,Offset(w*.08f,h*.65f),androidx.compose.ui.geometry.Size(w*.27f,h*.2f),style=Stroke(s));drawOval(color,Offset(w*.58f,h*.6f),androidx.compose.ui.geometry.Size(w*.27f,h*.2f),style=Stroke(s))}
    }
}}

