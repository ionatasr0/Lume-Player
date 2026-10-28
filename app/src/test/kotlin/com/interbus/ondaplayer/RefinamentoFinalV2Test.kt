package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class RefinamentoFinalV2Test{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun controls(vararg keys:String)=JSONArray(keys.map{JSONObject().put("key",it).put("label",if(it=="playlist-pin")"Fixar no início" else it).put("action",it)})
 private fun capture(name:String){ui.runOnIdle{
  val v=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b))
  val f=File(System.getProperty("onda.projectDir"),"app/build/reports/refinamento-final/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)};b.recycle()
 }}
 @Test fun playlistHasApprovedHeroActionsAndOneLocalSearch(){
  val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(hub=false,total=3).put("filter","playlists").put("title","Ooo").put("detail",JSONObject().put("title","Ooo").put("subtitle","3 faixas · 14 min").put("art",JSONArray(listOf("one","two","two","one")))).put("controls",controls("playlist-back","playlist-play","playlist-shuffle","edit-playlist","playlist-pin")))
  val actions=mutableListOf<Pair<String,String>>()
  val red=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.rgb(190,150,30))}.asImageBitmap()
  val blue=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.rgb(35,40,50))}.asImageBitmap()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(model.state.collectAsState().value!!,{if(it=="one")red else blue},{a,k->actions.add(a to k)},{})}}
  ui.onNodeWithText("PLAYLIST").assertExists();ui.onNodeWithText("FEITA POR VOCÊ").assertExists();ui.onNodeWithText("Ooo").assertExists();ui.onNodeWithText("3 faixas").assertExists();ui.onNodeWithText("14 min").assertExists()
  ui.onNodeWithText("Músicas").assertDoesNotExist();ui.onNodeWithContentDescription("Buscar na Biblioteca").assertDoesNotExist()
  capture("playlist")
  ui.onNodeWithText("Tocar tudo").performClick();assertEquals("click" to "playlist-play",actions.last())
  ui.onNodeWithText("Aleatório").performClick();assertEquals("click" to "playlist-shuffle",actions.last())
  ui.onNodeWithText("Editar").performClick();assertEquals("click" to "edit-playlist",actions.last())
  ui.onNodeWithText("Fixar no início").performClick();assertEquals("click" to "playlist-pin",actions.last())
  ui.onNodeWithContentDescription("Buscar nesta playlist").performClick();ui.onAllNodesWithContentDescription("Buscar nesta playlist").assertCountEquals(2)
  ui.onNode(hasSetTextAction()).performTextInput("Bowie");ui.mainClock.advanceTimeBy(300);ui.waitForIdle();assertTrue(actions.contains("query" to "Bowie"))
 }
 @Test fun favoritesEmptyStateKeepsImportSortAndAllMenuFunctions(){
  val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(hub=false,total=0).put("filter","favorites").put("title","Suas favoritas").put("summary","Nenhuma faixa nesta seleção").put("empty","Toque no coração de uma música para encontrá-la aqui.").put("controls",controls("all","shuffle","drop-zone")))
  val actions=mutableListOf<Pair<String,String>>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(model.state.collectAsState().value!!,{null},{a,k->actions.add(a to k)},{})}}
  ui.onNodeWithText("Suas\nfavoritas").assertExists();ui.onNodeWithText("Guarde suas boas descobertas.").assertExists();ui.onNodeWithText("Seu som. Seu espaço.").assertExists();capture("favorites")
  ui.onNodeWithContentDescription("Ordenar favoritas").performClick();ui.onNodeWithText("Título A–Z").performClick();assertEquals("sort" to "title",actions.last())
  ui.onNodeWithContentDescription("Mais opções das favoritas").performClick();ui.onNodeWithText("Somente FLAC").performClick();assertEquals("flac" to "",actions.last())
  ui.onNodeWithContentDescription("Mais opções das favoritas").performClick();ui.onNodeWithText("Adicionar músicas").performClick();assertEquals("click" to "drop-zone",actions.last())
 }
 @Test fun populatedFavoritesKeepTrackIdentityAndExistingFavoriteActions(){
  val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(hub=false,total=1).put("filter","favorites").put("summary","1 música").put("controls",controls("all","shuffle","drop-zone")))
  val actions=mutableListOf<Pair<String,String>>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(model.state.collectAsState().value!!,{null},{a,k->actions.add(a to k)},{})}}
  ui.onNodeWithText("Faixa 0").assertExists();ui.onNodeWithText("Guarde suas boas descobertas.").assertDoesNotExist()
  ui.onNodeWithText("Tocar tudo").performClick();assertEquals("click" to "all",actions.last())
  ui.onNodeWithText("Aleatório").performClick();assertEquals("click" to "shuffle",actions.last())
  ui.onNodeWithText("Faixa 0").performClick();assertEquals("track" to "track-0",actions.last())
 }

}
