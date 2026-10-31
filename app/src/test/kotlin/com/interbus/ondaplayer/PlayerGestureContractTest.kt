package com.interbus.ondaplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Discovery + Butter 2X — contrato dos quatro gestos do player, nos dois sentidos horizontais.
 * Esquerda = próxima, direita = anterior, baixo no expandido = fecha, cima no mini = abre.
 * Os testes antigos só cobriam a esquerda; a direita é a que regrediu antes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlayerGestureContractTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private val previous=SmoothFrame(ExpandedPlayerState("zero","Anterior"))
    private val next=SmoothFrame(ExpandedPlayerState("two","Próxima"))

    @Test fun expandedPlayerRightSwipeGoesBackLeftGoesForwardAndDownCloses(){
        val actions=mutableListOf<String>();var closed=false
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            ExpandedPlayerScreen(ExpandedPlayerState("one","Faixa","Artista",playing=true),null,null,Color.Black,Color.Black,Color.White,"Biblioteca",
                onAction={actions.add(it)},onSeek={},onClose={closed=true},previous=previous,next=next)
        }}
        ui.onNodeWithTag("smooth-deck").performTouchInput{swipeRight(durationMillis=450)};ui.waitForIdle()
        assertEquals("direita = anterior",listOf("swipe-previous"),actions);assertFalse(closed)
        // O serviço confirma a troca em até 1,5 s; depois disso o deck aceita o próximo gesto.
        ui.mainClock.advanceTimeBy(1700);ui.waitForIdle()
        ui.onNodeWithTag("smooth-deck").performTouchInput{swipeLeft(durationMillis=450)};ui.waitForIdle()
        assertEquals("esquerda = próxima",listOf("swipe-previous","next"),actions);assertFalse(closed)
        ui.mainClock.advanceTimeBy(1700);ui.waitForIdle()
        ui.onNodeWithTag("compose-expanded").performTouchInput{swipe(Offset(100f,90f),Offset(100f,500f),600)}
        ui.mainClock.advanceTimeBy(500);ui.waitForIdle()
        assertTrue("baixo = fecha",closed);assertEquals(2,actions.size)
    }

    @Test fun miniplayerRightSwipeGoesBackAndUpOpens(){
        val actions=mutableListOf<String>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{
            Box(Modifier.height(64.dp)){NativeMiniplayer(ExpandedPlayerState("one","Faixa","Artista",playing=true),null,Color.White,Color.Black,Color.Green,
                {actions.add(it)},{actions.add("open")},{actions.add("queue")},{actions.add("collapse")},previous=previous,next=next)}
        }}
        ui.onNodeWithTag("smooth-deck",useUnmergedTree=true).performTouchInput{swipeRight(durationMillis=450)};ui.waitForIdle()
        assertEquals("direita = anterior",listOf("swipe-previous"),actions)
        ui.mainClock.advanceTimeBy(1700);ui.waitForIdle()
        ui.onNodeWithTag("smooth-deck",useUnmergedTree=true).performTouchInput{swipe(Offset(width*.5f,height*.8f),Offset(width*.5f,-90f),450)}
        ui.waitForIdle();assertEquals("cima = abre, sem pular faixa",listOf("swipe-previous","open"),actions)
    }
}
