package com.interbus.ondaplayer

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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

// org.json is Android code: these rules run on Robolectric too.
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PlaylistSelectionTest {
    private fun song(k:String,folder:String="Forró",seconds:Double=120.0)=PlaylistSong(k,"Faixa $k","Artista",seconds,if(k.startsWith("t:"))k.drop(2)else null,if(k.startsWith("f:"))JSONObject().put("uri","content://$k")else null,folder)

    @Test fun toggleKeepsTheOrderOfChoiceAndNeverRepeats(){
        var list=PlaylistSelection.toggle(emptyList(),song("t:a"))
        list=PlaylistSelection.toggle(list,song("f:b"))
        list=PlaylistSelection.toggle(list,song("t:a"))
        assertEquals(listOf("f:b"),list.map{it.key})
    }
    @Test fun folderAddsOnlyMissingSongsAndRemovesAllWhenFull(){
        val folder=listOf(song("f:1"),song("f:2"),song("f:3"))
        var list=listOf(song("f:2"))
        list=PlaylistSelection.toggleAll(list,folder)
        assertEquals(listOf("f:2","f:1","f:3"),list.map{it.key})
        assertTrue(PlaylistSelection.full(list,folder))
        list=PlaylistSelection.toggleAll(list+song("t:x"),folder)
        assertEquals(listOf("t:x"),list.map{it.key})
        assertFalse(PlaylistSelection.full(list,emptyList()))
    }
    @Test fun moveSummaryAndPayload(){
        val list=listOf(song("t:a",""),song("f:b"),song("f:c","MPB",30.0))
        assertEquals(listOf("f:b","f:c","t:a"),PlaylistSelection.move(list,0,2).map{it.key})
        assertSame(list,PlaylistSelection.move(list,0,9))
        assertEquals("3 faixas · 5 min",PlaylistSelection.summary(list))
        assertEquals("de 2 pastas · 1 da biblioteca",PlaylistSelection.origin(list))
        assertEquals("Nenhuma faixa ainda",PlaylistSelection.summary(emptyList()))
        assertEquals("2:44",PlaylistSelection.time(164.0))
        val items=PlaylistSelection.items(list)
        assertEquals("a",items.getJSONObject(0).getString("trackId"))
        assertEquals("content://f:b",items.getJSONObject(1).getJSONObject("entry").getString("uri"))
    }
    @Test fun greetingFollowsTimeOfDayAndName(){
        assertEquals("Bom dia, Jooj",HomeGreeting.title(" Jooj ",9))
        assertEquals("Boa madrugada",HomeGreeting.title("",3))
        assertEquals("SEGUNDA · A NOITE PEDE TRILHA SONORA",HomeGreeting.eyebrow(java.time.DayOfWeek.MONDAY,20))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlaylistCreatorScreenTest {
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    private val folderKey="dir:primary:Forró"
    private fun file(name:String,uri:String)=PastasNode("file:primary:Forró/$name",name,JSONObject().put("kind","media").put("volume","external_primary").put("path","Forró/").toString(),false,uri,name.substringBefore('.'),"Luiz Gonzaga",160.0)
    private fun pastas():PastasState{
        val folder=PastasNode(folderKey,"Forró",JSONObject().put("kind","media").put("volume","external_primary").put("path","Forró/").toString())
        val a=file("Asa branca.mp3","content://a");val b=file("Xote.mp3","content://b")
        val index=PastasIndex(roots=mapOf("primary" to listOf(folderKey)),nodes=mapOf(folderKey to folder,a.key to a,b.key to b),children=mapOf(folderKey to listOf(a.key,b.key)),
            summaries=mapOf(folderKey to PastasSummary(2,320.0)),parents=mapOf(a.key to folderKey,b.key to folderKey))
        return PastasState(index=index,permitted=true,included=setOf(folderKey))
    }
    private fun editor()=PlaylistEditorState(PlaylistOpen(JSONObject().put("tracks",JSONArray().put(JSONObject().put("id","lib-a").put("title","Asa branca").put("artist","Luiz Gonzaga").put("duration",164).put("uri","content://a")))))

    @Test fun choosesAWholeFolderReviewsAndAsksToSave(){
        val state=editor();val actions=mutableListOf<String>();val folders=pastas()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PlaylistCreatorScreen(state,folders){actions.add(it)}}}
        ui.onNodeWithText("Nova playlist").assertExists()
        ui.onNodeWithText("Forró").performClick()
        ui.onNodeWithText("Todas (2)").performClick()
        ui.runOnIdle{
            assertEquals(listOf("t:lib-a","f:file:primary:Forró/Xote.mp3"),state.selected.map{it.key})
            assertEquals("lib-a",state.selected[0].trackId)
            assertTrue("a file outside the library is imported on save",state.selected[1].pending)
        }
        ui.onNodeWithText("2 faixas · 5 min").assertExists()
        ui.onNodeWithText("Revisar",useUnmergedTree=true).performClick()
        ui.runOnIdle{assertEquals("review",state.step)}
        ui.onNodeWithText("Dê um nome à playlist").assertExists()
        ui.runOnIdle{state.name="Domingo de forró"}
        ui.onNodeWithText("Criar playlist").performClick()
        ui.runOnIdle{assertEquals("save",actions.last())}
    }
    @Test fun libraryTabSearchesAndMarksTracks(){
        val state=editor();val folders=pastas()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{PlaylistCreatorScreen(state,folders){}}}
        ui.onNodeWithText("Biblioteca").performClick()
        ui.onNodeWithText("Asa branca").performClick()
        ui.runOnIdle{assertEquals(listOf("t:lib-a"),state.selected.map{it.key})}
    }
}
