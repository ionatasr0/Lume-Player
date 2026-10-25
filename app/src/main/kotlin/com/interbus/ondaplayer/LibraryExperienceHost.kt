package com.interbus.ondaplayer

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.webkit.WebView
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** Compose owns new UI; the WebView keeps its navigation/mini-player and existing playlist editor. */
internal class LibraryExperienceHost(private val activity: ComponentActivity,private val root: FrameLayout,private val web: WebView,private val events: Events) {
    fun interface Events { fun send(event: JSONObject) }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val modes=LibraryModeStore(activity)
    private var model by mutableStateOf(JSONObject())
    private var theme="dark"
    private var dialog: ComponentDialog?=null
    private var task: Job?=null
    private var signal: CancellationSignal?=null
    private var status by mutableStateOf("")
    private var favorite by mutableStateOf(false)
    private var sharing by mutableStateOf(false)
    private var shareFiles by mutableStateOf(emptyList<ShareAudio>())
    private var sentBatches by mutableStateOf(setOf<Int>())
    private val host=OndaComposeExperiment.createHostView(activity,R.id.onda_library_overview).apply {
        visibility=View.GONE
        setContent { Overview(model,theme,{action,payload->emit(action,payload)},::folder) }
    }
    init { root.addView(host,FrameLayout.LayoutParams(1,1)) }
    private fun emit(action: String,item: JSONObject=JSONObject()) { events.send(JSONObject().put("type",action).put("item",item)) }
    fun overview(json: String) {
        val data=JSONObject(json);theme=OndaTheme.clean(data.optString("theme"));model=data
        if(!data.optBoolean("visible")){host.visibility=View.GONE;return}
        val rect=data.getJSONObject("rect");val scale=web.width.toFloat()/data.optDouble("viewport",web.width.toDouble()).toFloat().coerceAtLeast(1f)
        val width=(rect.optDouble("width")*scale).toInt().coerceAtLeast(1);val height=(rect.optDouble("height")*scale).toInt().coerceAtLeast(1)
        host.layoutParams=FrameLayout.LayoutParams(width,height).apply { leftMargin=(rect.optDouble("left")*scale).toInt().coerceAtLeast(0);topMargin=(rect.optDouble("top")*scale).toInt().coerceAtLeast(0) }
        host.visibility=View.VISIBLE
    }
    fun mode(theme: String) {
        this.theme=OndaTheme.clean(theme);val previous=modes.mode()
        show {
            Title("Sua biblioteca")
            Copy(if(previous.isEmpty())"Como você quer incluir suas músicas? As permissões continuam sob seu controle." else "Trocar de modo mantém músicas, playlists, favoritos e arquivos. No modo manual, só novas seleções entram na biblioteca.")
            var selection by remember { mutableStateOf(previous) }
            Action("Adicionar todos os arquivos de áudio automaticamente",selection=="automatic",choice=true){selection="automatic"}
            Copy("Todos os áudios indexados e acessíveis no aparelho e cartão SD, incluindo gravações e áudios de mensagens. Use À sua escolha para limitar. O Android pode pedir acesso.")
            Action("À sua escolha",selection=="manual",choice=true){selection="manual"}
            Copy("Escolha músicas e pastas. Ouça pelo Explorer sem adicionar nada. Favoritar uma pasta não importa seus áudios.")
            var selections by remember { mutableStateOf(emptyList<JSONObject>()) }
            LaunchedEffect(Unit){selections=withContext(Dispatchers.IO){LibrarySelectionStore(activity).locations()}}
            if(selections.isNotEmpty()) {
                Copy("Pastas acompanhadas. Remover da seleção interrompe novas inclusões; músicas e arquivos existentes são mantidos.")
                for(location in selections)Action("Remover da seleção: "+location.optString("path",location.optString("documentId","Pasta"))){
                    scope.launch {withContext(Dispatchers.IO){LibrarySelectionStore(activity).remove(location)};selections=selections.filter {it!==location};emit("deselectFolder",JSONObject().put("location",location))}
                }
            }
            Action("Escolher músicas ou pastas"){dialog?.dismiss();emit("explorer")}
            Action("Confirmar escolha",enabled=selection.isNotEmpty()){
                val chosen=selection
                scope.launch {
                    try { withContext(Dispatchers.IO){modes.choose(chosen)};dialog?.dismiss();emit("mode",JSONObject().put("mode",chosen)) }
                    catch(_: Exception){status="Não foi possível salvar a escolha. Tente novamente."}
                }
            }
        }
    }
    fun folder(raw: String,theme: String) {this.theme=OndaTheme.clean(theme);folder(JSONObject(raw))}
    private fun folder(item: JSONObject) {
        shareFiles=emptyList();sentBatches=emptySet();sharing=false;status="";favorite=false
        scope.launch {
            favorite=withContext(Dispatchers.IO) {
                withExplorerRepository(activity) { repository ->
                    repository.saved().objects().any { saved ->
                        ExplorerRepository.key(saved.getJSONObject("location"))==ExplorerRepository.key(item.getJSONObject("location"))
                    }
                }
            }
        }
        show {
            Title(FolderPresentation.name(activity,item))
            var rename by remember { mutableStateOf(false) };var value by remember { mutableStateOf(FolderPresentation.name(activity,item)) }
            if(rename){
                Copy("Nome exibido apenas no Onda. O nome e os arquivos no dispositivo serão mantidos.")
                val colors=OndaPalette.forTheme(theme)
                BasicTextField(value,{value=it.take(80)},Modifier.fillMaxWidth().border(1.dp,Color(colors.border),RoundedCornerShape(12.dp)).padding(14.dp).semantics { contentDescription="Nome da pasta no Onda" },textStyle=TextStyle(Color(colors.text),fontSize=16.sp),singleLine=true)
                Action("Salvar nome",enabled=value.isNotBlank()) { work {
                    FolderPresentation.rename(activity,item,value)
                    withExplorerRepository(activity) { repo->val saved=repo.saved().objects().find { ExplorerRepository.key(it.getJSONObject("location"))==ExplorerRepository.key(item.getJSONObject("location")) };if(saved!=null)repo.change("save",saved.put("name",value)) }
                    withContext(Dispatchers.Main){dialog?.dismiss();emit("folders",item.put("name",value))}
                } }
                Copy("Renomeação física de pastas não está disponível neste fluxo. Para editar um arquivo de música, use Informações / Editar na faixa.")
            }else{
                Action("Abrir pasta"){dialog?.dismiss();emit("folder",item)}
                Action("Editar pasta"){rename=true}
                Action(if(favorite)"Remover dos favoritos" else "Favoritar pasta"){ work {
                    withExplorerRepository(activity) { repo->val exists=repo.saved().objects().any { ExplorerRepository.key(it.getJSONObject("location"))==ExplorerRepository.key(item.getJSONObject("location")) };repo.change(if(exists)"remove" else "save",item) }
                    withContext(Dispatchers.Main){dialog?.dismiss();emit("folders",item)}
                } }
                Action("Adicionar músicas desta pasta"){dialog?.dismiss();emit("includeFolder",item)}
                Action("Compartilhar arquivos da pasta",enabled=!sharing){prepareShare(item)}
                Copy("Compartilha somente os áudios diretamente nesta pasta, sem subpastas. O destino pode limitar a quantidade ou os formatos.")
                Action("Adicionar à tela inicial do Android"){dialog?.dismiss();emit("shortcut",item)}
                if(sharing)Action("Cancelar preparação"){task?.cancel();signal?.cancel();sharing=false;status="Preparação cancelada. Nenhum arquivo foi alterado."}
                if(shareFiles.isNotEmpty()) {
                    Copy("${shareFiles.size} áudios. Compartilhe cada lote abaixo; abrir o seletor não confirma o recebimento pelo destino.")
                    shareFiles.chunked(AudioShareIntents.BATCH).forEachIndexed { index,files ->
                        Action("${if(index in sentBatches)"Reabrir" else "Compartilhar"} lote ${index+1} (${files.size} arquivos)"){scope.launch {
                            try { val intent=withContext(Dispatchers.IO){AudioShareIntents.build(activity,files)};activity.startActivity(intent);sentBatches=sentBatches+index }
                            catch(_: Exception){status="Não foi possível abrir o compartilhamento. Confira o acesso e os aplicativos disponíveis."}
                        }}
                    }
                }
            }
        }
    }
    fun information(raw: String,theme: String) {
        this.theme=OndaTheme.clean(theme)
        val track=JSONObject(raw);val info=TrackInfo.from(track)
        show {
            Title("Informações da faixa")
            val rows=listOf("Título" to info.titleOr("Não informado"),"Artista" to info.artistOr("Não informado"),"Álbum" to info.albumOr("Não informado"),"Duração" to (if(info.durationMs>0)info.durationLabel() else "Não informada"),"Formato" to (info.format ?: "Não informado"),"Taxa de amostragem" to AudioText.khz(info.sampleRate).ifEmpty { "Não informada" },"Profundidade de bits" to (if(info.bitDepth>0)"${info.bitDepth} bits" else "Não informada"),"Arquivo" to (info.fileName ?: "Não informado"),"Localização / URI" to track.optJSONObject("nativeSource")?.optString("uri").orEmpty().ifEmpty { "Não disponível" })
            for((label,value) in rows){Copy(label);BasicText(value,style=TextStyle(Color(OndaPalette.forTheme(this.theme).text),fontSize=15.sp))}
            Copy(if(track.optBoolean("formatVerified"))"Formato técnico verificado pelo leitor do arquivo." else "Somente dados disponíveis; valores técnicos ausentes não são estimados.")
            if(!track.optBoolean("demo")&&!track.optBoolean("external"))Action("Editar informações / arquivo"){dialog?.dismiss();emit("editTrack",JSONObject().put("id",info.id))}
        }
    }
    private fun prepareShare(item: JSONObject) {
        sharing=true;status="Preparando áudios…";task?.cancel();signal=CancellationSignal()
        task=scope.launch {
            try { shareFiles=withContext(Dispatchers.IO){FolderAudioReader(activity).read(item,signal!!){ count->scope.launch { status="$count áudios encontrados…" } }};status=if(shareFiles.isEmpty())"Nenhum áudio acessível nesta pasta." else "Escolha um lote para abrir o compartilhamento." }
            catch(_: CancellationException){status="Preparação cancelada."}
            catch(e: Exception){status=e.message ?: "Não foi possível ler a pasta. Confira a permissão."}
            finally{sharing=false}
        }
    }
    private fun work(block: suspend ()->Unit) {scope.launch {try{withContext(Dispatchers.IO){block()}}catch(e: Exception){status=e.message ?: "A operação não pôde ser concluída."}}}
    private fun show(content: @Composable ()->Unit) {
        dialog?.dismiss();status=""
        val window=ComponentDialog(activity);dialog=window
        val view=OndaComposeExperiment.createHostView(activity,R.id.onda_library_dialog)
        window.setContentView(view)
        view.setContent {
            val p=OndaPalette.forTheme(theme)
            Column(Modifier.fillMaxWidth().heightIn(max=620.dp).background(Color(p.surface),RoundedCornerShape(24.dp)).verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                content();if(status.isNotEmpty())Copy(status);Action("Fechar"){window.dismiss()}
            }
        }
        window.setOnDismissListener { task?.cancel();signal?.cancel();shareFiles=emptyList();sentBatches=emptySet() }
        window.show();window.window?.setBackgroundDrawableResource(android.R.color.transparent)
        window.window?.setLayout((activity.resources.displayMetrics.widthPixels*.94f).toInt(),ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    @Composable private fun Title(text: String){BasicText(text,Modifier.semantics { heading() },style=TextStyle(Color(OndaPalette.forTheme(theme).text),fontSize=22.sp,fontWeight=FontWeight.Bold))}
    @Composable private fun Copy(text: String){BasicText(text,style=TextStyle(Color(OndaPalette.forTheme(theme).text2),fontSize=14.sp))}
    @Composable private fun Action(text: String,selected: Boolean=false,enabled: Boolean=true,choice: Boolean=false,onClick: ()->Unit) {
        val p=OndaPalette.forTheme(theme)
        Box(Modifier.fillMaxWidth().heightIn(min=48.dp).background(Color(if(selected)p.surface3 else p.surface2),RoundedCornerShape(12.dp)).semantics {if(choice)this.selected=selected}.clickable(enabled=enabled,role=if(choice)Role.RadioButton else Role.Button,onClick=onClick).padding(12.dp)) {
            BasicText(text,style=TextStyle(Color(if(enabled)p.text else p.text3),fontSize=15.sp,fontWeight=FontWeight.Medium))
        }
    }
    fun close(){dialog?.dismiss();scope.cancel();host.disposeComposition();root.removeView(host)}
}

internal fun JSONArray.objects(): List<JSONObject> =(0 until length()).mapNotNull { optJSONObject(it) }

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun Overview(model: JSONObject,theme: String,onAction: (String,JSONObject)->Unit,onFolderMenu: (JSONObject)->Unit) {
    val palette=OndaPalette.forTheme(theme);val text=TextStyle(Color(palette.text),fontSize=16.sp)
    val folders=model.optJSONArray("folders")?.objects().orEmpty();val playlists=model.optJSONArray("playlists")?.objects().orEmpty()
    @Composable fun Heading(label: String){BasicText(label,Modifier.padding(top=14.dp,bottom=8.dp).semantics { heading() },style=text.copy(fontSize=19.sp,fontWeight=FontWeight.SemiBold))}
    @Composable fun Button(label: String,action: ()->Unit){Box(Modifier.fillMaxWidth().heightIn(min=50.dp).clickable(role=Role.Button,onClick=action).padding(12.dp)){BasicText(label,style=text)}}
    LazyColumn(Modifier.fillMaxSize().background(Color(palette.background)).padding(horizontal=4.dp),contentPadding=PaddingValues(bottom=16.dp)) {
        item("folders-title"){Heading("Pastas favoritas")}
        item("folders"){
            if(folders.isEmpty())Button("Adicionar uma pasta favorita"){onAction("explorer",JSONObject())}
            else LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp)) {items(folders,key={ExplorerRepository.key(it.getJSONObject("location"))}) { item->
                Column(Modifier.width(158.dp).heightIn(min=116.dp).background(Color(palette.surface),RoundedCornerShape(22.dp)).border(1.dp,Color(palette.border),RoundedCornerShape(22.dp)).combinedClickable(role=Role.Button,onClick={onAction("folder",item)},onLongClick={onFolderMenu(item)},onLongClickLabel="Opções da pasta").padding(16.dp)){
                    Canvas(Modifier.size(30.dp)){val color=Color(palette.brand);drawRoundRect(color,cornerRadius=androidx.compose.ui.geometry.CornerRadius(3f),topLeft=androidx.compose.ui.geometry.Offset(0f,size.height*.25f),size=androidx.compose.ui.geometry.Size(size.width,size.height*.65f));drawRect(color,topLeft=androidx.compose.ui.geometry.Offset(0f,size.height*.12f),size=androidx.compose.ui.geometry.Size(size.width*.42f,size.height*.22f))}
                    Spacer(Modifier.height(12.dp));BasicText(item.optString("name","Pasta"),maxLines=2,style=text.copy(fontWeight=FontWeight.Medium))
                    BasicText("Abrir pasta",style=text.copy(fontSize=12.sp,color=Color(palette.text2)))
                }
            }}
        }
        item("playlists-title"){Heading("Playlists do usuário");Button("＋ Criar playlist"){onAction("createPlaylist",JSONObject())}}
        items(playlists,key={"playlist:"+it.getString("id")}){item->
            Row(Modifier.fillMaxWidth().heightIn(min=64.dp).background(Color(palette.surface),RoundedCornerShape(14.dp)).padding(4.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f).combinedClickable(role=Role.Button,onClick={onAction("playlist",item)},onLongClick={onAction("editPlaylist",item)},onLongClickLabel="Editar playlist").padding(12.dp)){
                    BasicText(item.getString("name"),style=text);BasicText("${item.optInt("count")} faixas",style=text.copy(fontSize=12.sp,color=Color(palette.text2)))
                }
                Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick={onAction("playPlaylist",item)}).semantics { contentDescription="Reproduzir ${item.optString("name")}" },contentAlignment=Alignment.Center){BasicText("▶",style=text)}
                Box(Modifier.size(48.dp).clickable(role=Role.Button,onClick={onAction("editPlaylist",item)}).semantics { contentDescription="Editar ${item.optString("name")}" },contentAlignment=Alignment.Center){BasicText("⋯",style=text)}
            };Spacer(Modifier.height(6.dp))
        }
        item("music-title"){Heading("Navegação musical")}
        for((label,filter) in listOf("Artistas" to "artists","Álbuns" to "albums","Favoritos" to "favorites","Todas as músicas" to "all"))item(filter){Button(label){onAction("navigate",JSONObject().put("filter",filter))}}
        item("mode"){Button("Modo da biblioteca"){onAction("modePicker",JSONObject())};Button("Adicionar músicas"){onAction("explorer",JSONObject())}}
    }
}
