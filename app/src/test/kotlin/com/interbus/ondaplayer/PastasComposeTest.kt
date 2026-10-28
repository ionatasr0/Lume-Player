package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

internal object PastasFixture{
 fun root(volume:String="external_primary")=JSONObject().put("name",volume).put("location",JSONObject().put("kind","media").put("volume",volume).put("path",""))
 fun song(i:Int,path:String="Music/meus forró/",volume:String="external_primary")=JSONObject().put("name","Song $i.flac").put("title","Música $i").put("artist","Artista $i").put("audio",true).put("directory",false).put("folder",path).put("duration",180).put("uri","content://media/$volume/audio/media/$i").put("location",JSONObject().put("kind","media").put("volume",volume).put("path",path).put("id",i))
 fun index():PastasIndex{val b=PastasIndexBuilder();b.media(root(),(0..31).map{song(it)}+listOf(song(40,"Music/Rock/"),song(41,"Music/WhatsApp Audio/Child/")));return b.build()}
}
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PastasComposeTest{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun show(state:PastasState,actions:MutableList<Pair<String,PastasNode?>>){
  val images=listOf(0xff2d4c68.toInt(),0xff6a8b4a.toInt(),0xffb56d39.toInt(),0xff3a506d.toInt()).map{color->Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888).apply{eraseColor(color)}.asImageBitmap()}
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PastasScreen(state,null,bottom=160f,load={images[(it.uri.substringAfterLast('/').toIntOrNull()?:0)%4]},action={a,n->actions.add(a to n)},query={},sort={},filter={})}}
 }
 private fun capture(name:String){ui.runOnIdle{val v=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b));val file=File(System.getProperty("onda.projectDir"),"app/build/reports/pastas-v2/$name.png");file.parentFile!!.mkdirs();file.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)};b.recycle()}}
 @Test fun approvedFoldersUseRealCountsMosaicsAndStorageSelectors(){
  val index=PastasFixture.index();val musical=index.nodes.values.first{it.name=="meus forró"};val music=index.nodes.values.first{it.name=="Music"};val actions=mutableListOf<Pair<String,PastasNode?>>()
  show(PastasState(index=index,permitted=true,trail=listOf(music.key),included=setOf(musical.key)),actions)
  ui.onNodeWithText("Pastas").assertExists();ui.onNodeWithText("34 faixas, de todas as pastas").assertExists();ui.onNodeWithText("32 músicas · 1h 36min").assertExists()
  ui.onNodeWithText("Interno › Music").assertExists();ui.onNodeWithText("1 subpastas · 1 áudios").assertExists();capture("folders")
  ui.onNodeWithContentDescription("Remover meus forró da Biblioteca").performClick();assertEquals("star",actions.last().first);assertEquals(musical.key,actions.last().second!!.key)
  ui.onNodeWithText("Cartão SD").performClick();assertEquals("sd",actions.last().first)
  ui.onNodeWithText("Todas as músicas do aparelho").performClick();assertEquals("all",actions.last().first)
  ui.onNodeWithText("meus forró").performTouchInput{longClick()};ui.onNodeWithText("Adicionar ao fim da fila").performClick();assertEquals("queue",actions.last().first)
 }
 @Test fun approvedInsideFolderHasHeroAndExistingPlaybackActions(){
  val index=PastasFixture.index();val musical=index.nodes.values.first{it.name=="meus forró"};val music=index.nodes.values.first{it.name=="Music"};val actions=mutableListOf<Pair<String,PastasNode?>>()
  show(PastasState(index=index,permitted=true,trail=listOf(music.key,musical.key),included=setOf(musical.key)),actions)
  ui.onNodeWithText("Pastas").assertDoesNotExist();ui.onNodeWithText("meus forró").assertExists();ui.onNodeWithText("★ Na biblioteca").assertExists();ui.onNodeWithText("Interno › Music").assertExists();capture("inside-folder")
  ui.onNodeWithText("Tocar").performClick();assertEquals("play",actions.last().first)
  ui.onNodeWithText("Aleatório").performClick();assertEquals("shuffle",actions.last().first)
  ui.onNodeWithContentDescription("Opções da pasta").performClick();ui.onNodeWithText("Filtros, ordem e gerenciamento").performScrollTo().performClick();ui.onNodeWithText("Somente FLAC").assertExists();ui.onNodeWithText("Fechar").performScrollTo().performClick()
  ui.onNodeWithText("Música 0").performClick();assertEquals("track",actions.last().first)
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(20);ui.onNodeWithText("Música 27").assertExists()
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0);ui.onNodeWithContentDescription("Voltar uma pasta").performClick();assertEquals("back",actions.last().first)
 }
 @Test fun missingPermissionAndAbsentSdHaveRecoveryInsteadOfInventedFiles(){
  val actions=mutableListOf<Pair<String,PastasNode?>>()
  show(PastasState(sd=true),actions)
  ui.onNodeWithText("Nenhum cartão SD acessível.").assertExists();ui.onNodeWithText("0 faixas, de todas as pastas").assertExists()
  ui.onNodeWithText("Permitir acesso aos áudios").performClick();assertEquals("permission",actions.last().first)
  ui.onNodeWithText("Autorizar pasta pelo Android").performClick();assertEquals("authorize",actions.last().first)
 }
 @Test fun largeFoldersUseLazyKeysAndNativeMenus(){
  val b=PastasIndexBuilder();b.media(PastasFixture.root(),(0..1999).map{PastasFixture.song(it,"Music/Folder $it/")});val index=b.build();val music=index.nodes.values.first{it.name=="Music"}
  val actions=mutableListOf<Pair<String,PastasNode?>>()
  show(PastasState(index=index,permitted=true,trail=listOf(music.key)),actions)
  ui.onNodeWithText("2000 faixas, de todas as pastas").assertExists();ui.onNodeWithText("Folder 0").assertExists()
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(1999);ui.onNodeWithText("Folder 999").assertExists()
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0);ui.onNodeWithContentDescription("Mais opções de Pastas").performClick();ui.onNodeWithText("Somente FLAC").assertExists();ui.onNodeWithText("Selecionar arquivos").assertExists()
 }
 @Test fun returningFromAFolderRestoresThePreviousScrollPosition(){
  val b=PastasIndexBuilder();b.media(PastasFixture.root(),(0..299).map{PastasFixture.song(it,"Music/Folder $it/")});val index=b.build();val music=index.nodes.values.first{it.name=="Music"}
  var state by mutableStateOf(PastasState(index=index,permitted=true,trail=listOf(music.key)))
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PastasScreen(state,null,load={null},action={a,n->if(a=="open")state=state.copy(trail=state.trail+n!!.key)else if(a=="back")state=state.copy(trail=state.trail.dropLast(1))},query={},sort={},filter={})}}
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(299);ui.onNodeWithText("Folder 99").performClick()
  ui.onNodeWithText("Tocar").assertExists();ui.onNodeWithContentDescription("Voltar uma pasta").performClick()
  ui.onNodeWithText("Folder 99").assertExists();ui.onNodeWithText("Pastas").assertDoesNotExist()
 }

 @Test fun activityCreatesTheSavedStateViewModelThroughItsDefaultFactory(){
  ui.runOnIdle{val first=androidx.lifecycle.ViewModelProvider(ui.activity)[PastasViewModel::class.java];val second=androidx.lifecycle.ViewModelProvider(ui.activity)[PastasViewModel::class.java];assertSame(first,second);first.source(true);assertTrue(second.state.value.sd)}
 }

}
