@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.interbus.ondaplayer

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.ui.window.Dialog
import org.json.JSONObject

private val LibraryFont=FontFamily(Font(R.font.inter,weight=FontWeight.Normal,variationSettings=FontVariation.Settings(FontVariation.weight(400))),Font(R.font.inter,weight=FontWeight.SemiBold,variationSettings=FontVariation.Settings(FontVariation.weight(600))))
private val LibraryTitle=FontFamily(Font(R.font.inter_tight,weight=FontWeight.ExtraBold,variationSettings=FontVariation.Settings(FontVariation.weight(800))))
private class LibraryColors(colors:List<String>){
    private val c=colors.map{raw->val parts=Regex("[\\d.]+").findAll(raw).map{it.value.toFloat()}.toList();if(parts.size>=3)Color(parts[0]/255f,parts[1]/255f,parts[2]/255f,parts.getOrElse(3){1f})else Color(AndroidColor.parseColor(raw))}
    val bg=c[0];val text=c[1];val surface=c[2];val surface2=c[3];val border=c[4];val brand=c[5];val muted=c[6];val active=c[7];val playing=c[8]
}
@Composable private fun LibraryText(text:String,color:Color,size:Int=14,bold:Boolean=false,modifier:Modifier=Modifier,spaced:Boolean=false,medium:Boolean=false){
    BasicText(text,modifier,style=TextStyle(color=color,fontSize=size.sp,fontFamily=if(bold)LibraryTitle else LibraryFont,fontWeight=if(bold)FontWeight.ExtraBold else if(medium)FontWeight.SemiBold else FontWeight.Normal,lineHeight=(size+5).sp,letterSpacing=if(spaced)1.5.sp else if(bold)(-.4).sp else 0.sp),maxLines=if(text=="Suas\nfavoritas")2 else 1,overflow=TextOverflow.Ellipsis)
}
@Composable private fun LibraryButton(label:String,color:Color,action:()->Unit){
    Box(Modifier.heightIn(min=44.dp).clickable(role=Role.Button,onClick=action).padding(horizontal=4.dp),contentAlignment=Alignment.Center){LibraryText(label,color,12,medium=true)}
}
@Composable private fun LibraryIconButton(kind:String,label:String,color:Color,background:Color=Color.Transparent,action:()->Unit){
    Box(Modifier.size(44.dp).clip(CircleShape).background(background).clickable(role=Role.Button,onClickLabel=label,onClick=action).semantics{contentDescription=label},contentAlignment=Alignment.Center){LibraryGlyph(kind,color,Modifier.size(21.dp))}
}

@Composable internal fun LibraryScreen(data:LibraryPresentation,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit,request:(Int)->Unit){
    val p=remember(data.colors){LibraryColors(data.colors)}
    val route="${data.filter}:${data.hub}:${data.title}"
    var previousRoute by remember{mutableStateOf(route)}
    val entry=remember(route){androidx.compose.animation.core.Animatable(if(previousRoute!=route&&data.motion)18f else 0f)}
    SideEffect{previousRoute=route}
    val density=androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(entry,data.motion){
        if(data.motion)entry.animateTo(0f,androidx.compose.animation.core.tween(220,easing=androidx.compose.animation.core.FastOutSlowInEasing))else entry.snapTo(0f)
    }
    Box(Modifier.fillMaxSize().background(p.bg).clipToBounds()){
    key(route){
    LazyColumn(Modifier.fillMaxSize().offset{androidx.compose.ui.unit.IntOffset((entry.value*density).toInt(),0)}.graphicsLayer{alpha=1f-entry.value/150f}.pointerInput(data.swipe){
        if(data.swipe){var distance=0f;detectHorizontalDragGestures(onDragStart={distance=0f},onHorizontalDrag={_,delta->distance+=delta},onDragEnd={if(distance>100.dp.toPx())action("home","")else if(distance< -100.dp.toPx())action("settings","")},onDragCancel={distance=0f})}
    },contentPadding=PaddingValues(start=data.contentInset.dp,end=data.contentInset.dp,top=20.dp,bottom=data.bottomInset.dp)){
        val curated=!data.hub&&(data.detail!=null||data.filter=="favorites")
        if(curated){item("curated-header"){CuratedHeader(data,p,load,action)}}else{
        item("header"){
            Column(Modifier.padding(bottom=16.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    if(data.back.isNotEmpty())LibraryIconButton("back","Voltar à Biblioteca",p.text){action("click",data.back)}
                    LibraryText(data.title,p.text,if(data.hub)34 else 28,true,Modifier.weight(1f))
                    LibraryIconButton("search","Pesquisar músicas",p.text,p.surface){action("click",data.search)}
                }
                Spacer(Modifier.height(6.dp));LibraryText(data.summary,p.muted,13)
            }
        }
        }
        if(data.hub){
            item("categories"){
                Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
                    data.categories.chunked(2).forEach{pair->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        pair.forEach{category->
                            Row(Modifier.weight(1f).heightIn(min=52.dp).clip(RoundedCornerShape(16.dp)).background(p.surface).clickable(role=Role.Button){action("click",category.action)}.padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                LibraryGlyph(category.key,p.muted,Modifier.size(20.dp))
                                LibraryText(category.label,p.text,14,false,Modifier.weight(1f),medium=true)
                                if(category.key=="playlists")LibraryButton("Criar",p.brand){action("click",data.create)}
                                else LibraryText(category.count,p.muted,12)
                            }
                        }
                    }}
                }
            }
            item("folder-heading"){ShelfHeading("PASTAS FAVORITADAS","Ver pastas",p){action("click",data.folders)}}
            val tiles=data.items.toSortedMap().values.toList()
            val folders=tiles.filter{it.kind=="folder"}
            if(folders.isEmpty())item("folder-empty"){LibraryText("Suas pastas com estrela aparecem aqui.",p.muted,13,modifier=Modifier.padding(vertical=10.dp))}
            else items(folders.chunked(2),key={"folders:"+it.first().key}){pair->
                Row(Modifier.fillMaxWidth().padding(top=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    pair.forEach{tile->Box(Modifier.weight(1f)){FolderTile(tile,p,load,action)}}
                    if(pair.size==1)Spacer(Modifier.weight(1f))
                }
            }
            item("playlist-heading"){ShelfHeading("PLAYLISTS FAVORITAS","Ver playlists",p){action("click",data.playlists)}}
            items(tiles.filter{it.kind=="playlist"},key={it.key}){tile->PlaylistTile(tile,p,load,action,Modifier.padding(bottom=6.dp))}
            item("pins-heading"){
                Column(Modifier.padding(top=12.dp)){
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.border))
                    Row(Modifier.fillMaxWidth().padding(top=16.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically){LibraryText("Seus fixados",p.text,17,true,Modifier.weight(1f));LibraryText("Toque para dar play.",p.muted,13)}
                }
            }
            items(tiles.filter{it.kind=="pin"}.chunked(2),key={"pins:"+it.first().key}){pair->
                Row(Modifier.fillMaxWidth().padding(bottom=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    pair.forEach{tile->Box(Modifier.weight(1f)){PinTile(tile,p,load,action)}}
                }
            }
        }else{
            if(!curated){
            data.detail?.let{detail->item("detail"){
                Row(Modifier.fillMaxWidth().padding(bottom=16.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
                    LibraryMosaic(detail.art,load,p,Modifier.size(104.dp))
                    Column(Modifier.weight(1f)){LibraryText(detail.title,p.text,22,true);LibraryText(detail.subtitle,p.muted,12)}
                }
            }}
            // Músicas: Tocar / Aleatório como em Pastas (mesmos controles do app, só a apresentação muda).
            val play=data.controls.firstOrNull{it.key=="all"};val shuffle=data.controls.firstOrNull{it.key=="shuffle"}
            if(play!=null&&shuffle!=null)item("play-controls"){
                Row(Modifier.fillMaxWidth().padding(bottom=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    LibraryPill("Tocar","play",true,p,Modifier.weight(1f),data.total>0){action("click",play.action)}
                    LibraryPill("Aleatório","shuffle",false,p,Modifier.weight(1f),data.total>0){action("click",shuffle.action)}
                }
            }
            item("query"){
                var query by remember{mutableStateOf(data.query)}
                val focus=remember{FocusRequester()};val keyboard=LocalSoftwareKeyboardController.current
                LaunchedEffect(data.searching){if(data.searching){focus.requestFocus();keyboard?.show()}}
                LaunchedEffect(query){if(query!=data.query){delay(180);action("query",query)}}
                BasicTextField(query,{query=it},Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surface).padding(14.dp).focusRequester(focus).semantics{contentDescription="Buscar na Biblioteca"},textStyle=TextStyle(color=p.text,fontFamily=LibraryFont,fontSize=15.sp),singleLine=true,cursorBrush=SolidColor(p.brand),decorationBox={inner->if(query.isEmpty())LibraryText("Buscar faixas, artistas, álbuns…",p.muted,13);inner()})
            }
            item("controls"){
                FlowRow(Modifier.padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    data.controls.filterNot{(play!=null&&shuffle!=null)&&(it.key=="all"||it.key=="shuffle")}.forEach{control->LibraryButton(control.label,p.brand){action("click",control.action)}}
                    data.selects.forEach{select->
                        var expanded by remember{mutableStateOf(false)}
                        LibraryButton(select.options.find{it.first==select.value}?.second?:select.label,p.muted){expanded=true}
                        if(expanded)Dialog(onDismissRequest={expanded=false}){
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max=480.dp).clip(RoundedCornerShape(22.dp)).background(p.surface).padding(16.dp)){
                                item{LibraryText(select.label,p.text,18,true)}
                                items(select.options,key={it.first}){option->
                                    LibraryButton(option.second,if(option.first==select.value)p.brand else p.text){expanded=false;action("select",JSONObject().put("action",select.action).put("value",option.first).toString())}
                                }
                            }
                        }
                    }
                    if(data.filter !in listOf("albums","artists","playlists","videos","starred")){
                        LibraryButton("Ordem: "+when(data.sort){"title"->"Título A–Z";"artist"->"Artista A–Z";else->"Mais recentes"},p.muted){action("sort",when(data.sort){"recent"->"title";"title"->"artist";else->"recent"})}
                        LibraryButton(if(data.flac)"✓ Somente FLAC" else "Somente FLAC",if(data.flac)p.brand else p.muted){action("flac","")}
                    }
                }
            }
            }
            if(!curated&&data.total==0)item("empty"){LibraryText(data.empty.ifEmpty{"Nada nesta seleção."},p.muted,13,modifier=Modifier.padding(vertical=20.dp))}
            if(data.filter=="albums"&&data.items[0]?.kind=="album"){
                items((data.total+1)/2,key={data.items[it*2]?.key?:"album-pending:${data.generation}:$it"}){pairIndex->
                    Row(Modifier.fillMaxWidth().padding(bottom=18.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        for(index in pairIndex*2..pairIndex*2+1){if(index<data.total){val tile=data.items[index]
                            LaunchedEffect(data.generation,index){request(index)}
                            Box(Modifier.weight(1f)){if(tile!=null)AlbumTile(tile,p,load,action)else Placeholder(p)}
                        }else Spacer(Modifier.weight(1f))}
                    }
                }
            }else items(data.total,key={data.items[it]?.key?:"pending:${data.generation}:$it"},contentType={data.items[it]?.kind?:"pending"}){index->
                LaunchedEffect(data.generation,index){request(index);request(index+12)}
                val tile=data.items[index]
                if(tile==null)Placeholder(p)
                else key(tile.key){when(tile.kind){
                    "playlist"->PlaylistTile(tile,p,load,action,Modifier.padding(bottom=8.dp))
                    "folder"->FolderTile(tile,p,load,action)
                    else->LibraryRow(tile,p,load,action)
                }}
            }
        }
    }
    }
    }
}
/** Dedicated approved presentations; actions still resolve to the existing controller. */
@Composable private fun CuratedHeader(data:LibraryPresentation,p:LibraryColors,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit){
    val playlist=data.detail
    var searching by remember(data.filter,playlist?.title){mutableStateOf(data.query.isNotEmpty())}
    var options by remember{mutableStateOf(false)}
    var sorting by remember{mutableStateOf(false)}
    fun control(key:String)=data.controls.firstOrNull{it.key==key}
    fun click(key:String){control(key)?.let{action("click",it.action)}}
    Column(Modifier.fillMaxWidth()){
        if(playlist!=null){
            Row(Modifier.fillMaxWidth().height(48.dp),verticalAlignment=Alignment.CenterVertically){
                LibraryIconButton("back","Voltar às playlists",p.muted){click("playlist-back")}
                Box(Modifier.weight(1f),contentAlignment=Alignment.Center){LibraryText("PLAYLIST",p.muted,13,spaced=true)}
                LibraryIconButton("search","Buscar nesta playlist",p.muted){searching=!searching}
            }
        }else{
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                LibraryIconButton("back","Voltar à Biblioteca",p.muted){action("click",data.back)}
                Column(Modifier.weight(1f).padding(start=4.dp)){
                    LibraryText("Suas\nfavoritas",p.text,29,true)
                    BasicText(data.summary,style=TextStyle(color=p.muted,fontSize=13.sp,lineHeight=20.sp),modifier=Modifier.padding(top=8.dp))
                }
                LibraryIconButton("search","Buscar nas favoritas",p.text,p.surface){searching=!searching}
                LibraryIconButton("sort","Ordenar favoritas",p.text,p.surface){sorting=true}
                LibraryIconButton("dots","Mais opções das favoritas",p.text){options=true}
            }
        }
        if(searching){
            var query by remember(data.query){mutableStateOf(data.query)}
            val focus=remember{FocusRequester()}
            LaunchedEffect(Unit){focus.requestFocus()}
            LaunchedEffect(query){if(query!=data.query){delay(180);action("query",query)}}
            Row(Modifier.padding(top=12.dp),verticalAlignment=Alignment.CenterVertically){
                BasicTextField(query,{query=it},Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(p.surface).padding(14.dp).focusRequester(focus).semantics{contentDescription=if(playlist!=null)"Buscar nesta playlist" else "Buscar nas favoritas"},textStyle=TextStyle(color=p.text,fontSize=15.sp),singleLine=true,cursorBrush=SolidColor(p.brand))
                LibraryIconButton("close","Fechar busca",p.muted){query="";action("query","");searching=false}
            }
        }
        if(playlist!=null){
            Spacer(Modifier.height(24.dp))
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){LibraryMosaic(playlist.art,load,p,Modifier.fillMaxWidth(.57f).aspectRatio(1f),24)}
            Spacer(Modifier.height(22.dp))
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){LibraryText("FEITA POR VOCÊ",p.muted,10,spaced=true)}
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){LibraryText(playlist.title,p.text,30,true)}
            Spacer(Modifier.height(14.dp))
            val summary=playlist.subtitle.split(" · ")
            summary.forEachIndexed{i,line->Box(Modifier.fillMaxWidth().padding(bottom=if(i==0)12.dp else 0.dp),contentAlignment=Alignment.Center){LibraryText(line,p.muted,if(i==0)15 else 11)}}
        }
        Row(Modifier.fillMaxWidth().padding(top=if(playlist!=null)26.dp else 22.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            CuratedPill("Tocar tudo",p,true,Modifier.weight(1f)){click(if(playlist!=null)"playlist-play" else "all")}
            CuratedPill("Aleatório",p,false,Modifier.weight(1f)){click(if(playlist!=null)"playlist-shuffle" else "shuffle")}
        }
        if(playlist!=null){
            Row(Modifier.fillMaxWidth().padding(top=14.dp,bottom=44.dp),horizontalArrangement=Arrangement.spacedBy(16.dp,Alignment.CenterHorizontally)){
                CuratedPill("Editar",p,false,Modifier,"edit",true){click("edit-playlist")}
                CuratedPill(control("playlist-pin")?.label?:"Fixar no início",p,false,Modifier,"heart",true){click("playlist-pin")}
            }
        }else if(data.total==0){
            Column(Modifier.fillMaxWidth().padding(top=48.dp,bottom=70.dp),horizontalAlignment=Alignment.CenterHorizontally){
                LibraryGlyph("all",p.muted,Modifier.size(38.dp));Spacer(Modifier.height(22.dp))
                LibraryText(if(data.query.isEmpty())"Guarde suas boas descobertas." else "Nada por aqui… ainda.",p.text,15)
                Spacer(Modifier.height(12.dp))
                BasicText(data.empty,style=TextStyle(color=p.muted,fontSize=12.sp),modifier=Modifier.fillMaxWidth(),maxLines=3)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surface).clickable{click("drop-zone")}.padding(20.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                LibraryGlyph("upload",p.muted,Modifier.size(24.dp))
                Column{LibraryText("Seu som. Seu espaço.",p.muted,14);Spacer(Modifier.height(8.dp));LibraryText("Escolha vários arquivos originais pelo Android",p.muted,11)}
            }
        }else Spacer(Modifier.height(20.dp))
    }
    if(sorting||options)Dialog(onDismissRequest={sorting=false;options=false}){
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.surface).padding(20.dp)){
            LibraryText(if(sorting)"Ordenar favoritas" else "Mais opções",p.text,20,true)
            if(sorting)listOf("recent" to "Mais recentes","title" to "Título A–Z","artist" to "Artista A–Z").forEach{(key,label)->LibraryButton(label,if(key==data.sort)p.brand else p.text){action("sort",key);sorting=false}}
            else{
                LibraryButton(if(data.flac)"✓ Somente FLAC" else "Somente FLAC",p.text){action("flac","");options=false}
                LibraryButton("Adicionar músicas",p.text){click("drop-zone");options=false}
            }
            LibraryButton("Fechar",p.muted){sorting=false;options=false}
        }
    }
}
@Composable private fun CuratedPill(label:String,p:LibraryColors,primary:Boolean,modifier:Modifier,icon:String="",muted:Boolean=false,click:()->Unit){
    Box(modifier.heightIn(min=48.dp).clip(CircleShape).background(if(primary)p.brand else p.surface).border(1.dp,if(primary)p.brand else p.border,CircleShape).clickable(role=Role.Button,onClick=click).padding(horizontal=22.dp,vertical=12.dp),contentAlignment=Alignment.Center){Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        val ink=if(primary)p.bg else if(muted)p.muted else p.text
        if(icon.isNotEmpty())LibraryGlyph(icon,ink,Modifier.size(20.dp))
        LibraryText(label,ink,if(muted)14 else 16,medium=!muted)
    }}
}
@Composable private fun LibraryPill(label:String,icon:String,primary:Boolean,p:LibraryColors,modifier:Modifier,enabled:Boolean,click:()->Unit){
    val ink=if(primary)p.bg else p.text
    Box(modifier.height(48.dp).clip(CircleShape).background(if(primary)p.text else p.bg).border(1.dp,if(primary)p.text else p.border,CircleShape).clickable(enabled=enabled,role=Role.Button,onClick=click).graphicsLayer{alpha=if(enabled)1f else .45f},contentAlignment=Alignment.Center){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){LibraryGlyph(icon,ink,Modifier.size(18.dp));LibraryText(label,ink,16,medium=true)}
    }
}
@Composable private fun Placeholder(p:LibraryColors){Box(Modifier.fillMaxWidth().height(58.dp).padding(vertical=8.dp).background(p.surface,RoundedCornerShape(12.dp)))}
@Composable private fun ShelfHeading(title:String,link:String,p:LibraryColors,click:()->Unit){
    Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=4.dp).heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){LibraryText(title,p.muted,11,spaced=true,medium=true);LibraryButton(link,p.brand,click)}
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun FolderTile(tile:LibraryTile,p:LibraryColors,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit){
    val fill=if(tile.playing)p.playing else p.surface;val border=if(tile.playing)p.brand else p.border
    Box(Modifier.fillMaxWidth().padding(top=8.dp,bottom=8.dp).semantics{stateDescription=if(tile.playing)"Em reprodução" else "Pasta"}){
        Box(Modifier.offset(y=(-8).dp).size(58.dp,10.dp).background(fill,RoundedCornerShape(topStart=10.dp,topEnd=10.dp)).border(1.dp,border,RoundedCornerShape(topStart=10.dp,topEnd=10.dp)))
        Row(Modifier.fillMaxWidth().heightIn(min=116.dp).clip(RoundedCornerShape(4.dp,18.dp,18.dp,18.dp)).background(fill).border(1.dp,border,RoundedCornerShape(4.dp,18.dp,18.dp,18.dp)).combinedClickable(role=Role.Button,onClick={action("click",tile.open)},onLongClick=tile.menu.takeIf{it.isNotEmpty()}?.let{{action("click",it)}}).padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
            LibraryMosaic(tile.art,load,p,Modifier.size(68.dp))
            Column(Modifier.weight(1f).padding(top=20.dp)){
                if(tile.count.isNotEmpty())LibraryText(tile.count,p.text,28,true)
                LibraryText(tile.title,p.text,12);LibraryText(tile.subtitle,p.muted,10)
            }
        }
        Row(Modifier.align(Alignment.TopEnd)){
            if(tile.star.isNotEmpty())LibraryIconButton("star","Desfavoritar pasta ${tile.title}",p.brand){action("click",tile.star)}
            if(tile.menu.isNotEmpty())LibraryIconButton("more","Opções da pasta ${tile.title}",p.muted){action("click",tile.menu)}
        }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun PlaylistTile(tile:LibraryTile,p:LibraryColors,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit,modifier:Modifier=Modifier){
    Row(modifier.fillMaxWidth().heightIn(min=64.dp).clip(RoundedCornerShape(18.dp)).background(if(tile.playing)p.playing else p.surface).border(1.dp,if(tile.playing)p.brand else p.border,RoundedCornerShape(18.dp)).semantics{stateDescription=if(tile.playing)"Em reprodução" else "Playlist"}.padding(horizontal=6.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
        Row(Modifier.weight(1f).combinedClickable(role=Role.Button,onClick={action("click",tile.open)},onLongClick=tile.menu.takeIf{it.isNotEmpty()}?.let{{action("click",it)}}),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            LibraryMosaic(tile.art,load,p,Modifier.size(48.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){if(tile.favorite)LibraryGlyph("star",p.brand,Modifier.size(15.dp));LibraryText(tile.title,p.text,15,true)}
                LibraryText(tile.subtitle,p.muted,11)
            }
        }
        if(tile.play.isNotEmpty())Box{
            if(!tile.disabled)LibraryIconButton("play","Tocar ${tile.title}",p.text,p.active){action("click",tile.play)}
            else Box(Modifier.size(44.dp),contentAlignment=Alignment.Center){LibraryGlyph("play",p.muted.copy(alpha=.4f),Modifier.size(20.dp))}
        }
        if(tile.star.isNotEmpty())LibraryIconButton("star",if(tile.favorite)"Desfavoritar ${tile.title}" else "Favoritar ${tile.title}",if(tile.favorite)p.brand else p.muted){action("click",tile.star)}
        if(tile.menu.isNotEmpty())LibraryIconButton("more","Editar ${tile.title}",p.muted){action("click",tile.menu)}
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun PinTile(tile:LibraryTile,p:LibraryColors,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit){
    val shape=RoundedCornerShape(22.dp)
    Row(Modifier.fillMaxWidth().heightIn(min=76.dp).clip(shape).then(if(tile.empty)Modifier.drawBehind{drawRoundRect(p.border,cornerRadius=androidx.compose.ui.geometry.CornerRadius(22.dp.toPx()),style=Stroke(1.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(),2.dp.toPx()))))}else Modifier.background(p.surface)).combinedClickable(role=Role.Button,onClick={action("click",tile.open)},onLongClick={action("click",tile.menu)}).padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
        if(tile.empty)Box(Modifier.size(32.dp).background(p.surface2,CircleShape),contentAlignment=Alignment.Center){LibraryGlyph("plus",p.text,Modifier.size(18.dp))}
        else LibraryMosaic(tile.art,load,p,Modifier.size(40.dp))
        Column(Modifier.weight(1f)){LibraryText(tile.label.uppercase(),p.muted,10,spaced=true);LibraryText(tile.title,p.text,15,true)}
    }
}
@Composable private fun AlbumTile(tile:LibraryTile,p:LibraryColors,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit){
    Column(Modifier.fillMaxWidth().clickable(role=Role.Button){action("click",tile.open)},verticalArrangement=Arrangement.spacedBy(6.dp)){
        LibraryMosaic(tile.art,load,p,Modifier.fillMaxWidth().aspectRatio(1f))
        LibraryText(tile.title,p.text,14,true);LibraryText(tile.subtitle,p.muted,12)
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun LibraryRow(tile:LibraryTile,p:LibraryColors,load:suspend(String)->ImageBitmap?,action:(String,String)->Unit){
    var videoMenu by remember(tile.key){mutableStateOf(false)}
    if(videoMenu)Dialog(onDismissRequest={videoMenu=false}){
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surface).padding(20.dp)){
            LibraryText(tile.title,p.text,20,true)
            LibraryButton("Tirar do Onda — manter arquivo",p.text){videoMenu=false;action("video-remove",tile.id)}
            LibraryButton("Fechar",p.muted){videoMenu=false}
        }
    }
    val track=tile.kind=="track";val open=if(track)"track" else if(tile.kind=="video")"video" else "click";val id=if(track||tile.kind=="video")tile.id else tile.open
    Row(Modifier.fillMaxWidth().heightIn(min=if(tile.kind=="artist")64.dp else 58.dp).combinedClickable(role=Role.Button,onClick={action(open,id)},onLongClick=if(track){{action("track-menu",tile.id)}}else null),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        LibraryMosaic(tile.art,load,p,Modifier.size(if(tile.kind=="artist")48.dp else 44.dp).clip(if(tile.kind=="artist")CircleShape else RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f)){LibraryText(tile.title,if(tile.playing)p.brand else p.text,14,true);LibraryText(tile.subtitle,p.muted,11)}
        if(track){LibraryIconButton("heart",if(tile.favorite)"Remover das favoritas ${tile.title}" else "Favoritar ${tile.title}",if(tile.favorite)p.brand else p.muted){action("favorite",tile.id)};LibraryIconButton("more","Opções de ${tile.title}",p.muted){action("track-menu",tile.id)}}
        else if(tile.menu=="video-remove")LibraryIconButton("more","Opções de ${tile.title}",p.muted){videoMenu=true}
        else LibraryGlyph(if(tile.kind=="video")"play" else "forward",p.muted,Modifier.size(20.dp))
    }
}
@Composable private fun LibraryMosaic(uris:List<String>,load:suspend(String)->ImageBitmap?,p:LibraryColors,modifier:Modifier,radius:Int=8){
    Box(modifier.clip(RoundedCornerShape(radius.dp)).background(p.surface2)){
        if(uris.isEmpty())LibraryGlyph("all",p.muted,Modifier.align(Alignment.Center).size(22.dp))
        else if(uris.size==1)LibraryImage(uris[0],load,Modifier.fillMaxSize())
        else Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(2.dp)){
            for(row in 0..1)Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(2.dp)){for(col in 0..1)LibraryImage(uris[(row*2+col)%uris.size],load,Modifier.weight(1f).fillMaxHeight())}
        }
    }
}
@Composable private fun LibraryImage(uri:String,load:suspend(String)->ImageBitmap?,modifier:Modifier){
    key(uri){val bitmap by produceState<ImageBitmap?>(null,uri){value=load(uri)};bitmap?.let{Image(it,null,modifier,contentScale=ContentScale.Crop)}?:Box(modifier)}
}
@Composable private fun LibraryGlyph(kind:String,ink:Color,modifier:Modifier){
    Canvas(modifier){val w=size.width;val h=size.height;val s=1.5.dp.toPx()
        fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(ink,Offset(x*w,y*h),Offset(a*w,b*h),s,StrokeCap.Round)
        when(kind){
            "search"->{drawCircle(ink,w*.31f,Offset(w*.43f,h*.43f),style=Stroke(s));line(.66f,.66f,.9f,.9f)}
            "albums"->{drawCircle(ink,w*.42f,center,style=Stroke(s));drawCircle(ink,w*.13f,center,style=Stroke(s))}
            "artists"->{drawArc(ink,180f,180f,false,Offset(w*.12f,h*.1f),androidx.compose.ui.geometry.Size(w*.76f,h*.76f),style=Stroke(s));drawRoundRect(ink,Offset(w*.1f,h*.45f),androidx.compose.ui.geometry.Size(w*.2f,h*.43f),androidx.compose.ui.geometry.CornerRadius(w*.08f),style=Stroke(s));drawRoundRect(ink,Offset(w*.7f,h*.45f),androidx.compose.ui.geometry.Size(w*.2f,h*.43f),androidx.compose.ui.geometry.CornerRadius(w*.08f),style=Stroke(s))}
            "playlists"->{line(.1f,.2f,.75f,.2f);line(.1f,.43f,.75f,.43f);line(.1f,.66f,.5f,.66f);line(.74f,.6f,.74f,.94f);line(.58f,.77f,.9f,.77f)}
            "videos"->{drawRoundRect(ink,Offset(w*.08f,h*.24f),androidx.compose.ui.geometry.Size(w*.58f,h*.53f),androidx.compose.ui.geometry.CornerRadius(w*.08f),style=Stroke(s));drawPath(Path().apply{moveTo(w*.66f,h*.4f);lineTo(w*.92f,h*.25f);lineTo(w*.92f,h*.75f);lineTo(w*.66f,h*.6f)},ink,style=Stroke(s))}
            "heart","favorites"->{drawPath(Path().apply{moveTo(w*.5f,h*.87f);cubicTo(-w*.2f,h*.4f,w*.08f,-h*.04f,w*.5f,h*.26f);cubicTo(w*.92f,-h*.04f,w*1.2f,h*.4f,w*.5f,h*.87f)},ink,style=Stroke(s))}
            "star"->{val path=Path();for(i in 0..9){val a=Math.PI*(i/5.0-.5);val r=if(i%2==0).47f else .21f;val x=w*(.5f+r*kotlin.math.cos(a).toFloat());val y=h*(.5f+r*kotlin.math.sin(a).toFloat());if(i==0)path.moveTo(x,y)else path.lineTo(x,y)};path.close();drawPath(path,ink)}
            "plus"->{line(.15f,.5f,.85f,.5f);line(.5f,.15f,.5f,.85f)}
            "edit"->{drawPath(Path().apply{moveTo(w*.15f,h*.68f);lineTo(w*.68f,h*.15f);lineTo(w*.85f,h*.32f);lineTo(w*.32f,h*.85f);lineTo(w*.15f,h*.85f);close()},ink,style=Stroke(s));line(.58f,.25f,.75f,.42f)}
            "sort"->{line(.3f,.1f,.3f,.9f);line(.1f,.3f,.3f,.1f);line(.5f,.3f,.3f,.1f);line(.7f,.1f,.7f,.9f);line(.5f,.7f,.7f,.9f);line(.9f,.7f,.7f,.9f)}
            "close"->{line(.2f,.2f,.8f,.8f);line(.8f,.2f,.2f,.8f)}
            "upload"->{line(.5f,.7f,.5f,.1f);line(.25f,.35f,.5f,.1f);line(.75f,.35f,.5f,.1f);line(.1f,.65f,.1f,.9f);line(.1f,.9f,.9f,.9f);line(.9f,.9f,.9f,.65f)}
            "dots"->for(i in 0..2)drawCircle(ink,s,Offset(w*(.2f+i*.3f),h*.5f))
            "more"->for(i in 0..2)drawCircle(ink,s,Offset(w*.5f,h*(.25f+i*.25f)))
            "play"->drawPath(Path().apply{moveTo(w*.3f,h*.15f);lineTo(w*.85f,h*.5f);lineTo(w*.3f,h*.85f);close()},ink)
            "shuffle"->{line(.08f,.18f,.85f,.82f);line(.08f,.82f,.85f,.18f);line(.64f,.18f,.85f,.18f);line(.85f,.18f,.85f,.4f);line(.64f,.82f,.85f,.82f);line(.85f,.82f,.85f,.6f)}
            "back"->{line(.8f,.5f,.2f,.5f);line(.2f,.5f,.5f,.2f);line(.2f,.5f,.5f,.8f)}
            "forward"->{line(.25f,.15f,.65f,.5f);line(.65f,.5f,.25f,.85f)}
            else->{line(.35f,.72f,.35f,.22f);line(.35f,.22f,.86f,.1f);line(.86f,.1f,.86f,.65f);drawOval(ink,Offset(w*.04f,h*.65f),androidx.compose.ui.geometry.Size(w*.31f,h*.22f),style=Stroke(s));drawOval(ink,Offset(w*.55f,h*.58f),androidx.compose.ui.geometry.Size(w*.31f,h*.22f),style=Stroke(s))}
        }
    }
}
