package com.interbus.ondaplayer

import android.os.Looper
import androidx.compose.ui.platform.ComposeView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** Voltar from the first page opened on Início returns to Início; deeper pages keep the folder hierarchy. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PastasNavigationTest{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private val index=PastasFixture.index()
 private val music get()=index.nodes.values.first{it.name=="Music"}
 private val forro get()=index.nodes.values.first{it.name=="meus forró"}
 private fun model(saved:SavedStateHandle=SavedStateHandle()):PastasViewModel{
  val model=PastasViewModel(saved)
  model.bind(object:PastasData{
   override suspend fun roots()=JSONObject().put("permitted",true)
   override suspend fun index(roots:JSONObject,progress:suspend(PastasIndex)->Unit)=index
   override suspend fun saved()=emptyList<String>()
   override suspend fun authorize()=JSONObject()
   override suspend fun permission()=roots()
  })
  model.refresh();Shadows.shadowOf(Looper.getMainLooper()).idle();return model
 }

 @Test fun folderOpenedOnHomeReturnsHomeFromItsFirstPage(){
  val model=model()
  model.openLocation(forro.location,forro.name,"home")
  assertEquals(forro,model.state.value.current);assertTrue(model.state.value.exits)
  assertFalse("First page leaves Pastas",model.back())
  assertEquals("home",model.exit());assertEquals("",model.state.value.origin);assertFalse(model.state.value.exits)
  model.unbind()
 }

 @Test fun deeperPagesStillGoUpOneFolderUntilTheFirstPage(){
  val model=model()
  model.openLocation(music.location,music.name,"home")
  val child=model.state.value.entries.first{it.directory}
  model.open(child);assertFalse(model.state.value.exits)
  assertTrue(model.back());assertEquals(music,model.state.value.current)
  model.query("Música");assertTrue("Search closes before leaving",model.back());assertEquals("",model.state.value.query)
  assertFalse(model.back());assertEquals("home",model.exit())
  model.unbind()
 }

 @Test fun noAparelhoOpensAllSongsAndReturnsHome(){
  val model=model()
  model.openAll("home")
  assertTrue(model.state.value.all);assertEquals(34,model.state.value.tracks.size)
  assertFalse(model.back());assertEquals("home",model.exit())
  model.unbind()
 }

 @Test fun allFoldersListKeepsItsReturnAcrossStorageTabs(){
  val model=model()
  model.openLocation(forro.location,forro.name,"home");model.exit()
  model.openRoot("home");assertNull(model.state.value.current);assertTrue(model.state.value.exits)
  model.source(true);assertTrue(model.state.value.exits);model.source(false)
  model.openAll();assertTrue("Inner all songs goes back to the list",model.back());assertNull(model.state.value.current)
  assertFalse(model.back());assertEquals("home",model.exit())
  model.unbind()
 }

 @Test fun foldersOpenedWithoutOriginKeepTheOrdinaryHierarchy(){
  val model=model()
  model.openLocation(forro.location,forro.name,"")
  assertFalse(model.state.value.exits)
  assertTrue(model.back());assertEquals(music,model.state.value.current)
  assertTrue(model.back());assertNull(model.state.value.current);assertFalse(model.back())
  model.unbind()
 }

 @Test fun returnTargetSurvivesProcessRecreation(){
  val saved=SavedStateHandle()
  val first=model(saved);first.openLocation(forro.location,forro.name,"files");Shadows.shadowOf(Looper.getMainLooper()).idle();first.unbind()
  val restored=PastasViewModel(saved)
  assertEquals("files",restored.state.value.origin);assertEquals(forro.key,restored.state.value.entry)
  assertEquals("files",restored.exit())
 }

 @Test fun firstPagesShowAVoltarArrowThatNamesItsDestination(){
  var state by androidx.compose.runtime.mutableStateOf(PastasState(index=index,permitted=true,trail=index.ancestry(forro.key),origin="home",entry=forro.key))
  val actions=mutableListOf<String>()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PastasScreen(state,null,motion=false,load={null},action={a,_->actions.add(a)},query={},sort={},filter={})}}
  ui.onNodeWithContentDescription("Voltar ao Início").performClick();assertEquals("back",actions.last())
  // Folder list ("Todas as pastas") has a Voltar arrow too.
  ui.runOnIdle{state=PastasState(index=index,permitted=true,origin="home",entry="root")}
  ui.onNodeWithText("Pastas").assertExists()
  ui.onNodeWithContentDescription("Voltar ao Início").assertHeightIsAtLeast(44.dp).performClick();assertEquals("back",actions.last())
  // Switching Interno/Cartão SD keeps the header still: same position before and after.
  val before=ui.onNodeWithText("Pastas").getUnclippedBoundsInRoot()
  ui.runOnIdle{state=state.copy(sd=true)}
  val after=ui.onNodeWithText("Pastas").getUnclippedBoundsInRoot()
  assertEquals(before.left,after.left);assertEquals(before.top,after.top)
 }

 @Test fun storageTabsAreTheSamePlaceSoTheScreenDoesNotSlide(){
  // PastasScreen animates only when the position changes; Interno/Cartão SD keeps the position.
  val internal=PastasState(index=index,permitted=true,sd=false);val sd=internal.copy(sd=true)
  assertEquals(internal.position,sd.position);assertEquals("root",sd.position)
  assertEquals("all",internal.copy(all=true).position);assertEquals(forro.key,internal.copy(trail=index.ancestry(forro.key)).position)
 }

 @Test fun allSongsNeverShowsThePreviouslyOpenedFolder(){
  val model=model()
  model.openLocation(forro.location,forro.name,"home");model.exit()
  model.openAll("home")
  assertNull("Todas as músicas has no folder of its own",model.state.value.current);assertTrue(model.state.value.trail.isEmpty())
  val state=PastasState(index=index,permitted=true,trail=index.ancestry(forro.key),all=true)
  assertNull(state.current)
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PastasScreen(state,null,motion=false,load={null},action={_,_->},query={},sort={},filter={})}}
  ui.onNodeWithText("Todas as músicas do aparelho").assertExists();ui.onNodeWithText("meus forró").assertDoesNotExist()
  model.unbind()
 }

 @Test fun reReadingStorageInTheBackgroundIsSilent(){
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PastasScreen(PastasState(index=index,permitted=true,loading=true,trail=index.ancestry(forro.key)),null,motion=false,load={null},action={_,_->},query={},sort={},filter={})}}
  ui.onNodeWithText("Lendo armazenamento…").assertDoesNotExist();ui.onNodeWithText("Tocar").assertIsEnabled()
  ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PastasScreen(PastasState(permitted=true,loading=true),null,motion=false,load={null},action={_,_->},query={},sort={},filter={})}}
  ui.onNodeWithText("Lendo armazenamento…").assertExists()
 }

}

