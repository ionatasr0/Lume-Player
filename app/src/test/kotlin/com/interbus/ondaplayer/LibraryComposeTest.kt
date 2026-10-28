package com.interbus.ondaplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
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
import java.io.File

internal object LibraryFixture{
    fun row(index:Int,kind:String="track")=JSONObject().put("key","$kind:$index").put("kind",kind).put("id","track-$index").put("title","Faixa $index").put("subtitle","Artista · FLAC").put("art",JSONArray()).put("open","open-$index").put("menu","menu-$index")
    fun snapshot(generation:Int=1,hub:Boolean=true,total:Int=0,offset:Int=0):JSONObject{
        val categories=listOf("all" to "Músicas","albums" to "Álbuns","artists" to "Artistas","playlists" to "Playlists","favorites" to "Favoritas","videos" to "Vídeos")
        return JSONObject().put("version",1).put("revision",generation).put("generation",generation).put("active",true).put("hub",hub)
            .put("title",if(hub)"Biblioteca" else "Músicas").put("summary","109 músicas · 86 álbuns · 69 artistas").put("filter",if(hub)"collection" else "all").put("total",total)
            .put("colors",JSONArray(listOf("#000000","#ffffff","#151515","#242424","#292929","#c4e96b","#999999","#262628","#1e2a12")))
            .put("categories",JSONArray(categories.mapIndexed{i,c->JSONObject().put("key",c.first).put("label",c.second).put("action",c.first).put("count",listOf("109","86","69","","12","266")[i])}))
            .put("filters",JSONArray()).put("controls",JSONArray()).put("items",JSONArray((offset until minOf(offset+80,total)).map{row(it)}))
            .put("search","search").put("back","back").put("create","create").put("folders","folders").put("playlists","playlists").put("bottomInset",160).put("swipe",true)
    }
    fun hub():JSONObject{
        val pins=listOf("Artista" to "Fixar artista","Álbum" to "Fixar álbum","Música" to "Fixar música","Playlist" to "Fixar playlist")
        val playlist=row(0,"playlist").put("title","Favoritas").put("subtitle","12 faixas · 49 min").put("favorite",true).put("play","play-favorites").put("menu","").put("art",JSONArray(listOf("cover-one","cover-two","cover-three","cover-four")))
        val items=JSONArray().put(playlist)
        pins.forEachIndexed{i,p->items.put(row(i,"pin").put("title",p.second).put("label",p.first).put("empty",true))}
        return snapshot().put("items",items).put("total",items.length()).put("back","")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h844dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LibraryComposeTest{
    @get:Rule val ui=createAndroidComposeRule<OndaComposeLabActivity>()
    @Test fun approvedOverviewUsesNativeActionsAndDistinctShelfStructure(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.hub());val actions=mutableListOf<Pair<String,String>>()
        val data=model.state.value!!
        val bitmap=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888).apply{eraseColor(android.graphics.Color.rgb(70,100,130))}.asImageBitmap()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(data,{bitmap},{a,k->actions.add(a to k)},{})}}
        ui.onNodeWithText("Biblioteca").assertExists();ui.onNodeWithText("109 músicas · 86 álbuns · 69 artistas").assertExists()
        ui.onNodeWithText("Músicas").performClick();assertEquals("click" to "all",actions.last())
        ui.onNodeWithText("Criar").performClick();assertEquals("click" to "create",actions.last())
        ui.onNodeWithContentDescription("Tocar Favoritas").performScrollTo().performClick();assertEquals("click" to "play-favorites",actions.last())
        ui.onNodeWithText("Ver pastas").performScrollTo().performClick();assertEquals("click" to "folders",actions.last())
        ui.runOnIdle{
            val view=ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab)
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(image))
            val file=File(System.getProperty("onda.projectDir"),"app/build/reports/compose-library/overview.png");file.parentFile!!.mkdirs();file.outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)};image.recycle()
        }
        ui.onNodeWithText("Fixar álbum").performScrollTo().performClick();assertEquals("click" to "open-1",actions.last())
    }
    @Test fun nativeTrackLongPressUsesExistingMenuAndLazyListRequestsMissingPages(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(hub=false,total=1000))
        val data=model.state.value!!
        val actions=mutableListOf<Pair<String,String>>();val requested=mutableSetOf<Int>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(data,{null},{a,k->actions.add(a to k)},{model.request(it)?.let{offset->requested.add(offset)}})}}
        ui.onNodeWithText("Faixa 0").performTouchInput{longClick()};assertEquals("track-menu" to "track-0",actions.last())
        ui.onNodeWithContentDescription("Favoritar Faixa 0").performClick();assertEquals("favorite" to "track-0",actions.last())
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(88)
        ui.waitForIdle();assertTrue(requested.contains(80));assertFalse(requested.contains(800))
    }
    @Test fun globalSearchFocusesTheNativeFieldAndUsesTheExistingQueryCommand(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(hub=false,total=1).put("searching",true))
        val data=model.state.value!!;val actions=mutableListOf<Pair<String,String>>()
        ui.runOnIdle{ui.activity.findViewById<ComposeView>(R.id.onda_compose_lab).setContent{LibraryScreen(data,{null},{a,k->actions.add(a to k)},{})}}
        ui.onNodeWithContentDescription("Buscar na Biblioteca").assertIsFocused().performTextInput("Faixa 2")
        ui.waitUntil(3000){actions.contains("query" to "Faixa 2")}
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class LibraryPresentationTest{
    @Test fun recreatedWebDocumentCanRestartRevisionsWithoutAcceptingAnOldPage(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(99,false,1000).put("session","before"))
        model.submit(LibraryFixture.snapshot(1,false,1000).put("session","after"))
        assertEquals("after",model.state.value!!.session);assertEquals(1,model.state.value!!.generation)
        model.page(JSONObject().put("session","before").put("generation",1).put("total",1000).put("offset",80).put("items",JSONArray((80..159).map{LibraryFixture.row(it)})))
        assertNull(model.state.value!!.items[80])
    }
    @Test fun pagesCannotOverwriteANewerSelectionAndRequestsCoalesce(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(1,false,10000))
        assertEquals(80,model.state.value!!.items.size);assertEquals(80,model.request(81));assertNull(model.request(99));assertNull(model.request(10000))
        val oldPage=JSONObject().put("generation",1).put("offset",80).put("total",10000).put("items",JSONArray((80..159).map{LibraryFixture.row(it)}))
        model.submit(LibraryFixture.snapshot(2,false,3));model.page(oldPage)
        assertEquals(3,model.state.value!!.items.size);assertEquals(2,model.state.value!!.generation)
        assertFalse(model.submit(LibraryFixture.snapshot(1,false,10000)));assertEquals(3,model.state.value!!.total)
    }
    @Test fun pageUsesDomainKeysWithoutDroppingEarlierRows(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(1,false,170))
        model.request(160)
        model.page(JSONObject().put("generation",1).put("offset",160).put("total",170).put("items",JSONArray((160..169).map{LibraryFixture.row(it)})))
        assertEquals("track:169",model.state.value!!.items[169]!!.key);assertEquals("track:0",model.state.value!!.items[0]!!.key);assertNull(model.state.value!!.items[100])
    }
    @Test fun longScrollKeepsMetadataBoundedAndLatePagesCannotEvictTheCurrentViewport(){
        val model=LibraryPresentationModel();model.submit(LibraryFixture.snapshot(1,false,10000))
        for(offset in 80..8000 step 80){
            model.request(offset)
            model.page(JSONObject().put("generation",1).put("offset",offset).put("total",10000).put("items",JSONArray((offset until offset+80).map{LibraryFixture.row(it)})))
            assertTrue(model.state.value!!.items.size<=480)
        }
        model.page(JSONObject().put("generation",1).put("offset",80).put("total",10000).put("items",JSONArray((80..159).map{LibraryFixture.row(it)})))
        assertNotNull(model.state.value!!.items[8000]);assertNotNull(model.state.value!!.items[0]);assertNull(model.state.value!!.items[80])
    }
    @Test fun oversizedOrDuplicatePagesAreRejected(){
        val model=LibraryPresentationModel();val value=LibraryFixture.snapshot(1,false,100)
        value.put("items",JSONArray((0..80).map{LibraryFixture.row(it)}))
        assertThrows(IllegalArgumentException::class.java){model.submit(value)}
        value.put("items",JSONArray(listOf(LibraryFixture.row(1),LibraryFixture.row(1))))
        assertThrows(IllegalArgumentException::class.java){model.submit(value)}
    }
}
