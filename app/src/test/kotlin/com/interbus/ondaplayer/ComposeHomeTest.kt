package com.interbus.ondaplayer

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONObject
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import androidx.compose.ui.platform.ComposeView
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ComposeHomeTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    @Test fun nativeHomeRendersRealComposeAndRoutesClicksWithoutAudioCommands() {
        val actions=mutableListOf<Pair<String,String>>()
        val json=JSONObject("""{"total":"1","swipe":true,"folders":[{"key":"device/music","name":"Minhas músicas","count":"25","favorite":true}],"chips":["Fade · beta","Audio Lab · beta"],"colors":["rgb(0,0,0)","rgb(255,255,255)","rgb(20,20,20)","rgb(28,28,28)","rgb(45,45,45)","rgb(180,220,90)","rgb(0,0,0)","rgb(30,30,30)","rgb(80,110,20)","rgb(160,160,170)","rgb(60,60,60)"]}""")
        ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {Home(json){a,k->actions.add(a to k)}}}
        ui.onNodeWithText("Pastas").assertExists()
        ui.onNodeWithText("Minhas músicas").performClick()
        assertEquals("folder" to "device/music",actions.last())
        ui.onNodeWithText("No aparelho").performClick()
        assertEquals("device" to "",actions.last())
        ui.onNodeWithText("Todas as pastas").performClick()
        assertEquals("all" to "",actions.last())
        ui.onNodeWithText("Onda Labs").performScrollTo().performClick()
        assertEquals("labs" to "",actions.last())
        ui.onNodeWithText("Fade · beta").assertExists()
        ui.runOnIdle {
            val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-home/dark.png")
            file.parentFile!!.mkdirs();file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        }
    }
    @Test fun v2HeaderIsNativeAndGreetingOnlyWithWelcomeOn() {
        val actions=mutableListOf<Pair<String,String>>()
        val colors="""["rgb(0,0,0)","rgb(255,255,255)","rgb(20,20,20)","rgb(28,28,28)","rgb(45,45,45)","rgb(180,220,90)","rgb(0,0,0)","rgb(30,30,30)","rgb(80,110,20)","rgb(160,160,170)","rgb(60,60,60)"]"""
        var json by androidx.compose.runtime.mutableStateOf(JSONObject("""{"total":"1","folders":[],"chips":[],"colors":$colors,"header":{"top":20,"content":84,"brandSize":26},"welcome":{"enabled":false,"name":"Jooj"}}"""))
        ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {Home(json){a,k->actions.add(a to k)}}}
        ui.onNodeWithText("onda.").assertExists()
        ui.onNodeWithContentDescription("Pesquisar").performClick()
        assertEquals("search" to "",actions.last())
        ui.onNodeWithText("Jooj",substring=true).assertDoesNotExist()
        ui.runOnIdle {json=JSONObject(json.toString()).put("welcome",JSONObject().put("enabled",true).put("name","Jooj"))}
        ui.onNodeWithText(", Jooj!",substring=true).assertExists()
    }
}
