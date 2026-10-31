@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
package com.interbus.ondaplayer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import org.json.JSONObject

@Stable internal class SuaOndaState {
    var period by mutableStateOf("month")
    var data by mutableStateOf<SuaOndaData?>(null)
    var loading by mutableStateOf(true)
    var error by mutableStateOf("")
    var confirm by mutableStateOf(false)
    var clearing by mutableStateOf(false)
}
private val SuaFont=FontFamily(Font(R.font.inter,FontWeight.Normal,variationSettings=FontVariation.Settings(FontVariation.weight(400))),Font(R.font.inter,FontWeight.SemiBold,variationSettings=FontVariation.Settings(FontVariation.weight(600))),Font(R.font.inter,FontWeight.Bold,variationSettings=FontVariation.Settings(FontVariation.weight(700))))
private val SuaTitle=FontFamily(Font(R.font.inter_tight,FontWeight.ExtraBold,variationSettings=FontVariation.Settings(FontVariation.weight(800))))
@Composable private fun SText(value:String,color:Color,size:Int=13,bold:Boolean=false,modifier:Modifier=Modifier,lines:Int=Int.MAX_VALUE,title:Boolean=false){
    BasicText(value,modifier,style=TextStyle(color=color,fontSize=size.sp,lineHeight=(size*(if(size>=28)1.12f else 1.4f)).sp,fontFamily=if(title)SuaTitle else SuaFont,fontWeight=if(title)FontWeight.ExtraBold else if(bold)FontWeight.Bold else FontWeight.Normal,letterSpacing=if(size>=28)(-.8).sp else 0.sp),maxLines=lines,overflow=TextOverflow.Ellipsis)
}

/** Port of the existing 760px statistics page: same sections, labels, dimensions, cards and rankings. */
@Composable internal fun SuaOndaScreen(state:SuaOndaState,theme:String,action:(String)->Unit) {
    val p=OndaPalette.forTheme(theme);val bg=Color(p.background);val panel=Color(p.surface);val text=Color(p.text);val muted=Color(p.text2);val brand=Color(p.brand);val border=Color(p.border)
    val selectedFill=when(OndaTheme.clean(theme)){"light"->Color(0xffdedede);"classic"->Color(0xff2b4836);else->Color(0xff26262a)}
    val data=state.data;val report=data?.report;val catalog=data?.catalog.orEmpty();val playable=data?.playable.orEmpty()
    val list=rememberLazyListState()
    LaunchedEffect(state.period){list.scrollToItem(0)}
    Box(Modifier.fillMaxSize().background(bg).testTag("sua-onda-native"),contentAlignment=Alignment.TopCenter){
        LazyColumn(state=list,modifier=Modifier.fillMaxHeight().widthIn(max=760.dp).fillMaxWidth().testTag("sua-onda-list"),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=18.dp,bottom=36.dp)){
            item("header","header"){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.Top){
                    Box(Modifier.padding(top=4.dp)){PlayerIcon("down","Voltar",text,44){action("close")}}
                    Column(Modifier.weight(1f)){
                        BasicText("SUAS ESTATÍSTICAS",style=TextStyle(color=muted,fontSize=11.sp,lineHeight=15.sp,fontFamily=SuaFont,fontWeight=FontWeight.SemiBold,letterSpacing=1.6.sp))
                        BasicText(buildAnnotatedString{append("Sua Onda");pushStyle(SpanStyle(color=brand));append(".");pop()},Modifier.semantics{heading()},style=TextStyle(color=text,fontSize=34.sp,fontFamily=SuaTitle,fontWeight=FontWeight.ExtraBold,letterSpacing=(-1).sp))
                        SText("Cada minuto tem uma trilha sonora.",muted,modifier=Modifier.padding(top=6.dp))
                    }
                }
            }
            item("periods","filters"){
                LazyRow(Modifier.padding(top=22.dp,bottom=16.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    items(SuaOndaFormat.periods,key={it.first}){(id,label)->
                        val selected=state.period==id;val shape=RoundedCornerShape(50)
                        Box(Modifier.heightIn(min=38.dp).clip(shape).background(if(selected)selectedFill else Color.Transparent).border(1.dp,if(selected)Color.Transparent else border,shape)
                            .clickable(enabled=!state.clearing,role=Role.Tab){action("period:$id")}.semantics{this.selected=selected}.padding(horizontal=16.dp,vertical=10.dp)){
                            SText(label,if(selected)brand else muted,bold=selected)
                        }
                    }
                }
            }
            if(state.loading)item("loading","status"){SText(if(data==null)"Carregando suas estatísticas…" else "Atualizando…",muted,modifier=Modifier.padding(bottom=10.dp).semantics{liveRegion=LiveRegionMode.Polite})}
            if(state.error.isNotBlank())item("error","status"){
                Column(Modifier.padding(bottom=12.dp)){
                    SText(state.error,Color(p.danger),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                    SButton("Tentar novamente",brand,!state.loading){action("retry")}
                }
            }
            if(report!=null){
                item("hero","hero"){
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(panel).background(Brush.radialGradient(listOf(Color(p.surface).copy(alpha=.16f),Color.Transparent))).border(1.dp,border,RoundedCornerShape(26.dp)).padding(start=20.dp,end=20.dp,top=22.dp,bottom=18.dp)){
                        SText("Sua Onda ${SuaOndaFormat.phrase(report.period)}",muted)
                        SText(SuaOndaFormat.listening(report.totalMs),text,30,true,Modifier.padding(top=6.dp,bottom=4.dp))
                        val empty=report.totalMs==0L&&report.plays==0L
                        SText(if(empty){if(report.allMs>0)"Nada tocou neste período. Escolha outro filtro ou dê play." else "Cada minuto tem uma trilha sonora. Dê play e acompanhe aqui quanto tempo você passa ouvindo, seus artistas, músicas e álbuns."}
                            else "${SuaOndaFormat.plays(report.plays)} · ${report.distinctTracks} ${if(report.distinctTracks==1)"música" else "músicas"}",muted)
                        val bars=remember(report){SuaOndaFormat.bars(report)}
                        if(!empty&&bars.isNotEmpty())Row(Modifier.fillMaxWidth().padding(top=18.dp).height(96.dp).semantics(mergeDescendants=true){contentDescription="Tempo ouvido por ${if(report.period=="year"||report.period=="all")"mês" else "dia"}"},horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom){
                            bars.forEach{bar->Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.Bottom,horizontalAlignment=Alignment.CenterHorizontally){
                                Box(Modifier.widthIn(max=22.dp).fillMaxWidth().height((76f*bar.height).coerceAtLeast(2f).dp).clip(RoundedCornerShape(4.dp)).background(brand.copy(alpha=if(bar.current)1f else .38f)))
                                SText(bar.label,muted,9,modifier=Modifier.height(19.dp).padding(top=5.dp).wrapContentWidth(unbounded=true),lines=1)
                            }}
                        }
                    }
                }
                if(report.totalMs>0||report.plays>0){
                    item("summary-title","heading"){SHeading("Resumo",text)}
                    item("summary","summary"){
                        Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                            report.tracks.firstOrNull()?.let{STile("Música mais ouvida",it.title,it.artist,it.id,catalog,p)}
                            report.artists.firstOrNull()?.let{STile("Artista mais ouvido",it.name,SuaOndaFormat.short(it.ms),it.track,catalog,p)}
                            report.albums.firstOrNull()?.let{STile("Álbum mais ouvido",it.name,it.artist,it.track,catalog,p)}
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                STile("Músicas reproduzidas",SuaOndaFormat.number(report.plays),"${report.distinctTracks} ${if(report.distinctTracks==1)"faixa diferente" else "faixas diferentes"}",null,catalog,p,Modifier.weight(1f))
                                STile("Tempo total de escuta",SuaOndaFormat.listening(report.allMs),"desde o começo",null,catalog,p,Modifier.weight(1f))
                            }
                        }
                    }
                    if(report.artists.isNotEmpty())item("artists-title","heading"){SHeading("Seus artistas",text)}
                    itemsIndexed(report.artists.take(10),key={_,r->"artist:${r.name}"},contentType={_,_->"ranking"}){i,r->
                        SRow(r.name,SuaOndaFormat.plays(r.plays),SuaOndaFormat.short(r.ms),"",r.track,catalog,p,i+1,true)
                    }
                    if(report.tracks.isNotEmpty())item("songs-title","heading"){SHeading("Suas músicas",text)}
                    itemsIndexed(report.tracks.take(20),key={_,r->"song:${r.id}"},contentType={_,_->"ranking"}){i,r->
                        SRow(r.title,r.artist,SuaOndaFormat.plays(r.plays),SuaOndaFormat.short(r.ms),r.id,catalog,p,i+1,enabled=r.id in playable,play={action("play:${r.id}")})
                    }
                    if(report.albums.isNotEmpty()){
                        item("albums-title","heading"){SHeading("Seus álbuns",text)}
                        item("albums","albums"){
                            LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=4.dp)){
                                items(report.albums.take(10),key={it.name+"|"+it.artist}){r->Column(Modifier.width(132.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    SArt(r.track,catalog,Modifier.size(132.dp),14.dp,pixels=384)
                                    SText(r.name,text,bold=true,lines=1)
                                    SText("${r.artist} · ${SuaOndaFormat.short(r.ms)}",muted,11,lines=1)
                                }}
                            }
                        }
                    }
                    if(report.history.isNotEmpty())item("history-title","heading"){
                        SHeading("Seu histórico",text);SText("Reproduções válidas: metade da música ou mais",Color(p.text3),11,modifier=Modifier.padding(bottom=10.dp))
                    }
                    itemsIndexed(report.history.take(30),key={i,r->"history:${r.id}:${r.at}:$i"},contentType={_,_->"ranking"}){_,r->
                        SRow(r.title,r.artist,SuaOndaFormat.ago(r.at),"",r.id,catalog,p)
                    }
                }
            }
            item("footer","footer"){
                Column(Modifier.fillMaxWidth().padding(top=34.dp).borderTop(border).padding(top=18.dp)){
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        SuaInfoIcon(muted)
                        SText("Suas estatísticas ficam somente neste aparelho. Nada é enviado para a internet.",muted,modifier=Modifier.weight(1f))
                    }
                    SButton("Apagar histórico e estatísticas",Color(p.danger),!state.loading&&!state.clearing,Modifier.fillMaxWidth(),"trash"){action("confirm")}
                }
            }
        }
    }
    if(state.confirm)Dialog(onDismissRequest={if(!state.clearing)action("keep")}){
        Column(Modifier.widthIn(max=480.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(panel).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
            SText("Apagar sua história musical?",text,22,true)
            SText("O tempo ouvido, os rankings, o histórico e as Últimas tocadas deste aparelho serão apagados. Suas músicas, playlists e favoritas continuam como estão. Isso não pode ser desfeito.",muted)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                SButton("Manter",text,!state.clearing){action("keep")}
                SButton(if(state.clearing)"Apagando…" else "Apagar tudo",Color(p.danger),!state.clearing){action("erase")}
            }
        }
    }
}

private fun Modifier.borderTop(color:Color)=drawBehind{drawLine(color,androidx.compose.ui.geometry.Offset.Zero,androidx.compose.ui.geometry.Offset(size.width,0f),1.dp.toPx())}
@Composable private fun SButton(label:String,color:Color,enabled:Boolean=true,modifier:Modifier=Modifier,glyph:String?=null,click:()->Unit){
    Box(modifier.heightIn(min=48.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled=enabled,role=Role.Button,onClick=click).padding(horizontal=12.dp,vertical=14.dp),contentAlignment=Alignment.Center){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){if(glyph=="trash")SuaTrashIcon(color);SText(label,color.copy(alpha=if(enabled)1f else .5f),bold=true)}}
}
@Composable private fun SHeading(value:String,color:Color){SText(value,color,19,true,Modifier.padding(top=28.dp,bottom=10.dp).semantics{heading()})}
@Composable private fun SArt(id:String,catalog:Map<String,JSONObject>,modifier:Modifier,radius:Dp=12.dp,round:Boolean=false,pixels:Int=192){
    val track=catalog[id]?:remember(id){JSONObject().put("id",id)}
    val image=rememberTrackArt(LocalContext.current,track,pixels)?.image
    val shape=if(round)CircleShape else RoundedCornerShape(radius)
    Box(modifier.clip(shape)){
        if(image!=null)Image(image,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else Image(painterResource(R.drawable.ic_launcher),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    }
}
@Composable private fun STile(label:String,value:String,detail:String,id:String?,catalog:Map<String,JSONObject>,p:OndaPalette,modifier:Modifier=Modifier){
    val shape=RoundedCornerShape(20.dp)
    Row(modifier.fillMaxWidth().clip(shape).background(Color(p.surface)).border(1.dp,Color(p.border),shape).padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        if(id!=null)SArt(id,catalog,Modifier.size(48.dp))
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
            SText(label.uppercase(LocaleForSua),Color(p.text2),10,lines=2)
            SText(value,Color(p.text),15,true,lines=2)
            if(detail.isNotBlank())SText(detail,Color(p.text2),11,lines=1)
        }
    }
}
private val LocaleForSua=java.util.Locale("pt","BR")
@Composable private fun SRow(title:String,detail:String,value:String,subvalue:String,id:String,catalog:Map<String,JSONObject>,p:OndaPalette,rank:Int?=null,round:Boolean=false,enabled:Boolean=true,play:(()->Unit)?=null){
    val base=Modifier.fillMaxWidth().heightIn(min=58.dp).clip(RoundedCornerShape(14.dp))
        .then(if(play!=null)Modifier.clickable(enabled=enabled,role=Role.Button,onClickLabel="Reproduzir $title",onClick=play) else Modifier)
        .padding(horizontal=4.dp,vertical=6.dp)
    Row(base,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        rank?.let{SText("$it",Color(p.brand),13,true,Modifier.width(22.dp),lines=1)}
        SArt(id,catalog,Modifier.size(46.dp),round=round)
        Column(Modifier.weight(1f)){
            SText(title,Color(p.text).copy(alpha=if(enabled)1f else .6f),15,true,lines=1)
            SText(detail,Color(p.text2),13,lines=1)
        }
        Column(horizontalAlignment=Alignment.End){SText(value,Color(p.text2),13,lines=1);if(subvalue.isNotEmpty())SText(subvalue,Color(p.text3),11,lines=1)}
    }
}

/** Footer pictograms from the existing info/trash controls, drawn without loading another bitmap. */
@Composable private fun SuaInfoIcon(color:Color){
    Canvas(Modifier.size(16.dp)){
        fun p(x:Float,y:Float)=androidx.compose.ui.geometry.Offset(x.dp.toPx(),y.dp.toPx())
        drawCircle(color,6.5.dp.toPx(),p(8f,8f),style=androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
        drawCircle(color,.8.dp.toPx(),p(8f,5f))
        drawLine(color,p(8f,7.5f),p(8f,11f),1.4.dp.toPx(),cap=StrokeCap.Round)
    }
}
@Composable private fun SuaTrashIcon(color:Color){
    Canvas(Modifier.size(16.dp)){
        fun p(x:Float,y:Float)=androidx.compose.ui.geometry.Offset(x.dp.toPx(),y.dp.toPx())
        val width=1.4.dp.toPx()
        drawLine(color,p(3f,4f),p(13f,4f),width,cap=StrokeCap.Round)
        drawLine(color,p(6f,2f),p(10f,2f),width,cap=StrokeCap.Round)
        val bin=Path().apply{moveTo(4.dp.toPx(),4.dp.toPx());lineTo(5.dp.toPx(),14.dp.toPx());lineTo(11.dp.toPx(),14.dp.toPx());lineTo(12.dp.toPx(),4.dp.toPx())}
        drawPath(bin,color,style=androidx.compose.ui.graphics.drawscope.Stroke(width,cap=StrokeCap.Round,join=StrokeJoin.Round))
        drawLine(color,p(7f,7f),p(7f,11f),width,cap=StrokeCap.Round)
        drawLine(color,p(9f,7f),p(9f,11f),width,cap=StrokeCap.Round)
    }
}
