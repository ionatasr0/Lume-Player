package com.interbus.ondaplayer

import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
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

/** Biblioteca › Músicas: Tocar/Aleatório like Pastas, and no top chips between sections. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LibrarySongsControlsTest{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun show(filter:String,total:Int,controls:List<String>):MutableList<Pair<String,String>>{
  val chips=listOf("all" to "Músicas","albums" to "Álbuns","artists" to "Artistas","playlists" to "Playlists","videos" to "Vídeos")
  val model=LibraryPresentationModel()
  model.submit(LibraryFixture.snapshot(hub=false,total=total).put("filter",filter)
   .put("filters",JSONArray(chips.map{JSONObject().put("key",it.first).put("label",it.second).put("action","tab-"+it.first)}))
   .put("controls",JSONArray(controls.map{JSONObject().put("key",it).put("label",it).put("action","control-"+it)})))
  val actions=mutableListOf<Pair<String,String>>()
  val data=model.state.value!!
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(data,{null},{a,k->actions.add(a to k)},{})}}
  return actions
 }
 private fun tab(label:String)=ui.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.Tab))

 @Test fun songsHavePlayAndShufflePillsWithoutTopChips(){
  val actions=show("all",3,listOf("all","shuffle","drop-zone"))
  for(label in listOf("Álbuns","Artistas","Playlists","Vídeos"))tab(label).assertDoesNotExist()
  ui.onNodeWithText("Tocar").assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f)).performClick();assertEquals("click" to "control-all",actions.last())
  ui.onNodeWithText("Aleatório").performClick();assertEquals("click" to "control-shuffle",actions.last())
  // The same commands are not repeated as small links; other controls stay.
  ui.onNodeWithText("all").assertDoesNotExist();ui.onNodeWithText("shuffle").assertDoesNotExist();ui.onNodeWithText("drop-zone").assertExists()
  ui.onNodeWithContentDescription("Voltar à Biblioteca").performClick();assertEquals("click" to "back",actions.last())
 }

 @Test fun emptySongsKeepThePillsVisibleButInactive(){
  val actions=show("all",0,listOf("all","shuffle"))
  ui.onNodeWithText("Tocar").assertExists().performClick()
  assertTrue(actions.none{it.second=="control-all"})
 }

 @Test fun otherSectionsHaveNoChipsAndKeepTheirBackArrow(){
  for(filter in listOf("albums","artists","playlists","videos")){
   val actions=show(filter,2,emptyList())
   tab("Músicas").assertDoesNotExist();tab("Álbuns").assertDoesNotExist()
   ui.onNodeWithContentDescription("Voltar à Biblioteca").performClick();assertEquals("click" to "back",actions.last())
  }
 }
}
