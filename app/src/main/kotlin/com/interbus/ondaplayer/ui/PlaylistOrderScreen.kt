package com.interbus.ondaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.interbus.ondaplayer.data.*
import com.interbus.ondaplayer.playback.QueueEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PlaylistOrderScreen(lib: Library, user: UserData, id: Long) {
    val playlist=user.playlists.firstOrNull { it.id==id } ?: return MissingScreen()
    val nav=LocalNav.current
    val original=rememberSaveable(id) { playlist.trackIds.toLongArray() }
    var order by rememberSaveable(id) { mutableStateOf(IntArray(original.size) { it }) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope=rememberCoroutineScope()
    BackHandler { if(!saving) nav.back() }
    val entries=order.map { index ->
        val track=lib.byId[original[index]]
        index to QueueEntry("playlist_$index",original[index],track?.title ?: "Música indisponível",track?.artist ?: "Mantida na playlist",track?.albumId ?: 0L)
    }
    PlaylistOrderContent(playlist.name,entries,saving,error,
        onCancel={if(!saving)nav.back()},
        onReorder={from,to,expected ->
            if(!saving && expected==entries.map { it.second.key }) {
                order=order.toMutableList().apply { add(to,removeAt(from)) }.toIntArray()
                error=null
            }
        },
        onSave={
            if(!saving) {
                saving=true
                val ids=order.map { original[it] }
                scope.launch {
                    val result=withContext(Dispatchers.IO) { UserStore.reorderPlaylist(id,original.toList(),ids) }
                    saving=false
                    if(result==PlaylistOrderResult.Saved) nav.back() else error=when(result) {
                        PlaylistOrderResult.Stale -> "A playlist mudou enquanto você editava. Cancele e abra novamente para conferir as músicas."
                        PlaylistOrderResult.NotFound -> "Esta playlist não está mais disponível."
                        PlaylistOrderResult.StorageError -> "Não foi possível salvar. Tente novamente."
                        else -> "A sequência não é válida. Nenhuma música foi alterada."
                    }
                }
            }
        })
}

/** Uses the existing Novo Onda tokens; separate from playback and its queue. */
@Composable
internal fun PlaylistOrderContent(
    name: String, entries: List<Pair<Int,QueueEntry>>, saving: Boolean, error: String?,
    onCancel: ()->Unit, onReorder: (Int,Int,List<String>)->Unit, onSave: ()->Unit,
) {
    Column(Modifier.fillMaxSize().background(OndaColors.Bg).statusBarsPadding()
        .padding(horizontal=20.dp).padding(bottom=LocalBottomSpace.current).testTag("playlist_order")) {
        Row(Modifier.fillMaxWidth().height(64.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick=onCancel,enabled=!saving) { Text("Cancelar",style=OndaType.Button) }
            Text("Editar sequência",style=OndaType.Title,modifier=Modifier.padding(top=16.dp))
        }
        Text(name,style=OndaType.CardTitle,modifier=Modifier.padding(top=8.dp))
        Text("Segure ⠿ e arraste para mudar a ordem. A playlist só muda ao salvar.",style=OndaType.Small,modifier=Modifier.padding(vertical=12.dp))
        QueueUpcomingList(entries,Modifier.weight(1f),{}, {},showRemove=false,playable=false,
            reorderableKeys=if(saving) emptySet() else null,onReorder=onReorder)
        error?.let { Text(it,style=OndaType.Small.copy(color=OndaColors.Accent),modifier=Modifier.padding(vertical=12.dp)) }
        PillButton(if(saving) "Salvando…" else "Salvar alterações",null,onSave,
            Modifier.fillMaxWidth().testTag("playlist_order_save"),background=OndaColors.Accent,content=OndaColors.AccentInk,enabled=!saving)
    }
}
