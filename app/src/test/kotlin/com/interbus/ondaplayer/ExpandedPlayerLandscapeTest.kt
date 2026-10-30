package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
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

/** Player horizontal: com letras, controles à esquerda e letras à direita, tudo visível na altura de um celular deitado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w844dp-h390dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ExpandedPlayerLandscapeTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private val actions=mutableListOf<String>()
    private val seeks=mutableListOf<Long>()

    @Test fun lyricsSitOnTheRightAndKeepVersesControlsAndActionsVisible(){
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            ExpandedPlayerScreen(ExpandedPlayerState("one","Faixa deitada","Artista",playing=true,position=2f,duration=200f),null,null,Color(0xff183c45),Color.Black,Color.White,"Pasta",motion=false,
                onAction={actions.add(it)},onSeek={seeks.add(it)},onClose={},
                lyrics=PlayerLyricText("[00:01]Primeiro verso\n[00:02]Verso atual\n[00:04]Próximo verso\n[00:06]Mais um verso","Letra embutida sincronizada",false))
        }}
        val screen=ui.onNodeWithTag("compose-expanded").getUnclippedBoundsInRoot()
        val verse=ui.onNodeWithText("Verso atual").assertIsDisplayed().getUnclippedBoundsInRoot()
        val pause=ui.onNodeWithContentDescription("Pausar").assertIsDisplayed().getUnclippedBoundsInRoot()
        ui.onNodeWithContentDescription("Progresso").assertIsDisplayed()
        ui.onNodeWithText("Faixa deitada").assertIsDisplayed()
        assertTrue("controles à esquerda das letras: $pause / $verse",pause.right<=verse.left)
        assertTrue("letras na metade direita: $verse / $screen",verse.left>=screen.left+(screen.right-screen.left)/2*0.8f)
        assertTrue("verso dentro da tela",verse.bottom<=screen.bottom)
        // Na horizontal o botão de compartilhar vai para a barra das letras, que sobra com mais altura.
        ui.onNodeWithText("Compartilhar").assertIsDisplayed()
        ui.onNodeWithText(".LRC").assertIsDisplayed().performClick()
        assertEquals("lyrics-options",actions.last())
        ui.onNodeWithText("Próximo verso").assertIsDisplayed()
        ui.onNodeWithText("Verso atual").performClick();assertEquals(2000L,seeks.last())
        ui.runOnIdle{val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab);val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap))
            val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-player/landscape-lyrics.png");file.parentFile!!.mkdirs();file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()}
    }
}
