package com.interbus.ondaplayer

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONObject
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

/** Novo Onda: the only Home. Greeting at the top, Músicas/Artistas/Álbuns, cards, and lists opened inside it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ComposeHomeTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private val colors="""["rgb(0,0,0)","rgb(255,255,255)","rgb(20,20,20)","rgb(28,28,28)","rgb(45,45,45)","rgb(180,220,90)","rgb(0,0,0)","rgb(30,30,30)","rgb(80,110,20)","rgb(160,160,170)","rgb(60,60,60)"]"""
    private val agora="""{"name":"Jooj","all":3,"counts":{"folders":2,"playlists":1,"favorites":1,"flac":2},
        "songs":[{"kind":"song","id":"t1","title":"Until I Know","artist":"Panchiko"}],
        "artists":[{"kind":"artist","key":"panchiko","name":"Panchiko","count":2,"art":"t1"}],
        "albums":[{"kind":"album","key":"failed","name":"Failed at Math(s)","artist":"Panchiko","count":2,"art":"t1"}],
        "current":{"id":"t1","title":"Until I Know","artist":"Panchiko","playing":false}}"""
    private val folders="""[{"key":"device/rock","name":"Rock 2000","count":"142","favorite":true}]"""

    @Test fun homeHasNoLogoAndListsOpenInsideIt() {
        val actions=mutableListOf<Pair<String,String>>();val asked=mutableListOf<String>()
        val nav=AgoraNav()
        val lists=AgoraLists{kind,key,offset,done->asked+="$kind:$key:$offset"
            done(JSONObject("""{"kind":"$kind","title":"Todas as músicas","subtitle":"3 músicas","total":3,"playable":true,"items":[{"kind":"song","id":"t1","title":"Until I Know","artist":"Panchiko"},{"kind":"song","id":"t2","title":"Life Goes On","artist":"BTS"}]}"""))}
        OndaSettings.reset(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val json=JSONObject("""{"colors":$colors,"motion":false,"header":{"top":20},"folders":$folders,"chips":["Fade · beta"],"agora":$agora}""")
        ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {Home(json,true,nav,lists){a,k->actions.add(a to k)}}}
        ui.onNodeWithText("onda.").assertDoesNotExist()
        ui.onNodeWithText("Jooj",substring=true).assertExists()
        ui.onNodeWithContentDescription("Configurações").performClick()
        assertEquals("settings" to "",actions.last())
        // Músicas, Artistas, Álbuns: closed by default; a tab opens it, the open tab closes it.
        ui.onNodeWithText("Until I Know").assertDoesNotExist()
        ui.onNodeWithText("Músicas").performClick()
        ui.onNodeWithText("Until I Know").performClick()
        assertEquals("agora-play",actions.last().first);assertTrue(actions.last().second.contains("\"id\":\"t1\""))
        ui.onNodeWithText("Artistas").performClick()
        ui.onNodeWithText("Panchiko").assertExists()
        ui.onNodeWithText("Artistas").performClick()
        ui.onNodeWithText("Panchiko").assertDoesNotExist()
        // Highlights: favorite folders and Onda Labs.
        ui.onNodeWithText("Rock 2000").performScrollTo().performClick()
        assertEquals("folder" to "device/rock",actions.last())
        // Sua Onda comes first and opens the Sua Onda page.
        ui.onNodeWithText("SUA ONDA · ESTA SEMANA").performScrollTo().performClick()
        assertEquals("sua" to "",actions.last())
        ui.onNodeWithText("Abrir o Labs").performScrollTo().performClick()
        assertEquals("labs" to "",actions.last())
        // The card "Todas as músicas" opens a list inside the Home; back closes it.
        ui.onNodeWithText("Todas as músicas").performScrollTo().performClick()
        ui.runOnIdle {assertEquals("all",nav.top?.kind);assertEquals(listOf("all::0"),asked)}
        ui.onNodeWithText("Life Goes On").performClick()
        assertTrue(actions.last().second.contains("\"kind\":\"all\"")&&actions.last().second.contains("\"id\":\"t2\""))
        ui.onNodeWithText("Mostrar mais (1)").performScrollTo().performClick()
        ui.runOnIdle {assertEquals("all::2",asked.last())}
        ui.runOnIdle {
            val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-home/novo-onda-list.png")
            file.parentFile!!.mkdirs();file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        }
        ui.onNodeWithContentDescription("Voltar").performClick()
        ui.runOnIdle {assertNull(nav.top)}
        ui.onNodeWithText("Navegar").assertExists()
    }

    @Test fun organizerReordersSectionsAndCardsAndPlaylistsCanBeCreated() {
        OndaSettings.reset(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        val actions=mutableListOf<Pair<String,String>>();val nav=AgoraNav()
        val lists=AgoraLists{kind,_,_,done->done(JSONObject("""{"kind":"$kind","title":"Playlists","subtitle":"0 playlists","total":0,"playable":false,"items":[]}"""))}
        val json=JSONObject("""{"colors":$colors,"motion":false,"header":{"top":20},"folders":[],"chips":[],"agora":$agora}""")
        val dispatched=mutableListOf<String>()
        ui.runOnIdle {ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent {Home(json,true,nav,lists,{dispatched+=it}){a,k->actions.add(a to k)}}}
        // The Audio Lab switch at the top turns the equalizer on, like Configurações › Equalizador.
        ui.onNodeWithContentDescription("Audio Lab desligado").performClick()
        ui.onNodeWithContentDescription("Audio Lab ligado").assertExists()
        ui.runOnIdle {assertTrue(dispatched.last().contains("\"action\":\"audioLab\""));assertEquals("lab",OndaSettings.choice(androidx.test.core.app.ApplicationProvider.getApplicationContext(),OndaSettings.EQUALIZER))}
        ui.onNodeWithText("Organizar").performClick()
        ui.onNodeWithText("Organizar o Início").assertExists()
        ui.onNodeWithContentDescription("Subir Navegar").performClick()
        // The four basic cards are fixed; the extras are added and reordered.
        ui.onNodeWithText("Recentes").performScrollTo().performClick()
        ui.onNodeWithText("Só FLAC").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Mover para trás").performScrollTo().performClick()
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        ui.runOnIdle {
            assertEquals(listOf("sua","cards","library","folders","labs"),AgoraStore.sections(context).map{it.id})
            assertEquals(listOf("flac","recentes"),AgoraStore.cards(context))
        }
        ui.onNodeWithText("Concluir").performScrollTo().performClick()
        ui.runOnIdle {assertNull(nav.top)}
        // Playlists page: "Nova playlist" is back.
        ui.onNodeWithText("Playlists").performScrollTo().performClick()
        ui.onNodeWithText("Nova playlist").performClick()
        assertEquals("agora-new-playlist" to "",actions.last())
    }
}
