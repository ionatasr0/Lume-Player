package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SuaOndaScreenTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private fun state()=SuaOndaState().apply {
        loading=false
        val today=java.time.LocalDate.now()
        val weights=(1..today.dayOfMonth).associateWith{it%7+1}
        val series=weights.mapKeys{today.year*10000+today.monthValue*100+it.key}.mapValues{(42*3_600_000L+18*60_000L)*it.value/weights.values.sum()}
        data=SuaOndaData(SuaOndaReport(totalMs=42*3_600_000L+18*60_000L,plays=123,distinctTracks=8,allMs=80*3_600_000L,
            tracks=listOf(SuaSong("a","Minha música","Meu artista",120_000,12),SuaSong("unavailable","Faixa indisponível","Outro artista",30_000,1)),
            artists=listOf(SuaRank("Meu artista","a",120_000,12)),albums=listOf(SuaRank("Meu álbum","a",120_000,12,"Meu artista")),
            history=listOf(SuaSong("a","Minha música","Meu artista",120_000,1,System.currentTimeMillis())),series=series),emptyMap(),setOf("a"))
    }
    private fun surface(state:SuaOndaState,theme:State<String>,action:(String)->Unit):ComposeView {
        lateinit var view:ComposeView
        ui.runOnIdle{view=ComposeView(ui.activity);view.id=R.id.onda_compose_lab;ui.activity.setContentView(view);view.setContent{SuaOndaScreen(state,theme.value,action)}}
        return view
    }
    private fun capture(view:ComposeView,name:String){
        ui.waitForIdle()
        ui.runOnIdle{
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(image))
            val file=File(System.getProperty("onda.projectDir"),"app/build/reports/sua-onda/$name.png")
            file.parentFile!!.mkdirs();file.outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)};image.recycle()
        }
    }
    @Test fun sameDesignSectionsAndNativeFiltersInAllThemes(){
        val s=state();val theme=mutableStateOf("dark");val actions=mutableListOf<String>()
        val view=surface(s,theme){v->actions.add(v);if(v.startsWith("period:"))s.period=v.substringAfter(':')}
        ui.onNodeWithText("Sua Onda.").assertExists()
        ui.onNodeWithText("42 horas e 18 minutos").assertExists()
        ui.onNodeWithText("Mês").assertIsSelected()
        for(t in listOf("dark","light","classic")){ui.runOnIdle{theme.value=t};capture(view,t)}
        ui.onNodeWithText("Semana").performClick();ui.waitForIdle()
        assertEquals("period:week",actions.last());ui.onNodeWithText("Semana").assertIsSelected()
        ui.onNodeWithTag("sua-onda-list").performScrollToNode(hasText("Seu histórico"))
        ui.onNodeWithText("Seu histórico").assertExists()
        capture(view,"history")
    }
    @Test fun rankedPlayAndExplicitDestructiveConfirmationAreNative(){
        val s=state();val actions=mutableListOf<String>();var erased=0
        surface(s,mutableStateOf("dark")){v->actions.add(v);when(v){"confirm"->s.confirm=true;"keep"->s.confirm=false;"erase"->erased++}}
        ui.onNodeWithTag("sua-onda-list").performScrollToNode(hasText("Suas músicas"))
        ui.onNodeWithTag("sua-onda-list").performScrollToNode(hasClickAction() and hasText("Minha música"))
        ui.onNode(hasClickAction() and hasText("Minha música")).performClick()
        assertEquals("play:a",actions.last())
        ui.onNodeWithTag("sua-onda-list").performScrollToNode(hasText("Apagar histórico e estatísticas"))
        ui.onNodeWithText("Apagar histórico e estatísticas").performClick()
        assertEquals(0,erased)
        ui.onNodeWithText("Apagar sua história musical?").assertExists()
        ui.onNodeWithText("Manter").performClick();assertEquals(0,erased)
        ui.onNodeWithText("Apagar histórico e estatísticas").performClick()
        ui.onNodeWithText("Apagar tudo").performClick();assertEquals(1,erased)
    }
    @Test @Config(qualifiers="w844dp-h390dp-land") fun horizontalLayoutKeepsPeriodAndScrollableContent(){
        val s=state();s.period="year"
        val view=surface(s,mutableStateOf("light")){}
        ui.onNodeWithText("Ano").assertIsSelected();capture(view,"landscape")
        ui.onNodeWithTag("sua-onda-list").performScrollToNode(hasText("Apagar histórico e estatísticas"))
        ui.onNodeWithText("Apagar histórico e estatísticas").assertIsDisplayed()
        assertEquals("year",s.period)
    }
    @Test fun emptyPeriodDoesNotInventHistory(){
        val s=SuaOndaState().apply{loading=false;data=SuaOndaData(SuaOndaReport(),emptyMap(),emptySet())}
        surface(s,mutableStateOf("dark")){}
        ui.onNodeWithText("0 minutos").assertExists()
        ui.onNodeWithText("Seu histórico").assertDoesNotExist()
        ui.onNodeWithText("Cada minuto tem uma trilha sonora. Dê play e acompanhe aqui quanto tempo você passa ouvindo, seus artistas, músicas e álbuns.").assertExists()
    }
}
