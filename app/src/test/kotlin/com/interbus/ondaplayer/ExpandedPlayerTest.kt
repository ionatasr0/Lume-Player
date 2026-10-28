package com.interbus.ondaplayer

import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import org.json.JSONObject
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ExpandedPlayerTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private val actions=mutableListOf<String>()
    private val seeks=mutableListOf<Long>()
    private var closed=false
    private fun show(theme:String="dark"){ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {
        ExpandedPlayerScreen(ExpandedPlayerState("one","Faixa de teste","Artista real","FLAC",true,duration=200f,nextTitle="Próxima faixa"),null,null,if(theme=="light")Color(0xffd9e9ed) else Color(0xff183c45),Color(OndaTheme.background(theme)),if(theme=="light")Color(0xff111111) else Color.White,"Minha Biblioteca",onAction={actions.add(it)},onSeek={seeks.add(it)},onClose={closed=true})
    }}}
    @Test fun controlsAndProgressUseCallbacksAndMainPageHasNoScroll(){
        show();ui.onNodeWithText("Faixa de teste").assertIsDisplayed();ui.onNodeWithText("Artista real").assertIsDisplayed()
        for(label in listOf("Pausar","Anterior","Próxima","Aleatório","Repetir","Favorito","Mais opções","Letras","Abrir fila"))ui.onNodeWithContentDescription(label).performClick()
        assertEquals(listOf("pause","previous","next","shuffle","repeat","favorite","more","lyrics","queue"),actions)
        ui.onNodeWithContentDescription("Progresso").performSemanticsAction(SemanticsActions.SetProgress){it(.75f)}
        assertEquals(150000L,seeks.last())
        ui.onNodeWithContentDescription("Progresso").performTouchInput{swipe(Offset(width*.2f,height/2f),Offset(width*.8f,height/2f),600)}
        assertTrue(seeks.last() in 155000L..165000L);assertFalse(closed)
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
        ui.runOnIdle {val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));val output=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-player/portrait.png");output.parentFile!!.mkdirs();output.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
    }
    @Test fun upwardAndShortDownwardGesturesDoNotCloseButDownwardDragDoes(){
        show()
        ui.onNodeWithContentDescription("Progresso").performTouchInput{swipe(Offset(width*.5f,height*.5f),Offset(width*.5f,height*.5f+180f),600)}
        ui.waitForIdle();assertFalse("Gesture starting on seek must never dismiss",closed)
        val page=ui.onNodeWithTag("compose-expanded")
        page.performTouchInput{swipe(Offset(100f,250f),Offset(100f,100f),600)};ui.waitForIdle();assertFalse(closed)
        page.performTouchInput{swipe(Offset(100f,100f),Offset(100f,115f),600)};ui.waitForIdle();assertFalse(closed)
        page.performTouchInput{swipe(Offset(100f,90f),Offset(100f,500f),600)}
        ui.mainClock.advanceTimeBy(600);ui.waitForIdle();assertTrue(closed)
    }
    @Test fun controlsFitThreeSizesAndThemesWithoutScrolling(){
        for((size,name) in listOf("w320dp-h640dp" to "small","w390dp-h844dp" to "portrait","w844dp-h390dp-land" to "landscape")){
            RuntimeEnvironment.setQualifiers(size);ui.activityRule.scenario.recreate()
            for(theme in listOf("dark","classic","light")){
                show(theme)
                ui.onNodeWithContentDescription("Pausar").assertIsDisplayed()
                ui.onNodeWithContentDescription("Abrir fila").assertIsDisplayed()
                val screen=ui.onNodeWithTag("compose-expanded").getUnclippedBoundsInRoot()
                val queue=ui.onNodeWithContentDescription("Abrir fila").getUnclippedBoundsInRoot()
                assertTrue("Queue must remain inside $name/$theme",queue.bottom<=screen.bottom && queue.right<=screen.right)
                ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(0)
                ui.runOnIdle {val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-player/$name-$theme.png");file.parentFile!!.mkdirs();file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
            }
        }
    }
    @Test fun lyricsOccupyArtworkSpaceAndKeepTransportVisible(){
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            ExpandedPlayerScreen(ExpandedPlayerState("one","Faixa real","Artista",playing=true,position=2f,duration=200f),null,null,Color(0xff33191b),Color.Black,Color.White,"Pasta",motion=false,onAction={actions.add(it)},onSeek={seeks.add(it)},onClose={closed=true},lyrics=PlayerLyricText("[00:01]Primeiro verso\n[00:02]Verso atual\n[00:04]Próximo verso","Letra embutida sincronizada",false))
        }}
        ui.onNodeWithText("Verso atual").assertIsDisplayed()
        ui.onNodeWithText("Faixa real").assertIsDisplayed()
        ui.onNodeWithContentDescription("Pausar").assertIsDisplayed()
        ui.onNodeWithContentDescription("Progresso").assertIsDisplayed()
        ui.onNodeWithContentDescription("Abrir fila").assertIsDisplayed()
        ui.onNodeWithText("Compartilhar trecho").assertIsDisplayed()
        ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(1)
        ui.onNodeWithText("Verso atual").performClick();assertEquals(2000L,seeks.last());capture("lyrics")
    }
    @Test fun approvedOptionsKeepHeaderEqualizerAndSpeedCallbacks(){
        val selected=mutableListOf<Float>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            PlayerOptionsSheet(JSONObject("{\"title\":\"Faixa real\",\"artist\":\"Artista\"}"),null,1f,Color.White,Color.Black,{closed=true},{actions.add(it)},{selected.add(it)})
        }}
        ui.onNodeWithText("Faixa real").assertIsDisplayed();ui.onNodeWithText("Equalizador").assertIsDisplayed()
        ui.onNodeWithText("Letras da música").assertDoesNotExist()
        ui.onNodeWithText("0,5×").performClick();assertEquals(.5f,selected.last())
        ui.onNodeWithText("Equalizador").performClick();ui.mainClock.advanceTimeBy(350);ui.waitForIdle();assertEquals("eq",actions.last())
        ui.runOnIdle{
            val view=org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(image));val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-total/options.png");file.parentFile!!.mkdirs();file.outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)};image.recycle()
        }
    }
    @Test fun nativeMiniUsesTheSameTransportCallbacks(){
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.height(64.dp)){NativeMiniplayer(ExpandedPlayerState("one","Faixa real","Artista",playing=true,position=50f,duration=100f),null,Color.White,Color(0xff1c1c1c),Color.Green,{actions.add(it)},{actions.add("open")},{actions.add("queue")},{actions.add("collapse")},next=SmoothFrame(ExpandedPlayerState("next","Próxima real")))}
        }}
        ui.onNodeWithContentDescription("Pausar").performClick();ui.onNodeWithContentDescription("Próxima").performClick();ui.onNodeWithContentDescription("Abrir fila").performClick()
        ui.onNodeWithContentDescription("Miniplayer",useUnmergedTree=true).performClick();assertEquals(listOf("pause","next","queue","open"),actions)
        ui.onNodeWithText("Faixa real",useUnmergedTree=true).performTouchInput{swipe(Offset(width*.8f,height*.5f),Offset(-90f,height*.5f),500)};assertEquals("next",actions.last())
    }
    @Test fun nativeQueueSelectionAndRemovalUseTheRealQueueProjection(){
        val q=listOf("current","one","two").map{JSONObject().put("id",it).put("title","Faixa $it").put("artist","Artista").put("duration",120)}
        val replacements=mutableListOf<List<JSONObject>>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            NativeQueueScreen(NativePlayback(ExpandedPlayerState("current","Faixa current","Artista",playing=true,duration=120f),q[0],q),Color.White,Color.Black,"Pasta",{closed=true},{actions.add(it)},{seeks.add(it)},{actions.add(it.optString("id"))},{replacements.add(it)})
        }}
        ui.onNodeWithText("Faixa one").performClick();assertEquals("one",actions.last())
        ui.onNodeWithContentDescription("Reordenar Faixa two").performClick()
        ui.onNodeWithText("Remover da fila").performClick();assertEquals(listOf("current","one"),replacements.last().map{it.optString("id")})
        capture("queue")
    }
    private fun capture(name:String){ui.runOnIdle{val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-total/$name.png");file.parentFile!!.mkdirs();file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}}
    @Test fun seekClampsAndThresholdsAreBounded(){
        assertEquals(0L,playerSeekMillis(-1f,200f));assertEquals(200000L,playerSeekMillis(2f,200f));assertEquals(0L,playerSeekMillis(Float.NaN,200f))
        assertFalse(playerShouldDismiss(-30f,800f,0f,96f));assertFalse(playerShouldDismiss(20f,800f,3000f,96f));assertTrue(playerShouldDismiss(150f,800f,0f,96f))
        val state=ExpandedPlayerState.read(JSONObject("{\"id\":\"one\",\"position\":12,\"duration\":200,\"playing\":true}"),JSONObject("{\"title\":\"FLAC real\",\"format\":\"flac\"}"),null)
        assertEquals(0xffff0000.toInt(),PlayerArtworkPalette.average(intArrayOf(0xffff0000.toInt(),0x0000ff00)))
        assertEquals(0xff000000.toInt(),PlayerArtworkPalette.average(intArrayOf()))
        assertEquals("FLAC · LOSSLESS",state.quality);assertEquals(12f,state.position);assertEquals("Fim da fila",state.nextTitle)
    }
}
