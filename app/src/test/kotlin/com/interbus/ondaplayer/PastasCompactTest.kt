package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PastasCompactTest{
 @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
 private fun scene():Pair<PastasViewModel,MutableList<String>>{
  val builder=PastasIndexBuilder();builder.media(PastasFixture.root(),(0..49).map{PastasFixture.song(it,"Music/A/B/C/")});builder.media(PastasFixture.root("abcd-1234"),listOf(PastasFixture.song(100,"SD Music/", "abcd-1234")))
  val index=builder.build();val model=PastasViewModel();val actions=mutableListOf<String>()
  ui.runOnIdle{model.bind(object:PastasData{
   override suspend fun roots()=JSONObject().put("permitted",true)
   override suspend fun index(roots:JSONObject,progress:suspend(PastasIndex)->Unit)=index
   override suspend fun saved()=emptyList<String>()
   override suspend fun authorize()=JSONObject()
   override suspend fun permission()=roots()
  });model.refresh()
   ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
    val state by model.state.collectAsState()
    PastasScreen(state,null,bottom=170f,motion=false,load={null},action={a,n->actions.add(a);when(a){"open"->model.open(n!!);"back"->if(!model.back())actions.add("home");"sd"->model.source(true);"internal"->model.source(false)}},query=model::query,sort=model::sort,filter=model::filter)
   }
  };ui.waitForIdle();return model to actions
 }
 private fun rootAtTop(){val title=ui.onNodeWithText("Pastas").getUnclippedBoundsInRoot();assertTrue("Heading within 24 dp of usable viewport: $title",title.top.value in 0f..24f);assertTrue(ui.onNodeWithContentDescription("Mais opções de Pastas").getUnclippedBoundsInRoot().height.value>=44f)}
 private fun tab(label:String)=ui.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.Tab))
 private fun capture(name:String){ui.runOnIdle{val v=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b));val f=File(System.getProperty("onda.projectDir"),"app/build/reports/pastas-compact/$name.png");f.parentFile!!.mkdirs();f.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)};b.recycle()}}
 @Test fun bothStorageRootsAndFourDirectoryLevelsKeepCompactHeadersAndBackHierarchy(){
  val (model,actions)=scene();rootAtTop();capture("after-root")
  tab("Cartão SD").performClick();rootAtTop();ui.onNodeWithText("SD Music").assertExists();capture("after-sd")
  tab("Interno").performClick();rootAtTop()
  for(name in listOf("Music","A","B")){ui.onNodeWithText(name).performClick();rootAtTop()}
  ui.onNodeWithText("C").performClick()
  val back=ui.onNodeWithContentDescription("Voltar uma pasta").getUnclippedBoundsInRoot();assertTrue(back.top.value in 0f..12f);assertTrue(back.height.value>=44f)
  val mosaicTop=ui.onNodeWithText("C").getUnclippedBoundsInRoot().top.value;assertTrue("Hero follows compact header",mosaicTop<100f);capture("after-inside")
  ui.onNodeWithContentDescription("Voltar uma pasta").performClick();assertEquals("B",model.state.value.current!!.name)
  ui.onNodeWithText("Interno › Music › A › B").performClick();assertEquals("A",model.state.value.current!!.name)
  ui.onNodeWithText("Interno › Music › A").performClick();assertEquals("Music",model.state.value.current!!.name)
  ui.onNodeWithText("Interno › Music").performClick();assertNull(model.state.value.current);rootAtTop()
  ui.runOnIdle{if(!model.back())actions.add("home")};assertEquals("home",actions.last());model.unbind()
 }
 @Test @Config(qualifiers="w360dp-h740dp") fun smallScreenCanScrollLastTrackAboveTheExistingPlayerClearance(){
  val (model,_)=scene();rootAtTop();for(name in listOf("Music","A","B","C"))ui.onNodeWithText(name).performClick()
  ui.onNode(hasScrollToIndexAction()).performScrollToIndex(50)
  val bottom=ui.onNodeWithText("Música 9").getUnclippedBoundsInRoot().bottom.value
  val height=ui.onRoot().getUnclippedBoundsInRoot().height.value
  assertTrue("Last track must clear miniplayer/navigation: $bottom of $height",bottom<=height-170f+1f)
  capture("after-small-scrolled");model.unbind()
 }
}
