package com.interbus.ondaplayer.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalContext
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.playback.Playback

/** Tokens scoped to the two Figma management frames; the rest of Onda keeps its theme. */
internal object ManagementColors {
    val Background=Color(0xFF050505); val Surface=Color(0xFF1C1C20); val Accent=Color(0xFFBCE86A)
    val Text=Color(0xFFEDEDEE); val Muted=Color(0xFFA7A7AF); val Danger=Color(0xFFFF9CA3)
}
private fun managementText(size: Int, bold: Boolean=false, color: Color=ManagementColors.Text)=OndaType.Small.copy(
    fontFamily=Inter,fontSize=size.sp,fontWeight=if(bold) FontWeight.Bold else FontWeight.Normal,color=color)

@Composable
internal fun ManagementFrame(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) { content() }
}
@Composable
internal fun ManagementAction(symbol: String,label: String,onClick: () -> Unit,modifier: Modifier=Modifier,color: Color=ManagementColors.Text,height: Int=47) {
    Row(modifier.fillMaxWidth().heightIn(min=height.dp).clickable(role=Role.Button,onClick=onClick).padding(horizontal=18.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(symbol,style=managementText(20,color=color),modifier=Modifier.width(39.dp))
        Text(label,style=managementText(16,color=color),modifier=Modifier.weight(1f))
    }
}
private fun shareTracks(context: Context,tracks: List<Track>) {
    if(tracks.isEmpty()) return
    val uris=ArrayList(tracks.map { it.uri })
    val intent=Intent(if(uris.size==1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type="audio/*"
        if(uris.size==1) putExtra(Intent.EXTRA_STREAM,uris[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
        clipData=ClipData.newUri(context.contentResolver,"Músicas",uris[0]).also { clip->uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent,"Compartilhar músicas")) }
        .onFailure { android.widget.Toast.makeText(context,"Não há aplicativo disponível para compartilhar",android.widget.Toast.LENGTH_LONG).show() }
}

@Composable
internal fun FolderManagementContent(folder: Folder,user: UserData,onPlay: (Boolean)->Unit,onNext:()->Unit,onQueue:()->Unit,
    onMove:()->Unit,onRename:()->Unit,onFavorite:()->Unit,onShare:()->Unit,onPin:()->Unit,onDetails:()->Unit) {
    Column(Modifier.fillMaxSize().background(ManagementColors.Background).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(top=33.dp,bottom=25.dp)) {
        Column(Modifier.fillMaxWidth().heightIn(min=280.dp).clip(RoundedCornerShape(25.dp)).background(ManagementColors.Surface)
            .border(1.dp,ManagementColors.Accent,RoundedCornerShape(25.dp)).padding(horizontal=18.dp).padding(top=20.dp,bottom=20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min=39.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(folder.name,style=managementText(28,true,Color.White),maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                Text("${folder.tracks.size}",style=managementText(32,true,Color.White))
            }
            Spacer(Modifier.height(12.dp))
            Text("${plural(folder.tracks.size,"faixa","faixas")}  ·  ${formatLong(folder.tracks.sumOf { it.durationMs })}",style=managementText(13,color=ManagementColors.Muted))
            Spacer(Modifier.height(10.dp)); Text(folder.path,style=managementText(13,color=ManagementColors.Muted),maxLines=1,overflow=TextOverflow.Ellipsis)
            Spacer(Modifier.height(25.dp)); HorizontalDivider(color=Color(0xFF333338)); Spacer(Modifier.height(14.dp))
            folder.tracks.take(3).forEachIndexed { index,track ->
                if(index>0) Spacer(Modifier.height(11.dp))
                Row(Modifier.fillMaxWidth().heightIn(min=28.dp),verticalAlignment=Alignment.CenterVertically) {
                    Cover(track.albumId,Modifier.size(28.dp),RoundedCornerShape(8.dp),track.id)
                    Spacer(Modifier.width(12.dp))
                    Text(track.title,style=managementText(13,true),maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                    Text(track.artist,style=managementText(10,color=Color(0xFFAAAAB1)),maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.width(102.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top=17.dp),horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Box(Modifier.weight(1f).height(55.dp).clip(RoundedCornerShape(18.dp)).background(ManagementColors.Accent).clickable(role=Role.Button){onPlay(false)},contentAlignment=Alignment.Center) {
                Text("▶  Tocar",style=managementText(18,true,Color(0xFF10120D)))
            }
            Box(Modifier.weight(1f).height(55.dp).clip(RoundedCornerShape(18.dp)).background(ManagementColors.Surface).clickable(role=Role.Button){onPlay(true)},contentAlignment=Alignment.Center) {
                Text("⤨  Aleatório",style=managementText(16))
            }
        }
        Column(Modifier.fillMaxWidth().padding(top=29.dp).clip(RoundedCornerShape(24.dp)).background(ManagementColors.Surface).padding(top=3.dp,bottom=26.dp)) {
            ManagementAction("☷","Tocar a seguir",onNext)
            ManagementAction("☷+","Adicionar ao fim da fila",onQueue)
            ManagementAction("⇢","Mover pasta",onMove,color=ManagementColors.Accent)
            ManagementAction("✎","Renomear pasta",onRename)
            ManagementAction("☆",if(folder.path in user.favoriteFolders) "Remover dos favoritos" else "Favoritar pasta",onFavorite)
            ManagementAction("↗","Compartilhar arquivos",onShare)
            ManagementAction("⌖",if(folder.path in user.pinnedFolders) "Desafixar da Home" else "Fixar na Home",onPin)
            ManagementAction("ⓘ","Detalhes da pasta",onDetails)
        }
    }
}

@Composable
internal fun TrackManagementContent(track: Track,favorite: Boolean,onNext:()->Unit,onQueue:()->Unit,onFavorite:()->Unit,onPlaylist:()->Unit,
    onAlbum:()->Unit,onArtist:()->Unit,onFolder:()->Unit,onShare:()->Unit,onDetails:()->Unit,onDelete:()->Unit,onMix:()->Unit,extra:List<Pair<String,()->Unit>> = emptyList(),sampleRate: Int=0) {
    Column(Modifier.fillMaxSize().background(ManagementColors.Background).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(top=39.dp,bottom=48.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=112.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1B374D)).padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
            if(track.albumId==0L) Box(Modifier.size(81.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF357EAA)),contentAlignment=Alignment.Center) {
                Text("♫",style=managementText(35,true,Color(0xFFA5D2F5)))
            } else Cover(track.albumId,Modifier.size(81.dp),RoundedCornerShape(18.dp),track.id)
            Column(Modifier.weight(1f).padding(start=13.dp).align(Alignment.Top)) {
                Text(track.title,style=managementText(19,true,Color.White),maxLines=1,overflow=TextOverflow.Ellipsis)
                Spacer(Modifier.height(7.dp))
                Text(track.artist,style=managementText(14,color=Color(0xFFD1DCE5)),maxLines=1,overflow=TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                Text(listOfNotNull(track.format,sampleRate.takeIf{it>0}?.let{"%.1f kHz".format(java.util.Locale.forLanguageTag("pt-BR"),it/1000f)},formatDuration(track.durationMs)).joinToString(" · "),style=managementText(11,color=Color(0xFFD1DCE5)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf(Triple("☷","Tocar a seguir",onNext),Triple("☷+","Fim da fila",onQueue),Triple(if(favorite) "♥" else "♡",if(favorite) "Favoritada" else "Favoritar",onFavorite)).forEach { (symbol,label,action) ->
                Column(Modifier.weight(1f).heightIn(min=83.dp).clip(RoundedCornerShape(20.dp)).background(ManagementColors.Surface).clickable(role=Role.Button,onClick=action).padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(9.dp,Alignment.CenterVertically)) {
                    Text(symbol,style=managementText(23,color=if(label=="Favoritada") ManagementColors.Accent else ManagementColors.Text))
                    Text(label,style=managementText(12,true,Color.White),maxLines=1)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top=30.dp).clip(RoundedCornerShape(25.dp)).background(ManagementColors.Surface)) {
            ManagementAction("⊞","Adicionar à playlist",onPlaylist,height=65)
            ManagementAction("◎","Ver álbum",onAlbum,height=65)
            ManagementAction("♙","Ver artista",onArtist,height=65)
            ManagementAction("▱","Abrir a pasta",onFolder,height=65)
            ManagementAction("↗","Compartilhar música",onShare,height=65)
            ManagementAction("ⓘ","Detalhes do arquivo",onDetails,height=65)
            Spacer(Modifier.height(34.dp));HorizontalDivider(Modifier.padding(horizontal=15.dp),color=Color(0xFF34343A))
            Row(Modifier.fillMaxWidth().heightIn(min=91.dp).clickable(role=Role.Button,onClick=onDelete).padding(start=18.dp,end=18.dp,top=31.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("▤",style=managementText(20,color=ManagementColors.Danger),modifier=Modifier.width(39.dp))
                Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Text("Excluir do dispositivo",style=managementText(16,color=ManagementColors.Danger))
                    Text("Exige confirmação do Android",style=managementText(11,color=Color(0xFF9C9CA4)))
                }
            }
        }
        Spacer(Modifier.height(64.dp))
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(ManagementColors.Surface)) {
            ManagementAction("∿","Criar versão no OndaMix",onMix)
            extra.forEach { (label,action)->ManagementAction("·",label,action) }
        }
    }
}

@Composable
internal fun TrackManagementDialog(track: Track,extra:List<Pair<String,()->Unit>>,onDismiss:()->Unit) {
    val nav=LocalNav.current; val context=LocalContext.current; val user by UserStore.data.collectAsState(); val files=LocalFileActions.current
    var playlist by remember { mutableStateOf(false) }
    val technical by produceState<FileDetails?>(null,track.id) { value=readDetails(context,track) }
    ManagementFrame(onDismiss) {
        TrackManagementContent(track,track.id in user.favorites,{Playback.playNext(track);onDismiss()},{Playback.addToQueue(track);onDismiss()},
            {UserStore.toggleFavorite(track.id)},{playlist=true},
            {onDismiss();nav.open(Route.AlbumR(track.albumId))},{onDismiss();nav.open(Route.ArtistR(track.artist))},
            {onDismiss();nav.open(Route.FolderR(track.folderPath))},{shareTracks(context,listOf(track))},{onDismiss();nav.showInfo(track)},
            {files.deleteTarget=track},{onDismiss();nav.open(Route.Mix(track.id))},extra.map { it.first to {it.second();onDismiss()} },sampleRate=technical?.sampleRate ?: 0)
    }
    if(playlist) PlaylistPicker(track) { playlist=false }
}

@Composable
internal fun FolderManagementDialog(folder: Folder,onDismiss:()->Unit) {
    val context=LocalContext.current; val user by UserStore.data.collectAsState();val files=LocalFileActions.current
    var details by remember { mutableStateOf(false) }
    ManagementFrame(onDismiss) {
        FolderManagementContent(folder,user,{Playback.play(folder.tracks,shuffle=it,from=folder.name);onDismiss()},
            {Playback.queueAll(folder.tracks,true);onDismiss()},{Playback.queueAll(folder.tracks,false);onDismiss()},
            {files.folderTarget=folder;files.renaming=false},{files.folderTarget=folder;files.renaming=true},
            {UserStore.toggleFolder(folder.path)},{shareTracks(context,folder.tracks)},{UserStore.togglePinnedFolder(folder.path)},{details=true})
    }
    if(details) AlertDialog(onDismissRequest={details=false},title={Text(folder.name)},text={Text("${folder.path}\n${plural(folder.tracks.size,"faixa","faixas")} · ${formatLong(folder.tracks.sumOf { it.durationMs })}\n${folder.tracks.map{it.format}.distinct().joinToString(", ")}")},confirmButton={TextButton(onClick={details=false}){Text("Fechar")}})
}
